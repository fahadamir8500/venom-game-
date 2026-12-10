package com.example.engine

import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.CosmeticCatalog
import com.example.model.FoodType
import com.example.model.GameMode
import com.example.model.RoomPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class PathNode(
    val x: Float,
    val z: Float,
    val arcLen: Float,
)

data class SegmentPos(
    var x: Float = 0f,
    var z: Float = 0f,
    var radius: Float = 0.5f,
    var angle: Float = 0f,
)

class SnakeEntity(
    val id: Int,
    var uid: String,
    var name: String,
    val isPlayer: Boolean,
    var isRemoteMultiplayer: Boolean = false,
    var skinId: String,
    var eyeId: String,
    var accessoryId: String,
    var trailId: String,
) {
    var headX: Float = 0f
    var headZ: Float = 0f
    var angle: Float = 0f
    var targetAngle: Float = 0f
    var speed: Float = 6.6f
    var mass: Float = 5.0f
    var score: Int = 0
    var kills: Int = 0
    var coinsCollected: Int = 0
    var alive: Boolean = true
    var boosting: Boolean = false
    var wantsBoost: Boolean = false
    var invulnTimer: Float = 2.4f
    var growPulse: Float = 0f
    var boostDropAccum: Float = 0f
    var boostParticleAccum: Float = 0f
    var aiDecisionTimer: Float = 0f

    // For remote multiplayer smooth interpolation
    var remoteTargetX: Float = 0f
    var remoteTargetZ: Float = 0f
    var remoteTargetAngle: Float = 0f

    val bodyRadius: Float
        get() = (0.56f + (mass * 0.0085f)).coerceIn(0.56f, 1.15f)

    val segmentCount: Int
        get() = (7 + (mass * 1.15f).toInt()).coerceIn(7, 220)

    val displayLength: Int
        get() = (10 + (mass * 2.2f).toInt()).coerceAtLeast(10)

    // Broad-phase bounding circle updated in rebuildSegments
    var boundsCenterX: Float = 0f
    var boundsCenterZ: Float = 0f
    var boundsRadius: Float = 2f

    private val pathHistory = ArrayDeque<PathNode>(600)
    private var totalArc = 0f
    val segments = ArrayList<SegmentPos>(240)

    fun canBoost(): Boolean = alive && mass > 3.6f

    fun resetAt(x: Float, z: Float, initialAngle: Float, startMass: Float = 5.0f) {
        headX = x
        headZ = z
        angle = initialAngle
        targetAngle = initialAngle
        speed = 6.6f
        mass = startMass
        kills = 0
        coinsCollected = 0
        alive = true
        boosting = false
        wantsBoost = false
        invulnTimer = 2.4f
        growPulse = 0f
        boostDropAccum = 0f
        boostParticleAccum = 0f
        remoteTargetX = x
        remoteTargetZ = z
        remoteTargetAngle = initialAngle

        pathHistory.clear()
        totalArc = 0f
        val segs = segmentCount
        val spacing = bodyRadius * 0.88f
        // Seed initial spine behind the head so the snake never starts collapsed
        for (i in segs downTo 0) {
            val d = i * spacing
            val px = x - cos(initialAngle) * d
            val pz = z - sin(initialAngle) * d
            val arc = (segs - i) * spacing
            pathHistory.addLast(PathNode(px, pz, arc))
            totalArc = arc
        }
        rebuildSegments(0f)
    }

    fun recordHeadPosition() {
        val last = pathHistory.lastOrNull()
        if (last == null) {
            pathHistory.addLast(PathNode(headX, headZ, 0f))
            return
        }
        val dist = hypot(headX - last.x, headZ - last.z)
        if (dist >= 0.14f) {
            totalArc += dist
            pathHistory.addLast(PathNode(headX, headZ, totalArc))
            val maxNeededArc = segmentCount * bodyRadius * 1.15f + 8f
            while (pathHistory.size > 4 && (totalArc - pathHistory.first().arcLen) > maxNeededArc) {
                pathHistory.removeFirst()
            }
        }
    }

    fun rebuildSegments(timeSec: Float) {
        val count = segmentCount
        while (segments.size < count) segments.add(SegmentPos())
        while (segments.size > count) segments.removeAt(segments.size - 1)

        val baseR = bodyRadius * (1f + growPulse * 0.12f)
        val spacing = baseR * 0.88f

        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        var historyIdx = pathHistory.size - 1
        for (i in 0 until count) {
            val targetArc = (totalArc - i * spacing).coerceAtLeast(pathHistory.firstOrNull()?.arcLen ?: 0f)
            while (historyIdx > 0 && pathHistory[historyIdx - 1].arcLen > targetArc) {
                historyIdx--
            }
            val seg = segments[i]
            if (i == 0 || pathHistory.size < 2) {
                seg.x = headX
                seg.z = headZ
                seg.angle = angle
            } else {
                val p1 = pathHistory[historyIdx]
                val p0 = if (historyIdx > 0) pathHistory[historyIdx - 1] else p1
                val span = (p1.arcLen - p0.arcLen).coerceAtLeast(0.0001f)
                val t = ((targetArc - p0.arcLen) / span).coerceIn(0f, 1f)
                var sx = Math3D.lerp(p0.x, p1.x, t)
                var sz = Math3D.lerp(p0.z, p1.z, t)
                val segAngle = Math3D.directionToAngle(p1.x - p0.x, p1.z - p0.z)
                // Subtle organic slither wave toward tail
                val tailRatio = i.toFloat() / count.toFloat()
                val slitherAmp = baseR * 0.09f * tailRatio
                val wave = sin(timeSec * 4.8f - i * 0.55f) * slitherAmp
                sx += -sin(segAngle) * wave
                sz += cos(segAngle) * wave
                seg.x = sx
                seg.z = sz
                seg.angle = segAngle
            }
            // Smooth tail taper on final 28%
            val tFrac = i.toFloat() / max(1, count - 1)
            val taper = if (tFrac > 0.72f) {
                val k = (tFrac - 0.72f) / 0.28f
                1f - k * 0.62f
            } else {
                1f
            }
            seg.radius = baseR * taper
            if (seg.x < minX) minX = seg.x
            if (seg.x > maxX) maxX = seg.x
            if (seg.z < minZ) minZ = seg.z
            if (seg.z > maxZ) maxZ = seg.z
        }
        boundsCenterX = (minX + maxX) * 0.5f
        boundsCenterZ = (minZ + maxZ) * 0.5f
        boundsRadius = hypot(maxX - boundsCenterX, maxZ - boundsCenterZ) + baseR + 0.5f
    }
}

