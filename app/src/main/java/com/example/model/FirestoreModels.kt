package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Player",
    val totalGames: Long = 0L,
    val bestScore: Long = 0L,
    val highestLength: Long = 10L,
    val totalCoins: Long = 100L,
    val totalVictories: Long = 0L,
    val unlockedSkins: List<String> = listOf("emerald_viper"),
    val unlockedEyes: List<String> = listOf("classic_reptile"),
    val unlockedAccessories: List<String> = listOf("none"),
    val unlockedTrails: List<String> = listOf("standard_spark"),
    val equippedSkin: String = "emerald_viper",
    val equippedEye: String = "classic_reptile",
    val equippedAccessory: String = "none",
    val equippedTrail: String = "standard_spark",
    val equippedAvatar: String = "viper",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Player",
    val visibility: String = "public",
    val bestScore: Long = 0L,
    val highestLength: Long = 10L,
    val totalVictories: Long = 0L,
    val equippedSkin: String = "emerald_viper",
    val equippedAvatar: String = "viper",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MultiplayerRoom(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val hostId: String = "",
    val arenaId: String = "classic_dark",
    val mode: String = "private_room",
    val visibility: String = "private",
    val status: String = "waiting",
    val maxPlayers: Long = 6L,
    val memberUids: List<String> = emptyList(),
    val winnerUid: String? = null,
    val winnerName: String? = null,
    val matchDurationSec: Long = 120L,
    val countdownStartedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class RoomPlayer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomId: String = "",
    val visibility: String = "private",
    val memberUids: List<String> = emptyList(),
    val displayName: String = "Player",
    val skinId: String = "emerald_viper",
    val eyeId: String = "classic_reptile",
    val accessoryId: String = "none",
    val trailId: String = "standard_spark",
    val activeSkill: String = "",
    val avatarId: String = "viper",
    val ready: Boolean = false,
    val alive: Boolean = true,
    val boosting: Boolean = false,
    val posX: Double = 0.0,
    val posZ: Double = 0.0,
    val angle: Double = 0.0,
    val length: Long = 12L,
    val score: Long = 0L,
    val kills: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedTrailId(): String = trailId.substringBefore('#').ifBlank { "standard_spark" }

    fun resolvedActiveSkill(): String =
        activeSkill.ifBlank {
            trailId.substringAfter('#', "").substringBefore('#')
        }.trim()

    fun resolvedPickupClaim(): Pair<Int, Int>? {
        val afterFirst = trailId.substringAfter('#', "")
        val claimPart = afterFirst.substringAfter('#', "").trim()
        if (claimPart.isEmpty()) return null
        val sep = claimPart.indexOf(':')
        if (sep <= 0) return null
        val id = claimPart.substring(0, sep).toIntOrNull() ?: return null
        val epoch = claimPart.substring(sep + 1).toIntOrNull() ?: return null
        return id to epoch
    }
}

data class AppSettings(
    val musicVolume: Float = 0.65f,
    val sfxVolume: Float = 0.85f,
    val graphicsQuality: GraphicsQuality = GraphicsQuality.HIGH,
    val aiDifficulty: AiDifficulty = AiDifficulty.NORMAL,
    val floatingJoystick: Boolean = true,
    val hapticsEnabled: Boolean = true,
    // Timestamp in milliseconds of the last claimed Daily Reward
    val lastDailyRewardAtMs: Long = 0L,
    val skillLevels: Map<SkillType, Int> = emptyMap(),
)
