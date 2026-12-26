package com.example.model

enum class GameMode(
    val id: String,
    val title: String,
    val subtitle: String,
    val durationSeconds: Int? = null,
    val isMultiplayer: Boolean = false,
) {
    CLASSIC_SURVIVAL(
        id = "classic_survival",
        title = "Classic Survival",
        subtitle = "Grow massive, outmaneuver AI rivals, and claim #1",
    ),
    ARENA_BATTLE(
        id = "arena_battle",
        title = "Arena Battle",
        subtitle = "Eliminate contenders — biggest survivor wins the crown",
        durationSeconds = 120,
    ),
    TIME_CHALLENGE(
        id = "time_challenge",
        title = "Time Challenge",
        subtitle = "2-minute frenzy: rack up maximum points before time expires",
        durationSeconds = 120,
    ),
    ENDLESS(
        id = "endless",
        title = "Endless Mode",
        subtitle = "Survive escalating AI speed & aggression waves",
    ),
    MULTIPLAYER_BATTLE(
        id = "multiplayer_battle",
        title = "Online Match",
        subtitle = "20-snake online Battle Royale against live players",
        durationSeconds = 180,
        isMultiplayer = true,
    ),
    PRIVATE_ROOM(
        id = "private_room",
        title = "Private Room",
        subtitle = "Create or join a private Battle Royale room with a code",
        durationSeconds = 180,
        isMultiplayer = true,
    ),
    BLUETOOTH_MULTIPLAYER(
        id = "bluetooth_multiplayer",
        title = "Bluetooth Arena",
        subtitle = "Offline nearby multiplayer & Battle Royale over Bluetooth",
        durationSeconds = 180,
        isMultiplayer = true,
    );

    companion object {
        fun fromId(id: String): GameMode = entries.firstOrNull { it.id == id } ?: CLASSIC_SURVIVAL
    }
}

data class ArenaObstacle(
    val x: Float,
    val z: Float,
    val radius: Float,
    val height: Float,
)

