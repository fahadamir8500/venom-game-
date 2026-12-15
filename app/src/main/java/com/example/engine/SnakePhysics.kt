package com.example.engine

import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.CosmeticCatalog
import com.example.model.FoodType
import com.example.model.GameMode
import com.example.model.RoomPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

class PathNode(
    var x: Float = 0f,
    var z: Float = 0f,
    var arcLen: Float = 0f,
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
    var bankAngleDeg: Float = 0f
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
    private val pathNodePool = ArrayDeque<PathNode>(128)
    private var totalArc = 0f
    val segments = ArrayList<SegmentPos>(240)

    private fun obtainPathNode(x: Float, z: Float, arcLen: Float): PathNode {
        val n = if (pathNodePool.isEmpty()) PathNode() else pathNodePool.removeLast()
        n.x = x
        n.z = z
        n.arcLen = arcLen
        return n
    }

    private fun recyclePathHistory() {
        while (pathHistory.isNotEmpty()) {
            val n = pathHistory.removeFirst()
            if (pathNodePool.size < 400) pathNodePool.addLast(n)
        }
    }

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
        bankAngleDeg = 0f
        boostDropAccum = 0f
        boostParticleAccum = 0f
        remoteTargetX = x
        remoteTargetZ = z
        remoteTargetAngle = initialAngle

        recyclePathHistory()
        totalArc = 0f
        val segs = segmentCount
        val spacing = bodyRadius * 0.88f
        // Seed initial spine behind the head so the snake never starts collapsed
        for (i in segs downTo 0) {
            val d = i * spacing
            val px = x - cos(initialAngle) * d
            val pz = z - sin(initialAngle) * d
            val arc = (segs - i) * spacing
            pathHistory.addLast(obtainPathNode(px, pz, arc))
            totalArc = arc
        }
        rebuildSegments(0f)
    }

    fun recordHeadPosition() {
        val last = pathHistory.lastOrNull()
        if (last == null) {
            pathHistory.addLast(obtainPathNode(headX, headZ, 0f))
            return
        }
        val dist = Math3D.dist(headX - last.x, headZ - last.z)
        if (dist >= 0.14f) {
            totalArc += dist
            pathHistory.addLast(obtainPathNode(headX, headZ, totalArc))
            val maxNeededArc = segmentCount * bodyRadius * 1.15f + 8f
            while (pathHistory.size > 4 && (totalArc - pathHistory.first().arcLen) > maxNeededArc) {
                val old = pathHistory.removeFirst()
                if (pathNodePool.size < 400) pathNodePool.addLast(old)
            }
        }
    }

    fun rebuildSegments(timeSec: Float) {
        val count = segmentCount
        while (segments.size < count) segments.add(SegmentPos())
        while (segments.size > count) segments.removeAt(segments.size - 1)

        val baseR = bodyRadius * (1f + growPulse * 0.10f)
        val spacing = baseR * 0.76f

        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        var historyIdx = pathHistory.size - 1
        val minArc = pathHistory.firstOrNull()?.arcLen ?: 0f
        for (i in 0 until count) {
            val targetArc = (totalArc - i * spacing).coerceAtLeast(minArc)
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
                val dx = p1.x - p0.x
                val dz = p1.z - p0.z
                var sx = Math3D.lerp(p0.x, p1.x, t)
                var sz = Math3D.lerp(p0.z, p1.z, t)
                val segAngle = Math3D.directionToAngle(dx, dz)
                // Subtle organic slither wave toward tail using tangent perpendicular (avoids extra sin/cos)
                val dLen = Math3D.dist(dx, dz)
                if (dLen > 0.0001f) {
                    val tailRatio = i.toFloat() / count.toFloat()
                    val slitherAmp = baseR * 0.085f * tailRatio
                    val wave = sin(timeSec * 4.8f - i * 0.55f) * slitherAmp
                    val invLen = 1f / dLen
                    sx += -(dz * invLen) * wave
                    sz += (dx * invLen) * wave
                }
                seg.x = sx
                seg.z = sz
                seg.angle = segAngle
            }
            // Neck swallow bulge when eating + smooth tail taper on final 30%
            val tFrac = i.toFloat() / max(1, count - 1)
            val swallowBulge = if (growPulse > 0.01f && i in 1..6) {
                1f + growPulse * 0.14f * (1f - i / 7f)
            } else {
                1f
            }
            val taper = if (tFrac > 0.70f) {
                val k = (tFrac - 0.70f) / 0.30f
                1f - k * 0.66f
            } else {
                1f
            }
            seg.radius = baseR * taper * swallowBulge
            if (seg.x < minX) minX = seg.x
            if (seg.x > maxX) maxX = seg.x
            if (seg.z < minZ) minZ = seg.z
            if (seg.z > maxZ) maxZ = seg.z
        }
        boundsCenterX = (minX + maxX) * 0.5f
        boundsCenterZ = (minZ + maxZ) * 0.5f
        boundsRadius = Math3D.dist(maxX - boundsCenterX, maxZ - boundsCenterZ) + baseR + 0.5f
    }
}

