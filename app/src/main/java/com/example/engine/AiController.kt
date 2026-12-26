package com.example.engine

import com.example.model.AiDifficulty
import com.example.model.ArenaObstacle
import com.example.model.FoodType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class AiDecision(
    var steerAngle: Float = 0f,
    var boost: Boolean = false,
) {
    operator fun component1(): Float = steerAngle
    operator fun component2(): Boolean = boost
}

object AiController {
    private val feelerAngles = floatArrayOf(0f, -0.40f, 0.40f, -0.88f, 0.88f, -1.45f, 1.45f, -2.20f, 2.20f)

    fun computeSteering(
        bot: SnakeEntity,
        allSnakes: List<SnakeEntity>,
        foods: List<FoodEntity>,
        arenaRadius: Float,
        difficulty: AiDifficulty,
        waveAggressionBoost: Float = 0f,
        obstacles: List<ArenaObstacle> = emptyList(),
        outDecision: AiDecision = AiDecision(),
    ): AiDecision {
        val lookahead = difficulty.lookaheadDist + bot.bodyRadius * 2.5f
        val effectiveAggression = (difficulty.aggression + waveAggressionBoost).coerceIn(0f, 1.2f)
        val currentDistFromCenter = Math3D.dist(bot.headX, bot.headZ)
        val broadRadiusPad = lookahead + bot.bodyRadius + 3.2f

        // 1. Evaluate obstacle clearance along feelers
        var bestClearAngle = bot.angle
        var bestScore = -Float.MAX_VALUE
        var dangerAhead = false

        for (offset in feelerAngles) {
            val testAngle = Math3D.normalizeAngle(bot.angle + offset)
            val dx = cos(testAngle)
            val dz = sin(testAngle)

            var clearance = lookahead
            // Check boundary clearance
            val steps = 5
            for (s in 1..steps) {
                val d = (lookahead * s) / steps
                val px = bot.headX + dx * d
                val pz = bot.headZ + dz * d
                val r = Math3D.dist(px, pz)
                if (r > arenaRadius - 2.4f) {
                    clearance = minOf(clearance, d * 0.7f)
                    if (abs(offset) < 0.5f) dangerAhead = true
                    break
                }
            }

            // Check interior stage obstacle clearance
            for (oIdx in obstacles.indices) {
                val obs = obstacles[oIdx]
                val ox = obs.x - bot.headX
                val oz = obs.z - bot.headZ
                val proj = ox * dx + oz * dz
                if (proj > 0f && proj < lookahead + obs.radius) {
                    val distSq = ox * ox + oz * oz
                    val perpSq = distSq - proj * proj
                    val safeR = bot.bodyRadius + obs.radius + 1.35f
                    if (perpSq < safeR * safeR) {
                        val clearObs = (proj - obs.radius).coerceAtLeast(0.1f)
                        clearance = minOf(clearance, clearObs)
                        if (abs(offset) < 0.55f && clearObs < lookahead * 0.78f) {
                            dangerAhead = true
                        }
                    }
                }
            }

            // Check other snakes' segments with broad-phase bounding-circle culling
            for (sIdx in allSnakes.indices) {
                val other = allSnakes[sIdx]
                if (!other.alive || other.id == bot.id) continue
                val bdx = other.boundsCenterX - bot.headX
                val bdz = other.boundsCenterZ - bot.headZ
                val broadLimit = other.boundsRadius + broadRadiusPad
                if (bdx * bdx + bdz * bdz > broadLimit * broadLimit) continue

                val segs = other.segments
                val step = if (segs.size > 40) 2 else 1
                var idx = 0
                val segRangeSq = (lookahead + 3f) * (lookahead + 3f)
                while (idx < segs.size) {
                    val seg = segs[idx]
                    val sx = seg.x - bot.headX
                    val sz = seg.z - bot.headZ
                    val distSq = sx * sx + sz * sz
                    if (distSq < segRangeSq) {
                        val proj = sx * dx + sz * dz
                        if (proj > 0f && proj < lookahead) {
                            val perpSq = distSq - proj * proj
                            val humanPad = if (other.isPlayer || other.isHumanOpponent) 1.75f else 1.3f
                            val safeR = bot.bodyRadius + seg.radius + humanPad
                            if (perpSq < safeR * safeR) {
                                clearance = minOf(clearance, proj)
                                if (abs(offset) < 0.5f && proj < lookahead * 0.72f) {
                                    dangerAhead = true
                                }
                            }
                        }
                    }
                    idx += step
                }
            }

            // Center bias & strong outward-wall penalty when near boundary
            val probeDist = minOf(clearance, 5.5f)
            val projX = bot.headX + dx * probeDist
            val projZ = bot.headZ + dz * probeDist
            val distFromCenter = Math3D.dist(projX, projZ)
            val centerBonus = (1f - (distFromCenter / arenaRadius)) * 6.5f
            val outwardDot = if (currentDistFromCenter > 0.1f) {
                (bot.headX * dx + bot.headZ * dz) / currentDistFromCenter
            } else 0f
            val wallPenalty = if (currentDistFromCenter > arenaRadius - 7.5f && outwardDot > 0f) {
                outwardDot * 14f
            } else 0f
            val straightBonus = (1f - abs(offset) / 2.4f) * 1.1f
            val rayScore = clearance * 2.2f + centerBonus + straightBonus - wallPenalty

            if (rayScore > bestScore) {
                bestScore = rayScore
                bestClearAngle = testAngle
            }
        }

        // If immediate hazard ahead, prioritize evasion + emergency boost
        if (dangerAhead) {
            val shouldBoost = bot.canBoost() && (difficulty != AiDifficulty.BEGINNER) &&
                (kotlin.random.Random.nextFloat() < difficulty.boostChance + 0.25f)
            outDecision.steerAngle = bestClearAngle
            outDecision.boost = shouldBoost
            return outDecision
        }

        // 2. Tactical interception / trapping on higher difficulties
        if (effectiveAggression > 0.55f && bot.mass > 7f) {
            var targetPrey: SnakeEntity? = null
            var minPreyDist = 17f
            for (sIdx in allSnakes.indices) {
                val other = allSnakes[sIdx]
                if (!other.alive || other.id == bot.id) continue
                val d = Math3D.dist(other.headX - bot.headX, other.headZ - bot.headZ)
                if (d in 4.5f..minPreyDist) {
                    minPreyDist = d
                    targetPrey = other
                }
            }
            if (targetPrey != null) {
                val interceptX = targetPrey.headX + cos(targetPrey.angle) * 5.2f
                val interceptZ = targetPrey.headZ + sin(targetPrey.angle) * 5.2f
                val interceptDist = Math3D.dist(interceptX, interceptZ)
                val hitsObstacle = hitsAnyObstacle(obstacles, interceptX, interceptZ, 2.5f)
                if (interceptDist < arenaRadius - 5f && !hitsObstacle) {
                    val cutAngle = Math3D.directionToAngle(interceptX - bot.headX, interceptZ - bot.headZ)
                    val boostCut = bot.canBoost() && kotlin.random.Random.nextFloat() < difficulty.boostChance
                    outDecision.steerAngle = cutAngle
                    outDecision.boost = boostCut
                    return outDecision
                }
            }
        }

        // 3. Seek highest-utility nearby food
        var bestFoodAngle = bestClearAngle
        var bestFoodScore = -Float.MAX_VALUE
        var chaseBoost = false
        val maxFoodDistSq = 38f * 38f

        for (fIdx in foods.indices) {
            val food = foods[fIdx]
            if (food.eatenBySnakeId >= 0) continue
            val dx = food.x - bot.headX
            val dz = food.z - bot.headZ
            val distSq = dx * dx + dz * dz
            if (distSq > maxFoodDistSq) continue
            val dist = kotlin.math.sqrt(distSq)
            val valueWeight = when {
                food.type == FoodType.GOLDEN_FRUIT -> 5.5f
                food.isDeathLoot -> 4.1f
                food.type == FoodType.SUSHI -> 4.0f
                food.type == FoodType.CUPCAKE -> 3.8f
                food.type == FoodType.SNAKE_DROP -> 3.6f
                food.type == FoodType.GOLD_COIN -> 3.0f
                food.type == FoodType.ENERGY_ORB -> 2.8f
                food.type == FoodType.BURGER || food.type == FoodType.PIZZA || food.type == FoodType.ICE_CREAM -> 2.5f
                food.type == FoodType.DONUT || food.type == FoodType.WATERMELON -> 2.2f
                food.type == FoodType.DRAGONFRUIT || food.type == FoodType.CINNAMON_ROLL || food.type == FoodType.FRIES -> 2.0f
                else -> 1.2f
            }
            val foodAngle = Math3D.directionToAngle(dx, dz)
            val anglePenalty = abs(Math3D.angleDiff(bot.angle, foodAngle)) * 1.4f
            val utility = (valueWeight * 12f) / (dist + 2.2f) - anglePenalty
            if (utility > bestFoodScore) {
                bestFoodScore = utility
                bestFoodAngle = foodAngle
                chaseBoost = food.type.isRare && dist in 4f..14f && bot.canBoost() &&
                    kotlin.random.Random.nextFloat() < difficulty.boostChance
            }
        }

        // Blend steering smoothly toward safe angle if food leads near boundary or pillar
        val probeX = bot.headX + cos(bestFoodAngle) * 5f
        val probeZ = bot.headZ + sin(bestFoodAngle) * 5f
        val probeHitsObstacle = hitsAnyObstacle(obstacles, probeX, probeZ, bot.bodyRadius + 1.4f)
        val finalAngle = if (Math3D.dist(probeX, probeZ) > arenaRadius - 3.5f || probeHitsObstacle) {
            bestClearAngle
        } else {
            bestFoodAngle
        }
        outDecision.steerAngle = finalAngle
        outDecision.boost = chaseBoost
        return outDecision
    }

    private fun hitsAnyObstacle(obstacles: List<ArenaObstacle>, x: Float, z: Float, padding: Float): Boolean {
        for (i in obstacles.indices) {
            val obs = obstacles[i]
            val r = obs.radius + padding
            val dx = x - obs.x
            val dz = z - obs.z
            if (dx * dx + dz * dz < r * r) return true
        }
        return false
    }
}
