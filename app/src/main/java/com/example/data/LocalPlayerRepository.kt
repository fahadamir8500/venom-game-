package com.example.data

import android.content.Context
import com.example.model.CosmeticCatalog
import com.example.model.LeaderboardEntry
import com.example.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlin.math.max

class LocalPlayerRepository(
    private val dao: LocalPlayerDao,
) {
    constructor(context: Context) : this(SnakeArenaDatabase.getInstance(context).localPlayerDao())

    fun observeProfile(): Flow<UserProfile> =
        dao.observeProfile().map { entity ->
            (entity ?: LocalProfileEntity()).toUserProfile()
        }

    fun observeOfflineLeaderboard(): Flow<List<LeaderboardEntry>> =
        combine(dao.observeProfile(), dao.observeTopMatches()) { profileEntity, matches ->
            val profile = (profileEntity ?: LocalProfileEntity()).toUserProfile()
            val entries = mutableListOf<LeaderboardEntry>()
            entries += LeaderboardEntry(
                id = "local_self",
                userId = profile.userId,
                displayName = "${profile.displayName} (You)",
                visibility = "local",
                bestScore = profile.bestScore,
                highestLength = profile.highestLength,
                totalVictories = profile.totalVictories,
                equippedSkin = profile.equippedSkin,
                equippedAvatar = profile.equippedAvatar,
            )
            // Include best historical runs + classic offline arena rivals for ranking comparison
            matches.take(5).forEachIndexed { idx, rec ->
                if (rec.score > 0L) {
                    entries += LeaderboardEntry(
                        id = "run_${rec.id}",
                        userId = "run_${rec.id}",
                        displayName = "${rec.playerName} • Run #${idx + 1}",
                        visibility = "local",
                        bestScore = rec.score,
                        highestLength = rec.maxLength,
                        totalVictories = if (rec.victory) 1L else 0L,
                        equippedSkin = profile.equippedSkin,
                    )
                }
            }
            offlineRivals.forEach { rival ->
                entries += rival
            }
            entries.sortedByDescending { it.bestScore }.take(15)
        }

    suspend fun ensureInitialized(fallbackName: String): UserProfile {
        val existing = dao.getProfileOnce()
        if (existing != null) return existing.toUserProfile()
        val safeName = fallbackName.trim().take(28).ifBlank { "ViperPlayer" }.let {
            if (it.length < 2) "${it}01" else it
        }
        val created = LocalProfileEntity(
            id = LocalProfileEntity.LOCAL_PROFILE_ID,
            displayName = safeName,
            totalCoins = 150L,
        )
        dao.upsertProfile(created)
        return created.toUserProfile()
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> = runCatching {
        val cleaned = newName.trim().take(28)
        require(cleaned.length >= 2) { "Name must be at least 2 characters" }
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        dao.upsertProfile(current.copy(displayName = cleaned))
    }

    suspend fun updateAvatar(avatarId: String): Result<Unit> = runCatching {
        val resolved = com.example.model.AvatarCatalog.byId(avatarId).id
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        dao.upsertProfile(current.copy(equippedAvatar = resolved))
    }

    suspend fun recordMatchResult(
        modeId: String,
        arenaId: String,
        score: Int,
        maxLength: Int,
        coinsEarned: Int,
        rank: Int,
        victory: Boolean,
    ): UserProfile {
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val safeScore = score.toLong().coerceAtLeast(0L)
        val safeLen = maxLength.toLong().coerceAtLeast(10L)
        val safeCoins = coinsEarned.toLong().coerceAtLeast(0L)
        val updated = current.copy(
            totalGames = current.totalGames + 1L,
            bestScore = max(current.bestScore, safeScore),
            highestLength = max(current.highestLength, safeLen),
            totalCoins = current.totalCoins + safeCoins,
            totalVictories = current.totalVictories + if (victory) 1L else 0L,
        )
        dao.upsertProfile(updated)
        dao.insertMatchRecord(
            LocalMatchRecordEntity(
                playerName = updated.displayName,
                modeId = modeId,
                arenaId = arenaId,
                score = safeScore,
                maxLength = safeLen,
                coinsEarned = safeCoins,
                rank = rank,
                victory = victory,
            )
        )
        return updated.toUserProfile()
    }

    // Add bonus coins (such as Daily Reward) to the local player profile
    suspend fun addCoins(amount: Long): UserProfile {
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val safeAmount = amount.coerceAtLeast(0L)
        val updated = current.copy(totalCoins = current.totalCoins + safeAmount)
        dao.upsertProfile(updated)
        return updated.toUserProfile()
    }

    suspend fun spendCoins(amount: Long): Result<UserProfile> = runCatching {
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val safeCost = amount.coerceAtLeast(0L)
        check(current.totalCoins >= safeCost) { "Need ${safeCost - current.totalCoins} more coins" }
        val updated = current.copy(totalCoins = (current.totalCoins - safeCost).coerceAtLeast(0L))
        dao.upsertProfile(updated)
        updated.toUserProfile()
    }

    suspend fun unlockAndEquipSkin(skinId: String): Result<Unit> = runCatching {
        val skin = CosmeticCatalog.skinById(skinId)
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val unlocked = parseCsv(current.unlockedSkinsCsv)
        val already = skin.id in unlocked
        val cost = if (already) 0L else skin.costCoins.toLong()
        check(current.totalCoins >= cost) { "Need ${cost - current.totalCoins} more coins" }
        val updatedList = if (already) unlocked else (unlocked + skin.id).distinct()
        dao.upsertProfile(
            current.copy(
                totalCoins = (current.totalCoins - cost).coerceAtLeast(0L),
                unlockedSkinsCsv = updatedList.joinToString(","),
                equippedSkin = skin.id,
            )
        )
    }

    suspend fun unlockAndEquipEye(eyeId: String): Result<Unit> = runCatching {
        val eye = CosmeticCatalog.eyeById(eyeId)
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val unlocked = parseCsv(current.unlockedEyesCsv)
        val already = eye.id in unlocked
        val cost = if (already) 0L else eye.costCoins.toLong()
        check(current.totalCoins >= cost) { "Need ${cost - current.totalCoins} more coins" }
        val updatedList = if (already) unlocked else (unlocked + eye.id).distinct()
        dao.upsertProfile(
            current.copy(
                totalCoins = (current.totalCoins - cost).coerceAtLeast(0L),
                unlockedEyesCsv = updatedList.joinToString(","),
                equippedEye = eye.id,
            )
        )
    }

    suspend fun unlockAndEquipAccessory(accessoryId: String): Result<Unit> = runCatching {
        val acc = CosmeticCatalog.accessoryById(accessoryId)
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val unlocked = parseCsv(current.unlockedAccessoriesCsv)
        val already = acc.id in unlocked
        val cost = if (already) 0L else acc.costCoins.toLong()
        check(current.totalCoins >= cost) { "Need ${cost - current.totalCoins} more coins" }
        val updatedList = if (already) unlocked else (unlocked + acc.id).distinct()
        dao.upsertProfile(
            current.copy(
                totalCoins = (current.totalCoins - cost).coerceAtLeast(0L),
                unlockedAccessoriesCsv = updatedList.joinToString(","),
                equippedAccessory = acc.id,
            )
        )
    }

    suspend fun unlockAndEquipTrail(trailId: String): Result<Unit> = runCatching {
        val trail = CosmeticCatalog.trailById(trailId)
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val unlocked = parseCsv(current.unlockedTrailsCsv)
        val already = trail.id in unlocked
        val cost = if (already) 0L else trail.costCoins.toLong()
        check(current.totalCoins >= cost) { "Need ${cost - current.totalCoins} more coins" }
        val updatedList = if (already) unlocked else (unlocked + trail.id).distinct()
        dao.upsertProfile(
            current.copy(
                totalCoins = (current.totalCoins - cost).coerceAtLeast(0L),
                unlockedTrailsCsv = updatedList.joinToString(","),
                equippedTrail = trail.id,
            )
        )
    }

    suspend fun mergeCloudProfile(cloud: UserProfile) {
        val current = dao.getProfileOnce() ?: LocalProfileEntity()
        val mergedSkins = (parseCsv(current.unlockedSkinsCsv) + cloud.unlockedSkins).distinct()
        val mergedEyes = (parseCsv(current.unlockedEyesCsv) + cloud.unlockedEyes).distinct()
        val mergedAccs = (parseCsv(current.unlockedAccessoriesCsv) + cloud.unlockedAccessories).distinct()
        val mergedTrails = (parseCsv(current.unlockedTrailsCsv) + cloud.unlockedTrails).distinct()
        dao.upsertProfile(
            current.copy(
                displayName = cloud.displayName.ifBlank { current.displayName },
                totalGames = max(current.totalGames, cloud.totalGames),
                bestScore = max(current.bestScore, cloud.bestScore),
                highestLength = max(current.highestLength, cloud.highestLength),
                totalCoins = max(current.totalCoins, cloud.totalCoins),
                totalVictories = max(current.totalVictories, cloud.totalVictories),
                unlockedSkinsCsv = mergedSkins.joinToString(","),
                unlockedEyesCsv = mergedEyes.joinToString(","),
                unlockedAccessoriesCsv = mergedAccs.joinToString(","),
                unlockedTrailsCsv = mergedTrails.joinToString(","),
                equippedSkin = cloud.equippedSkin.ifBlank { current.equippedSkin },
                equippedEye = cloud.equippedEye.ifBlank { current.equippedEye },
                equippedAccessory = cloud.equippedAccessory.ifBlank { current.equippedAccessory },
                equippedTrail = cloud.equippedTrail.ifBlank { current.equippedTrail },
                equippedAvatar = cloud.equippedAvatar.ifBlank { current.equippedAvatar },
            )
        )
    }

    private fun LocalProfileEntity.toUserProfile(): UserProfile = UserProfile(
        id = id,
        userId = id,
        displayName = displayName,
        totalGames = totalGames,
        bestScore = bestScore,
        highestLength = highestLength,
        totalCoins = totalCoins,
        totalVictories = totalVictories,
        unlockedSkins = parseCsv(unlockedSkinsCsv).ifEmpty { listOf("emerald_viper") },
        unlockedEyes = parseCsv(unlockedEyesCsv).ifEmpty { listOf("classic_reptile") },
        unlockedAccessories = parseCsv(unlockedAccessoriesCsv).ifEmpty { listOf("none") },
        unlockedTrails = parseCsv(unlockedTrailsCsv).ifEmpty { listOf("standard_spark") },
        equippedSkin = equippedSkin,
        equippedEye = equippedEye,
        equippedAccessory = equippedAccessory,
        equippedTrail = equippedTrail,
        equippedAvatar = equippedAvatar.ifBlank { "viper" },
    )

    private fun parseCsv(csv: String): List<String> =
        csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        private val offlineRivals = listOf(
            LeaderboardEntry("rival_1", "rival_1", "ApexViper (Bot)", "local", 4200L, 184L, 14L, "void_nebula"),
            LeaderboardEntry("rival_2", "rival_2", "ImperialBoa (Bot)", "local", 2950L, 142L, 9L, "royal_gold"),
            LeaderboardEntry("rival_3", "rival_3", "CyberFang (Bot)", "local", 1850L, 108L, 6L, "neon_cyber"),
            LeaderboardEntry("rival_4", "rival_4", "CrimsonAdder (Bot)", "local", 1120L, 76L, 3L, "crimson_cobra"),
            LeaderboardEntry("rival_5", "rival_5", "FrostMamba (Bot)", "local", 640L, 48L, 1L, "arctic_chrome"),
        )
    }
}