class FoodEntity(
    var id: Int,
    var type: FoodType,
    var x: Float,
    var z: Float,
    var bobPhase: Float = Random.nextFloat() * Math3D.TWO_PI,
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
    val killFeedText: String? = null,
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

    val snakes = ArrayList<SnakeEntity>(24)
    val foods = ArrayList<FoodEntity>(260)
    val particles = ArrayList<Particle3D>(320)

    private val foodPool = ArrayDeque<FoodEntity>(260)
    private val particlePool = ArrayDeque<Particle3D>(320)
    private val activeRemoteUids = HashSet<String>(16)
    private val rankedBuffer = ArrayList<SnakeEntity>(24)
    private val aiDecisionScratch = AiDecision()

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
    private var killFeedText: String? = null
    private var killFeedTimer: Float = 0f

    // Input state written from UI thread
    @Volatile var steerAngleInput: Float? = null
    @Volatile var boostInputHeld: Boolean = false

    var soundCallbacks: GameSoundCallbacks? = null

    init {
        startShowcase(ArenaTheme.CLASSIC_DARK)
    }

    private fun obtainFood(type: FoodType, x: Float, z: Float, customRgb: FloatArray? = null): FoodEntity {
        val f = if (foodPool.isEmpty()) {
            FoodEntity(
                id = nextFoodId++,
                type = type,
                x = x,
                z = z,
                bobPhase = Random.nextFloat() * Math3D.TWO_PI,
                eatenBySnakeId = -1,
                eatProgress = 0f,
                customRgb = customRgb,
            )
        } else {
            foodPool.removeLast().also {
                it.id = nextFoodId++
                it.type = type
                it.x = x
                it.z = z
                it.bobPhase = Random.nextFloat() * Math3D.TWO_PI
                it.eatenBySnakeId = -1
                it.eatProgress = 0f
                it.customRgb = customRgb
            }
        }
        return f
    }

    private fun recycleAllFoods() {
        for (i in foods.indices) {
            if (foodPool.size < 280) foodPool.addLast(foods[i])
        }
        foods.clear()
    }

    private fun recycleAllParticles() {
        for (i in particles.indices) {
            if (particlePool.size < 340) particlePool.addLast(particles[i])
        }
        particles.clear()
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
        killFeedText = null
        killFeedTimer = 0f
        snakes.clear()
        recycleAllFoods()
        recycleAllParticles()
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
        killFeedText = null
        killFeedTimer = 0f
        timeSec = 0f
        matchElapsedSec = 0f
        steerAngleInput = null
        boostInputHeld = false
        snakes.clear()
        recycleAllFoods()
        recycleAllParticles()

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
        activeRemoteUids.clear()
        for (i in remotePlayers.indices) {
            val rp = remotePlayers[i]
            if (rp.userId == localUid) continue
            activeRemoteUids.add(rp.userId)
            var entity: SnakeEntity? = null
            for (sIdx in snakes.indices) {
                val cand = snakes[sIdx]
                if (cand.uid == rp.userId && cand.isRemoteMultiplayer) {
                    entity = cand
                    break
                }
            }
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
        for (idx in snakes.size - 1 downTo 0) {
            val s = snakes[idx]
            if (s.isRemoteMultiplayer && s.uid !in activeRemoteUids) {
                snakes.removeAt(idx)
            }
        }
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
            if (killFeedTimer > 0f) {
                killFeedTimer = (killFeedTimer - dt).coerceAtLeast(0f)
                if (killFeedTimer == 0f) killFeedText = null
            }
        }

        val waveBoost = if (gameMode == GameMode.ENDLESS) (matchElapsedSec / 90f).coerceAtMost(0.45f) else 0f

        // 1. Update steering & movement for all alive snakes
        for (sIdx in snakes.indices) {
            val snake = snakes[sIdx]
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
                if (snake.boosting) {
                    snake.boostParticleAccum += dt
                    if (snake.boostParticleAccum >= 0.045f) {
                        snake.boostParticleAccum = 0f
                        emitBoostParticles(snake)
                    }
                }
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
                    val decision = AiController.computeSteering(
                        bot = snake,
                        allSnakes = snakes,
                        foods = foods,
                        arenaRadius = arenaRadius,
                        difficulty = aiDifficulty,
                        waveAggressionBoost = waveBoost,
                        outDecision = aiDecisionScratch,
                    )
                    snake.targetAngle = decision.steerAngle
                    snake.wantsBoost = decision.boost
                }
            }

            // Responsive curved turn rate + dynamic leaning bank angle
            val diff = Math3D.angleDiff(snake.angle, snake.targetAngle)
            val turnRate = if (snake.isPlayer) {
                4.65f + (kotlin.math.abs(diff) / PI.toFloat()) * 1.25f
            } else {
                3.25f * aiDifficulty.turnMultiplier
            }
            val maxTurn = turnRate * dt
            val appliedTurn = diff.coerceIn(-maxTurn, maxTurn)
            snake.angle = Math3D.normalizeAngle(snake.angle + appliedTurn)
            val targetBank = (-appliedTurn / dt * 4.5f).coerceIn(-20f, 20f)
            val bankAlpha = 1f - kotlin.math.exp(-9.0f * dt)
            snake.bankAngleDeg = Math3D.lerp(snake.bankAngleDeg, targetBank, bankAlpha)

            // Boost handling with crisp, responsive speed ramp
            val actuallyBoosting = snake.wantsBoost && snake.canBoost()
            snake.boosting = actuallyBoosting
            val speedScale = 1f + waveBoost * 0.16f
            val targetSpeed = (if (actuallyBoosting) 12.6f else 6.8f) * speedScale
            val speedAlpha = 1f - kotlin.math.exp(-10.5f * dt)
            snake.speed = Math3D.lerp(snake.speed, targetSpeed, speedAlpha)

            if (actuallyBoosting) {
                snake.mass = (snake.mass - 0.65f * dt).coerceAtLeast(3.2f)
                snake.boostDropAccum += dt
                if (snake.boostDropAccum >= 0.55f) {
                    snake.boostDropAccum = 0f
                    val tail = snake.segments.lastOrNull()
                    if (tail != null && foods.size < 220) {
                        val skin = CosmeticCatalog.skinById(snake.skinId)
                        foods.add(obtainFood(FoodType.ENERGY_ORB, tail.x, tail.z, customRgb = skin.primaryRgb))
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
        var i = foods.size - 1
        while (i >= 0) {
            val food = foods[i]
            if (food.eatenBySnakeId >= 0) {
                food.eatProgress += dt * 7.5f
                var eater: SnakeEntity? = null
                for (sIdx in snakes.indices) {
                    val s = snakes[sIdx]
                    if (s.id == food.eatenBySnakeId) {
                        eater = s
                        break
                    }
                }
                if (eater != null) {
                    val alpha = (dt * 18f).coerceAtMost(1f)
                    food.x = Math3D.lerp(food.x, eater.headX, alpha)
                    food.z = Math3D.lerp(food.z, eater.headZ, alpha)
                }
                if (food.eatProgress >= 1f) {
                    foods.removeAt(i)
                    if (foodPool.size < 280) foodPool.addLast(food)
                }
                i--
                continue
            }

            // Check proximity & smooth magnet pull to alive local/AI snakes
            val pullAlpha = (dt * 7.5f).coerceAtMost(0.45f)
            for (sIdx in snakes.indices) {
                val snake = snakes[sIdx]
                if (!snake.alive || snake.isRemoteMultiplayer) continue
                val dx = food.x - snake.headX
                val dz = food.z - snake.headZ
                val distSq = dx * dx + dz * dz
                val pickupR = snake.bodyRadius + food.type.radius + 0.78f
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
                } else {
                    val magnetR = pickupR * 1.85f
                    if (distSq <= magnetR * magnetR) {
                        food.x = Math3D.lerp(food.x, snake.headX, pullAlpha)
                        food.z = Math3D.lerp(food.z, snake.headZ, pullAlpha)
                    }
                }
            }
            i--
        }
    }

    private fun checkCollisions() {
        for (sIdx in snakes.indices) {
            val snake = snakes[sIdx]
            if (!snake.alive || snake.isRemoteMultiplayer || snake.invulnTimer > 0f) continue

            // Arena boundary check
            val distFromCenter = Math3D.dist(snake.headX, snake.headZ)
            if (distFromCenter + snake.bodyRadius >= arenaRadius - 0.35f) {
                killSnake(snake, null, "Crashed into the arena barrier")
                continue
            }

            // Head-to-body & head-to-head against other snakes (broad-phase bounding circle first)
            for (oIdx in snakes.indices) {
                val other = snakes[oIdx]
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
            if (killer.isPlayer && !isShowcaseMode) {
                killFeedText = "ELIMINATED ${victim.name.uppercase()}! +150"
                killFeedTimer = 2.8f
            }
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
                obtainFood(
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
            foods.add(obtainFood(type, cos(ang) * r, sin(ang) * r))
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
        val p = if (particlePool.isEmpty()) Particle3D() else particlePool.removeLast()
        p.x = x
        p.y = y
        p.z = z
        p.vx = vx
        p.vy = vy
        p.vz = vz
        p.life = maxLife
        p.maxLife = maxLife
        p.size = size
        p.r = r
        p.g = g
        p.b = b
        particles.add(p)
    }

    private fun updateParticles(dt: Float) {
        var i = particles.size - 1
        while (i >= 0) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) {
                particles.removeAt(i)
                if (particlePool.size < 340) particlePool.addLast(p)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.z += p.vz * dt
                p.vy -= 6.5f * dt
                if (p.y < 0.08f) p.y = 0.08f
            }
            i--
        }
    }

    @Synchronized
    fun buildHudSnapshot(): ArenaHudSnapshot {
        val player = snakes.firstOrNull { it.id == playerId } ?: snakes.firstOrNull()
        rankedBuffer.clear()
        for (i in snakes.indices) {
            val s = snakes[i]
            if (s.alive || s.id == playerId) rankedBuffer.add(s)
        }
        rankedBuffer.sortByDescending { it.score }
        val playerRank = if (player != null) (rankedBuffer.indexOfFirst { it.id == player.id } + 1).coerceAtLeast(1) else 1

        val topLimit = minOf(5, rankedBuffer.size)
        val topEntries = ArrayList<LiveRankEntry>(topLimit)
        for (i in 0 until topLimit) {
            val it = rankedBuffer[i]
            topEntries.add(
                LiveRankEntry(
                    uid = it.uid,
                    name = it.name,
                    score = it.score,
                    length = it.displayLength,
                    isPlayer = it.id == playerId,
                    skinId = it.skinId,
                )
            )
        }

        val dots = ArrayList<MinimapDot>(snakes.size + 12)
        for (i in snakes.indices) {
            val s = snakes[i]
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
        for (i in foods.indices) {
            val f = foods[i]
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

        val distWall = if (player != null) arenaRadius - Math3D.dist(player.headX, player.headZ) else arenaRadius
        val dur = gameMode.durationSeconds
        val remaining = dur?.let { (it - matchElapsedSec.toInt()).coerceAtLeast(0) }

        return ArenaHudSnapshot(
            score = player?.score ?: 0,
            length = player?.displayLength ?: 10,
            maxLength = maxPlayerLength,
            coinsCollected = player?.coinsCollected ?: 0,
            kills = player?.kills ?: 0,
            playerRank = playerRank,
            totalSnakes = max(1, rankedBuffer.size),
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
            killFeedText = killFeedText,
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
            if (out.size >= 5) out[4] = target.angle
        } else {
            out[0] = 0f
            out[1] = 0f
            out[2] = 5f
            if (out.size >= 4) out[3] = 0f
            if (out.size >= 5) out[4] = 0f
        }
    }

    @Synchronized
    fun getCameraTarget(): Triple<Float, Float, Float> {
        val buf = FloatArray(3)
        writeCameraTarget(buf)
        return Triple(buf[0], buf[1], buf[2])
    }
}