class FoodEntity(
    val id: Int,
    var type: FoodType,
    var x: Float,
    var z: Float,
    val bobPhase: Float = Random.nextFloat() * Math3D.TWO_PI,
    var eatenBySnakeId: Int = -1,
    var eatProgress: Float = 0f,
    var customRgb: FloatArray? = null,
)

class Particle3D(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var life: Float = 0f,
    var maxLife: Float = 0.5f,
    var size: Float = 0.2f,
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
)

data class LiveRankEntry(
    val uid: String,
    val name: String,
    val score: Int,
    val length: Int,
    val isPlayer: Boolean,
    val skinId: String,
)

data class MinimapDot(
    val normX: Float,
    val normZ: Float,
    val isPlayer: Boolean,
    val isRareFood: Boolean,
    val colorArgb: Long,
)

data class MatchResultSummary(
    val victory: Boolean,
    val finalScore: Int,
    val finalRank: Int,
    val totalContenders: Int,
    val maxLength: Int,
    val survivalSeconds: Int,
    val coinsEarned: Int,
    val kills: Int,
    val reason: String,
)

data class ArenaHudSnapshot(
    val score: Int = 0,
    val length: Int = 10,
    val maxLength: Int = 10,
    val coinsCollected: Int = 0,
    val kills: Int = 0,
    val playerRank: Int = 1,
    val totalSnakes: Int = 1,
    val leaderboard: List<LiveRankEntry> = emptyList(),
    val minimapDots: List<MinimapDot> = emptyList(),
    val boostFraction: Float = 1f,
    val isBoosting: Boolean = false,
    val nearWallDanger: Boolean = false,
    val elapsedSeconds: Int = 0,
    val remainingSeconds: Int? = null,
    val matchResult: MatchResultSummary? = null,
    val playerPosX: Float = 0f,
    val playerPosZ: Float = 0f,
    val playerAngle: Float = 0f,
    val playerAlive: Boolean = true,
)

interface GameSoundCallbacks {
    fun onEatFood(isRare: Boolean)
    fun onCoinPickup()
    fun onElimination(isPlayer: Boolean)
    fun onVictory()
}

