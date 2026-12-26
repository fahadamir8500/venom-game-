package com.example.engine

import com.example.model.AiDifficulty
import com.example.model.ArenaObstacle
import com.example.model.ArenaTheme
import com.example.model.CosmeticCatalog
import com.example.model.FoodType
import com.example.model.GameMode
import com.example.model.RoomPlayer
import com.example.model.SkillCatalog
import com.example.model.SkillType
import com.example.model.SnakeSkin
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
    var isHumanOpponent: Boolean = false,
    var isBoss: Boolean = false,
    var skinId: String,
    var eyeId: String,
    var accessoryId: String,
    var trailId: String,
) {
    var headX: Float = 0f
    var headZ: Float = 0f
    var prevHeadX: Float = 0f
    var prevHeadZ: Float = 0f
    var angle: Float = 0f
    var targetAngle: Float = 0f
    var speed: Float = 6.6f
    var mass: Float = 5.0f
    // Separate boost stamina (0..100) so boosting NEVER reduces snake body mass/length
    var boostEnergy: Float = 100f
    var score: Int = 0
    var kills: Int = 0
    var coinsCollected: Int = 0
    var alive: Boolean = true
    var boosting: Boolean = false
    var wantsBoost: Boolean = false
    var boostLockedOut: Boolean = false
    var invulnTimer: Float = 2.4f
    var growPulse: Float = 0f
    var bankAngleDeg: Float = 0f
    var boostDropAccum: Float = 0f
    var aiDecisionTimer: Float = 0f

    // Player & Boss active skill state (normal AI snakes NEVER populate or activate these)
    var heldSkill: SkillType? = null
    var activeSkillId: String = ""
    var activeSkillTimer: Float = 0f
    var activeSkillPower: Float = 1f
    val skillCooldowns: FloatArray = FloatArray(SkillType.entries.size) { 0f }
    var bossSkillCooldown: Float = 8.5f
    var bossSkillIndex: Int = 0

    // For remote multiplayer smooth interpolation & dead-reckoning
    var remoteTargetX: Float = 0f
    var remoteTargetZ: Float = 0f
    var remoteTargetAngle: Float = 0f
    var remoteTimeSinceUpdate: Float = 0f
    var remoteTargetSpeed: Float = 6.8f
    var remoteHasReceivedPacket: Boolean = false

    val bodyRadius: Float
        get() {
            val scale = if (isBoss) 1.38f else 1f
            val fatScale = if (activeSkillId == SkillType.FAT.id && (activeSkillTimer > 0f || isRemoteMultiplayer)) {
                activeSkillPower.coerceIn(1.30f, 1.85f)
            } else {
                1f
            }
            val maxR = (if (isBoss) 1.56f else 1.15f) * fatScale
            return ((0.56f + (mass * 0.0085f)) * scale * fatScale).coerceIn(0.56f, maxR)
        }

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

    fun canBoost(): Boolean = alive && !boostLockedOut && boostEnergy > 0.5f

    fun resetAt(x: Float, z: Float, initialAngle: Float, startMass: Float = 5.0f) {
        headX = x
        headZ = z
        prevHeadX = x
        prevHeadZ = z
        angle = initialAngle
        targetAngle = initialAngle
        speed = 6.6f
        mass = startMass
        boostEnergy = 100f
        kills = 0
        coinsCollected = 0
        alive = true
        boosting = false
        wantsBoost = false
        boostLockedOut = false
        invulnTimer = 2.4f
        growPulse = 0f
        bankAngleDeg = 0f
        boostDropAccum = 0f
        heldSkill = null
        activeSkillId = ""
        activeSkillTimer = 0f
        activeSkillPower = 1f
        skillCooldowns.fill(0f)
        bossSkillCooldown = 8.5f
        bossSkillIndex = 0
        remoteTargetX = x
        remoteTargetZ = z
        remoteTargetAngle = initialAngle
        remoteTimeSinceUpdate = 0f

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

    /**
     * Snaps a live remote snake after packet loss without granting spawn invulnerability,
     * preventing remote human players or bots from turning into pass-through ghosts mid-match.
     */
    fun repositionWithoutInvuln(x: Float, z: Float, initialAngle: Float, newMass: Float) {
        headX = x
        headZ = z
        prevHeadX = x
        prevHeadZ = z
        angle = initialAngle
        targetAngle = initialAngle
        mass = newMass.coerceIn(4f, 180f)
        remoteTargetX = x
        remoteTargetZ = z
        remoteTargetAngle = initialAngle
        remoteTimeSinceUpdate = 0f

        recyclePathHistory()
        totalArc = 0f
        val segs = segmentCount
        val spacing = bodyRadius * 0.88f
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

    fun respawnAtPreservingStats(x: Float, z: Float, initialAngle: Float) {
        headX = x
        headZ = z
        prevHeadX = x
        prevHeadZ = z
        angle = initialAngle
        targetAngle = initialAngle
        speed = 6.6f
        boostEnergy = 100f
        alive = true
        boosting = false
        wantsBoost = false
        boostLockedOut = false
        invulnTimer = 3.0f
        growPulse = 0.6f
        bankAngleDeg = 0f
        boostDropAccum = 0f
        remoteTargetX = x
        remoteTargetZ = z
        remoteTargetAngle = initialAngle
        remoteTimeSinceUpdate = 0f

        recyclePathHistory()
        totalArc = 0f
        val segs = segmentCount
        val spacing = bodyRadius * 0.88f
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

        val baseR = bodyRadius * (1f + growPulse * 0.04f)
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
    var isDeathLoot: Boolean = false,
    var sizeScale: Float = 1.0f,
)

class SkillPickupEntity(
    val id: Int,
    var skill: SkillType,
    var x: Float,
    var z: Float,
    var active: Boolean = true,
    var respawnTimer: Float = 0f,
    var bobPhase: Float = 0f,
    var claimEpoch: Int = 0,
)

data class SkillPickupSyncState(
    val id: Int,
    val skillId: String,
    val x: Float,
    val z: Float,
    val active: Boolean,
    val epoch: Int,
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
    val isBoss: Boolean = false,
)

data class MinimapDot(
    val normX: Float,
    val normZ: Float,
    val isPlayer: Boolean,
    val isRareFood: Boolean,
    val colorArgb: Long,
    val isObstacle: Boolean = false,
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

data class SkillHudSlot(
    val skill: SkillType,
    val level: Int,
    val isActive: Boolean,
    val activeRemainingSec: Float,
    val activeDurationSec: Float,
    val cooldownRemainingSec: Float,
    val cooldownTotalSec: Float,
)

data class LootDropEvent(
    val x: Float,
    val z: Float,
    val coinCount: Int,
    val eventId: Long = 0L,
    val spinePoints: FloatArray = FloatArray(0),
    val lootSizeScale: Float = 1.0f,
)

data class BossTransferEvent(
    val newBossUid: String,
    val defeatedBossName: String,
    val killerName: String,
)

data class ArenaHudSnapshot(
    val score: Int = 0,
    val length: Int = 10,
    val maxLength: Int = 10,
    val coinsCollected: Int = 0,
    val kills: Int = 0,
    val playerRank: Int = 1,
    val totalSnakes: Int = 1,
    val aliveCount: Int = 1,
    val totalContenders: Int = 1,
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
    val isSpectating: Boolean = false,
    val spectatedName: String? = null,
    val spectatedScore: Int = 0,
    val spectatedLength: Int = 10,
    val spectatedIsHuman: Boolean = false,
    val bossName: String? = null,
    val bossSkinId: String? = null,
    val bossAlive: Boolean = false,
    val bossScore: Int = 0,
    val bossRank: Int = 0,
    val bossScreenNormX: Float = 0.5f,
    val bossScreenNormY: Float = 0.5f,
    val bossOnScreen: Boolean = false,
    val bossSlayerUid: String? = null,
    val bossSlayerAlive: Boolean = false,
    val bossBadgeIsSlayer: Boolean = false,
    val bossDefeatedName: String? = null,
    val bossDefeatedBannerText: String? = null,
    val bossDefeatedLabelActive: Boolean = false,
    val bossOwnerUid: String? = null,
    val nearestBossDist: Float = Float.MAX_VALUE,
    val effectiveArenaRadius: Float = 124f,
    val activeSkillId: String = "",
    val activeSkillRemainingSec: Float = 0f,
    val activeSkillDurationSec: Float = 0f,
    val heldSkill: SkillType? = null,
    val heldSkillLevel: Int = 1,
    val skillCooldownRemainingSec: Float = 0f,
    val skillCooldownTotalSec: Float = 0f,
    val lastPickupClaimToken: String = "",
    val playerSkills: List<SkillHudSlot> = emptyList(),
    val isEndlessMode: Boolean = false,
    val scorePopupText: String? = null,
    val scorePopupScreenNormX: Float = 0.5f,
    val scorePopupScreenNormY: Float = 0.42f,
    val scorePopupAlpha: Float = 0f,
)

interface GameSoundCallbacks {
    fun onEatFood(isRare: Boolean)
    fun onCoinPickup()
    fun onElimination(isPlayer: Boolean)
    fun onVictory()
    fun onBossIntro() {}
    fun onSkillPickedUp(skill: SkillType) {}
    fun onSkillActivated(skill: SkillType) {}
    fun onShieldBreak() {}
}

class ArenaSimulation(
    val arenaRadius: Float = 124f,
) {
    private val botNames = listOf(
        "ApexViper", "CyberBoa", "NeonFang", "TitanCobra", "ShadowAdder",
        "SolarSerpent", "FrostMamba", "GoldPython", "VenomStrike", "NovaKrait",
        "VortexHydra", "PixelTaipan", "CrimsonRacer", "ObsidianWyrm", "PlasmaBasilisk",
        "FrostViper", "MagmaScale", "ToxicMamba", "AstralSidewinder", "IronCobra"
    )

    val snakes = ArrayList<SnakeEntity>(24)
    val foods = ArrayList<FoodEntity>(340)
    val particles = ArrayList<Particle3D>(320)
    val skillPickups = ArrayList<SkillPickupEntity>(PICKUP_POOL_SIZE)

    private val foodPool = ArrayDeque<FoodEntity>(340)
    private val particlePool = ArrayDeque<Particle3D>(320)
    private val activeRemoteUids = HashSet<String>(16)
    private val activeBotUids = HashSet<String>(24)
    private val eliminatedUids = HashSet<String>(32)
    private val remoteProcessedClaims = HashMap<String, String>(16)
    private val pendingLootEvents = ArrayDeque<LootDropEvent>(32)
    private val pendingBossEvents = ArrayDeque<BossTransferEvent>(8)
    private val processedLootEventIds = HashSet<Long>(96)
    private val processedLootEventOrder = ArrayDeque<Long>(96)
    private val deathLootSpawnedUids = HashSet<String>(32)
    private val rankedBuffer = ArrayList<SnakeEntity>(24)
    private val aiDecisionScratch = AiDecision()
    private var nextLootEventId = 1L
    private var fixedAccumSec = 0f

    @Volatile var arenaTheme: ArenaTheme = ArenaTheme.CLASSIC_DARK
    @Volatile var currentObstacles: List<ArenaObstacle> = emptyList()
        private set
    @Volatile var gameMode: GameMode = GameMode.CLASSIC_SURVIVAL
    @Volatile var aiDifficulty: AiDifficulty = AiDifficulty.NORMAL
    @Volatile var timeSec: Float = 0f
    @Volatile var matchElapsedSec: Float = 0f
    @Volatile var matchEnded: Boolean = false
    @Volatile var isShowcaseMode: Boolean = true
    @Volatile var isPaused: Boolean = false
    @Volatile var isSpectating: Boolean = false
        private set
    @Volatile var spectatedSnakeUid: String? = null
        private set

    private var nextEntityId = 1
    private var nextFoodId = 1
    private var playerId = -1
    private var maxPlayerLength = 10
    private var frozenPlayerRank: Int? = null
    private var localEliminationReason: String? = null
    @Volatile var lastEndResult: MatchResultSummary? = null
        private set
    @Volatile var victoryDanceTime: Float = 0f
        private set
    private var killFeedText: String? = null
    private var killFeedTimer: Float = 0f
    var lastBossSkinId: String? = null
        private set
    @Volatile var playerSkillLevels: Map<SkillType, Int> = emptyMap()
    private var authorityPickupsHost: Boolean = true
    private var pickupDeterministicSeed: Long? = null
    private var localPickupClaimToken: String = ""
    val effectiveArenaRadius: Float
        get() {
            if (isShowcaseMode || gameMode != GameMode.ARENA_BATTLE) return arenaRadius
            val shrink = ((matchElapsedSec - 16f) * 0.34f).coerceIn(0f, arenaRadius * 0.42f)
            return (arenaRadius - shrink).coerceAtLeast(36f)
        }

    // Screen-space projection for floating BOSS badge updated by GL renderer
    @Volatile var bossScreenNormX: Float = 0.5f
    @Volatile var bossScreenNormY: Float = 0.5f
    @Volatile var bossOnScreen: Boolean = false
    @Volatile var btEndlessMode: Boolean = false
    @Volatile var privateEndlessMode: Boolean = false
    @Volatile var onlineEndlessMode: Boolean = false
    @Volatile var bossSlayerUid: String? = null
    @Volatile var bossBadgeIsSlayer: Boolean = false
    @Volatile var lastDefeatedBossName: String? = null
    @Volatile var bossDefeatedLabelActive: Boolean = false
    private var bossDefeatedBannerTimer: Float = 0f
    private var bossDefeatedBannerText: String? = null
    @Volatile var nearestBossDist: Float = Float.MAX_VALUE
    @Volatile var scorePopupWorldX: Float = 0f
    @Volatile var scorePopupWorldZ: Float = 0f
    @Volatile var scorePopupScreenNormX: Float = 0.5f
    @Volatile var scorePopupScreenNormY: Float = 0.42f
    @Volatile var scorePopupOnScreen: Boolean = false
    private var scorePopupTimer: Float = 0f
    private var scorePopupAccum: Int = 0

    private val isTrueEndless: Boolean
        get() = gameMode == GameMode.ENDLESS ||
            (gameMode == GameMode.BLUETOOTH_MULTIPLAYER && btEndlessMode) ||
            (gameMode == GameMode.PRIVATE_ROOM && privateEndlessMode) ||
            (gameMode == GameMode.MULTIPLAYER_BATTLE && onlineEndlessMode)

    val isEndlessActive: Boolean
        get() = isTrueEndless

    // Input state written from UI thread
    @Volatile var steerAngleInput: Float? = null
    @Volatile var boostInputHeld: Boolean = false

    var soundCallbacks: GameSoundCallbacks? = null

    init {
        startShowcase(ArenaTheme.CLASSIC_DARK)
    }

    @Synchronized
    fun triggerHeldSkill(): Boolean {
        val player = snakes.firstOrNull {
            it.id == playerId && it.isPlayer && !it.isRemoteMultiplayer && it.alive
        } ?: return false
        val held = player.heldSkill ?: return false
        return triggerPlayerSkill(held)
    }

    @Synchronized
    fun triggerPlayerSkill(skill: SkillType): Boolean {
        if (isShowcaseMode || matchEnded || isPaused || isSpectating) return false
        val player = snakes.firstOrNull {
            it.id == playerId && it.isPlayer && !it.isRemoteMultiplayer && it.alive
        } ?: return false
        if (player.heldSkill != skill) return false
        if (player.activeSkillTimer > 0.05f) return false
        val cdIdx = skill.ordinal
        if (player.skillCooldowns[cdIdx] > 0.01f) return false

        val level = (playerSkillLevels[skill] ?: 1).coerceIn(1, SkillCatalog.MAX_LEVEL)
        val stats = SkillCatalog.statsFor(skill, level)
        player.heldSkill = null
        player.activeSkillId = skill.id
        player.activeSkillTimer = stats.durationSec
        player.activeSkillPower = stats.powerMultiplier
        player.skillCooldowns[cdIdx] = stats.cooldownSec
        if (skill == SkillType.HEALING) {
            player.mass = (player.mass + stats.powerMultiplier * 2.5f).coerceAtMost(210f)
            player.growPulse = 1f
            player.invulnTimer = max(player.invulnTimer, 0.55f)
            maxPlayerLength = max(maxPlayerLength, player.displayLength)
        }
        soundCallbacks?.onSkillActivated(skill)
        killFeedText = when (skill) {
            SkillType.HEALING -> "HEALED! +MASS BOOST"
            SkillType.SCORE_5X -> "5X SCORE BOOST ACTIVE!"
            else -> "${skill.shortLabel.uppercase()} ACTIVATED!"
        }
        killFeedTimer = 1.7f
        repeat(16) {
            val a = Random.nextFloat() * Math3D.TWO_PI
            val spd = 2.5f + Random.nextFloat() * 5.5f
            spawnParticle(
                x = player.headX,
                y = 0.9f,
                z = player.headZ,
                vx = cos(a) * spd,
                vy = 2.0f + Random.nextFloat() * 3.0f,
                vz = sin(a) * spd,
                maxLife = 0.55f,
                size = 0.22f,
                r = skill.accentRgb[0],
                g = skill.accentRgb[1],
                b = skill.accentRgb[2],
            )
        }
        return true
    }

    private fun obtainFood(
        type: FoodType,
        x: Float,
        z: Float,
        customRgb: FloatArray? = null,
        isDeathLoot: Boolean = false,
        sizeScale: Float = 1.0f,
    ): FoodEntity {
        val clampedScale = sizeScale.coerceIn(MIN_DEATH_LOOT_SCALE, MAX_DEATH_LOOT_SCALE)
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
                isDeathLoot = isDeathLoot,
                sizeScale = clampedScale,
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
                it.isDeathLoot = isDeathLoot
                it.sizeScale = clampedScale
            }
        }
        return f
    }

    private fun recycleAllFoods() {
        for (i in foods.indices) {
            if (foodPool.size < 360) foodPool.addLast(foods[i])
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
        currentObstacles = theme.obstaclesForRadius(arenaRadius)
        isShowcaseMode = true
        isPaused = false
        matchEnded = false
        isSpectating = false
        spectatedSnakeUid = null
        frozenPlayerRank = null
        localEliminationReason = null
        lastEndResult = null
        victoryDanceTime = 0f
        bossOnScreen = false
        bossSlayerUid = null
        bossBadgeIsSlayer = false
        lastDefeatedBossName = null
        nearestBossDist = Float.MAX_VALUE
        timeSec = 0f
        matchElapsedSec = 0f
        killFeedText = null
        killFeedTimer = 0f
        localPickupClaimToken = ""
        remoteProcessedClaims.clear()
        pendingLootEvents.clear()
        processedLootEventIds.clear()
        processedLootEventOrder.clear()
        deathLootSpawnedUids.clear()
        eliminatedUids.clear()
        snakes.clear()
        skillPickups.clear()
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
        spawnBotsLocally: Boolean = true,
        matchSeed: Long? = null,
        btEndlessMode: Boolean = false,
        privateEndlessMode: Boolean = false,
        onlineEndlessMode: Boolean = false,
    ) {
        gameMode = mode
        this.btEndlessMode = mode == GameMode.BLUETOOTH_MULTIPLAYER && btEndlessMode
        this.privateEndlessMode = mode == GameMode.PRIVATE_ROOM && privateEndlessMode
        this.onlineEndlessMode = mode == GameMode.MULTIPLAYER_BATTLE && onlineEndlessMode
        arenaTheme = theme
        currentObstacles = theme.obstaclesForRadius(arenaRadius)
        aiDifficulty = difficulty
        isShowcaseMode = false
        isPaused = false
        matchEnded = false
        isSpectating = false
        spectatedSnakeUid = null
        frozenPlayerRank = null
        localEliminationReason = null
        lastEndResult = null
        victoryDanceTime = 0f
        killFeedText = null
        killFeedTimer = 0f
        bossOnScreen = false
        bossSlayerUid = null
        bossBadgeIsSlayer = false
        lastDefeatedBossName = null
        bossDefeatedLabelActive = false
        bossDefeatedBannerTimer = 0f
        bossDefeatedBannerText = null
        nearestBossDist = Float.MAX_VALUE
        scorePopupTimer = 0f
        scorePopupAccum = 0
        scorePopupOnScreen = false
        timeSec = 0f
        matchElapsedSec = 0f
        fixedAccumSec = 0f
        steerAngleInput = null
        boostInputHeld = false
        authorityPickupsHost = spawnBotsLocally || mode != GameMode.BLUETOOTH_MULTIPLAYER
        pickupDeterministicSeed = matchSeed
        localPickupClaimToken = ""
        remoteProcessedClaims.clear()
        pendingLootEvents.clear()
        pendingBossEvents.clear()
        processedLootEventIds.clear()
        processedLootEventOrder.clear()
        deathLootSpawnedUids.clear()
        eliminatedUids.clear()
        snakes.clear()
        skillPickups.clear()
        recycleAllFoods()
        recycleAllParticles()

        val sortedAllUids = if (mode.isMultiplayer) {
            (remotePlayers.map { it.userId } + playerUid).distinct().sorted()
        } else {
            listOf(playerUid)
        }
        val localSlot = sortedAllUids.indexOf(playerUid).coerceAtLeast(0)
        val totalHumanSlots = sortedAllUids.size.coerceAtLeast(1)

        val player = SnakeEntity(
            id = nextEntityId++,
            uid = playerUid,
            name = playerName,
            isPlayer = true,
            isRemoteMultiplayer = false,
            isHumanOpponent = false,
            skinId = skinId,
            eyeId = eyeId,
            accessoryId = accessoryId,
            trailId = trailId,
        )
        val (px, pz, pAng) = if (mode.isMultiplayer) {
            computeMultiplayerRingSpawn(localSlot, totalHumanSlots)
        } else {
            val spawnAng = Random.nextFloat() * Math3D.TWO_PI
            val spot = findSafeSpawnSpot(minRadius = 4f, maxRadius = minOf(12f, arenaRadius * 0.25f))
            Triple(spot.first, spot.second, spawnAng + PI.toFloat())
        }
        player.resetAt(px, pz, pAng, 5.0f)
        playerId = player.id
        maxPlayerLength = player.displayLength
        snakes.add(player)

        if (mode.isMultiplayer) {
            for (rp in remotePlayers) {
                if (rp.userId == playerUid) continue
                val remoteSlot = sortedAllUids.indexOf(rp.userId).coerceAtLeast(0)
                val fallback = computeMultiplayerRingSpawn(remoteSlot, totalHumanSlots)
                val useProvided = kotlin.math.abs(rp.posX) > 0.25 || kotlin.math.abs(rp.posZ) > 0.25
                val rx = if (useProvided) rp.posX.toFloat() else fallback.first
                val rz = if (useProvided) rp.posZ.toFloat() else fallback.second
                val rAng = if (useProvided) rp.angle.toFloat() else fallback.third
                val remote = SnakeEntity(
                    id = nextEntityId++,
                    uid = rp.userId,
                    name = rp.displayName,
                    isPlayer = false,
                    isRemoteMultiplayer = true,
                    isHumanOpponent = true,
                    skinId = rp.skinId,
                    eyeId = rp.eyeId,
                    accessoryId = rp.accessoryId,
                    trailId = rp.resolvedTrailId(),
                )
                remote.activeSkillId = rp.resolvedActiveSkill()
                remote.activeSkillTimer = if (remote.activeSkillId.isNotBlank()) 1f else 0f
                remote.activeSkillPower = when (remote.activeSkillId) {
                    SkillType.FAT.id -> 1.48f
                    SkillType.SPEED.id -> 1.32f
                    SkillType.GHOST.id -> 1.12f
                    SkillType.SCORE_5X.id -> 5.0f
                    else -> 1f
                }
                remote.resetAt(rx, rz, rAng, 5.0f)
                remote.score = rp.score.toInt()
                remote.kills = rp.kills.toInt()
                remote.alive = true // Every contender begins alive cleanly on match start
                snakes.add(remote)
            }
            val targetCount = when {
                mode == GameMode.MULTIPLAYER_BATTLE || mode == GameMode.PRIVATE_ROOM -> 20
                mode == GameMode.BLUETOOTH_MULTIPLAYER && (fillWithBots || this.btEndlessMode) -> 20
                else -> 0
            }
            if (spawnBotsLocally && targetCount > snakes.size) {
                spawnBossSnake()
                var botIdx = 0
                while (snakes.size < targetCount) {
                    spawnAiSnake(botIdx++)
                }
            }
        } else {
            val botCount = when (mode) {
                GameMode.ARENA_BATTLE -> 14
                GameMode.TIME_CHALLENGE -> 9
                GameMode.ENDLESS -> 11
                else -> 12
            }
            spawnBossSnake()
            repeat(botCount - 1) { idx ->
                spawnAiSnake(idx)
            }
        }
        if (snakes.any { it.isBoss }) {
            soundCallbacks?.onBossIntro()
        }
        spawnInitialSkillPickups(matchSeed)
        maintainFoodSupply()
    }

    private fun computeMultiplayerRingSpawn(slotIndex: Int, totalSlots: Int): Triple<Float, Float, Float> {
        val ringR = (arenaRadius * 0.30f).coerceIn(10f, 38f)
        val angle = (slotIndex.toFloat() / max(1, totalSlots)) * Math3D.TWO_PI
        var x = cos(angle) * ringR
        var z = sin(angle) * ringR
        if (isInsideObstacle(x, z, 3.2f)) {
            val shiftedAng = angle + 0.28f
            x = cos(shiftedAng) * (ringR + 4f)
            z = sin(shiftedAng) * (ringR + 4f)
        }
        return Triple(x, z, Math3D.normalizeAngle(angle + PI.toFloat()))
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
                if (cand.uid == rp.userId && cand.isHumanOpponent) {
                    entity = cand
                    break
                }
            }
            if (entity == null) {
                if (rp.userId in eliminatedUids) continue
                entity = SnakeEntity(
                    id = nextEntityId++,
                    uid = rp.userId,
                    name = rp.displayName,
                    isPlayer = false,
                    isRemoteMultiplayer = true,
                    isHumanOpponent = true,
                    skinId = rp.skinId,
                    eyeId = rp.eyeId,
                    accessoryId = rp.accessoryId,
                    trailId = rp.resolvedTrailId(),
                )
                entity.resetAt(rp.posX.toFloat(), rp.posZ.toFloat(), rp.angle.toFloat(), 5.0f)
                snakes.add(entity)
            }
            if (rp.userId in eliminatedUids) {
                if (isTrueEndless && rp.alive) {
                    eliminatedUids.remove(rp.userId)
                    deathLootSpawnedUids.remove(rp.userId)
                    entity.repositionWithoutInvuln(rp.posX.toFloat(), rp.posZ.toFloat(), rp.angle.toFloat(), 5.0f)
                    entity.alive = true
                    entity.score = rp.score.toInt()
                    entity.kills = rp.kills.toInt()
                } else {
                    entity.alive = false
                    continue
                }
            }
            entity.name = rp.displayName
            entity.skinId = rp.skinId
            entity.eyeId = rp.eyeId
            entity.accessoryId = rp.accessoryId
            entity.trailId = rp.resolvedTrailId()
            if (bossSlayerUid != null) {
                entity.isBoss = (entity.uid == bossSlayerUid)
            }
            val remoteSkill = rp.resolvedActiveSkill()
            entity.activeSkillId = remoteSkill
            entity.activeSkillTimer = if (remoteSkill.isNotBlank()) 1.2f else 0f
            entity.activeSkillPower = when (remoteSkill) {
                SkillType.FAT.id -> 1.48f
                SkillType.SPEED.id -> 1.32f
                SkillType.GHOST.id -> 1.12f
                SkillType.SCORE_5X.id -> 5.0f
                else -> 1f
            }
            val rx = rp.posX.toFloat()
            val rz = rp.posZ.toFloat()
            val rAng = rp.angle.toFloat()
            // Snap cleanly only on large packet-loss teleports (>22 units) or initial spawn sync
            val jumpDist = Math3D.dist(entity.headX - rx, entity.headZ - rz)
            if (((!entity.remoteHasReceivedPacket && jumpDist > 6f) ||
                    (matchElapsedSec < 0.6f && jumpDist > 8f) ||
                    jumpDist > 22f) && rp.alive
            ) {
                entity.repositionWithoutInvuln(rx, rz, rAng, entity.mass)
            }
            entity.remoteHasReceivedPacket = true
            entity.remoteTargetX = rx
            entity.remoteTargetZ = rz
            entity.remoteTargetAngle = rAng
            entity.remoteTimeSinceUpdate = 0f
            val baseRemoteSpeed = if (rp.boosting) 12.6f else 6.8f
            val skillSpeedFactor = when (remoteSkill) {
                SkillType.SPEED.id -> 1.30f
                SkillType.GHOST.id -> 1.08f
                else -> 1f
            }
            entity.remoteTargetSpeed = baseRemoteSpeed * skillSpeedFactor
            entity.mass = ((rp.length - 10L).coerceAtLeast(10L) / 2.2f).coerceIn(4f, 180f)
            entity.score = rp.score.toInt()
            entity.kills = rp.kills.toInt()
            entity.boosting = rp.boosting
            val claim = rp.resolvedPickupClaim()
            if (claim != null) {
                val claimKey = "${claim.first}:${claim.second}"
                if (remoteProcessedClaims[rp.userId] != claimKey) {
                    remoteProcessedClaims[rp.userId] = claimKey
                    applyHostPickupClaim(claim.first, claim.second)
                }
            }
            if (entity.alive && !rp.alive) {
                killSnake(entity, null, "Eliminated in arena")
            }
        }
        for (idx in snakes.size - 1 downTo 0) {
            val s = snakes[idx]
            if (s.isHumanOpponent && s.uid !in activeRemoteUids) {
                if (s.alive && !matchEnded) {
                    killSnake(s, null, "${s.name} disconnected")
                } else if (matchElapsedSec < 0.5f) {
                    snakes.removeAt(idx)
                }
            }
        }
    }

    @Synchronized
    fun syncRemoteBots(remoteBots: List<RoomPlayer>) {
        if (gameMode != GameMode.BLUETOOTH_MULTIPLAYER || isShowcaseMode) return
        activeBotUids.clear()
        for (i in remoteBots.indices) {
            val rb = remoteBots[i]
            activeBotUids.add(rb.userId)
            var entity: SnakeEntity? = null
            for (sIdx in snakes.indices) {
                val cand = snakes[sIdx]
                if (cand.uid == rb.userId && !cand.isHumanOpponent && !cand.isPlayer) {
                    entity = cand
                    break
                }
            }
            val allowBotRespawn = btEndlessMode && rb.userId != BOSS_UID && rb.alive
            if (entity == null) {
                if (rb.userId in eliminatedUids) {
                    if (allowBotRespawn) {
                        eliminatedUids.remove(rb.userId)
                    } else {
                        continue
                    }
                }
                val isBossBot = rb.userId == BOSS_UID
                entity = SnakeEntity(
                    id = nextEntityId++,
                    uid = rb.userId,
                    name = rb.displayName,
                    isPlayer = false,
                    isRemoteMultiplayer = true,
                    isHumanOpponent = false,
                    isBoss = isBossBot,
                    skinId = rb.skinId,
                    eyeId = rb.eyeId,
                    accessoryId = rb.accessoryId,
                    trailId = rb.trailId,
                )
                val mass = ((rb.length - 10L).coerceAtLeast(10L) / 2.2f).coerceIn(4f, 180f)
                entity.resetAt(rb.posX.toFloat(), rb.posZ.toFloat(), rb.angle.toFloat(), mass)
                entity.score = rb.score.toInt()
                snakes.add(entity)
            }
            val rx = rb.posX.toFloat()
            val rz = rb.posZ.toFloat()
            val rAng = rb.angle.toFloat()
            val remoteMass = ((rb.length - 10L).coerceAtLeast(10L) / 2.2f).coerceIn(4f, 180f)
            if (rb.userId in eliminatedUids) {
                if (allowBotRespawn) {
                    eliminatedUids.remove(rb.userId)
                    entity.resetAt(rx, rz, rAng, remoteMass)
                    entity.score = rb.score.toInt()
                } else {
                    entity.alive = false
                    continue
                }
            } else if (!entity.alive && allowBotRespawn) {
                entity.resetAt(rx, rz, rAng, remoteMass)
                entity.score = rb.score.toInt()
            }
            val transferredBossUid = bossSlayerUid
            entity.isBoss = if (transferredBossUid != null) {
                entity.uid == transferredBossUid
            } else {
                rb.userId == BOSS_UID
            }
            entity.skinId = rb.skinId
            entity.eyeId = rb.eyeId
            entity.accessoryId = rb.accessoryId
            entity.trailId = rb.trailId
            val bossSkill = if (entity.isBoss) rb.resolvedActiveSkill() else ""
            entity.activeSkillId = bossSkill
            entity.activeSkillTimer = if (bossSkill.isNotBlank()) 1.2f else 0f
            entity.activeSkillPower = when (bossSkill) {
                SkillType.FAT.id -> 1.48f
                SkillType.SPEED.id -> 1.30f
                SkillType.SCORE_5X.id -> 5.0f
                else -> 1f
            }
            val jumpDist = Math3D.dist(entity.headX - rx, entity.headZ - rz)
            if (((!entity.remoteHasReceivedPacket && jumpDist > 6f) ||
                    (matchElapsedSec < 0.6f && jumpDist > 8f) ||
                    jumpDist > 22f) && rb.alive
            ) {
                entity.repositionWithoutInvuln(rx, rz, rAng, remoteMass)
            }
            entity.remoteHasReceivedPacket = true
            entity.remoteTargetX = rx
            entity.remoteTargetZ = rz
            entity.remoteTargetAngle = rAng
            entity.remoteTimeSinceUpdate = 0f
            entity.remoteTargetSpeed = (if (rb.boosting) 12.6f else 6.8f) *
                if (bossSkill == SkillType.SPEED.id) 1.30f else 1f
            entity.mass = remoteMass
            entity.score = rb.score.toInt()
            entity.boosting = rb.boosting
            if (entity.alive && rb.alive) {
                deathLootSpawnedUids.remove(entity.uid)
            }
            if (entity.alive && !rb.alive) {
                killSnake(entity, null, "${entity.name} eliminated")
            }
        }
    }

    @Synchronized
    fun exportLocalAiBotsSnapshot(): List<RoomPlayer> {
        val list = ArrayList<RoomPlayer>(20)
        for (i in snakes.indices) {
            val s = snakes[i]
            if (!s.isPlayer && !s.isRemoteMultiplayer) {
                list.add(
                    RoomPlayer(
                        id = s.uid,
                        userId = s.uid,
                        roomId = "bluetooth",
                        visibility = "bluetooth",
                        displayName = s.name,
                        skinId = s.skinId,
                        eyeId = s.eyeId,
                        accessoryId = s.accessoryId,
                        trailId = s.trailId,
                        activeSkill = if (s.isBoss && s.activeSkillTimer > 0f) s.activeSkillId else "",
                        ready = true,
                        alive = s.alive,
                        boosting = s.boosting,
                        posX = s.headX.toDouble(),
                        posZ = s.headZ.toDouble(),
                        angle = s.angle.toDouble(),
                        length = s.displayLength.toLong(),
                        score = s.score.toLong(),
                        kills = s.kills.toLong(),
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun exportSkillPickupsSnapshot(): List<SkillPickupSyncState> =
        skillPickups.map { p ->
            SkillPickupSyncState(
                id = p.id,
                skillId = p.skill.id,
                x = p.x,
                z = p.z,
                active = p.active,
                epoch = p.claimEpoch,
            )
        }

    @Synchronized
    fun syncRemotePickups(remotePickups: List<SkillPickupSyncState>) {
        if (gameMode != GameMode.BLUETOOTH_MULTIPLAYER || isShowcaseMode) return
        for (i in remotePickups.indices) {
            val rp = remotePickups[i]
            val skill = SkillType.fromId(rp.skillId) ?: SkillType.MAGNET
            val existing = skillPickups.firstOrNull { it.id == rp.id }
            if (existing == null) {
                skillPickups.add(
                    SkillPickupEntity(
                        id = rp.id,
                        skill = skill,
                        x = rp.x,
                        z = rp.z,
                        active = rp.active,
                        respawnTimer = 0f,
                        bobPhase = rp.id * 1.15f,
                        claimEpoch = rp.epoch,
                    )
                )
            } else {
                existing.skill = skill
                existing.x = rp.x
                existing.z = rp.z
                existing.active = rp.active
                existing.claimEpoch = rp.epoch
                if (rp.active) existing.respawnTimer = 0f
            }
        }
    }

    @Synchronized
    fun applyHostPickupClaim(pickupId: Int, claimEpoch: Int): Boolean {
        val pickup = skillPickups.firstOrNull { it.id == pickupId } ?: return false
        if (!pickup.active || pickup.claimEpoch > claimEpoch) return false
        pickup.active = false
        pickup.respawnTimer = nextRespawnDelaySec(pickup.id, pickup.claimEpoch)
        pickup.claimEpoch++
        return true
    }

    private fun spawnInitialSkillPickups(seed: Long?) {
        skillPickups.clear()
        val rng = if (seed != null) Random(seed xor 0x5A17F00DL) else Random.Default
        val grantable = SkillCatalog.equippableSkills.shuffled(rng)
        // Always include at least one golden Mystery (?) pickup in the arena
        val initialList = ArrayList<SkillType>(PICKUP_POOL_SIZE).apply {
            add(SkillType.MYSTERY)
            var idx = 0
            while (size < PICKUP_POOL_SIZE) {
                add(grantable[idx % grantable.size])
                idx++
            }
            shuffle(rng)
        }
        val activeR = effectiveArenaRadius
        for (i in 0 until PICKUP_POOL_SIZE) {
            val skill = initialList[i % initialList.size]
            val (px, pz) = findSafePickupSpot(activeR, excludeId = i, rng = rng)
            skillPickups.add(
                SkillPickupEntity(
                    id = i,
                    skill = skill,
                    x = px,
                    z = pz,
                    active = true,
                    respawnTimer = 0f,
                    bobPhase = rng.nextFloat() * Math3D.TWO_PI,
                    claimEpoch = 0,
                )
            )
        }
    }

    private fun nextRespawnDelaySec(pickupId: Int, epoch: Int): Float {
        val seed = pickupDeterministicSeed
        val rng = if (seed != null) Random(seed + pickupId * 131L + epoch * 997L + 77L) else Random.Default
        return 15f + rng.nextFloat() * 10f
    }

    private fun findSafePickupSpot(
        activeRingRadius: Float,
        excludeId: Int,
        rng: Random = Random.Default,
    ): Pair<Float, Float> {
        val minDist = 10f.coerceAtMost(activeRingRadius * 0.25f)
        val maxDist = (activeRingRadius - 7.5f).coerceAtLeast(minDist + 4f)
        repeat(40) {
            val ang = rng.nextFloat() * Math3D.TWO_PI
            val radius = minDist + kotlin.math.sqrt(rng.nextFloat()) * (maxDist - minDist)
            val x = cos(ang) * radius
            val z = sin(ang) * radius
            if (isInsideObstacle(x, z, 3.2f)) return@repeat
            var tooClose = false
            for (j in skillPickups.indices) {
                val other = skillPickups[j]
                if (other.id == excludeId || !other.active) continue
                if (Math3D.dist(x - other.x, z - other.z) < 14f) {
                    tooClose = true
                    break
                }
            }
            if (!tooClose) return x to z
        }
        val fallbackAng = (excludeId * 1.25f) % Math3D.TWO_PI
        val fallbackR = ((minDist + maxDist) * 0.5f).coerceAtMost(maxDist)
        return cos(fallbackAng) * fallbackR to sin(fallbackAng) * fallbackR
    }

    private fun updateSkillPickups(dt: Float, activeRingRadius: Float) {
        if (isShowcaseMode || skillPickups.isEmpty()) return
        val player = snakes.firstOrNull { it.id == playerId && it.isPlayer && !it.isRemoteMultiplayer && it.alive }
        for (i in skillPickups.indices) {
            val p = skillPickups[i]
            if (!p.active) {
                if (authorityPickupsHost) {
                    p.respawnTimer = (p.respawnTimer - dt).coerceAtLeast(0f)
                    if (p.respawnTimer <= 0f) {
                        val seed = pickupDeterministicSeed
                        val rng = if (seed != null) {
                            Random(seed + p.id * 313L + p.claimEpoch * 1597L)
                        } else {
                            Random.Default
                        }
                        val (nx, nz) = findSafePickupSpot(activeRingRadius, excludeId = p.id, rng = rng)
                        p.x = nx
                        p.z = nz
                        p.skill = SkillType.entries[rng.nextInt(SkillType.entries.size)]
                        p.active = true
                        p.respawnTimer = 0f
                        p.claimEpoch++
                    }
                }
                continue
            }

            if (authorityPickupsHost) {
                val safeBorderLimit = (activeRingRadius - 6.0f).coerceAtLeast(12f)
                if (Math3D.dist(p.x, p.z) > safeBorderLimit) {
                    val (nx, nz) = findSafePickupSpot(activeRingRadius, excludeId = p.id)
                    p.x = nx
                    p.z = nz
                }
            }

            // Strictly ONLY the human player collects ground pickups; AI bots & Boss ignore them
            if (player != null) {
                val dx = p.x - player.headX
                val dz = p.z - player.headZ
                val touchR = player.bodyRadius + 1.35f
                if (dx * dx + dz * dz <= touchR * touchR) {
                    val wasMystery = p.skill == SkillType.MYSTERY
                    val pickedSkill = if (wasMystery) {
                        val grantable = SkillCatalog.equippableSkills
                        grantable[Random.nextInt(grantable.size)]
                    } else {
                        p.skill
                    }
                    player.heldSkill = pickedSkill
                    localPickupClaimToken = "${p.id}:${p.claimEpoch}"
                    p.active = false
                    p.respawnTimer = nextRespawnDelaySec(p.id, p.claimEpoch)
                    p.claimEpoch++
                    soundCallbacks?.onSkillPickedUp(pickedSkill)
                    killFeedText = if (wasMystery) {
                        "MYSTERY → ${pickedSkill.shortLabel.uppercase()}!"
                    } else {
                        "${pickedSkill.shortLabel.uppercase()} READY!"
                    }
                    killFeedTimer = 1.9f
                    repeat(14) {
                        val a = Random.nextFloat() * Math3D.TWO_PI
                        val spd = 2.2f + Random.nextFloat() * 4.2f
                        spawnParticle(
                            x = p.x,
                            y = 0.85f,
                            z = p.z,
                            vx = cos(a) * spd,
                            vy = 1.8f + Random.nextFloat() * 2.8f,
                            vz = sin(a) * spd,
                            maxLife = 0.45f,
                            size = 0.18f,
                            r = pickedSkill.accentRgb[0],
                            g = pickedSkill.accentRgb[1],
                            b = pickedSkill.accentRgb[2],
                        )
                    }
                }
            }
        }
    }

    private fun isInsideObstacle(x: Float, z: Float, extraPadding: Float): Boolean {
        for (i in currentObstacles.indices) {
            val obs = currentObstacles[i]
            val r = obs.radius + extraPadding
            val dx = x - obs.x
            val dz = z - obs.z
            if (dx * dx + dz * dz < r * r) return true
        }
        return false
    }

    private fun findSafeSpawnSpot(minRadius: Float, maxRadius: Float): Pair<Float, Float> {
        val safeMax = maxRadius.coerceAtLeast(minRadius + 2f)
        repeat(28) {
            val ang = Random.nextFloat() * Math3D.TWO_PI
            val dist = minRadius + Random.nextFloat() * (safeMax - minRadius)
            val x = cos(ang) * dist
            val z = sin(ang) * dist
            if (!isInsideObstacle(x, z, 3.8f)) {
                var nearSnake = false
                for (i in snakes.indices) {
                    val s = snakes[i]
                    if (s.alive && Math3D.dist(x - s.headX, z - s.headZ) < 6.5f) {
                        nearSnake = true
                        break
                    }
                }
                if (!nearSnake) return x to z
            }
        }
        val fallbackAng = Random.nextFloat() * Math3D.TWO_PI
        return cos(fallbackAng) * minRadius to sin(fallbackAng) * minRadius
    }

    internal fun selectNextBossSkin(
        allSkins: List<SnakeSkin> = CosmeticCatalog.skins,
        random: Random = Random,
    ): SnakeSkin {
        val eligible = CosmeticCatalog.eligibleBossSkins(allSkins)
        require(eligible.isNotEmpty()) { "At least one Legendary skin is required for Boss selection" }
        val pool = if (eligible.size > 1 && lastBossSkinId != null) {
            eligible.filter { it.id != lastBossSkinId }.ifEmpty { eligible }
        } else {
            eligible
        }
        val selected = pool[random.nextInt(pool.size)]
        lastBossSkinId = selected.id
        return selected
    }

    private fun spawnBossSnake() {
        // Ensure at most one Boss Snake per round
        if (snakes.any { it.isBoss }) return
        val bossSkin = selectNextBossSkin()
        val bossEyeId = when (bossSkin.id) {
            "zamo" -> "amber_viper"
            "lishu" -> "neon_emerald"
            "zaman" -> "crimson_fury"
            else -> "solar_gold"
        }
        val bossTrailId = when (bossSkin.id) {
            "zamo" -> "plasma_magenta"
            "lishu" -> "standard_spark"
            "zaman" -> "golden_stardust"
            else -> "golden_stardust"
        }
        val boss = SnakeEntity(
            id = nextEntityId++,
            uid = BOSS_UID,
            name = "BOSS ${bossSkin.name.uppercase()}",
            isPlayer = false,
            isRemoteMultiplayer = false,
            isHumanOpponent = false,
            isBoss = true,
            skinId = bossSkin.id,
            eyeId = bossEyeId,
            accessoryId = "none",
            trailId = bossTrailId,
        )
        val minSpawnR = 26f.coerceAtMost(arenaRadius * 0.48f)
        val maxSpawnR = (arenaRadius - 9f).coerceAtLeast(minSpawnR + 4f)
        val (sx, sz) = findSafeSpawnSpot(minSpawnR, maxSpawnR)
        val faceCenter = Math3D.directionToAngle(-sx, -sz)
        val bossStartMass = 14.5f
        boss.resetAt(sx, sz, faceCenter, bossStartMass)
        boss.score = 260
        boss.aiDecisionTimer = 0.04f
        snakes.add(boss)
    }

    private fun spawnAiSnake(index: Int) {
        val standardSkins = CosmeticCatalog.skins.filterNot(CosmeticCatalog::isLegendarySkin)
            .ifEmpty { CosmeticCatalog.skins }
        val skin = standardSkins[index % standardSkins.size]
        val eye = CosmeticCatalog.eyes[index % CosmeticCatalog.eyes.size]
        val acc = CosmeticCatalog.accessories[index % CosmeticCatalog.accessories.size]
        val trail = CosmeticCatalog.trails[index % CosmeticCatalog.trails.size]
        val bot = SnakeEntity(
            id = nextEntityId++,
            uid = "ai_$index",
            name = botNames[index % botNames.size],
            isPlayer = false,
            isRemoteMultiplayer = false,
            isHumanOpponent = false,
            isBoss = false,
            skinId = skin.id,
            eyeId = eye.id,
            accessoryId = acc.id,
            trailId = trail.id,
        )
        val minSpawnR = 18f.coerceAtMost(arenaRadius * 0.42f)
        val maxSpawnR = (arenaRadius - 9f).coerceAtLeast(minSpawnR + 4f)
        val (sx, sz) = findSafeSpawnSpot(minSpawnR, maxSpawnR)
        val faceCenter = Math3D.directionToAngle(-sx, -sz) + (Random.nextFloat() - 0.5f) * 0.9f
        val startMass = 4.5f + Random.nextFloat() * 6.5f
        bot.resetAt(sx, sz, faceCenter, startMass)
        // Stagger AI reaction timers across frames to keep CPU load completely flat
        bot.aiDecisionTimer = (index % 6) * 0.02f
        bot.score = (startMass * 15).toInt()
        snakes.add(bot)
    }

    /**
     * Fixed-timestep physics accumulator so low-end, mid-range, and high-end devices
     * execute identical authoritative movement speed, collision timing, and cooldown rates.
     */
    @Synchronized
    fun stepAccumulated(rawDt: Float) {
        if (isPaused) return
        val clampedDt = rawDt.coerceIn(0.001f, 0.10f)
        fixedAccumSec = (fixedAccumSec + clampedDt).coerceAtMost(FIXED_DT * MAX_SUBSTEPS_PER_FRAME)
        var substeps = 0
        while (fixedAccumSec >= FIXED_DT && substeps < MAX_SUBSTEPS_PER_FRAME) {
            step(FIXED_DT)
            fixedAccumSec -= FIXED_DT
            substeps++
        }
    }

    @Synchronized
    fun step(rawDt: Float) {
        if (isPaused) return
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        if (matchEnded) {
            timeSec += dt
            if (lastEndResult?.victory == true) {
                victoryDanceTime += dt
            }
            if (killFeedTimer > 0f) {
                killFeedTimer = (killFeedTimer - dt).coerceAtLeast(0f)
                if (killFeedTimer == 0f) killFeedText = null
            }
            if (bossDefeatedBannerTimer > 0f) {
                bossDefeatedBannerTimer = (bossDefeatedBannerTimer - dt).coerceAtLeast(0f)
                if (bossDefeatedBannerTimer == 0f) {
                    bossDefeatedBannerText = null
                    bossDefeatedLabelActive = false
                }
            }
            updateParticles(dt)
            return
        }
        timeSec += dt
        if (!isShowcaseMode) {
            matchElapsedSec += dt
            if (killFeedTimer > 0f) {
                killFeedTimer = (killFeedTimer - dt).coerceAtLeast(0f)
                if (killFeedTimer == 0f) killFeedText = null
            }
            if (bossDefeatedBannerTimer > 0f) {
                bossDefeatedBannerTimer = (bossDefeatedBannerTimer - dt).coerceAtLeast(0f)
                if (bossDefeatedBannerTimer == 0f) {
                    bossDefeatedBannerText = null
                    bossDefeatedLabelActive = false
                }
            }
            if (scorePopupTimer > 0f) {
                scorePopupTimer = (scorePopupTimer - dt).coerceAtLeast(0f)
                if (scorePopupTimer == 0f) {
                    scorePopupAccum = 0
                }
            }
        }

        val waveBoost = if (gameMode == GameMode.ENDLESS) (matchElapsedSec / 90f).coerceAtMost(0.45f) else 0f
        val activeRingRadius = effectiveArenaRadius

        // 1. Update steering & movement for all alive snakes
        for (sIdx in snakes.indices) {
            val snake = snakes[sIdx]
            if (!snake.alive) continue
            if (snake.invulnTimer > 0f) snake.invulnTimer = (snake.invulnTimer - dt).coerceAtLeast(0f)
            if (snake.growPulse > 0f) snake.growPulse = (snake.growPulse - dt * 8.5f).coerceAtLeast(0f)

            if ((snake.isPlayer || snake.isBoss) && !snake.isRemoteMultiplayer) {
                for (c in snake.skillCooldowns.indices) {
                    if (snake.skillCooldowns[c] > 0f) {
                        snake.skillCooldowns[c] = (snake.skillCooldowns[c] - dt).coerceAtLeast(0f)
                    }
                }
                if (snake.activeSkillTimer > 0f) {
                    snake.activeSkillTimer = (snake.activeSkillTimer - dt).coerceAtLeast(0f)
                    if (snake.activeSkillTimer == 0f) {
                        snake.activeSkillId = ""
                        snake.activeSkillPower = 1f
                    }
                }
                // Cooldown-managed Boss abilities (ONLY Boss — normal AI snakes NEVER use skills)
                if (snake.isBoss && !isShowcaseMode && snake.activeSkillTimer <= 0f) {
                    snake.bossSkillCooldown -= dt
                    if (snake.bossSkillCooldown <= 0f) {
                        activateBossSkill(snake)
                    }
                }
            }

            if (snake.isRemoteMultiplayer) {
                snake.remoteTimeSinceUpdate += dt
                // Damped short-horizon dead-reckoning prevents surge-forward / snap-back jitter on delayed packets
                val predictSec = snake.remoteTimeSinceUpdate.coerceAtMost(0.14f)
                val predSpeed = snake.remoteTargetSpeed
                val rawTx = snake.remoteTargetX + cos(snake.remoteTargetAngle) * predSpeed * predictSec
                val rawTz = snake.remoteTargetZ + sin(snake.remoteTargetAngle) * predSpeed * predictSec
                val clampDist = Math3D.dist(rawTx, rawTz)
                val maxR = activeRingRadius - 1.5f
                val tx = if (clampDist > maxR && clampDist > 0.001f) rawTx * (maxR / clampDist) else rawTx
                val tz = if (clampDist > maxR && clampDist > 0.001f) rawTz * (maxR / clampDist) else rawTz
                val posAlpha = 1f - kotlin.math.exp(-11.5f * dt)
                val angAlpha = 1f - kotlin.math.exp(-14.0f * dt)
                snake.prevHeadX = snake.headX
                snake.prevHeadZ = snake.headZ
                snake.headX = Math3D.lerp(snake.headX, tx, posAlpha)
                snake.headZ = Math3D.lerp(snake.headZ, tz, posAlpha)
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
                    val effectiveDiff = if (snake.isBoss && aiDifficulty.ordinal < AiDifficulty.ADVANCED.ordinal) {
                        AiDifficulty.ADVANCED
                    } else {
                        aiDifficulty
                    }
                    val decision = AiController.computeSteering(
                        bot = snake,
                        allSnakes = snakes,
                        foods = foods,
                        arenaRadius = activeRingRadius,
                        difficulty = effectiveDiff,
                        waveAggressionBoost = if (snake.isBoss) waveBoost + 0.15f else waveBoost,
                        obstacles = currentObstacles,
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
            } else if (snake.isBoss) {
                3.45f * AiDifficulty.ADVANCED.turnMultiplier
            } else {
                3.25f * aiDifficulty.turnMultiplier
            }
            val maxTurn = turnRate * dt
            val appliedTurn = diff.coerceIn(-maxTurn, maxTurn)
            snake.angle = Math3D.normalizeAngle(snake.angle + appliedTurn)
            val targetBank = (-appliedTurn / dt * 4.5f).coerceIn(-20f, 20f)
            val bankAlpha = 1f - kotlin.math.exp(-9.0f * dt)
            snake.bankAngleDeg = Math3D.lerp(snake.bankAngleDeg, targetBank, bankAlpha)

            // Boost + Speed/Ghost skill handling with energy hysteresis to prevent rapid ON/OFF blinking at 0 stamina
            if (!snake.wantsBoost) {
                snake.boostLockedOut = false
            } else if (snake.boostLockedOut && snake.boostEnergy >= 25f) {
                snake.boostLockedOut = false
            }
            val actuallyBoosting = snake.wantsBoost && snake.canBoost()
            snake.boosting = actuallyBoosting
            val speedScale = 1f + waveBoost * 0.16f
            val canUseSkillEffect = snake.isPlayer || snake.isBoss
            val skillSpeedMult = when {
                canUseSkillEffect && snake.activeSkillTimer > 0f && snake.activeSkillId == SkillType.SPEED.id ->
                    snake.activeSkillPower.coerceIn(1.2f, 1.65f)
                canUseSkillEffect && snake.activeSkillTimer > 0f && snake.activeSkillId == SkillType.GHOST.id ->
                    snake.activeSkillPower.coerceIn(1.02f, 1.30f)
                else -> 1f
            }
            // Balanced Snake Lite–style speed progression: gradual growth + modest kill bonus, strictly capped (zero stacking)
            val massSpeedBonus = ((snake.mass - 5f) * 0.018f).coerceIn(0f, 1.35f)
            val killSpeedBonus = (snake.kills * 0.14f).coerceIn(0f, 0.85f)
            val progressionBonus = (massSpeedBonus + killSpeedBonus).coerceIn(0f, 2.0f)
            val baseTargetSpeed = if (actuallyBoosting) {
                (12.6f + progressionBonus * 0.55f).coerceAtMost(14.0f)
            } else {
                (6.8f + progressionBonus).coerceAtMost(8.8f)
            }
            val targetSpeed = baseTargetSpeed * speedScale * skillSpeedMult
            val speedAlpha = 1f - kotlin.math.exp(-10.5f * dt)
            snake.speed = Math3D.lerp(snake.speed, targetSpeed, speedAlpha)

            if (actuallyBoosting) {
                // Drain boost energy bar ONLY — NEVER reduce snake body mass or earned length/score
                snake.boostEnergy = (snake.boostEnergy - 22f * dt).coerceAtLeast(0f)
                if (snake.boostEnergy <= 0.5f) {
                    snake.boostLockedOut = true
                    snake.boosting = false
                }
            } else {
                // Smooth stamina recharge when cruising
                snake.boostEnergy = (snake.boostEnergy + 18f * dt).coerceAtMost(100f)
            }

            snake.prevHeadX = snake.headX
            snake.prevHeadZ = snake.headZ
            snake.headX += cos(snake.angle) * snake.speed * dt
            snake.headZ += sin(snake.angle) * snake.speed * dt
            snake.recordHeadPosition()
            snake.rebuildSegments(timeSec)

            if (snake.isPlayer) {
                maxPlayerLength = max(maxPlayerLength, snake.displayLength)
            }
        }

        // 2. Food magnet pull & collection + Ground skill pickups (human-only)
        updateFoods(dt)
        updateSkillPickups(dt, activeRingRadius)

        // 3. Collision & elimination checks (respecting Shield & Ghost human skills)
        checkCollisions(activeRingRadius)

        // 4. Keep spectator camera locked onto a living snake
        ensureValidSpectatorTarget()

        // 5. Particles update
        updateParticles(dt)

        // 6. Respawn standard AI bots in Endless (Solo / BT / Private Room / Online), Survival, Time Challenge, or showcase (Boss never respawns once defeated)
        val isBtEndlessHost = gameMode == GameMode.BLUETOOTH_MULTIPLAYER && btEndlessMode && authorityPickupsHost
        val isOnlineOrPrivateEndless = (gameMode == GameMode.PRIVATE_ROOM && privateEndlessMode) ||
            (gameMode == GameMode.MULTIPLAYER_BATTLE && onlineEndlessMode)
        if (isShowcaseMode || isBtEndlessHost || isOnlineOrPrivateEndless || gameMode == GameMode.CLASSIC_SURVIVAL || gameMode == GameMode.TIME_CHALLENGE || gameMode == GameMode.ENDLESS) {
            var totalLocalBots = 0
            var activeLocalBots = 0
            var deadLocalBot: SnakeEntity? = null
            for (idx in snakes.indices) {
                val s = snakes[idx]
                if (!s.isPlayer && !s.isRemoteMultiplayer && !s.isBoss && s.uid != BOSS_UID) {
                    totalLocalBots++
                    if (s.alive) activeLocalBots++ else if (deadLocalBot == null) deadLocalBot = s
                }
            }
            val targetBots = when {
                isShowcaseMode -> 8
                isBtEndlessHost || isOnlineOrPrivateEndless -> totalLocalBots
                else -> 11
            }
            if (activeLocalBots < targetBots && deadLocalBot != null) {
                val minR = 16f.coerceAtMost(activeRingRadius * 0.45f)
                val maxR = (activeRingRadius - 10f).coerceAtLeast(minR + 4f)
                val (sx, sz) = findSafeSpawnSpot(minR, maxR)
                val ang = Math3D.directionToAngle(-sx, -sz)
                eliminatedUids.remove(deadLocalBot.uid)
                deathLootSpawnedUids.remove(deadLocalBot.uid)
                deadLocalBot.resetAt(sx, sz, ang, 5.0f)
                deadLocalBot.score = 0
            }
        }
        maintainFoodSupply(activeRingRadius)

        // 7. Check win/end conditions
        checkMatchEndConditions()
    }

    private fun removeFoodSwapPop(index: Int): FoodEntity {
        val removed = foods[index]
        val lastIdx = foods.lastIndex
        if (index != lastIdx) {
            foods[index] = foods[lastIdx]
        }
        foods.removeAt(lastIdx)
        return removed
    }

    private fun updateFoods(dt: Float) {
        val defaultPullAlpha = (dt * 7.5f).coerceAtMost(0.45f)
        val magnetPullAlpha = (dt * 13.5f).coerceAtMost(0.72f)
        var i = foods.size - 1
        while (i >= 0) {
            val food = foods[i]
            if (food.eatenBySnakeId >= 0) {
                val recycled = removeFoodSwapPop(i)
                if (foodPool.size < 400) foodPool.addLast(recycled)
                i--
                continue
            }

            // Check proximity & smooth magnet pull to alive local/AI snakes
            var collected = false
            for (sIdx in snakes.indices) {
                val snake = snakes[sIdx]
                if (!snake.alive || snake.isRemoteMultiplayer) continue
                val dx = food.x - snake.headX
                val dz = food.z - snake.headZ
                val distSq = dx * dx + dz * dz
                val effectiveFoodR = food.type.radius * food.sizeScale
                val pickupR = snake.bodyRadius + effectiveFoodR + 0.78f
                if (distSq <= pickupR * pickupR) {
                    // Mark & remove IMMEDIATELY in O(1) so collected items vanish cleanly and can NEVER double-collect
                    food.eatenBySnakeId = snake.id
                    val recycled = removeFoodSwapPop(i)
                    if (foodPool.size < 400) foodPool.addLast(recycled)
                    val rewardScale = if (food.isDeathLoot) {
                        (0.82f + food.sizeScale * 0.30f).coerceIn(0.92f, 1.40f)
                    } else {
                        1.0f
                    }
                    val basePoints = kotlin.math.round(food.type.points * rewardScale).toInt().coerceAtLeast(food.type.points.coerceAtMost(10))
                    val gainedPoints = basePoints * scoreMultiplierFor(snake)
                    val gainedMass = food.type.massGain * rewardScale
                    snake.mass = (snake.mass + gainedMass).coerceAtMost(210f)
                    snake.boostEnergy = (snake.boostEnergy + if (food.type.isRare) 18f else 8f).coerceAtMost(100f)
                    snake.score += gainedPoints
                    snake.growPulse = 0.85f
                    if (food.type.coinReward > 0) {
                        snake.coinsCollected += food.type.coinReward
                    }
                    emitFoodParticles(food)
                    if (snake.isPlayer) {
                        maxPlayerLength = max(maxPlayerLength, snake.displayLength)
                        triggerScorePopup(snake, gainedPoints)
                        if (food.type == FoodType.GOLD_COIN) {
                            soundCallbacks?.onCoinPickup()
                        } else {
                            soundCallbacks?.onEatFood(food.type.isRare)
                        }
                    }
                    collected = true
                    break
                } else {
                    val hasMagnetSkill = (snake.isPlayer || snake.isBoss) &&
                        snake.activeSkillTimer > 0f &&
                        snake.activeSkillId == SkillType.MAGNET.id
                    val magnetR = if (hasMagnetSkill) {
                        max(pickupR * 1.85f, snake.activeSkillPower)
                    } else {
                        pickupR * 1.85f
                    }
                    if (distSq <= magnetR * magnetR) {
                        val alpha = if (hasMagnetSkill) magnetPullAlpha else defaultPullAlpha
                        food.x = Math3D.lerp(food.x, snake.headX, alpha)
                        food.z = Math3D.lerp(food.z, snake.headZ, alpha)
                    }
                }
            }
            if (collected) {
                i--
                continue
            }
            i--
        }
    }

    private fun activateBossSkill(boss: SnakeEntity) {
        val skill = BOSS_SKILL_ROTATION[boss.bossSkillIndex % BOSS_SKILL_ROTATION.size]
        boss.bossSkillIndex++
        val stats = SkillCatalog.statsFor(skill, 3)
        boss.activeSkillId = skill.id
        boss.activeSkillTimer = when (skill) {
            SkillType.SHIELD -> 4.4f
            SkillType.FAT -> 4.2f
            SkillType.SPEED -> 3.5f
            SkillType.MAGNET -> 4.4f
            else -> 3.8f
        }
        boss.activeSkillPower = when (skill) {
            SkillType.SPEED -> 1.30f
            SkillType.FAT -> 1.36f
            SkillType.MAGNET -> 9.0f
            else -> stats.powerMultiplier
        }
        boss.bossSkillCooldown = 12.5f + Random.nextFloat() * 3.5f
        soundCallbacks?.onSkillActivated(skill)
        val rawName = boss.name.removePrefix("BOSS ").trim().ifBlank { "BOSS" }
        killFeedText = "BOSS $rawName: ${skill.shortLabel.uppercase()}!"
        killFeedTimer = 1.6f
        repeat(16) {
            val a = Random.nextFloat() * Math3D.TWO_PI
            val spd = 3.0f + Random.nextFloat() * 6.0f
            spawnParticle(
                x = boss.headX,
                y = 1.1f,
                z = boss.headZ,
                vx = cos(a) * spd,
                vy = 2.0f + Random.nextFloat() * 3.2f,
                vz = sin(a) * spd,
                maxLife = 0.58f,
                size = 0.24f,
                r = skill.accentRgb[0],
                g = skill.accentRgb[1],
                b = skill.accentRgb[2],
            )
        }
    }

    private fun tryAbsorbWithShield(
        snake: SnakeEntity,
        repelFromX: Float?,
        repelFromZ: Float?,
        currentRingRadius: Float,
    ): Boolean {
        if (!(snake.isPlayer || snake.isBoss) || snake.activeSkillTimer <= 0f || snake.activeSkillId != SkillType.SHIELD.id) {
            return false
        }
        val pushMult = snake.activeSkillPower.coerceIn(1.0f, 1.8f)
        snake.activeSkillId = ""
        snake.activeSkillTimer = 0f
        snake.activeSkillPower = 1f
        snake.invulnTimer = 1.35f

        if (repelFromX != null && repelFromZ != null) {
            val awayAngle = Math3D.directionToAngle(snake.headX - repelFromX, snake.headZ - repelFromZ)
            snake.angle = awayAngle
            snake.targetAngle = awayAngle
            snake.headX += cos(awayAngle) * (1.2f * pushMult)
            snake.headZ += sin(awayAngle) * (1.2f * pushMult)
            val centerDist = Math3D.dist(snake.headX, snake.headZ)
            val safeLimit = currentRingRadius - snake.bodyRadius - 1.2f
            if (centerDist > safeLimit && centerDist > 0.01f) {
                snake.headX *= (safeLimit / centerDist)
                snake.headZ *= (safeLimit / centerDist)
            }
            snake.recordHeadPosition()
            snake.rebuildSegments(timeSec)
        }
        soundCallbacks?.onShieldBreak()
        killFeedText = "SHIELD ABSORBED IMPACT!"
        killFeedTimer = 1.7f
        repeat(24) {
            val a = Random.nextFloat() * Math3D.TWO_PI
            val spd = 4f + Random.nextFloat() * 7f
            spawnParticle(
                x = snake.headX,
                y = 1.0f,
                z = snake.headZ,
                vx = cos(a) * spd,
                vy = 2.2f + Random.nextFloat() * 4.5f,
                vz = sin(a) * spd,
                maxLife = 0.65f,
                size = 0.24f,
                r = 0.08f, g = 0.96f, b = 0.72f,
            )
        }
        return true
    }

    private fun checkCollisions(currentRingRadius: Float) {
        for (sIdx in snakes.indices) {
            val snake = snakes[sIdx]
            if (!snake.alive || snake.isRemoteMultiplayer || snake.invulnTimer > 0f) continue

            val isGhostActive = snake.isPlayer &&
                snake.activeSkillTimer > 0f &&
                snake.activeSkillId == SkillType.GHOST.id

            // Arena boundary check
            val distFromCenter = Math3D.dist(snake.headX, snake.headZ)
            if (distFromCenter + snake.bodyRadius >= currentRingRadius - 0.35f) {
                if (tryAbsorbWithShield(snake, 0f, 0f, currentRingRadius)) {
                    // Bounce heading inward from outer ring
                    val inward = Math3D.directionToAngle(-snake.headX, -snake.headZ)
                    snake.angle = inward
                    snake.targetAngle = inward
                    continue
                }
                killSnake(snake, null, "Crashed into the arena barrier")
                continue
            }

            // Stage pillar obstacle check (Ghost phases through obstacles too)
            if (!isGhostActive) {
                var hitObstacle = false
                for (oIdx in currentObstacles.indices) {
                    val obs = currentObstacles[oIdx]
                    val dx = snake.headX - obs.x
                    val dz = snake.headZ - obs.z
                    val hitR = snake.bodyRadius * 0.80f + obs.radius
                    if (dx * dx + dz * dz < hitR * hitR) {
                        if (tryAbsorbWithShield(snake, obs.x, obs.z, currentRingRadius)) {
                            break
                        }
                        killSnake(snake, null, "Crashed into an arena obstacle")
                        hitObstacle = true
                        break
                    }
                }
                if (hitObstacle) continue
            }

            // Head-to-body & head-to-head against other snakes with swept midpoint check (prevents boost tunneling through human snakes)
            if (isGhostActive) continue
            val midHeadX = (snake.prevHeadX + snake.headX) * 0.5f
            val midHeadZ = (snake.prevHeadZ + snake.headZ) * 0.5f
            for (oIdx in snakes.indices) {
                val other = snakes[oIdx]
                if (other.id == snake.id || !other.alive || other.invulnTimer > 0f) continue
                val bdx = snake.headX - other.boundsCenterX
                val bdz = snake.headZ - other.boundsCenterZ
                val broadLimit = other.boundsRadius + snake.bodyRadius + 1.0f
                if (bdx * bdx + bdz * bdz > broadLimit * broadLimit) continue

                val segs = other.segments
                for (i in segs.indices) {
                    val seg = segs[i]
                    val dx = snake.headX - seg.x
                    val dz = snake.headZ - seg.z
                    val mdx = midHeadX - seg.x
                    val mdz = midHeadZ - seg.z
                    val hitR = snake.bodyRadius * 0.78f + seg.radius * 0.78f
                    val hitRSq = hitR * hitR
                    if (dx * dx + dz * dz < hitRSq || mdx * mdx + mdz * mdz < hitRSq) {
                        if (tryAbsorbWithShield(snake, seg.x, seg.z, currentRingRadius)) {
                            break
                        }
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
                if (!snake.alive || snake.invulnTimer > 0f) break
            }
        }
    }

    private fun scoreMultiplierFor(snake: SnakeEntity): Int =
        if (snake.activeSkillTimer > 0f && snake.activeSkillId == SkillType.SCORE_5X.id) 5 else 1

    private fun triggerScorePopup(snake: SnakeEntity, deltaPoints: Int) {
        if (isShowcaseMode || deltaPoints <= 0) return
        scorePopupAccum = if (scorePopupTimer > 0f) scorePopupAccum + deltaPoints else deltaPoints
        scorePopupTimer = SCORE_POPUP_DURATION_SEC
        scorePopupWorldX = snake.headX
        scorePopupWorldZ = snake.headZ
    }

    private fun evictOneNonLootIfFull() {
        if (foods.size < 370) return
        var idx = foods.indexOfFirst { !it.isDeathLoot && !it.type.isRare }
        if (idx < 0) {
            idx = foods.indexOfFirst { !it.isDeathLoot }
        }
        if (idx < 0) {
            idx = foods.indexOfFirst { it.type != FoodType.GOLD_COIN }
        }
        if (idx >= 0) {
            val evicted = removeFoodSwapPop(idx)
            if (foodPool.size < 400) foodPool.addLast(evicted)
        }
    }

    private fun clampLootCoordinate(rawX: Float, rawZ: Float): Pair<Float, Float> {
        val maxR = (effectiveArenaRadius - 2.0f).coerceAtLeast(8f)
        var x = rawX
        var z = rawZ
        val d = Math3D.dist(x, z)
        if (d > maxR && d > 0.001f) {
            val s = maxR / d
            x *= s
            z *= s
        }
        for (i in currentObstacles.indices) {
            val obs = currentObstacles[i]
            val dx = x - obs.x
            val dz = z - obs.z
            val minD = obs.radius + 1.25f
            val distSq = dx * dx + dz * dz
            if (distSq < minD * minD) {
                val dist = kotlin.math.sqrt(distSq).coerceAtLeast(0.01f)
                x = obs.x + (dx / dist) * minD
                z = obs.z + (dz / dist) * minD
            }
        }
        return x to z
    }

    /**
     * Samples evenly spaced (x, z) points directly along a dead snake's actual body segments.
     * Falls back to a short straight trailing spine behind the head if fewer than 2 segments exist.
     * NEVER produces a circular pattern.
     */
    private fun sampleSnakeSpinePoints(
        segments: List<SegmentPos>,
        headX: Float,
        headZ: Float,
        fallbackAngle: Float,
        targetCount: Int,
    ): FloatArray {
        val count = targetCount.coerceIn(2, 22)
        val out = FloatArray(count * 2)
        if (segments.size >= 2) {
            val lastSegIdx = segments.lastIndex
            for (i in 0 until count) {
                val t = if (count <= 1) 0f else i.toFloat() / (count - 1).toFloat()
                val fIdx = t * lastSegIdx
                val i0 = fIdx.toInt().coerceIn(0, lastSegIdx)
                val i1 = (i0 + 1).coerceIn(0, lastSegIdx)
                val frac = fIdx - i0
                val sx = Math3D.lerp(segments[i0].x, segments[i1].x, frac)
                val sz = Math3D.lerp(segments[i0].z, segments[i1].z, frac)
                val (cx, cz) = clampLootCoordinate(sx, sz)
                out[i * 2] = cx
                out[i * 2 + 1] = cz
            }
        } else {
            val backX = -cos(fallbackAngle)
            val backZ = -sin(fallbackAngle)
            val stepDist = 1.05f
            for (i in 0 until count) {
                val rawX = headX + backX * i * stepDist
                val rawZ = headZ + backZ * i * stepDist
                val (cx, cz) = clampLootCoordinate(rawX, rawZ)
                out[i * 2] = cx
                out[i * 2 + 1] = cz
            }
        }
        return out
    }

    /**
     * Spawns death loot strictly along the dead snake's actual spine formation (preserving curves,
     * direction, and shape) with dynamic size scaling proportional to the dead snake's actual
     * length, mass, body radius, and Boss status. Enforces clean spacing so oversized loot never
     * piles onto a single point while remaining easy to collect.
     */
    private fun spawnSnakeShapedLoot(
        spinePoints: FloatArray,
        coinCount: Int,
        isBoss: Boolean,
        customRgb: FloatArray?,
        lootSizeScale: Float = 1.0f,
    ) {
        val pointCount = spinePoints.size / 2
        if (pointCount <= 0) return
        val baseScale = lootSizeScale.coerceIn(MIN_DEATH_LOOT_SCALE, MAX_DEATH_LOOT_SCALE)
        val safeCoins = coinCount.coerceIn(1, 26)
        val totalLoot = if (isBoss) {
            max(safeCoins + 10, pointCount).coerceIn(14, 34)
        } else {
            max(safeCoins + 6, pointCount).coerceIn(8, 24)
        }
        val minSpacing = (0.58f * baseScale).coerceIn(0.42f, 1.18f)
        val minSpacingSq = minSpacing * minSpacing
        val lootPalette = DEATH_LOOT_FOODS
        var coinsRemaining = safeCoins
        var lastPlacedX = Float.NaN
        var lastPlacedZ = Float.NaN

        for (idx in 0 until totalLoot) {
            evictOneNonLootIfFull()
            val t = if (totalLoot <= 1) 0f else idx.toFloat() / (totalLoot - 1).toFloat()
            val fIdx = t * (pointCount - 1)
            val p0 = fIdx.toInt().coerceIn(0, pointCount - 1)
            val p1 = (p0 + 1).coerceIn(0, pointCount - 1)
            val frac = fIdx - p0
            var sx = Math3D.lerp(spinePoints[p0 * 2], spinePoints[p1 * 2], frac)
            var sz = Math3D.lerp(spinePoints[p0 * 2 + 1], spinePoints[p1 * 2 + 1], frac)

            val nextIdx = (p0 + 1).coerceAtMost(pointCount - 1)
            val prevIdx = (p0 - 1).coerceAtLeast(0)
            val tx = spinePoints[nextIdx * 2] - spinePoints[prevIdx * 2]
            val tz = spinePoints[nextIdx * 2 + 1] - spinePoints[prevIdx * 2 + 1]
            val tLen = Math3D.dist(tx, tz)
            if (tLen > 0.001f && idx > 0) {
                val side = if (idx % 2 == 0) 1f else -1f
                // Slight proportional lateral stagger keeps larger loot items crisp and uncrowded
                val wobble = (0.12f * baseScale).coerceAtMost(0.24f) * side
                sx += -(tz / tLen) * wobble
                sz += (tx / tLen) * wobble
            }

            // Gently nudge along spine tangent if a large item crowds the previous placed item
            if (!lastPlacedX.isNaN() && tLen > 0.001f) {
                val dxPrev = sx - lastPlacedX
                val dzPrev = sz - lastPlacedZ
                if (dxPrev * dxPrev + dzPrev * dzPrev < minSpacingSq * 0.55f) {
                    val push = minSpacing * 0.55f
                    sx += (tx / tLen) * push
                    sz += (tz / tLen) * push
                }
            }

            val (px, pz) = clampLootCoordinate(sx, sz)
            lastPlacedX = px
            lastPlacedZ = pz

            val itemsLeft = totalLoot - idx
            val spawnCoin = coinsRemaining > 0 && (coinsRemaining >= itemsLeft || idx % 2 == 0)
            val type = if (spawnCoin) {
                coinsRemaining--
                FoodType.GOLD_COIN
            } else if (isBoss && idx % 5 == 1) {
                FoodType.GOLDEN_FRUIT
            } else {
                lootPalette[(idx + pointCount) % lootPalette.size]
            }
            // Subtle natural size variation (+/- 6%) around the snake's proportional scale
            val variation = 1f + (((idx % 3) - 1) * 0.06f)
            val itemScale = (baseScale * variation).coerceIn(MIN_DEATH_LOOT_SCALE, MAX_DEATH_LOOT_SCALE)
            foods.add(
                obtainFood(
                    type = type,
                    x = px,
                    z = pz,
                    customRgb = if (type == FoodType.SNAKE_DROP) customRgb else null,
                    isDeathLoot = true,
                    sizeScale = itemScale,
                )
            )
        }
    }

    @Synchronized
    fun drainLootDropEvents(): List<LootDropEvent> {
        if (pendingLootEvents.isEmpty()) return emptyList()
        val copy = ArrayList<LootDropEvent>(pendingLootEvents.size)
        while (pendingLootEvents.isNotEmpty()) {
            copy.add(pendingLootEvents.removeFirst())
        }
        return copy
    }

    private fun recordLootEventId(eventId: Long): Boolean {
        if (eventId <= 0L) return true
        if (!processedLootEventIds.add(eventId)) return false
        processedLootEventOrder.addLast(eventId)
        while (processedLootEventOrder.size > 96) {
            val oldest = processedLootEventOrder.removeFirst()
            processedLootEventIds.remove(oldest)
        }
        return true
    }

    @Synchronized
    fun spawnRemoteLootDrop(
        x: Float,
        z: Float,
        coinCount: Int,
        eventId: Long = 0L,
        spinePoints: FloatArray = FloatArray(0),
        lootSizeScale: Float = 1.0f,
    ) {
        if (isShowcaseMode) return
        if (!recordLootEventId(eventId)) return
        val safeCoins = coinCount.coerceIn(1, 26)
        val resolvedSpine = if (spinePoints.size >= 4) {
            spinePoints
        } else {
            sampleSnakeSpinePoints(
                segments = emptyList(),
                headX = x,
                headZ = z,
                fallbackAngle = 0f,
                targetCount = max(8, safeCoins),
            )
        }
        val resolvedScale = lootSizeScale.coerceIn(MIN_DEATH_LOOT_SCALE, MAX_DEATH_LOOT_SCALE)
        spawnSnakeShapedLoot(
            spinePoints = resolvedSpine,
            coinCount = safeCoins,
            isBoss = safeCoins >= 12,
            customRgb = null,
            lootSizeScale = resolvedScale,
        )
    }

    @Synchronized
    fun drainBossTransferEvents(): List<BossTransferEvent> {
        if (pendingBossEvents.isEmpty()) return emptyList()
        val copy = ArrayList<BossTransferEvent>(pendingBossEvents.size)
        while (pendingBossEvents.isNotEmpty()) {
            copy.add(pendingBossEvents.removeFirst())
        }
        return copy
    }

    @Synchronized
    fun applyRemoteBossTransfer(newBossUid: String, defeatedBossName: String, killerName: String) {
        if (isShowcaseMode || newBossUid.isBlank()) return
        val newBoss = snakes.firstOrNull { it.uid == newBossUid } ?: return
        transferBossTitle(
            newBoss = newBoss,
            defeatedBossName = defeatedBossName.ifBlank { "BOSS" },
            killerDisplayName = killerName.ifBlank { newBoss.name },
            emitSyncEvent = false,
        )
    }

    private fun enforceSingleBossInvariant(ownerUid: String?) {
        for (i in snakes.indices) {
            val s = snakes[i]
            val shouldBeBoss = ownerUid != null && s.uid == ownerUid
            if (s.isBoss && !shouldBeBoss) {
                s.activeSkillId = ""
                s.activeSkillTimer = 0f
                s.activeSkillPower = 1f
            }
            s.isBoss = shouldBeBoss
        }
    }

    private fun transferBossTitle(
        newBoss: SnakeEntity,
        defeatedBossName: String,
        killerDisplayName: String,
        emitSyncEvent: Boolean = true,
    ) {
        enforceSingleBossInvariant(newBoss.uid)
        newBoss.bossSkillCooldown = 8.5f
        newBoss.bossSkillIndex = 0
        bossSlayerUid = newBoss.uid
        lastDefeatedBossName = defeatedBossName
        val bannerText = "$killerDisplayName Defeated the BOSS!"
        bossDefeatedBannerText = bannerText
        bossDefeatedBannerTimer = 2.8f
        bossDefeatedLabelActive = true
        killFeedText = bannerText
        killFeedTimer = 2.8f
        if (emitSyncEvent && gameMode == GameMode.BLUETOOTH_MULTIPLAYER && pendingBossEvents.size < 8) {
            pendingBossEvents.addLast(BossTransferEvent(newBoss.uid, defeatedBossName, killerDisplayName))
        }
    }

    private fun killSnake(victim: SnakeEntity, killer: SnakeEntity?, reason: String) {
        if (!victim.alive) return
        val victimWasBoss = victim.isBoss
        victim.alive = false
        if (!isShowcaseMode) {
            eliminatedUids.add(victim.uid)
        }
        val aliveAfter = snakes.count { it.alive }
        val rawBossName = if (victimWasBoss) {
            victim.name.removePrefix("BOSS ").trim().ifBlank { victim.name }.uppercase()
        } else ""
        if (killer != null) {
            killer.kills += 1
            val baseBounty = if (victimWasBoss) 500 else 150
            val bounty = baseBounty * scoreMultiplierFor(killer)
            killer.score += bounty
            if (killer.isPlayer && !isShowcaseMode) {
                triggerScorePopup(killer, bounty)
            }
            if (victimWasBoss && killer.isPlayer) {
                killer.coinsCollected += 15
            }
            if (victimWasBoss && !isShowcaseMode) {
                transferBossTitle(
                    newBoss = killer,
                    defeatedBossName = rawBossName,
                    killerDisplayName = killer.name.ifBlank { "Player" },
                    emitSyncEvent = true,
                )
            } else if (killer.isPlayer && !isShowcaseMode) {
                killFeedText = "KO ${victim.name.uppercase()} +$bounty"
                killFeedTimer = 1.7f
            } else if (!isShowcaseMode && (gameMode.isMultiplayer || gameMode == GameMode.ARENA_BATTLE) && killFeedTimer <= 0.4f) {
                killFeedText = "${victim.name.uppercase()} OUT • $aliveAfter LEFT"
                killFeedTimer = 1.6f
            }
        } else if (victimWasBoss && !isShowcaseMode) {
            victim.isBoss = false
            lastDefeatedBossName = rawBossName
            bossDefeatedBannerText = "$rawBossName BOSS DEFEATED!"
            bossDefeatedBannerTimer = 2.8f
            bossDefeatedLabelActive = false
            killFeedText = "$rawBossName BOSS DEFEATED!"
            killFeedTimer = 2.8f
        } else if (!isShowcaseMode && !victim.isPlayer && (gameMode.isMultiplayer || gameMode == GameMode.ARENA_BATTLE) && killFeedTimer <= 0.4f) {
            killFeedText = "${victim.name.uppercase()} OUT • $aliveAfter LEFT"
            killFeedTimer = 1.6f
        }

        val skin = CosmeticCatalog.skinById(victim.skinId)
        val segs = victim.segments
        // Score-scaled death loot distributed along the dead snake's actual body path (NEVER circular)
        val coinCount = if (victimWasBoss) {
            (6 + victim.score / 50).coerceIn(6, 26)
        } else {
            (1 + victim.score / 85).coerceIn(1, 18)
        }
        val shouldSpawnDeathLoot = !isShowcaseMode && deathLootSpawnedUids.add(victim.uid)
        if (shouldSpawnDeathLoot) {
            val isBtGuestRemote = gameMode == GameMode.BLUETOOTH_MULTIPLAYER && !authorityPickupsHost && victim.isRemoteMultiplayer
            if (!isBtGuestRemote) {
                val sampleCount = if (victimWasBoss) 20 else minOf(18, max(8, segs.size))
                val lootScale = computeDeathLootScale(
                    mass = victim.mass,
                    displayLength = victim.displayLength,
                    bodyRadius = victim.bodyRadius,
                    isBoss = victimWasBoss,
                )
                val spinePoints = sampleSnakeSpinePoints(
                    segments = segs,
                    headX = victim.headX,
                    headZ = victim.headZ,
                    fallbackAngle = victim.angle,
                    targetCount = sampleCount,
                )
                spawnSnakeShapedLoot(
                    spinePoints = spinePoints,
                    coinCount = coinCount,
                    isBoss = victimWasBoss,
                    customRgb = skin.primaryRgb,
                    lootSizeScale = lootScale,
                )
                if (gameMode == GameMode.BLUETOOTH_MULTIPLAYER && authorityPickupsHost && pendingLootEvents.size < 32) {
                    val eventId = nextLootEventId++
                    pendingLootEvents.addLast(
                        LootDropEvent(
                            x = victim.headX,
                            z = victim.headZ,
                            coinCount = coinCount,
                            eventId = eventId,
                            spinePoints = spinePoints,
                            lootSizeScale = lootScale,
                        )
                    )
                }
            }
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
            val allowEndlessRespawn = gameMode.isMultiplayer && isTrueEndless
            if (allowEndlessRespawn || (gameMode.isMultiplayer && aliveAfter >= 1)) {
                isSpectating = true
                localEliminationReason = reason
                frozenPlayerRank = (aliveAfter + 1).coerceIn(1, max(1, snakes.size))
                steerAngleInput = null
                boostInputHeld = false
                spectatedSnakeUid = if (killer != null && killer.alive) {
                    killer.uid
                } else {
                    snakes.firstOrNull { it.alive }?.uid
                }
                killFeedText = if (allowEndlessRespawn || gameMode == GameMode.BLUETOOTH_MULTIPLAYER) {
                    "ELIMINATED — TAP RESPAWN (RESET TO 0)"
                } else {
                    "OUT (#$frozenPlayerRank) — SPECTATING"
                }
                killFeedTimer = 2.0f
            } else {
                concludeMatch(victory = false, reason = reason)
            }
        }
    }

    private fun ensureValidSpectatorTarget() {
        if (!isSpectating || matchEnded) return
        val cur = spectatedSnakeUid
        val valid = cur != null && snakes.any { it.uid == cur && it.alive }
        if (!valid) {
            spectatedSnakeUid = snakes.firstOrNull { it.alive }?.uid
        }
    }

    @Synchronized
    fun cycleSpectatorTarget(delta: Int) {
        if (!isSpectating || matchEnded) return
        val aliveList = snakes.filter { it.alive }
        if (aliveList.isEmpty()) return
        val idx = aliveList.indexOfFirst { it.uid == spectatedSnakeUid }
        val nextIdx = if (idx < 0) 0 else ((idx + delta) % aliveList.size + aliveList.size) % aliveList.size
        spectatedSnakeUid = aliveList[nextIdx].uid
    }

    @Synchronized
    fun leaveSpectatorMatch() {
        if (!isSpectating || matchEnded) return
        val rank = frozenPlayerRank ?: (snakes.count { it.alive } + 1)
        concludeMatch(
            victory = false,
            reason = localEliminationReason ?: "Finished #$rank in Battle Royale",
        )
    }

    /**
     * Respawns the local player inside an ongoing Bluetooth multiplayer match,
     * resetting ONLY this player to ZERO score, ZERO kills, and original starting size (5.0f mass).
     * Leaves all other players, AI snakes, and Boss snakes completely untouched.
     */
    @Synchronized
    fun respawnLocalPlayerPreservingProgress(): Triple<Float, Float, Float>? {
        val allowed = gameMode == GameMode.BLUETOOTH_MULTIPLAYER || (gameMode.isMultiplayer && isTrueEndless)
        if (!allowed || matchEnded || isShowcaseMode) return null
        val player = snakes.firstOrNull { it.id == playerId && it.isPlayer } ?: return null
        if (player.alive && !isSpectating) return null

        val maxSpawnR = (effectiveArenaRadius - 10f).coerceAtLeast(14f)
        val (rx, rz) = findSafeSpawnSpot(minRadius = 8f, maxRadius = maxSpawnR)
        val rAng = Math3D.directionToAngle(-rx, -rz)
        eliminatedUids.remove(player.uid)
        deathLootSpawnedUids.remove(player.uid)
        player.resetAt(rx, rz, rAng, 5.0f)
        player.score = 0
        frozenPlayerRank = null
        localEliminationReason = null
        isSpectating = false
        spectatedSnakeUid = null
        steerAngleInput = null
        boostInputHeld = false
        killFeedText = "${player.name.uppercase()} RESPAWNED!"
        killFeedTimer = 1.8f
        return Triple(rx, rz, rAng)
    }

    /**
     * Applies an explicit remote Bluetooth/multiplayer respawn packet (RSP).
     * Always resets ONLY the respawning remote player to ZERO score and original starting size (5.0f mass).
     * Never triggered by stale state sync packets, ensuring eliminated snakes do not ghost-revive.
     */
    @Synchronized
    fun applyRemotePlayerRespawn(
        uid: String,
        x: Float,
        z: Float,
        angle: Float,
        score: Int,
        length: Int,
        kills: Int,
        mass: Float,
    ): Boolean {
        val allowed = gameMode == GameMode.BLUETOOTH_MULTIPLAYER || (gameMode.isMultiplayer && isTrueEndless)
        if (!allowed || isShowcaseMode) return false
        val snake = snakes.firstOrNull { it.uid == uid && !it.isPlayer } ?: return false
        eliminatedUids.remove(uid)
        deathLootSpawnedUids.remove(uid)
        snake.resetAt(x, z, angle, 5.0f)
        snake.score = 0
        snake.kills = 0
        killFeedText = "${snake.name.uppercase()} RESPAWNED!"
        killFeedTimer = 1.8f
        return true
    }

    private fun checkMatchEndConditions() {
        if (isShowcaseMode || matchEnded) return
        val player = snakes.firstOrNull { it.id == playerId } ?: return

        val dur = if (isTrueEndless) null else gameMode.durationSeconds
        if (dur != null && matchElapsedSec >= dur) {
            val ranked = snakes.sortedByDescending { it.score }
            val playerRank = frozenPlayerRank ?: (ranked.indexOfFirst { it.id == player.id } + 1)
            val won = playerRank == 1 && player.alive
            concludeMatch(
                victory = won,
                reason = if (won) "Time expired — You dominated the arena at #1!" else "Time expired — Finished #$playerRank",
            )
            return
        }

        if (isTrueEndless) {
            // True Endless modes (Solo, Bluetooth, Private Room) have no time limit and never auto-end
            return
        }

        if (gameMode == GameMode.ARENA_BATTLE) {
            val aliveNonPlayer = snakes.count { !it.isPlayer && it.alive }
            if (aliveNonPlayer == 0 && player.alive) {
                concludeMatch(victory = true, reason = "All rival snakes eliminated — Arena Champion!")
            }
        } else if (gameMode.isMultiplayer && snakes.size >= 2) {
            val aliveSnakes = snakes.filter { it.alive }
            if (aliveSnakes.size <= 1) {
                val survivor = aliveSnakes.firstOrNull()
                if (survivor != null && survivor.id == player.id) {
                    concludeMatch(victory = true, reason = "Last snake standing — Battle Royale Champion!")
                } else {
                    val winName = survivor?.name ?: "Arena Champion"
                    concludeMatch(victory = false, reason = "$winName is the last snake standing!")
                }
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
        isSpectating = false
        val player = snakes.firstOrNull { it.id == playerId }
        val ranked = snakes.sortedByDescending { it.score }
        val computedRank = if (player != null) (ranked.indexOfFirst { it.id == player.id } + 1).coerceAtLeast(1) else 1
        val rank = if (victory) 1 else (frozenPlayerRank ?: computedRank).coerceIn(1, max(1, snakes.size))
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

    private fun maintainFoodSupply(activeRingRadius: Float = arenaRadius) {
        val targetFoods = (activeRingRadius * 2.25f).toInt().coerceIn(115, 290)
        val isTimeChallenge = gameMode == GameMode.TIME_CHALLENGE
        var attempts = 0
        val maxAttempts = targetFoods * 6
        while (foods.size < targetFoods && attempts < maxAttempts) {
            attempts++
            val roll = Random.nextFloat()
            val type = when {
                roll < (if (isTimeChallenge) 0.05f else 0.03f) -> FoodType.GOLDEN_FRUIT
                roll < (if (isTimeChallenge) 0.10f else 0.06f) -> FoodType.GOLD_COIN
                roll < (if (isTimeChallenge) 0.15f else 0.10f) -> FoodType.SUSHI
                roll < (if (isTimeChallenge) 0.20f else 0.14f) -> FoodType.CUPCAKE
                roll < (if (isTimeChallenge) 0.25f else 0.18f) -> FoodType.ENERGY_ORB
                roll < 0.31f -> FoodType.BURGER
                roll < 0.37f -> FoodType.PIZZA
                roll < 0.43f -> FoodType.DONUT
                roll < 0.49f -> FoodType.ICE_CREAM
                roll < 0.55f -> FoodType.WATERMELON
                roll < 0.61f -> FoodType.FRIES
                roll < 0.67f -> FoodType.CINNAMON_ROLL
                roll < 0.73f -> FoodType.DRAGONFRUIT
                roll < 0.79f -> FoodType.STRAWBERRY
                roll < 0.85f -> FoodType.ORANGE
                roll < 0.90f -> FoodType.APPLE
                roll < 0.95f -> FoodType.BANANA
                else -> FoodType.GRAPES
            }
            val ang = Random.nextFloat() * Math3D.TWO_PI
            val r = kotlin.math.sqrt(Random.nextFloat()) * (activeRingRadius - 3.5f).coerceAtLeast(10f)
            val fx = cos(ang) * r
            val fz = sin(ang) * r
            if (!isInsideObstacle(fx, fz, 1.3f)) {
                foods.add(obtainFood(type, fx, fz))
            }
        }
    }

    private fun emitFoodParticles(food: FoodEntity) {
        val count = if (food.type.isRare || food.isDeathLoot) 8 else 4
        repeat(count) {
            val a = Random.nextFloat() * Math3D.TWO_PI
            val spd = 2f + Random.nextFloat() * 4.5f
            spawnParticle(
                x = food.x, y = 0.6f, z = food.z,
                vx = cos(a) * spd, vy = 1.6f + Random.nextFloat() * 3.0f, vz = sin(a) * spd,
                maxLife = 0.38f,
                size = if (food.type.isRare) 0.17f else 0.12f,
                r = food.type.primaryRgb[0], g = food.type.primaryRgb[1], b = food.type.primaryRgb[2],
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
                val lastIdx = particles.lastIndex
                if (i != lastIdx) {
                    particles[i] = particles[lastIdx]
                }
                particles.removeAt(lastIdx)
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
        var aliveCount = 0
        for (i in snakes.indices) {
            val s = snakes[i]
            if (s.alive) aliveCount++
            if (s.alive || s.id == playerId) rankedBuffer.add(s)
        }
        rankedBuffer.sortByDescending { it.score }
        val computedRank = if (player != null) (rankedBuffer.indexOfFirst { it.id == player.id } + 1).coerceAtLeast(1) else 1
        val playerRank = frozenPlayerRank ?: computedRank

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
                    isBoss = it.isBoss,
                )
            )
        }

        val dots = ArrayList<MinimapDot>(snakes.size + currentObstacles.size + 12)
        for (i in currentObstacles.indices) {
            val obs = currentObstacles[i]
            dots.add(
                MinimapDot(
                    normX = (obs.x / arenaRadius).coerceIn(-1f, 1f),
                    normZ = (obs.z / arenaRadius).coerceIn(-1f, 1f),
                    isPlayer = false,
                    isRareFood = false,
                    colorArgb = 0xFF64748B,
                    isObstacle = true,
                )
            )
        }
        for (i in snakes.indices) {
            val s = snakes[i]
            if (!s.alive) continue
            val isSpectated = isSpectating && s.uid == spectatedSnakeUid
            dots.add(
                MinimapDot(
                    normX = (s.headX / arenaRadius).coerceIn(-1f, 1f),
                    normZ = (s.headZ / arenaRadius).coerceIn(-1f, 1f),
                    isPlayer = s.id == playerId || isSpectated,
                    isRareFood = s.isBoss,
                    colorArgb = when {
                        s.isBoss -> 0xFFFF2E4C
                        s.id == playerId -> 0xFF00E5A3
                        isSpectated -> 0xFF00D4FF
                        else -> 0xFFFF4D6D
                    },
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

        val spectatedSnake = if (isSpectating) {
            snakes.firstOrNull { it.uid == spectatedSnakeUid && it.alive } ?: snakes.firstOrNull { it.alive }
        } else null

        val bossSnake = snakes.firstOrNull { it.isBoss }
        val bossRank = if (bossSnake != null) {
            (rankedBuffer.indexOfFirst { it.id == bossSnake.id } + 1).coerceAtLeast(1)
        } else 0
        val bossSlayerSnake = bossSlayerUid?.let { uid -> snakes.firstOrNull { it.uid == uid } }
        val bossSlayerAlive = bossSlayerSnake?.alive == true
        val computedBossDist = if (!isShowcaseMode && player != null && player.alive && bossSnake != null && bossSnake.alive) {
            Math3D.dist(player.headX - bossSnake.headX, player.headZ - bossSnake.headZ)
        } else {
            Float.MAX_VALUE
        }
        nearestBossDist = computedBossDist

        val skillSlots = if (!isShowcaseMode && player != null) {
            SkillCatalog.equippableSkills.mapNotNull { skill ->
                val level = playerSkillLevels[skill] ?: 0
                if (level <= 0) {
                    null
                } else {
                    val stats = SkillCatalog.statsFor(skill, level)
                    val isActive = player.activeSkillId == skill.id && player.activeSkillTimer > 0f
                    SkillHudSlot(
                        skill = skill,
                        level = level,
                        isActive = isActive,
                        activeRemainingSec = if (isActive) player.activeSkillTimer else 0f,
                        activeDurationSec = stats.durationSec,
                        cooldownRemainingSec = player.skillCooldowns[skill.ordinal],
                        cooldownTotalSec = stats.cooldownSec,
                    )
                }
            }
        } else {
            emptyList()
        }

        val activeSkill = SkillType.fromId(
            if ((player?.activeSkillTimer ?: 0f) > 0f) player?.activeSkillId.orEmpty() else ""
        )
        val activeDuration = if (activeSkill != null) {
            val lvl = (playerSkillLevels[activeSkill] ?: 1).coerceIn(1, SkillCatalog.MAX_LEVEL)
            SkillCatalog.statsFor(activeSkill, lvl).durationSec
        } else 0f
        val heldSkill = player?.heldSkill
        val heldLevel = if (heldSkill != null) (playerSkillLevels[heldSkill] ?: 1).coerceIn(1, SkillCatalog.MAX_LEVEL) else 1
        val cdTargetSkill = heldSkill ?: activeSkill
        val cdRem = if (player != null && cdTargetSkill != null) player.skillCooldowns[cdTargetSkill.ordinal] else 0f
        val cdTotal = if (cdTargetSkill != null) {
            val lvl = (playerSkillLevels[cdTargetSkill] ?: 1).coerceIn(1, SkillCatalog.MAX_LEVEL)
            SkillCatalog.statsFor(cdTargetSkill, lvl).cooldownSec
        } else 0f

        val dur = if (isTrueEndless) null else gameMode.durationSeconds
        val remaining = dur?.let { (it - matchElapsedSec.toInt()).coerceAtLeast(0) }

        return ArenaHudSnapshot(
            score = player?.score ?: 0,
            length = player?.displayLength ?: 10,
            maxLength = maxPlayerLength,
            coinsCollected = player?.coinsCollected ?: 0,
            kills = player?.kills ?: 0,
            playerRank = playerRank,
            totalSnakes = max(1, aliveCount),
            aliveCount = aliveCount,
            totalContenders = max(1, snakes.size),
            leaderboard = topEntries,
            minimapDots = dots,
            boostFraction = if (player != null) (player.boostEnergy / 100f).coerceIn(0f, 1f) else 0f,
            isBoosting = player?.boosting == true,
            nearWallDanger = false,
            elapsedSeconds = matchElapsedSec.toInt(),
            remainingSeconds = remaining,
            matchResult = lastEndResult,
            playerPosX = player?.headX ?: 0f,
            playerPosZ = player?.headZ ?: 0f,
            playerAngle = player?.angle ?: 0f,
            playerAlive = player?.alive ?: false,
            killFeedText = killFeedText,
            isSpectating = isSpectating,
            spectatedName = spectatedSnake?.name,
            spectatedScore = spectatedSnake?.score ?: 0,
            spectatedLength = spectatedSnake?.displayLength ?: 10,
            spectatedIsHuman = spectatedSnake?.isHumanOpponent == true,
            bossName = bossSnake?.name,
            bossSkinId = bossSnake?.skinId,
            bossAlive = bossSnake?.alive == true,
            bossScore = bossSnake?.score ?: 0,
            bossRank = bossRank,
            bossScreenNormX = bossScreenNormX,
            bossScreenNormY = bossScreenNormY,
            bossOnScreen = (bossSnake?.alive == true || bossSlayerAlive) && bossOnScreen,
            bossSlayerUid = bossSlayerUid,
            bossSlayerAlive = bossSlayerAlive,
            bossBadgeIsSlayer = bossBadgeIsSlayer,
            bossDefeatedName = lastDefeatedBossName,
            bossDefeatedBannerText = bossDefeatedBannerText,
            bossDefeatedLabelActive = bossDefeatedLabelActive,
            bossOwnerUid = bossSnake?.uid,
            nearestBossDist = computedBossDist,
            effectiveArenaRadius = effectiveArenaRadius,
            activeSkillId = activeSkill?.id.orEmpty(),
            activeSkillRemainingSec = player?.activeSkillTimer ?: 0f,
            activeSkillDurationSec = activeDuration,
            heldSkill = heldSkill,
            heldSkillLevel = heldLevel,
            skillCooldownRemainingSec = cdRem,
            skillCooldownTotalSec = cdTotal,
            lastPickupClaimToken = localPickupClaimToken,
            playerSkills = skillSlots,
            isEndlessMode = isTrueEndless,
            scorePopupText = if (scorePopupTimer > 0f && scorePopupAccum > 0 && scorePopupOnScreen) "+$scorePopupAccum" else null,
            scorePopupScreenNormX = scorePopupScreenNormX,
            scorePopupScreenNormY = scorePopupScreenNormY,
            scorePopupAlpha = if (scorePopupTimer > 0f) (scorePopupTimer / SCORE_POPUP_DURATION_SEC).coerceIn(0f, 1f) else 0f,
        )
    }

    @Synchronized
    fun writeCameraTarget(out: FloatArray) {
        val target = when {
            isShowcaseMode -> snakes.firstOrNull { it.alive }
            isSpectating -> snakes.firstOrNull { it.uid == spectatedSnakeUid && it.alive } ?: snakes.firstOrNull { it.alive }
            else -> snakes.firstOrNull { it.id == playerId } ?: snakes.firstOrNull { it.alive }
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

    companion object {
        const val BOSS_UID = "ai_boss"
        const val PICKUP_POOL_SIZE = 7
        const val FIXED_DT = 1f / 60f
        const val MAX_SUBSTEPS_PER_FRAME = 6
        const val MIN_DEATH_LOOT_SCALE = 0.72f
        const val MAX_DEATH_LOOT_SCALE = 1.85f
        private const val SCORE_POPUP_DURATION_SEC = 0.85f
        val DEATH_LOOT_FOODS: List<FoodType> = listOf(
            FoodType.BURGER,
            FoodType.PIZZA,
            FoodType.DONUT,
            FoodType.ICE_CREAM,
            FoodType.WATERMELON,
            FoodType.SUSHI,
            FoodType.FRIES,
            FoodType.CINNAMON_ROLL,
            FoodType.DRAGONFRUIT,
            FoodType.CUPCAKE,
            FoodType.STRAWBERRY,
            FoodType.ORANGE,
            FoodType.GRAPES,
            FoodType.BANANA,
            FoodType.APPLE,
        )
        val BOSS_SKILL_ROTATION: List<SkillType> = listOf(
            SkillType.SPEED,
            SkillType.SHIELD,
            SkillType.FAT,
            SkillType.MAGNET,
        )
        val BOSS_SKIN_IDS: List<String>
            get() = CosmeticCatalog.legendarySkins.map { it.id }

        /**
         * Dynamically calculates proportional loot item scale from the dead snake's actual
         * mass, display length, body radius, and Boss status. Strictly clamped to readable,
         * non-overlapping bounds ([MIN_DEATH_LOOT_SCALE]..[MAX_DEATH_LOOT_SCALE]).
         */
        fun computeDeathLootScale(
            mass: Float,
            displayLength: Int,
            bodyRadius: Float,
            isBoss: Boolean,
        ): Float {
            val massNorm = ((mass - 5f) / 70f).coerceIn(0f, 1f)
            val lenNorm = ((displayLength - 20f) / 150f).coerceIn(0f, 1f)
            val radNorm = ((bodyRadius - 0.56f) / 0.80f).coerceIn(0f, 1f)
            val combined = massNorm * 0.45f + lenNorm * 0.30f + radNorm * 0.25f
            val bossBonus = if (isBoss) 0.28f else 0f
            return (MIN_DEATH_LOOT_SCALE + combined * 0.98f + bossBonus)
                .coerceIn(MIN_DEATH_LOOT_SCALE, MAX_DEATH_LOOT_SCALE)
        }
    }
}
