package com.example.engine

import com.example.model.AiDifficulty
import com.example.model.FoodType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

object AiController {
    private val feelerAngles = floatArrayOf(0f, -0.40f, 0.40f, -0.88f, 0.88f, -1.45f, 1.45f, -2.20f, 2.20f)

    fun computeSteering(
        bot: SnakeEntity,
        allSnakes: List<SnakeEntity>,
        foods: List<FoodEntity>,
        arenaRadius: Float,
        difficulty: AiDifficulty,
        waveAggressionBoost: Float = 0f,
    ): Pair<Float, Boolean> {
        val lookahead = difficulty.lookaheadDist + bot.bodyRadius * 2.5f
        val effectiveAggression = (difficulty.aggression + waveAggressionBoost).coerceIn(0f, 1.2f)
        val currentDistFromCenter = hypot(bot.headX, bot.headZ)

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
                val r = hypot(px, pz)
                if (r > arenaRadius - 2.4f) {
                    clearance = minOf(clearance, d * 0.7f)
                    if (abs(offset) < 0.5f) dangerAhead = true
                    break
                }
            }

            // Check other snakes' segments
            for (other in allSnakes) {
                if (!other.alive || other.id == bot.id) continue
                val segs = other.segments
                val step = if (segs.size > 40) 2 else 1
                var idx = 0
                while (idx < segs.size) {
                    val seg = segs[idx]
                    val sx = seg.x - bot.headX
                    val sz = seg.z - bot.headZ
                    val distSq = sx * sx + sz * sz
                    if (distSq < (lookahead + 3f) * (lookahead + 3f)) {
                        val proj = sx * dx + sz * dz
                        if (proj > 0f && proj < lookahead) {
                            val perpSq = distSq - proj * proj
                            val safeR = bot.bodyRadius + seg.radius + 1.3f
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
            val distFromCenter = hypot(projX, projZ)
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
            return bestClearAngle to shouldBoost
        }

        // 2. Tactical interception / trapping on higher difficulties
        if (effectiveAggression > 0.55f && bot.mass > 7f) {
            var targetPrey: SnakeEntity? = null
            var minPreyDist = 17f
            for (other in allSnakes) {
                if (!other.alive || other.id == bot.id) continue
                val d = hypot(other.headX - bot.headX, other.headZ - bot.headZ)
                if (d in 4.5f..minPreyDist) {
                    minPreyDist = d
                    targetPrey = other
                }
            }
            if (targetPrey != null) {
                val interceptX = targetPrey.headX + cos(targetPrey.angle) * 5.2f
                val interceptZ = targetPrey.headZ + sin(targetPrey.angle) * 5.2f
                val interceptDist = hypot(interceptX, interceptZ)
                if (interceptDist < arenaRadius - 5f) {
                    val cutAngle = Math3D.directionToAngle(interceptX - bot.headX, interceptZ - bot.headZ)
                    val boostCut = bot.canBoost() && kotlin.random.Random.nextFloat() < difficulty.boostChance
                    return cutAngle to boostCut
                }
            }
        }

        // 3. Seek highest-utility nearby food
        var bestFoodAngle = bestClearAngle
        var bestFoodScore = -Float.MAX_VALUE
        var chaseBoost = false

        for (food in foods) {
            if (food.eatenBySnakeId >= 0) continue
            val dx = food.x - bot.headX
            val dz = food.z - bot.headZ
            val dist = hypot(dx, dz)
            if (dist > 28f) continue
            val valueWeight = when (food.type) {
                FoodType.GOLDEN_FRUIT -> 5.5f
                FoodType.SNAKE_DROP -> 3.6f
                FoodType.GOLD_COIN -> 3.0f
                FoodType.ENERGY_ORB -> 2.8f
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

        // Blend steering smoothly toward safe angle if food leads near boundary
        val probeX = bot.headX + cos(bestFoodAngle) * 5f
        val probeZ = bot.headZ + sin(bestFoodAngle) * 5f
        val finalAngle = if (hypot(probeX, probeZ) > arenaRadius - 3.5f) bestClearAngle else bestFoodAngle
        return finalAngle to chaseBoost
    }
}