enum class ArenaTheme(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val floorPrimaryRgb: FloatArray,
    val floorSecondaryRgb: FloatArray,
    val gridLineRgb: FloatArray,
    val borderGlowRgb: FloatArray,
    val bgClearRgb: FloatArray,
    val ambientRgb: FloatArray,
    val lightRgb: FloatArray,
    val accentHex: Long,
) {
    CLASSIC_DARK(
        id = "classic_dark",
        displayName = "Classic Dark",
        subtitle = "Obsidian slate tiles with cyber floor pads",
        floorPrimaryRgb = floatArrayOf(0.08f, 0.11f, 0.16f),
        floorSecondaryRgb = floatArrayOf(0.11f, 0.15f, 0.22f),
        gridLineRgb = floatArrayOf(0.18f, 0.28f, 0.42f),
        borderGlowRgb = floatArrayOf(0.0f, 0.88f, 0.65f),
        bgClearRgb = floatArrayOf(0.03f, 0.05f, 0.09f),
        ambientRgb = floatArrayOf(0.34f, 0.38f, 0.46f),
        lightRgb = floatArrayOf(1.0f, 0.98f, 0.95f),
        accentHex = 0xFF00E5A3,
    ),
    NEON(
        id = "neon",
        displayName = "Neon Cyber",
        subtitle = "Electric synthgrid with glowing circuit pads",
        floorPrimaryRgb = floatArrayOf(0.05f, 0.04f, 0.12f),
        floorSecondaryRgb = floatArrayOf(0.08f, 0.06f, 0.19f),
        gridLineRgb = floatArrayOf(0.0f, 0.85f, 1.0f),
        borderGlowRgb = floatArrayOf(1.0f, 0.15f, 0.72f),
        bgClearRgb = floatArrayOf(0.02f, 0.02f, 0.07f),
        ambientRgb = floatArrayOf(0.30f, 0.34f, 0.52f),
        lightRgb = floatArrayOf(0.85f, 0.95f, 1.0f),
        accentHex = 0xFF00D4FF,
    ),
    JUNGLE(
        id = "jungle",
        displayName = "Jungle Ruins",
        subtitle = "Mossy temple stone, boulders & canopy light",
        floorPrimaryRgb = floatArrayOf(0.09f, 0.20f, 0.12f),
        floorSecondaryRgb = floatArrayOf(0.13f, 0.25f, 0.15f),
        gridLineRgb = floatArrayOf(0.24f, 0.42f, 0.22f),
        borderGlowRgb = floatArrayOf(0.45f, 0.95f, 0.28f),
        bgClearRgb = floatArrayOf(0.04f, 0.10f, 0.06f),
        ambientRgb = floatArrayOf(0.36f, 0.42f, 0.30f),
        lightRgb = floatArrayOf(1.0f, 0.94f, 0.78f),
        accentHex = 0xFF6EE755,
    ),
    GOLDEN(
        id = "golden",
        displayName = "Golden Palace",
        subtitle = "Royal marble, gilded floor dais & sun crests",
        floorPrimaryRgb = floatArrayOf(0.16f, 0.13f, 0.09f),
        floorSecondaryRgb = floatArrayOf(0.22f, 0.18f, 0.11f),
        gridLineRgb = floatArrayOf(0.85f, 0.68f, 0.24f),
        borderGlowRgb = floatArrayOf(1.0f, 0.80f, 0.22f),
        bgClearRgb = floatArrayOf(0.08f, 0.06f, 0.04f),
        ambientRgb = floatArrayOf(0.42f, 0.36f, 0.24f),
        lightRgb = floatArrayOf(1.0f, 0.92f, 0.72f),
        accentHex = 0xFFFFC845,
    ),
    SPACE(
        id = "space",
        displayName = "Cosmic Void",
        subtitle = "Deep starfield expanse under astral glow",
        floorPrimaryRgb = floatArrayOf(0.06f, 0.07f, 0.15f),
        floorSecondaryRgb = floatArrayOf(0.10f, 0.09f, 0.22f),
        gridLineRgb = floatArrayOf(0.55f, 0.38f, 0.96f),
        borderGlowRgb = floatArrayOf(0.62f, 0.42f, 1.0f),
        bgClearRgb = floatArrayOf(0.02f, 0.02f, 0.06f),
        ambientRgb = floatArrayOf(0.32f, 0.30f, 0.48f),
        lightRgb = floatArrayOf(0.90f, 0.88f, 1.0f),
        accentHex = 0xFFA855F7,
    ),
    ARCTIC(
        id = "arctic",
        displayName = "Frostbite Citadel",
        subtitle = "Crystal glacier tiles with crisp arctic light",
        floorPrimaryRgb = floatArrayOf(0.07f, 0.14f, 0.22f),
        floorSecondaryRgb = floatArrayOf(0.11f, 0.20f, 0.30f),
        gridLineRgb = floatArrayOf(0.42f, 0.86f, 1.00f),
        borderGlowRgb = floatArrayOf(0.35f, 0.92f, 1.00f),
        bgClearRgb = floatArrayOf(0.03f, 0.08f, 0.14f),
        ambientRgb = floatArrayOf(0.38f, 0.46f, 0.56f),
        lightRgb = floatArrayOf(0.92f, 0.98f, 1.0f),
        accentHex = 0xFF38BDF8,
    );

    // All stages are kept completely clear of poles, deadly circular rings, and ground obstacles
    fun obstaclesForRadius(arenaRadius: Float): List<ArenaObstacle> = emptyList()

    companion object {
        fun fromId(id: String): ArenaTheme = entries.firstOrNull { it.id == id } ?: CLASSIC_DARK
    }
}