class ArenaSimulation(
    val arenaRadius: Float = 62f,
) {
    private val botNames = listOf(
        "ApexViper", "CyberBoa", "NeonFang", "TitanCobra", "ShadowAdder",
        "SolarSerpent", "FrostMamba", "GoldPython", "VenomStrike", "NovaKrait",
        "VortexHydra", "PixelTaipan", "CrimsonRacer", "ObsidianWyrm"
    )

    val snakes = ArrayList<SnakeEntity>()
    val foods = ArrayList<FoodEntity>(220)
    val particles = ArrayList<Particle3D>(320)

    var arenaTheme: ArenaTheme = ArenaTheme.CLASSIC_DARK
    var gameMode: GameMode = GameMode.CLASSIC_SURVIVAL
    var aiDifficulty: AiDifficulty = AiDifficulty.NORMAL
    var timeSec: Float = 0f
    var matchElapsedSec: Float = 0f
    var matchEnded: Boolean = false
    var isShowcaseMode: Boolean = true
    var isPaused: Boolean = false

    private var nextEntityId = 1
    private var nextFoodId = 1
    private var playerId = -1
    private var maxPlayerLength = 10
    private var lastEndResult: MatchResultSummary? = null

    // Input state written from UI thread
    @Volatile var steerAngleInput: Float? = null
    @Volatile var boostInputHeld: Boolean = false

    var soundCallbacks: GameSoundCallbacks? = null

    init {
        startShowcase(ArenaTheme.CLASSIC_DARK)
    }

    @Synchronized
    fun startShowcase(theme: ArenaTheme) {
        arenaTheme = theme
        isShowcaseMode = true
        isPaused = false
        matchEnded = false
        lastEndResult = null
        timeSec = 0f
        matchElapsedSec = 0f
        snakes.clear()
        foods.clear()
        particles.clear()
        playerId = -1

        repeat(8) { idx ->
            spawnAiSnake(idx)
        }
        maintainFoodSupply()
    }

    @Synchronized
    fun startMatch(
        mode: GameMode,
        theme: ArenaTheme,
        difficulty: AiDifficulty,
        playerUid: String,
        playerName: String,
        skinId: String,
        eyeId: String,
        accessoryId: String,
        trailId: String,
        remotePlayers: List<RoomPlayer> = emptyList(),
        fillWithBots: Boolean = true,
    ) {
        gameMode = mode
        arenaTheme = theme
        aiDifficulty = difficulty
        isShowcaseMode = false
        isPaused = false
        matchEnded = false
        lastEndResult = null
        timeSec = 0f
        matchElapsedSec = 0f
        steerAngleInput = null
        boostInputHeld = false
        snakes.clear()
        foods.clear()
        particles.clear()

        val player = SnakeEntity(
            id = nextEntityId++,
            uid = playerUid,
            name = playerName,
            isPlayer = true,
            isRemoteMultiplayer = false,
            skinId = skinId,
            eyeId = eyeId,
            accessoryId = accessoryId,
            trailId = trailId,
        )
        val spawnAng = Random.nextFloat() * Math3D.TWO_PI
        val spawnDist = if (mode.isMultiplayer) 16f else 8f
        player.resetAt(cos(spawnAng) * spawnDist, sin(spawnAng) * spawnDist, spawnAng + PI.toFloat(), 5.0f)
        playerId = player.id
        maxPlayerLength = player.displayLength
        snakes.add(player)

        if (mode.isMultiplayer) {
            for (rp in remotePlayers) {
                if (rp.userId == playerUid) continue
                val remote = SnakeEntity(
                    id = nextEntityId++,
                    uid = rp.userId,
                    name = rp.displayName,
                    isPlayer = false,
                    isRemoteMultiplayer = true,
                    skinId = rp.skinId,
                    eyeId = rp.eyeId,
                    accessoryId = rp.accessoryId,
                    trailId = rp.trailId,
                )
                remote.resetAt(rp.posX.toFloat(), rp.posZ.toFloat(), rp.angle.toFloat(), 5.0f)
                remote.score = rp.score.toInt()
                remote.kills = rp.kills.toInt()
                remote.alive = rp.alive
                snakes.add(remote)
            }
            val targetCount = when {
                mode == GameMode.MULTIPLAYER_BATTLE -> 6
                mode == GameMode.BLUETOOTH_MULTIPLAYER && fillWithBots -> 6
                else -> 0
            }
            var botIdx = 0
            while (snakes.size < targetCount) {
                spawnAiSnake(botIdx++)
            }
        } else {
            val botCount = when (mode) {
                GameMode.ARENA_BATTLE -> 10
                GameMode.TIME_CHALLENGE -> 9
                GameMode.ENDLESS -> 11
                else -> 12
            }
            repeat(botCount) { idx ->
                spawnAiSnake(idx)
            }
        }
        maintainFoodSupply()
    }

    @Synchronized
    fun syncRemotePlayers(localUid: String, remotePlayers: List<RoomPlayer>) {
        if (!gameMode.isMultiplayer || isShowcaseMode) return
        val activeUids = HashSet<String>()
        for (rp in remotePlayers) {
            if (rp.userId == localUid) continue
            activeUids.add(rp.userId)
            var entity = snakes.firstOrNull { it.uid == rp.userId && it.isRemoteMultiplayer }
            if (entity == null) {
                entity = SnakeEntity(
                    id = nextEntityId++,
                    uid = rp.userId,
                    name = rp.displayName,
                    isPlayer = false,
                    isRemoteMultiplayer = true,
                    skinId = rp.skinId,
                    eyeId = rp.eyeId,
                    accessoryId = rp.accessoryId,
                    trailId = rp.trailId,
                )
                entity.resetAt(rp.posX.toFloat(), rp.posZ.toFloat(), rp.angle.toFloat(), 5.0f)
                snakes.add(entity)
            }
            entity.name = rp.displayName
            entity.skinId = rp.skinId
            entity.eyeId = rp.eyeId
            entity.accessoryId = rp.accessoryId
            entity.trailId = rp.trailId
            entity.remoteTargetX = rp.posX.toFloat()
            entity.remoteTargetZ = rp.posZ.toFloat()
            entity.remoteTargetAngle = rp.angle.toFloat()
            entity.mass = ((rp.length - 10L).coerceAtLeast(10L) / 2.2f).coerceIn(4f, 180f)
            entity.score = rp.score.toInt()
            entity.kills = rp.kills.toInt()
            entity.boosting = rp.boosting
            if (entity.alive && !rp.alive) {
                killSnake(entity, null, "Eliminated in arena")
            } else if (!entity.alive && rp.alive) {
                entity.resetAt(rp.posX.toFloat(), rp.posZ.toFloat(), rp.angle.toFloat(), entity.mass)
            }
        }
        snakes.removeAll { it.isRemoteMultiplayer && it.uid !in activeUids }
    }

    private fun spawnAiSnake(index: Int) {
        val skin = CosmeticCatalog.skins[index % CosmeticCatalog.skins.size]
        val eye = CosmeticCatalog.eyes[index % CosmeticCatalog.eyes.size]
        val acc = CosmeticCatalog.accessories[index % CosmeticCatalog.accessories.size]
        val trail = CosmeticCatalog.trails[index % CosmeticCatalog.trails.size]
        val bot = SnakeEntity(
            id = nextEntityId++,
            uid = "ai_$index",
            name = botNames[index % botNames.size],
            isPlayer = false,
            isRemoteMultiplayer = false,
            skinId = skin.id,
            eyeId = eye.id,
            accessoryId = acc.id,
            trailId = trail.id,
        )
        val ang = Random.nextFloat() * Math3D.TWO_PI
        val dist = 16f + Random.nextFloat() * (arenaRadius - 26f)
        val startMass = 4.5f + Random.nextFloat() * 7.5f
        bot.resetAt(cos(ang) * dist, sin(ang) * dist, ang + PI.toFloat() + (Random.nextFloat() - 0.5f), startMass)
        // Stagger AI reaction timers across frames to keep CPU load completely flat
        bot.aiDecisionTimer = (index % 6) * 0.02f
        bot.score = (startMass * 15).toInt()
        snakes.add(bot)
    }

    @Synchronized
    fun step(rawDt: Float) {
        if (isPaused || matchEnded) return
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        timeSec += dt
        if (!isShowcaseMode) {
            matchElapsedSec += dt
        }

        val waveBoost = if (gameMode == GameMode.ENDLESS) (matchElapsedSec / 90f).coerceAtMost(0.45f) else 0f

        // 1. Update steering & movement for all alive snakes
        for (snake in snakes) {
            if (!snake.alive) continue
            if (snake.invulnTimer > 0f) snake.invulnTimer = (snake.invulnTimer - dt).coerceAtLeast(0f)
            if (snake.growPulse > 0f) snake.growPulse = (snake.growPulse - dt * 3.5f).coerceAtLeast(0f)

            if (snake.isRemoteMultiplayer) {
                val posAlpha = 1f - kotlin.math.exp(-14f * dt)
                val angAlpha = 1f - kotlin.math.exp(-16f * dt)
                snake.headX = Math3D.lerp(snake.headX, snake.remoteTargetX, posAlpha)
                snake.headZ = Math3D.lerp(snake.headZ, snake.remoteTargetZ, posAlpha)
                snake.angle = Math3D.lerpAngle(snake.angle, snake.remoteTargetAngle, angAlpha)
                snake.recordHeadPosition()
                snake.rebuildSegments(timeSec)
                continue
            }

            if (snake.isPlayer) {
                steerAngleInput?.let { snake.targetAngle = it }
                snake.wantsBoost = boostInputHeld
            } else {
                snake.aiDecisionTimer -= dt
                if (snake.aiDecisionTimer <= 0f) {
                    snake.aiDecisionTimer = when (aiDifficulty) {
                        AiDifficulty.BEGINNER -> 0.22f
                        AiDifficulty.NORMAL -> 0.14f
                        AiDifficulty.ADVANCED -> 0.09f
                        AiDifficulty.EXPERT -> 0.06f
                    }
                    val (steer, boost) = AiController.computeSteering(
                        bot = snake,
                        allSnakes = snakes,
                        foods = foods,
                        arenaRadius = arenaRadius,
                        difficulty = aiDifficulty,
                        waveAggressionBoost = waveBoost,
                    )
                    snake.targetAngle = steer
                    snake.wantsBoost = boost
                }
            }

            // Smooth turn rate limit (natural curved turning)
            val turnRate = if (snake.isPlayer) 3.7f else 3.2f * aiDifficulty.turnMultiplier
            val maxTurn = turnRate * dt
            val diff = Math3D.angleDiff(snake.angle, snake.targetAngle)
            snake.angle = Math3D.normalizeAngle(snake.angle + diff.coerceIn(-maxTurn, maxTurn))

            // Boost handling with smooth, controllable speed curve
            val actuallyBoosting = snake.wantsBoost && snake.canBoost()
            snake.boosting = actuallyBoosting
            val speedScale = 1f + waveBoost * 0.16f
            val targetSpeed = (if (actuallyBoosting) 12.2f else 6.6f) * speedScale
            val speedAlpha = 1f - kotlin.math.exp(-7.0f * dt)
            snake.speed = Math3D.lerp(snake.speed, targetSpeed, speedAlpha)

            if (actuallyBoosting) {
                snake.mass = (snake.mass - 0.65f * dt).coerceAtLeast(3.2f)
                snake.boostDropAccum += dt
                if (snake.boostDropAccum >= 0.55f) {
                    snake.boostDropAccum = 0f
                    val tail = snake.segments.lastOrNull()
                    if (tail != null && foods.size < 220) {
                        val skin = CosmeticCatalog.skinById(snake.skinId)
                        foods.add(
                            FoodEntity(
                                id = nextFoodId++,
                                type = FoodType.ENERGY_ORB,
                                x = tail.x,
                                z = tail.z,
                                customRgb = skin.primaryRgb,
                            )
                        )
                    }
                }
                snake.boostParticleAccum += dt
                if (snake.boostParticleAccum >= 0.032f) {
                    snake.boostParticleAccum = 0f
                    emitBoostParticles(snake)
                }
            }

            snake.headX += cos(snake.angle) * snake.speed * dt
            snake.headZ += sin(snake.angle) * snake.speed * dt
            snake.recordHeadPosition()
            snake.rebuildSegments(timeSec)

            if (snake.isPlayer) {
                maxPlayerLength = max(maxPlayerLength, snake.displayLength)
            }
        }

        // 2. Food magnet pull & collection
        updateFoods(dt)

        // 3. Collision & elimination checks
        checkCollisions()

        // 4. Particles update
        updateParticles(dt)

        // 5. Respawn AI bots & maintain food
        if (isShowcaseMode || gameMode == GameMode.CLASSIC_SURVIVAL || gameMode == GameMode.TIME_CHALLENGE || gameMode == GameMode.ENDLESS) {
            val targetBots = if (isShowcaseMode) 8 else 11
            val activeBots = snakes.count { !it.isPlayer && !it.isRemoteMultiplayer && it.alive }
            if (activeBots < targetBots) {
                // Respawn dead bot in a safe spot
                val deadBot = snakes.firstOrNull { !it.isPlayer && !it.isRemoteMultiplayer && !it.alive }
                if (deadBot != null) {
                    val ang = Random.nextFloat() * Math3D.TWO_PI
                    val dist = 18f + Random.nextFloat() * (arenaRadius - 28f)
                    deadBot.resetAt(cos(ang) * dist, sin(ang) * dist, ang + PI.toFloat(), 4.5f + Random.nextFloat() * 4f)
                    deadBot.score = (deadBot.mass * 12).toInt()
                }
            }
        }
        maintainFoodSupply()

        // 6. Check win/end conditions
        checkMatchEndConditions()
    }

    private fun updateFoods(dt: Float) {
        val iter = foods.iterator()
        while (iter.hasNext()) {
            val food = iter.next()
            if (food.eatenBySnakeId >= 0) {
                food.eatProgress += dt * 7.5f
                val eater = snakes.firstOrNull { it.id == food.eatenBySnakeId }
                if (eater != null) {
                    food.x = Math3D.lerp(food.x, eater.headX, (dt * 18f).coerceAtMost(1f))
                    food.z = Math3D.lerp(food.z, eater.headZ, (dt * 18f).coerceAtMost(1f))
                }
                if (food.eatProgress >= 1f) {
                    iter.remove()
                }
                continue
            }

            // Check proximity & smooth magnet pull to alive local/AI snakes
            for (snake in snakes) {
                if (!snake.alive || snake.isRemoteMultiplayer) continue
                val dx = food.x - snake.headX
                val dz = food.z - snake.headZ
                val distSq = dx * dx + dz * dz
                val pickupR = snake.bodyRadius + food.type.radius + 0.78f
                val magnetR = pickupR * 1.85f
                if (distSq <= pickupR * pickupR) {
                    food.eatenBySnakeId = snake.id
                    snake.mass = (snake.mass + food.type.massGain).coerceAtMost(210f)
                    snake.score += food.type.points
                    snake.growPulse = 1f
                    if (food.type.coinReward > 0) {
                        snake.coinsCollected += food.type.coinReward
                    }
                    emitFoodParticles(food)
                    if (snake.isPlayer) {
                        maxPlayerLength = max(maxPlayerLength, snake.displayLength)
                        if (food.type == FoodType.GOLD_COIN) {
                            soundCallbacks?.onCoinPickup()
                        } else {
                            soundCallbacks?.onEatFood(food.type.isRare)
                        }
                    }
                    break
                } else if (distSq <= magnetR * magnetR) {
                    val pullAlpha = (dt * 7.5f).coerceAtMost(0.45f)
                    food.x = Math3D.lerp(food.x, snake.headX, pullAlpha)
                    food.z = Math3D.lerp(food.z, snake.headZ, pullAlpha)
                }
            }
        }
    }

    private fun checkCollisions() {
        for (snake in snakes) {
            if (!snake.alive || snake.isRemoteMultiplayer || snake.invulnTimer > 0f) continue

            // Arena boundary check
            val distFromCenter = hypot(snake.headX, snake.headZ)
            if (distFromCenter + snake.bodyRadius >= arenaRadius - 0.35f) {
                killSnake(snake, null, "Crashed into the arena barrier")
                continue
            }

            // Head-to-body & head-to-head against other snakes (broad-phase bounding circle first)
            for (other in snakes) {
                if (other.id == snake.id || !other.alive || other.invulnTimer > 0f) continue
                val bdx = snake.headX - other.boundsCenterX
                val bdz = snake.headZ - other.boundsCenterZ
                val broadLimit = other.boundsRadius + snake.bodyRadius
                if (bdx * bdx + bdz * bdz > broadLimit * broadLimit) continue

                val segs = other.segments
                for (i in segs.indices) {
                    val seg = segs[i]
                    val dx = snake.headX - seg.x
                    val dz = snake.headZ - seg.z
                    val hitR = snake.bodyRadius * 0.78f + seg.radius * 0.78f
                    if (dx * dx + dz * dz < hitR * hitR) {
                        if (i == 0) {
                            // Head-to-head: clearly smaller snake loses; equal mass bounces cleanly without unfair index-0 loss
                            if (snake.mass < other.mass * 0.96f) {
                                killSnake(snake, other, "Outmatched in head-on clash with ${other.name}")
                            }
                        } else {
                            killSnake(snake, other, "Collided with ${other.name}")
                        }
                        break
                    }
                }
                if (!snake.alive) break
            }
        }
    }

    private fun killSnake(victim: SnakeEntity, killer: SnakeEntity?, reason: String) {
        if (!victim.alive) return
        victim.alive = false
        if (killer != null) {
            killer.kills += 1
            killer.score += 150
        }

        val skin = CosmeticCatalog.skinById(victim.skinId)
        // Drop glowing orbs along victim's body
        val segs = victim.segments
        val dropStep = max(1, segs.size / 26)
        var i = 0
        while (i < segs.size && foods.size < 250) {
            val seg = segs[i]
            val isCoin = i % 6 == 0
            foods.add(
                FoodEntity(
                    id = nextFoodId++,
                    type = if (isCoin) FoodType.GOLD_COIN else FoodType.SNAKE_DROP,
                    x = seg.x + (Random.nextFloat() - 0.5f) * 0.6f,
                    z = seg.z + (Random.nextFloat() - 0.5f) * 0.6f,
                    customRgb = if (isCoin) null else skin.primaryRgb,
                )
            )
            i += dropStep
        }

        // Death explosion particles
        repeat(28) {
            val a = Random.nextFloat() * Math3D.TWO_PI
            val spd = 3f + Random.nextFloat() * 10f
            spawnParticle(
                x = victim.headX,
                y = 0.8f,
                z = victim.headZ,
                vx = cos(a) * spd,
                vy = 2.5f + Random.nextFloat() * 6f,
                vz = sin(a) * spd,
                maxLife = 0.65f + Random.nextFloat() * 0.45f,
                size = 0.24f + Random.nextFloat() * 0.22f,
                r = skin.primaryRgb[0],
                g = skin.primaryRgb[1],
                b = skin.primaryRgb[2],
            )
        }

        if (!isShowcaseMode) {
            soundCallbacks?.onElimination(victim.isPlayer)
        }

        if (victim.isPlayer && !isShowcaseMode) {
            concludeMatch(victory = false, reason = reason)
        } else if (isShowcaseMode && !victim.isPlayer) {
            // Showcase auto-respawn handled by bot loop
        }
    }

    private fun checkMatchEndConditions() {
        if (isShowcaseMode || matchEnded) return
        val player = snakes.firstOrNull { it.id == playerId } ?: return

        val dur = gameMode.durationSeconds
        if (dur != null && matchElapsedSec >= dur) {
            val ranked = snakes.sortedByDescending { it.score }
            val playerRank = ranked.indexOfFirst { it.id == player.id } + 1
            val won = playerRank == 1 && player.alive
            concludeMatch(
                victory = won,
                reason = if (won) "Time expired — You dominated the arena at #1!" else "Time expired — Finished #$playerRank",
            )
            return
        }

        if (gameMode == GameMode.ARENA_BATTLE) {
            val aliveNonPlayer = snakes.count { !it.isPlayer && it.alive }
            if (aliveNonPlayer == 0 && player.alive) {
                concludeMatch(victory = true, reason = "All rival snakes eliminated — Arena Champion!")
            }
        }
    }

    @Synchronized
    fun forceFinishMultiplayer(winnerUid: String?, winnerName: String?) {
        if (matchEnded || isShowcaseMode) return
        val player = snakes.firstOrNull { it.id == playerId } ?: return
        val won = winnerUid != null && winnerUid == player.uid
        concludeMatch(
            victory = won,
            reason = if (won) "Victory! You conquered the online arena!" else "${winnerName ?: "Opponent"} claimed victory!",
        )
    }

    private fun concludeMatch(victory: Boolean, reason: String) {
        if (matchEnded) return
        matchEnded = true
        val player = snakes.firstOrNull { it.id == playerId }
        val ranked = snakes.sortedByDescending { it.score }
        val rank = if (player != null) (ranked.indexOfFirst { it.id == player.id } + 1).coerceAtLeast(1) else 1
        val finalScore = player?.score ?: 0
        val bonusCoins = (finalScore / 60) + if (victory) 50 else if (rank <= 3) 15 else 5
        val totalCoins = (player?.coinsCollected ?: 0) + bonusCoins

        if (victory) {
            soundCallbacks?.onVictory()
            repeat(42) {
                val a = Random.nextFloat() * Math3D.TWO_PI
                val spd = 4f + Random.nextFloat() * 12f
                spawnParticle(
                    x = player?.headX ?: 0f,
                    y = 1.5f,
                    z = player?.headZ ?: 0f,
                    vx = cos(a) * spd,
                    vy = 4f + Random.nextFloat() * 8f,
                    vz = sin(a) * spd,
                    maxLife = 1.1f,
                    size = 0.25f,
                    r = 1f, g = 0.82f, b = 0.22f,
                )
            }
        }

        lastEndResult = MatchResultSummary(
            victory = victory,
            finalScore = finalScore,
            finalRank = rank,
            totalContenders = snakes.size.coerceAtLeast(1),
            maxLength = max(maxPlayerLength, player?.displayLength ?: 10),
            survivalSeconds = matchElapsedSec.toInt(),
            coinsEarned = totalCoins,
            kills = player?.kills ?: 0,
            reason = reason,
        )
    }

    private fun maintainFoodSupply() {
        val targetFoods = 135
        while (foods.size < targetFoods) {
            val roll = Random.nextFloat()
            val type = when {
                roll < 0.035f -> FoodType.GOLDEN_FRUIT
                roll < 0.09f -> FoodType.GOLD_COIN
                roll < 0.16f -> FoodType.ENERGY_ORB
                roll < 0.34f -> FoodType.APPLE
                roll < 0.50f -> FoodType.BANANA
                roll < 0.67f -> FoodType.STRAWBERRY
                roll < 0.84f -> FoodType.ORANGE
                else -> FoodType.GRAPES
            }
            val ang = Random.nextFloat() * Math3D.TWO_PI
            val r = kotlin.math.sqrt(Random.nextFloat()) * (arenaRadius - 3.5f)
            foods.add(
                FoodEntity(
                    id = nextFoodId++,
                    type = type,
                    x = cos(ang) * r,
                    z = sin(ang) * r,
                )
            )
        }
    }

    private fun emitFoodParticles(food: FoodEntity) {
        val count = if (food.type.isRare) 14 else 7
        repeat(count) {
            val a = Random.nextFloat() * Math3D.TWO_PI
            val spd = 2f + Random.nextFloat() * 5f
            spawnParticle(
                x = food.x, y = 0.6f, z = food.z,
                vx = cos(a) * spd, vy = 1.8f + Random.nextFloat() * 3.5f, vz = sin(a) * spd,
                maxLife = 0.45f,
                size = if (food.type.isRare) 0.18f else 0.13f,
                r = food.type.primaryRgb[0], g = food.type.primaryRgb[1], b = food.type.primaryRgb[2],
            )
        }
    }

    private fun emitBoostParticles(snake: SnakeEntity) {
        val tail = snake.segments.lastOrNull() ?: return
        val trail = CosmeticCatalog.trailById(snake.trailId)
        repeat(2) {
            spawnParticle(
                x = tail.x + (Random.nextFloat() - 0.5f) * 0.5f,
                y = 0.45f + Random.nextFloat() * 0.3f,
                z = tail.z + (Random.nextFloat() - 0.5f) * 0.5f,
                vx = -cos(snake.angle) * 2.5f + (Random.nextFloat() - 0.5f) * 1.5f,
                vy = 0.6f + Random.nextFloat() * 1.4f,
                vz = -sin(snake.angle) * 2.5f + (Random.nextFloat() - 0.5f) * 1.5f,
                maxLife = 0.38f,
                size = 0.20f,
                r = trail.rgb[0], g = trail.rgb[1], b = trail.rgb[2],
            )
        }
    }

    private fun spawnParticle(
        x: Float, y: Float, z: Float,
        vx: Float, vy: Float, vz: Float,
        maxLife: Float, size: Float,
        r: Float, g: Float, b: Float,
    ) {
        if (particles.size >= 300) return
        particles.add(Particle3D(x, y, z, vx, vy, vz, maxLife, maxLife, size, r, g, b))
    }

    private fun updateParticles(dt: Float) {
        val iter = particles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.life -= dt
            if (p.life <= 0f) {
                iter.remove()
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.z += p.vz * dt
                p.vy -= 6.5f * dt
                if (p.y < 0.08f) p.y = 0.08f
            }
        }
    }

    @Synchronized
    fun buildHudSnapshot(): ArenaHudSnapshot {
        val player = snakes.firstOrNull { it.id == playerId } ?: snakes.firstOrNull()
        val ranked = snakes.filter { it.alive || it.id == playerId }.sortedByDescending { it.score }
        val playerRank = if (player != null) (ranked.indexOfFirst { it.id == player.id } + 1).coerceAtLeast(1) else 1

        val topEntries = ranked.take(5).map {
            LiveRankEntry(
                uid = it.uid,
                name = it.name,
                score = it.score,
                length = it.displayLength,
                isPlayer = it.id == playerId,
                skinId = it.skinId,
            )
        }

        val dots = ArrayList<MinimapDot>(snakes.size + 12)
        for (s in snakes) {
            if (!s.alive) continue
            dots.add(
                MinimapDot(
                    normX = (s.headX / arenaRadius).coerceIn(-1f, 1f),
                    normZ = (s.headZ / arenaRadius).coerceIn(-1f, 1f),
                    isPlayer = s.id == playerId,
                    isRareFood = false,
                    colorArgb = if (s.id == playerId) 0xFF00E5A3 else 0xFFFF4D6D,
                )
            )
        }
        for (f in foods) {
            if (f.type == FoodType.GOLDEN_FRUIT) {
                dots.add(
                    MinimapDot(
                        normX = (f.x / arenaRadius).coerceIn(-1f, 1f),
                        normZ = (f.z / arenaRadius).coerceIn(-1f, 1f),
                        isPlayer = false,
                        isRareFood = true,
                        colorArgb = 0xFFFFC845,
                    )
                )
            }
        }

        val distWall = if (player != null) arenaRadius - hypot(player.headX, player.headZ) else arenaRadius
        val dur = gameMode.durationSeconds
        val remaining = dur?.let { (it - matchElapsedSec.toInt()).coerceAtLeast(0) }

        return ArenaHudSnapshot(
            score = player?.score ?: 0,
            length = player?.displayLength ?: 10,
            maxLength = maxPlayerLength,
            coinsCollected = player?.coinsCollected ?: 0,
            kills = player?.kills ?: 0,
            playerRank = playerRank,
            totalSnakes = max(1, ranked.size),
            leaderboard = topEntries,
            minimapDots = dots,
            boostFraction = if (player != null) ((player.mass - 3.6f) / 20f).coerceIn(0f, 1f) else 0f,
            isBoosting = player?.boosting == true,
            nearWallDanger = player?.alive == true && distWall < 7.5f,
            elapsedSeconds = matchElapsedSec.toInt(),
            remainingSeconds = remaining,
            matchResult = lastEndResult,
            playerPosX = player?.headX ?: 0f,
            playerPosZ = player?.headZ ?: 0f,
            playerAngle = player?.angle ?: 0f,
            playerAlive = player?.alive ?: false,
        )
    }

    @Synchronized
    fun writeCameraTarget(out: FloatArray) {
        val target = if (isShowcaseMode) {
            snakes.firstOrNull { it.alive }
        } else {
            snakes.firstOrNull { it.id == playerId } ?: snakes.firstOrNull { it.alive }
        }
        if (target != null) {
            out[0] = target.headX
            out[1] = target.headZ
            out[2] = target.mass
            if (out.size >= 4) out[3] = if (target.boosting) 1f else 0f
        } else {
            out[0] = 0f
            out[1] = 0f
            out[2] = 5f
            if (out.size >= 4) out[3] = 0f
        }
    }

    @Synchronized
    fun getCameraTarget(): Triple<Float, Float, Float> {
        val buf = FloatArray(3)
        writeCameraTarget(buf)
        return Triple(buf[0], buf[1], buf[2])
    }
}
