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
        subtitle = "Real-time online arena against live players",
        durationSeconds = 120,
        isMultiplayer = true,
    ),
    PRIVATE_ROOM(
        id = "private_room",
        title = "Private Room",
        subtitle = "Create or join a private arena with a room code",
        durationSeconds = 120,
        isMultiplayer = true,
    ),
    BLUETOOTH_MULTIPLAYER(
        id = "bluetooth_multiplayer",
        title = "Bluetooth Arena",
        subtitle = "Offline nearby multiplayer over Bluetooth",
        durationSeconds = 120,
        isMultiplayer = true,
    );

    companion object {
        fun fromId(id: String): GameMode = entries.firstOrNull { it.id == id } ?: CLASSIC_SURVIVAL
    }
}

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
        subtitle = "Obsidian slate tiles with crisp cyan boundary",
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
        subtitle = "Electric synthgrid with glowing magenta pylons",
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
        subtitle = "Mossy temple stone, ferns, and golden sunlight",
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
        subtitle = "Royal marble & brushed gold championship floor",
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
        subtitle = "Deep starfield platform with nebula crystals",
        floorPrimaryRgb = floatArrayOf(0.06f, 0.07f, 0.15f),
        floorSecondaryRgb = floatArrayOf(0.10f, 0.09f, 0.22f),
        gridLineRgb = floatArrayOf(0.55f, 0.38f, 0.96f),
        borderGlowRgb = floatArrayOf(0.62f, 0.42f, 1.0f),
        bgClearRgb = floatArrayOf(0.02f, 0.02f, 0.06f),
        ambientRgb = floatArrayOf(0.32f, 0.30f, 0.48f),
        lightRgb = floatArrayOf(0.90f, 0.88f, 1.0f),
        accentHex = 0xFFA855F7,
    );

    companion object {
        fun fromId(id: String): ArenaTheme = entries.firstOrNull { it.id == id } ?: CLASSIC_DARK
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
    APPLE(15, 0.75f, 0, 0.46f, floatArrayOf(0.92f, 0.16f, 0.18f), floatArrayOf(0.22f, 0.75f, 0.24f)),
    BANANA(20, 0.90f, 0, 0.50f, floatArrayOf(1.00f, 0.86f, 0.16f), floatArrayOf(0.45f, 0.30f, 0.10f)),
    STRAWBERRY(25, 1.05f, 0, 0.44f, floatArrayOf(0.95f, 0.12f, 0.34f), floatArrayOf(0.20f, 0.78f, 0.28f)),
    ORANGE(22, 0.95f, 0, 0.47f, floatArrayOf(1.00f, 0.52f, 0.08f), floatArrayOf(0.24f, 0.72f, 0.20f)),
    GRAPES(30, 1.25f, 0, 0.52f, floatArrayOf(0.58f, 0.22f, 0.88f), floatArrayOf(0.32f, 0.72f, 0.25f)),
    GOLDEN_FRUIT(90, 2.50f, 5, 0.60f, floatArrayOf(1.00f, 0.82f, 0.18f), floatArrayOf(1.00f, 0.96f, 0.65f), isRare = true),
    ENERGY_ORB(45, 1.80f, 1, 0.44f, floatArrayOf(0.05f, 0.90f, 1.00f), floatArrayOf(0.85f, 0.25f, 1.00f), isRare = true),
    GOLD_COIN(35, 0.40f, 3, 0.48f, floatArrayOf(1.00f, 0.80f, 0.15f), floatArrayOf(1.00f, 0.95f, 0.55f), isRare = true),
    SNAKE_DROP(28, 1.35f, 1, 0.48f, floatArrayOf(0.20f, 0.95f, 0.75f), floatArrayOf(1.00f, 1.00f, 1.00f), isRare = false);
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
    val patternType: Int, // 0=scales, 1=stripes, 2=neon pulse, 3=molten/cosmic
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
            id = "arctic_chrome", name = "Arctic Chrome", category = "Metallic", costCoins = 220,
            primaryRgb = floatArrayOf(0.75f, 0.90f, 1.0f), secondaryRgb = floatArrayOf(0.32f, 0.58f, 0.85f),
            bellyRgb = floatArrayOf(0.92f, 0.97f, 1.0f), metallic = 0.92f, emissive = 0.12f, patternType = 0,
        ),
        SnakeSkin(
            id = "molten_magma", name = "Molten Magma", category = "Metallic", costCoins = 300,
            primaryRgb = floatArrayOf(0.16f, 0.12f, 0.14f), secondaryRgb = floatArrayOf(1.0f, 0.36f, 0.05f),
            bellyRgb = floatArrayOf(1.0f, 0.65f, 0.15f), metallic = 0.55f, emissive = 0.62f, patternType = 3,
        ),
        SnakeSkin(
            id = "royal_gold", name = "Imperial Gold", category = "Golden", costCoins = 450,
            primaryRgb = floatArrayOf(1.0f, 0.80f, 0.22f), secondaryRgb = floatArrayOf(0.68f, 0.44f, 0.08f),
            bellyRgb = floatArrayOf(1.0f, 0.94f, 0.68f), metallic = 0.96f, emissive = 0.18f, patternType = 1,
        ),
        SnakeSkin(
            id = "void_nebula", name = "Void Nebula", category = "Neon", costCoins = 600,
            primaryRgb = floatArrayOf(0.58f, 0.22f, 0.98f), secondaryRgb = floatArrayOf(0.05f, 0.92f, 0.82f),
            bellyRgb = floatArrayOf(0.12f, 0.08f, 0.25f), metallic = 0.65f, emissive = 0.58f, patternType = 3,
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

    fun skinById(id: String): SnakeSkin = skins.firstOrNull { it.id == id } ?: skins.first()
    fun eyeById(id: String): EyeStyle = eyes.firstOrNull { it.id == id } ?: eyes.first()
    fun accessoryById(id: String): HeadAccessory = accessories.firstOrNull { it.id == id } ?: accessories.first()
    fun trailById(id: String): TrailStyle = trails.firstOrNull { it.id == id } ?: trails.first()
}
