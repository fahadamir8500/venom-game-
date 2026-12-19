package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CosmeticCatalog
import com.example.model.LeaderboardEntry
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.max

class PlayerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeGlobalLeaderboard(): Flow<List<LeaderboardEntry>> = flow {
        val path = "leaderboard"
        emitAll(
            db.collection("leaderboard")
                .whereEqualTo("visibility", "public")
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(LeaderboardEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.bestScore }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser != null) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileInitialized(fallbackName: String): Result<UserProfile> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val safeName = fallbackName.trim().take(28).ifBlank { "ViperPlayer" }.let {
                if (it.length < 2) "${it}01" else it
            }
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val existingSnap = userRef.get().await()
            if (existingSnap.exists()) {
                val existing = existingSnap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) return Result.success(existing)
            }

            val payload = mapOf(
                "userId" to uid,
                "displayName" to safeName,
                "totalGames" to 0L,
                "bestScore" to 0L,
                "highestLength" to 10L,
                "totalCoins" to 150L,
                "totalVictories" to 0L,
                "unlockedSkins" to listOf("emerald_viper"),
                "unlockedEyes" to listOf("classic_reptile"),
                "unlockedAccessories" to listOf("none"),
                "unlockedTrails" to listOf("standard_spark"),
                "equippedSkin" to "emerald_viper",
                "equippedEye" to "classic_reptile",
                "equippedAccessory" to "none",
                "equippedTrail" to "standard_spark",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            userRef.set(payload).await()

            val lbRef = db.collection("leaderboard").document(uid)
            val lbSnap = lbRef.get().await()
            if (!lbSnap.exists()) {
                lbRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "visibility" to "public",
                        "bestScore" to 0L,
                        "highestLength" to 10L,
                        "totalVictories" to 0L,
                        "equippedSkin" to "emerald_viper",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            val created = userRef.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(id = uid, userId = uid, displayName = safeName, totalCoins = 150L)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleaned = newName.trim().take(28)
            require(cleaned.length >= 2) { "Name must be at least 2 characters" }
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            userRef.update(
                mapOf(
                    "displayName" to cleaned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            val lbRef = db.collection("leaderboard").document(uid)
            if (lbRef.get().await().exists()) {
                lbRef.update(
                    mapOf(
                        "displayName" to cleaned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordMatchResult(
        currentProfile: UserProfile,
        score: Int,
        maxLength: Int,
        coinsEarned: Int,
        victory: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val newBestScore = max(currentProfile.bestScore, score.toLong().coerceAtLeast(0L))
            val newHighestLen = max(currentProfile.highestLength, maxLength.toLong().coerceAtLeast(10L))
            val newTotalGames = currentProfile.totalGames + 1L
            val newTotalCoins = currentProfile.totalCoins + coinsEarned.toLong().coerceAtLeast(0L)
            val newVictories = currentProfile.totalVictories + if (victory) 1L else 0L

            userRef.update(
                mapOf(
                    "totalGames" to newTotalGames,
                    "bestScore" to newBestScore,
                    "highestLength" to newHighestLen,
                    "totalCoins" to newTotalCoins,
                    "totalVictories" to newVictories,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            val lbRef = db.collection("leaderboard").document(uid)
            val lbSnap = lbRef.get().await()
            if (lbSnap.exists()) {
                lbRef.update(
                    mapOf(
                        "displayName" to currentProfile.displayName,
                        "bestScore" to newBestScore,
                        "highestLength" to newHighestLen,
                        "totalVictories" to newVictories,
                        "equippedSkin" to currentProfile.equippedSkin,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                lbRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to currentProfile.displayName,
                        "visibility" to "public",
                        "bestScore" to newBestScore,
                        "highestLength" to newHighestLen,
                        "totalVictories" to newVictories,
                        "equippedSkin" to currentProfile.equippedSkin,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // Add bonus coins (such as Daily Reward) to the cloud profile when signed in
    suspend fun addCoins(currentProfile: UserProfile, coinsToAdd: Long): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val safeCoins = coinsToAdd.coerceAtLeast(0L)
            userRef.update(
                mapOf(
                    "totalCoins" to (currentProfile.totalCoins + safeCoins),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun spendCoins(currentProfile: UserProfile, coinsToSpend: Long): Result<Unit> {
        val safeCost = coinsToSpend.coerceAtLeast(0L)
        if (currentProfile.totalCoins < safeCost) {
            return Result.failure(IllegalStateException("Need ${safeCost - currentProfile.totalCoins} more coins"))
        }
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            userRef.update(
                mapOf(
                    "totalCoins" to (currentProfile.totalCoins - safeCost).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun unlockAndEquipSkin(profile: UserProfile, skinId: String): Result<Unit> {
        val skin = CosmeticCatalog.skinById(skinId)
        val alreadyUnlocked = skin.id in profile.unlockedSkins
        val cost = if (alreadyUnlocked) 0L else skin.costCoins.toLong()
        if (profile.totalCoins < cost) {
            return Result.failure(IllegalStateException("Need ${cost - profile.totalCoins} more coins"))
        }
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val updatedSkins = if (alreadyUnlocked) profile.unlockedSkins else (profile.unlockedSkins + skin.id).distinct()
            userRef.update(
                mapOf(
                    "totalCoins" to (profile.totalCoins - cost).coerceAtLeast(0L),
                    "unlockedSkins" to updatedSkins,
                    "equippedSkin" to skin.id,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            val lbRef = db.collection("leaderboard").document(uid)
            if (lbRef.get().await().exists()) {
                lbRef.update(
                    mapOf(
                        "equippedSkin" to skin.id,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun unlockAndEquipEye(profile: UserProfile, eyeId: String): Result<Unit> {
        val eye = CosmeticCatalog.eyeById(eyeId)
        val alreadyUnlocked = eye.id in profile.unlockedEyes
        val cost = if (alreadyUnlocked) 0L else eye.costCoins.toLong()
        if (profile.totalCoins < cost) {
            return Result.failure(IllegalStateException("Need ${cost - profile.totalCoins} more coins"))
        }
        return updateCosmeticField(
            totalCoins = (profile.totalCoins - cost).coerceAtLeast(0L),
            listKey = "unlockedEyes",
            listVal = if (alreadyUnlocked) profile.unlockedEyes else (profile.unlockedEyes + eye.id).distinct(),
            equipKey = "equippedEye",
            equipVal = eye.id,
        )
    }

    suspend fun unlockAndEquipAccessory(profile: UserProfile, accessoryId: String): Result<Unit> {
        val acc = CosmeticCatalog.accessoryById(accessoryId)
        val alreadyUnlocked = acc.id in profile.unlockedAccessories
        val cost = if (alreadyUnlocked) 0L else acc.costCoins.toLong()
        if (profile.totalCoins < cost) {
            return Result.failure(IllegalStateException("Need ${cost - profile.totalCoins} more coins"))
        }
        return updateCosmeticField(
            totalCoins = (profile.totalCoins - cost).coerceAtLeast(0L),
            listKey = "unlockedAccessories",
            listVal = if (alreadyUnlocked) profile.unlockedAccessories else (profile.unlockedAccessories + acc.id).distinct(),
            equipKey = "equippedAccessory",
            equipVal = acc.id,
        )
    }

    suspend fun unlockAndEquipTrail(profile: UserProfile, trailId: String): Result<Unit> {
        val trail = CosmeticCatalog.trailById(trailId)
        val alreadyUnlocked = trail.id in profile.unlockedTrails
        val cost = if (alreadyUnlocked) 0L else trail.costCoins.toLong()
        if (profile.totalCoins < cost) {
            return Result.failure(IllegalStateException("Need ${cost - profile.totalCoins} more coins"))
        }
        return updateCosmeticField(
            totalCoins = (profile.totalCoins - cost).coerceAtLeast(0L),
            listKey = "unlockedTrails",
            listVal = if (alreadyUnlocked) profile.unlockedTrails else (profile.unlockedTrails + trail.id).distinct(),
            equipKey = "equippedTrail",
            equipVal = trail.id,
        )
    }

    private suspend fun updateCosmeticField(
        totalCoins: Long,
        listKey: String,
        listVal: List<String>,
        equipKey: String,
        equipVal: String,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            userRef.update(
                mapOf(
                    "totalCoins" to totalCoins,
                    listKey to listVal,
                    equipKey to equipVal,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }
}