enum class SkillType(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val unlockCost: Int,
    val accentHex: Long,
    val accentRgb: FloatArray,
) {
    MAGNET(
        id = "magnet",
        displayName = "Vacuum Magnet",
        shortLabel = "Magnet",
        description = "Pulls nearby food, coins, and orbs directly to your fangs.",
        unlockCost = 100,
        accentHex = 0xFFFFC845,
        accentRgb = floatArrayOf(1.00f, 0.78f, 0.24f),
    ),
    GHOST(
        id = "ghost",
        displayName = "Phase Ghost",
        shortLabel = "Ghost",
        description = "Turn spectral and glide harmlessly right through rival snakes.",
        unlockCost = 160,
        accentHex = 0xFF38BDF8,
        accentRgb = floatArrayOf(0.24f, 0.78f, 1.00f),
    ),
    SHIELD(
        id = "shield",
        displayName = "Aegis Shield",
        shortLabel = "Shield",
        description = "Projects an energy barrier that absorbs 1 fatal impact.",
        unlockCost = 140,
        accentHex = 0xFF00E5A3,
        accentRgb = floatArrayOf(0.05f, 0.94f, 0.66f),
    ),
    FAT(
        id = "fat",
        displayName = "Titan Swell",
        shortLabel = "Titan",
        description = "Expands body width and bite reach to block and dominate paths.",
        unlockCost = 120,
        accentHex = 0xFFFF6B35,
        accentRgb = floatArrayOf(1.00f, 0.44f, 0.18f),
    ),
    SPEED(
        id = "speed",
        displayName = "Hyper Surge",
        shortLabel = "Surge",
        description = "Triggers turbo sprint velocity without draining your length.",
        unlockCost = 110,
        accentHex = 0xFFD946EF,
        accentRgb = floatArrayOf(0.92f, 0.28f, 0.96f),
    ),
    HEALING(
        id = "healing",
        displayName = "Vital Heal",
        shortLabel = "Heal",
        description = "Restores energy, boosts length, and grants brief regeneration.",
        unlockCost = 130,
        accentHex = 0xFF4ADE80,
        accentRgb = floatArrayOf(0.28f, 0.90f, 0.48f),
    ),
    SCORE_5X(
        id = "score_5x",
        displayName = "5X Score Boost",
        shortLabel = "5X",
        description = "Multiplies all food, loot, coin, and elimination points by 5x.",
        unlockCost = 150,
        accentHex = 0xFFFFB300,
        accentRgb = floatArrayOf(1.00f, 0.72f, 0.08f),
    ),
    MYSTERY(
        id = "mystery",
        displayName = "Mystery Box",
        shortLabel = "Mystery",
        description = "Pickup grants one random active skill immediately into your slot.",
        unlockCost = 0,
        accentHex = 0xFFFDE047,
        accentRgb = floatArrayOf(1.00f, 0.88f, 0.26f),
    );

    val isGrantable: Boolean
        get() = this != MYSTERY

    companion object {
        fun fromId(id: String): SkillType? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

data class SkillLevelStats(
    val level: Int,
    val durationSec: Float,
    val cooldownSec: Float,
    val powerMultiplier: Float,
    val powerMetricLabel: String,
    val powerValueText: String,
)

object SkillCatalog {
    const val MAX_LEVEL = 5

    val equippableSkills: List<SkillType>
        get() = SkillType.entries.filter { it.isGrantable }

    fun statsFor(skill: SkillType, level: Int): SkillLevelStats {
        val lvl = level.coerceIn(1, MAX_LEVEL)
        val duration = when (skill) {
            SkillType.MAGNET -> 6.0f + (lvl - 1) * 1.2f
            SkillType.GHOST -> 4.0f + (lvl - 1) * 0.85f
            SkillType.SHIELD -> 6.5f + (lvl - 1) * 1.35f
            SkillType.FAT -> 5.5f + (lvl - 1) * 1.1f
            SkillType.SPEED -> 4.5f + (lvl - 1) * 1.0f
            SkillType.HEALING -> 5.2f + (lvl - 1) * 1.0f
            SkillType.SCORE_5X -> 8.5f + (lvl - 1) * 1.2f
            SkillType.MYSTERY -> 0f
        }
        val cooldown = when (skill) {
            SkillType.MAGNET -> 16f - (lvl - 1) * 1.2f
            SkillType.GHOST -> 22f - (lvl - 1) * 1.5f
            SkillType.SHIELD -> 21f - (lvl - 1) * 1.5f
            SkillType.FAT -> 18f - (lvl - 1) * 1.2f
            SkillType.SPEED -> 15f - (lvl - 1) * 1.1f
            SkillType.HEALING -> 18f - (lvl - 1) * 1.2f
            SkillType.SCORE_5X -> 20f - (lvl - 1) * 1.4f
            SkillType.MYSTERY -> 0f
        }
        val mult = when (skill) {
            SkillType.MAGNET -> 6.5f + (lvl - 1) * 2.2f
            SkillType.GHOST -> 1.05f + (lvl - 1) * 0.05f
            SkillType.SHIELD -> 1.0f + (lvl - 1) * 0.15f
            SkillType.FAT -> 1.38f + (lvl - 1) * 0.10f
            SkillType.SPEED -> 1.28f + (lvl - 1) * 0.06f
            SkillType.HEALING -> 3.0f + (lvl - 1) * 0.9f
            SkillType.SCORE_5X -> 5.0f
            SkillType.MYSTERY -> 1f
        }
        val (label, valueText) = when (skill) {
            SkillType.MAGNET -> "Pull Range" to "${String.format(java.util.Locale.US, "%.1f", mult)}m"
            SkillType.GHOST -> "Phase Glide" to "+${((mult - 1f) * 100f).toInt()}% Spd"
            SkillType.SHIELD -> "Repel Force" to "${(mult * 100f).toInt()}%"
            SkillType.FAT -> "Body Scale" to "${String.format(java.util.Locale.US, "%.2f", mult)}x"
            SkillType.SPEED -> "Surge Speed" to "+${((mult - 1f) * 100f).toInt()}%"
            SkillType.HEALING -> "Mass Restore" to "+${String.format(java.util.Locale.US, "%.1f", mult)}x"
            SkillType.SCORE_5X -> "Score Multi" to "${mult.toInt()}X"
            SkillType.MYSTERY -> "Random Skill" to "100%"
        }
        return SkillLevelStats(
            level = lvl,
            durationSec = duration,
            cooldownSec = cooldown,
            powerMultiplier = mult,
            powerMetricLabel = label,
            powerValueText = valueText,
        )
    }

    fun upgradeCostCoins(skill: SkillType, currentLevel: Int): Int? {
        if (currentLevel >= MAX_LEVEL) return null
        if (currentLevel <= 0) return skill.unlockCost
        return skill.unlockCost + currentLevel * 90
    }

    fun serializeLevels(levels: Map<SkillType, Int>): String =
        levels.entries
            .filter { it.value > 0 }
            .sortedBy { it.key.ordinal }
            .joinToString(",") { "${it.key.id}:${it.value.coerceIn(1, MAX_LEVEL)}" }

    fun parseLevels(csv: String): Map<SkillType, Int> {
        if (csv.isBlank()) return emptyMap()
        val result = mutableMapOf<SkillType, Int>()
        csv.split(',').forEach { entry ->
            val parts = entry.split(':')
            if (parts.size == 2) {
                val skill = SkillType.fromId(parts[0].trim())
                val lvl = parts[1].trim().toIntOrNull()
                if (skill != null && lvl != null && lvl > 0) {
                    result[skill] = lvl.coerceIn(1, MAX_LEVEL)
                }
            }
        }
        return result
    }
}

enum class AiDifficulty(
    val id: String,
    val displayName: String,
    val lookaheadDist: Float,
    val turnMultiplier: Float,
    val aggression: Float,
    val boostChance: Float,
) {
    BEGINNER("beginner", "Beginner", 4.5f, 0.78f, 0.15f, 0.08f),
    NORMAL("normal", "Normal", 7.0f, 0.95f, 0.40f, 0.22f),
    ADVANCED("advanced", "Advanced", 9.8f, 1.08f, 0.72f, 0.45f),
    EXPERT("expert", "Expert", 13.0f, 1.20f, 0.95f, 0.70f);

    companion object {
        fun fromId(id: String): AiDifficulty = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class GraphicsQuality(val id: String, val displayName: String, val sphereStacks: Int, val maxParticles: Int, val shadowsEnabled: Boolean) {
    LOW("low", "Low", 8, 90, false),
    MEDIUM("medium", "Medium", 12, 180, true),
    HIGH("high", "High", 16, 320, true);

    companion object {
        fun fromId(id: String): GraphicsQuality = entries.firstOrNull { it.id == id } ?: HIGH
    }
}

enum class FoodType(
    val points: Int,
    val massGain: Float,
    val coinReward: Int,
    val radius: Float,
    val primaryRgb: FloatArray,
    val secondaryRgb: FloatArray,
    val isRare: Boolean = false,
) {
    APPLE(15, 0.75f, 0, 0.48f, floatArrayOf(0.94f, 0.16f, 0.20f), floatArrayOf(0.22f, 0.78f, 0.26f)),
    BANANA(20, 0.90f, 0, 0.52f, floatArrayOf(1.00f, 0.86f, 0.16f), floatArrayOf(0.45f, 0.30f, 0.10f)),
    STRAWBERRY(25, 1.05f, 0, 0.48f, floatArrayOf(0.96f, 0.12f, 0.26f), floatArrayOf(0.20f, 0.80f, 0.28f)),
    ORANGE(22, 0.95f, 0, 0.50f, floatArrayOf(1.00f, 0.52f, 0.08f), floatArrayOf(0.24f, 0.76f, 0.22f)),
    GRAPES(30, 1.25f, 0, 0.52f, floatArrayOf(0.60f, 0.22f, 0.90f), floatArrayOf(0.30f, 0.76f, 0.24f)),
    FRIES(32, 1.15f, 1, 0.52f, floatArrayOf(1.00f, 0.82f, 0.18f), floatArrayOf(0.90f, 0.14f, 0.16f)),
    CINNAMON_ROLL(34, 1.20f, 1, 0.54f, floatArrayOf(0.84f, 0.54f, 0.22f), floatArrayOf(0.98f, 0.92f, 0.76f)),
    DRAGONFRUIT(36, 1.30f, 1, 0.52f, floatArrayOf(0.96f, 0.14f, 0.44f), floatArrayOf(0.24f, 0.82f, 0.28f)),
    CUPCAKE(42, 1.40f, 1, 0.54f, floatArrayOf(0.98f, 0.96f, 0.92f), floatArrayOf(0.44f, 0.24f, 0.12f), isRare = true),
    BURGER(40, 1.38f, 1, 0.56f, floatArrayOf(0.88f, 0.56f, 0.20f), floatArrayOf(0.40f, 0.20f, 0.10f)),
    DONUT(36, 1.28f, 1, 0.54f, floatArrayOf(1.00f, 0.36f, 0.68f), floatArrayOf(0.90f, 0.62f, 0.28f)),
    PIZZA(38, 1.32f, 1, 0.56f, floatArrayOf(1.00f, 0.78f, 0.22f), floatArrayOf(0.88f, 0.18f, 0.14f)),
    WATERMELON(32, 1.22f, 0, 0.54f, floatArrayOf(0.98f, 0.22f, 0.32f), floatArrayOf(0.14f, 0.66f, 0.26f)),
    SUSHI(44, 1.42f, 1, 0.52f, floatArrayOf(0.98f, 0.44f, 0.26f), floatArrayOf(0.96f, 0.96f, 0.94f), isRare = true),
    ICE_CREAM(38, 1.30f, 1, 0.54f, floatArrayOf(0.32f, 0.92f, 0.78f), floatArrayOf(0.90f, 0.64f, 0.30f)),
    GOLDEN_FRUIT(90, 2.50f, 5, 0.62f, floatArrayOf(1.00f, 0.82f, 0.18f), floatArrayOf(1.00f, 0.96f, 0.65f), isRare = true),
    ENERGY_ORB(45, 1.80f, 1, 0.46f, floatArrayOf(0.05f, 0.90f, 1.00f), floatArrayOf(0.85f, 0.25f, 1.00f), isRare = true),
    GOLD_COIN(35, 0.40f, 3, 0.50f, floatArrayOf(1.00f, 0.80f, 0.15f), floatArrayOf(1.00f, 0.95f, 0.55f), isRare = true),
    SNAKE_DROP(28, 1.35f, 1, 0.50f, floatArrayOf(0.20f, 0.95f, 0.75f), floatArrayOf(1.00f, 1.00f, 1.00f), isRare = false);
}

data class SnakeSkin(
    val id: String,
    val name: String,
    val category: String,
    val costCoins: Int,
    val primaryRgb: FloatArray,
    val secondaryRgb: FloatArray,
    val bellyRgb: FloatArray,
    val metallic: Float,
    val emissive: Float,
    val patternType: Int, // 0=scales..9=galaxy, 10=zamo, 11=lishu, 12=zaman, 13..22=new animal/mecha/express/unicorn skins
    val isLegendary: Boolean = false,
    val outlineRgb: FloatArray? = null,
)

data class EyeStyle(
    val id: String,
    val name: String,
    val costCoins: Int,
    val scleraRgb: FloatArray,
    val irisRgb: FloatArray,
    val glowStrength: Float,
)

data class HeadAccessory(
    val id: String,
    val name: String,
    val costCoins: Int,
    val rgb: FloatArray,
)

data class TrailStyle(
    val id: String,
    val name: String,
    val costCoins: Int,
    val rgb: FloatArray,
)

object CosmeticCatalog {
    val skins = listOf(
        SnakeSkin(
            id = "emerald_viper", name = "Emerald Viper", category = "Classic", costCoins = 0,
            primaryRgb = floatArrayOf(0.05f, 0.85f, 0.55f), secondaryRgb = floatArrayOf(0.04f, 0.45f, 0.35f),
            bellyRgb = floatArrayOf(0.65f, 0.96f, 0.80f), metallic = 0.25f, emissive = 0.08f, patternType = 0,
        ),
        SnakeSkin(
            id = "crimson_cobra", name = "Crimson Cobra", category = "Classic", costCoins = 80,
            primaryRgb = floatArrayOf(0.92f, 0.15f, 0.28f), secondaryRgb = floatArrayOf(0.28f, 0.05f, 0.12f),
            bellyRgb = floatArrayOf(0.98f, 0.72f, 0.58f), metallic = 0.30f, emissive = 0.10f, patternType = 1,
        ),
        SnakeSkin(
            id = "neon_cyber", name = "Neon Cyberpulse", category = "Neon", costCoins = 150,
            primaryRgb = floatArrayOf(0.0f, 0.90f, 1.0f), secondaryRgb = floatArrayOf(1.0f, 0.10f, 0.72f),
            bellyRgb = floatArrayOf(0.15f, 0.18f, 0.32f), metallic = 0.45f, emissive = 0.55f, patternType = 2,
        ),
        SnakeSkin(
            id = "hyper_neon", name = "Hyper Neon", category = "Neon", costCoins = 180,
            primaryRgb = floatArrayOf(0.12f, 1.00f, 0.42f), secondaryRgb = floatArrayOf(0.72f, 0.16f, 1.00f),
            bellyRgb = floatArrayOf(0.10f, 0.14f, 0.28f), metallic = 0.48f, emissive = 0.62f, patternType = 2,
        ),
        SnakeSkin(
            id = "arctic_chrome", name = "Arctic Chrome", category = "Metallic", costCoins = 220,
            primaryRgb = floatArrayOf(0.75f, 0.90f, 1.0f), secondaryRgb = floatArrayOf(0.32f, 0.58f, 0.85f),
            bellyRgb = floatArrayOf(0.92f, 0.97f, 1.0f), metallic = 0.92f, emissive = 0.12f, patternType = 0,
        ),
        SnakeSkin(
            id = "inferno_blaze", name = "Inferno Blaze", category = "Fire", costCoins = 260,
            primaryRgb = floatArrayOf(1.00f, 0.28f, 0.04f), secondaryRgb = floatArrayOf(1.00f, 0.84f, 0.16f),
            bellyRgb = floatArrayOf(0.24f, 0.06f, 0.04f), metallic = 0.42f, emissive = 0.68f, patternType = 4,
        ),
        SnakeSkin(
            id = "glacier_frost", name = "Glacier Frost", category = "Ice", costCoins = 280,
            primaryRgb = floatArrayOf(0.38f, 0.88f, 1.00f), secondaryRgb = floatArrayOf(0.88f, 0.97f, 1.00f),
            bellyRgb = floatArrayOf(0.16f, 0.36f, 0.68f), metallic = 0.88f, emissive = 0.32f, patternType = 5,
        ),
        SnakeSkin(
            id = "molten_magma", name = "Molten Magma", category = "Metallic", costCoins = 300,
            primaryRgb = floatArrayOf(0.16f, 0.12f, 0.14f), secondaryRgb = floatArrayOf(1.0f, 0.36f, 0.05f),
            bellyRgb = floatArrayOf(1.0f, 0.65f, 0.15f), metallic = 0.55f, emissive = 0.62f, patternType = 3,
        ),
        SnakeSkin(
            id = "eclipse_shadow", name = "Shadow Eclipse", category = "Shadow", costCoins = 340,
            primaryRgb = floatArrayOf(0.09f, 0.09f, 0.14f), secondaryRgb = floatArrayOf(0.58f, 0.12f, 0.92f),
            bellyRgb = floatArrayOf(0.20f, 0.14f, 0.32f), metallic = 0.72f, emissive = 0.34f, patternType = 6,
        ),
        SnakeSkin(
            id = "storm_volt", name = "Lightning Volt", category = "Lightning", costCoins = 380,
            primaryRgb = floatArrayOf(0.10f, 0.22f, 0.56f), secondaryRgb = floatArrayOf(0.55f, 0.95f, 1.00f),
            bellyRgb = floatArrayOf(0.06f, 0.10f, 0.24f), metallic = 0.66f, emissive = 0.66f, patternType = 7,
        ),
        SnakeSkin(
            id = "venom_toxic", name = "Toxic Acid", category = "Toxic", costCoins = 420,
            primaryRgb = floatArrayOf(0.14f, 0.20f, 0.12f), secondaryRgb = floatArrayOf(0.60f, 1.00f, 0.08f),
            bellyRgb = floatArrayOf(0.32f, 0.88f, 0.18f), metallic = 0.48f, emissive = 0.58f, patternType = 8,
        ),
        SnakeSkin(
            id = "royal_gold", name = "Imperial Gold", category = "Golden", costCoins = 450,
            primaryRgb = floatArrayOf(1.0f, 0.80f, 0.22f), secondaryRgb = floatArrayOf(0.68f, 0.44f, 0.08f),
            bellyRgb = floatArrayOf(1.0f, 0.94f, 0.68f), metallic = 0.96f, emissive = 0.18f, patternType = 1,
        ),
        SnakeSkin(
            id = "astral_galaxy", name = "Astral Galaxy", category = "Galaxy", costCoins = 550,
            primaryRgb = floatArrayOf(0.14f, 0.08f, 0.34f), secondaryRgb = floatArrayOf(0.95f, 0.36f, 0.92f),
            bellyRgb = floatArrayOf(0.28f, 0.82f, 1.00f), metallic = 0.74f, emissive = 0.62f, patternType = 9,
        ),
        SnakeSkin(
            id = "void_nebula", name = "Void Nebula", category = "Neon", costCoins = 600,
            primaryRgb = floatArrayOf(0.58f, 0.22f, 0.98f), secondaryRgb = floatArrayOf(0.05f, 0.92f, 0.82f),
            bellyRgb = floatArrayOf(0.12f, 0.08f, 0.25f), metallic = 0.65f, emissive = 0.58f, patternType = 3,
        ),
        SnakeSkin(
            id = "golden_panda", name = "Golden Panda", category = "Animals", costCoins = 240,
            primaryRgb = floatArrayOf(1.00f, 0.93f, 0.60f), secondaryRgb = floatArrayOf(0.98f, 0.64f, 0.14f),
            bellyRgb = floatArrayOf(1.00f, 0.98f, 0.86f), metallic = 0.12f, emissive = 0.14f, patternType = 13,
        ),
        SnakeSkin(
            id = "arctic_fox", name = "Arctic Fox", category = "Animals", costCoins = 260,
            primaryRgb = floatArrayOf(0.96f, 0.97f, 1.00f), secondaryRgb = floatArrayOf(0.92f, 0.18f, 0.26f),
            bellyRgb = floatArrayOf(0.20f, 0.22f, 0.26f), metallic = 0.18f, emissive = 0.12f, patternType = 14,
        ),
        SnakeSkin(
            id = "peacock_royal", name = "Peacock Royal", category = "Animals", costCoins = 360,
            primaryRgb = floatArrayOf(0.32f, 0.14f, 0.96f), secondaryRgb = floatArrayOf(0.08f, 0.92f, 0.44f),
            bellyRgb = floatArrayOf(0.98f, 0.84f, 0.18f), metallic = 0.62f, emissive = 0.34f, patternType = 15,
        ),
        SnakeSkin(
            id = "forest_bear", name = "Forest Bear", category = "Animals", costCoins = 220,
            primaryRgb = floatArrayOf(0.42f, 0.29f, 0.21f), secondaryRgb = floatArrayOf(0.60f, 0.44f, 0.31f),
            bellyRgb = floatArrayOf(0.84f, 0.72f, 0.56f), metallic = 0.10f, emissive = 0.08f, patternType = 16,
        ),
        SnakeSkin(
            id = "mecha_striker", name = "Mecha Striker", category = "Mecha", costCoins = 460,
            primaryRgb = floatArrayOf(0.86f, 0.90f, 0.96f), secondaryRgb = floatArrayOf(0.94f, 0.18f, 0.20f),
            bellyRgb = floatArrayOf(0.10f, 0.56f, 0.98f), metallic = 0.90f, emissive = 0.36f, patternType = 17,
        ),
        SnakeSkin(
            id = "chill_sloth", name = "Chill Sloth", category = "Animals", costCoins = 200,
            primaryRgb = floatArrayOf(0.68f, 0.54f, 0.42f), secondaryRgb = floatArrayOf(0.34f, 0.24f, 0.18f),
            bellyRgb = floatArrayOf(0.88f, 0.80f, 0.68f), metallic = 0.08f, emissive = 0.06f, patternType = 18,
        ),
        SnakeSkin(
            id = "steam_express", name = "Steam Express", category = "Vehicles", costCoins = 420,
            primaryRgb = floatArrayOf(0.14f, 0.34f, 0.78f), secondaryRgb = floatArrayOf(0.88f, 0.18f, 0.16f),
            bellyRgb = floatArrayOf(0.98f, 0.76f, 0.20f), metallic = 0.86f, emissive = 0.28f, patternType = 19,
        ),
        SnakeSkin(
            id = "cloud_unicorn", name = "Cloud Unicorn", category = "Fantasy", costCoins = 380,
            primaryRgb = floatArrayOf(0.96f, 0.90f, 1.00f), secondaryRgb = floatArrayOf(0.96f, 0.28f, 0.76f),
            bellyRgb = floatArrayOf(1.00f, 0.84f, 0.38f), metallic = 0.36f, emissive = 0.32f, patternType = 20,
        ),
        SnakeSkin(
            id = "midnight_cat", name = "Midnight Cat", category = "Animals", costCoins = 280,
            primaryRgb = floatArrayOf(0.14f, 0.13f, 0.18f), secondaryRgb = floatArrayOf(0.84f, 0.24f, 0.74f),
            bellyRgb = floatArrayOf(0.96f, 0.26f, 0.26f), metallic = 0.32f, emissive = 0.22f, patternType = 21,
        ),
        SnakeSkin(
            id = "white_tiger", name = "White Tiger", category = "Animals", costCoins = 340,
            primaryRgb = floatArrayOf(0.94f, 0.95f, 0.97f), secondaryRgb = floatArrayOf(0.12f, 0.14f, 0.18f),
            bellyRgb = floatArrayOf(0.46f, 0.80f, 0.96f), metallic = 0.24f, emissive = 0.12f, patternType = 22,
        ),
        SnakeSkin(
            id = "zamo", name = "Zamo", category = "Ultimate Legendary", costCoins = 900,
            primaryRgb = floatArrayOf(0.09f, 0.06f, 0.24f), secondaryRgb = floatArrayOf(1.00f, 0.80f, 0.24f),
            bellyRgb = floatArrayOf(0.14f, 0.86f, 0.98f), metallic = 0.92f, emissive = 0.68f, patternType = 10,
            isLegendary = true, outlineRgb = floatArrayOf(1.00f, 0.82f, 0.28f),
        ),
        SnakeSkin(
            id = "lishu", name = "Lishu", category = "Ultimate Legendary", costCoins = 1150,
            primaryRgb = floatArrayOf(0.06f, 0.07f, 0.06f), secondaryRgb = floatArrayOf(0.46f, 1.00f, 0.36f),
            bellyRgb = floatArrayOf(0.14f, 0.24f, 0.14f), metallic = 0.78f, emissive = 0.68f, patternType = 11,
            isLegendary = true, outlineRgb = floatArrayOf(0.46f, 1.00f, 0.36f),
        ),
        SnakeSkin(
            id = "zaman", name = "Zaman", category = "Ultimate Legendary", costCoins = 1400,
            primaryRgb = floatArrayOf(0.08f, 0.05f, 0.05f), secondaryRgb = floatArrayOf(0.98f, 0.16f, 0.06f),
            bellyRgb = floatArrayOf(1.00f, 0.54f, 0.08f), metallic = 0.84f, emissive = 0.72f, patternType = 12,
            isLegendary = true, outlineRgb = floatArrayOf(1.00f, 0.20f, 0.06f),
        ),
    )

    val eyes = listOf(
        EyeStyle("classic_reptile", "Classic Gold", 0, floatArrayOf(1f, 0.96f, 0.78f), floatArrayOf(0.08f, 0.10f, 0.12f), 0.05f),
        EyeStyle("cyber_cyan", "Cyber Cyan", 60, floatArrayOf(0.85f, 0.98f, 1f), floatArrayOf(0.0f, 0.85f, 1.0f), 0.65f),
        EyeStyle("crimson_fury", "Crimson Fury", 110, floatArrayOf(1f, 0.85f, 0.85f), floatArrayOf(1.0f, 0.12f, 0.24f), 0.70f),
        EyeStyle("solar_gold", "Solar Radiance", 180, floatArrayOf(1f, 0.98f, 0.82f), floatArrayOf(1.0f, 0.76f, 0.10f), 0.80f),
    )

    val accessories = listOf(
        HeadAccessory("none", "None", 0, floatArrayOf(0.8f, 0.8f, 0.8f)),
        HeadAccessory("royal_crown", "Royal Crown", 140, floatArrayOf(1.0f, 0.82f, 0.20f)),
        HeadAccessory("cyber_horns", "Cyber Horns", 200, floatArrayOf(0.0f, 0.90f, 1.0f)),
        HeadAccessory("halo_ring", "Solar Halo", 260, floatArrayOf(1.0f, 0.90f, 0.45f)),
        HeadAccessory("battle_crest", "Apex Crest", 320, floatArrayOf(1.0f, 0.25f, 0.42f)),
    )

    val trails = listOf(
        TrailStyle("standard_spark", "Emerald Spark", 0, floatArrayOf(0.0f, 0.92f, 0.65f)),
        TrailStyle("neon_ribbon", "Cyber Cyan", 90, floatArrayOf(0.0f, 0.86f, 1.0f)),
        TrailStyle("golden_stardust", "Golden Stardust", 180, floatArrayOf(1.0f, 0.82f, 0.22f)),
        TrailStyle("plasma_magenta", "Plasma Nova", 240, floatArrayOf(1.0f, 0.18f, 0.75f)),
    )

    fun isLegendarySkin(skin: SnakeSkin): Boolean =
        skin.isLegendary || skin.category.contains("Legendary", ignoreCase = true)

    val legendarySkins: List<SnakeSkin>
        get() = skins.filter(::isLegendarySkin)

    fun eligibleBossSkins(allSkins: List<SnakeSkin> = skins): List<SnakeSkin> =
        allSkins.filter(::isLegendarySkin)

    fun skinById(id: String): SnakeSkin = skins.firstOrNull { it.id == id } ?: skins.first()
    fun eyeById(id: String): EyeStyle = eyes.firstOrNull { it.id == id } ?: eyes.first()
    fun accessoryById(id: String): HeadAccessory = accessories.firstOrNull { it.id == id } ?: accessories.first()
    fun trailById(id: String): TrailStyle = trails.firstOrNull { it.id == id } ?: trails.first()
}

data class AvatarOption(
    val id: String,
    val label: String,
    val accentHex: Long,
)

object AvatarCatalog {
    val avatars = listOf(
        AvatarOption(id = "viper", label = "Viper", accentHex = 0xFF00E5A3),
        AvatarOption(id = "cyber", label = "Cyber", accentHex = 0xFF00D4FF),
        AvatarOption(id = "zaman", label = "Zaman", accentHex = 0xFFFF3A1E),
        AvatarOption(id = "zamo", label = "Zamo", accentHex = 0xFFFFCC3D),
        AvatarOption(id = "lishu", label = "Lishu", accentHex = 0xFF7BFF5C),
    )

    fun byId(id: String): AvatarOption = avatars.firstOrNull { it.id == id } ?: avatars.first()
}
