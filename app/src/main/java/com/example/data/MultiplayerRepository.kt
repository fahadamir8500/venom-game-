package com.example.data

import android.content.Context
import com.example.R
import com.example.model.ArenaTheme
import com.example.model.MultiplayerRoom
import com.example.model.RoomPlayer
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
import kotlin.random.Random

class MultiplayerRepository(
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
            ?: throw IllegalStateException("User must be signed in with Google before accessing multiplayer.")

    fun observePublicWaitingRooms(): Flow<List<MultiplayerRoom>> = flow {
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereEqualTo("visibility", "public")
                .limit(20)
                .snapshots()
                .map { snap ->
                    snap.toObjects(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "waiting" }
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

    fun observeRoom(roomId: String): Flow<MultiplayerRoom?> = flow {
        val path = "rooms/$roomId"
        emitAll(
            db.collection("rooms").document(roomId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser != null) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoomPlayers(roomId: String, visibility: String, currentUserId: String): Flow<List<RoomPlayer>> = flow {
        val path = "rooms/$roomId/players"
        val baseQuery = db.collection("rooms").document(roomId).collection("players")
        val alignedQuery = if (visibility == "public") {
            baseQuery.whereEqualTo("visibility", "public")
        } else {
            baseQuery.whereArrayContains("memberUids", currentUserId)
        }
        emitAll(
            alignedQuery
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoomPlayer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createRoom(
        profile: UserProfile,
        arena: ArenaTheme,
        isPrivate: Boolean,
        maxPlayers: Int = 6,
        endlessMode: Boolean = false,
    ): Result<MultiplayerRoom> {
        var docPath = "rooms"
        return try {
            val uid = requireUserId()
            val roomCode = if (isPrivate) generateRoomCode() else "PUB${generateRoomCode()}"
            val roomRef = db.collection("rooms").document(roomCode)
            docPath = roomRef.path
            val visibility = if (isPrivate) "private" else "public"
            val mode = if (isPrivate) "private_room" else "multiplayer_battle"
            val memberUids = listOf(uid)
            val durationSec = if (isPrivate && endlessMode) 0L else 180L
            val roomPayload = mapOf(
                "roomCode" to roomCode,
                "hostId" to uid,
                "arenaId" to arena.id,
                "mode" to mode,
                "visibility" to visibility,
                "status" to "waiting",
                "maxPlayers" to maxPlayers.coerceIn(2, 8).toLong(),
                "memberUids" to memberUids,
                "matchDurationSec" to durationSec,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            roomRef.set(roomPayload).await()

            val playerRef = roomRef.collection("players").document(uid)
            playerRef.set(
                buildPlayerCreatePayload(
                    uid = uid,
                    roomId = roomCode,
                    visibility = visibility,
                    memberUids = memberUids,
                    profile = profile,
                    spawnIndex = 0,
                )
            ).await()

            val created = roomRef.get().await()
                .toObject(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: MultiplayerRoom(
                    id = roomCode,
                    roomCode = roomCode,
                    hostId = uid,
                    arenaId = arena.id,
                    mode = mode,
                    visibility = visibility,
                    status = "waiting",
                    maxPlayers = maxPlayers.toLong(),
                    memberUids = memberUids,
                    matchDurationSec = durationSec,
                )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun findOrCreatePublicMatch(profile: UserProfile, preferredArena: ArenaTheme): Result<MultiplayerRoom> {
        val path = "rooms"
        return try {
            val uid = requireUserId()
            val waitingSnap = db.collection("rooms")
                .whereEqualTo("visibility", "public")
                .limit(15)
                .get()
                .await()
            val candidate = waitingSnap.toObjects(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .firstOrNull { room ->
                    room.status == "waiting" && (uid in room.memberUids || room.memberUids.size < room.maxPlayers.toInt())
                }
            if (candidate != null) {
                joinRoomByCode(candidate.roomCode, profile)
            } else {
                createRoom(profile = profile, arena = preferredArena, isPrivate = false, maxPlayers = 6)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(rawCode: String, profile: UserProfile): Result<MultiplayerRoom> {
        val code = rawCode.trim().uppercase()
        var docPath = "rooms/$code"
        return try {
            val uid = requireUserId()
            require(code.length in 4..16 && code.matches(Regex("^[A-Z0-9_\\-]+$"))) {
                "Enter a valid room code"
            }
            val roomRef = db.collection("rooms").document(code)
            docPath = roomRef.path
            val snap = roomRef.get().await()
            val room = snap.toObject(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Room $code was not found"))

            val alreadyIn = uid in room.memberUids
            if (!alreadyIn) {
                if (room.status != "waiting") {
                    return Result.failure(IllegalStateException("Match already in progress"))
                }
                if (room.memberUids.size >= room.maxPlayers.toInt()) {
                    return Result.failure(IllegalStateException("Room is full"))
                }
                roomRef.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            val refreshedRoom = roomRef.get().await()
                .toObject(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: room.copy(memberUids = (room.memberUids + uid).distinct())

            val playerRef = roomRef.collection("players").document(uid)
            val spawnIdx = refreshedRoom.memberUids.indexOf(uid).coerceAtLeast(0)
            val spawnCount = refreshedRoom.memberUids.size.coerceAtLeast(1)
            val spawnAngle = (spawnIdx.toDouble() / spawnCount) * (Math.PI * 2.0)
            val spawnRadius = 18.0
            val playerSnap = playerRef.get().await()
            if (playerSnap.exists()) {
                val stillAlive = playerSnap.getBoolean("alive") ?: true
                if (refreshedRoom.status == "playing" && !stillAlive) {
                    return Result.failure(IllegalStateException("You were eliminated and cannot rejoin this match"))
                }
                if (refreshedRoom.status == "finished") {
                    return Result.failure(IllegalStateException("Match already finished"))
                }
                val updates = buildMap<String, Any> {
                    put("memberUids", refreshedRoom.memberUids)
                    put("displayName", sanitizeName(profile.displayName))
                    put("skinId", profile.equippedSkin)
                    put("eyeId", profile.equippedEye)
                    put("accessoryId", profile.equippedAccessory)
                    put("trailId", profile.equippedTrail)
                    put("ready", true)
                    if (refreshedRoom.status == "waiting") {
                        put("alive", true)
                        put("boosting", false)
                        put("posX", kotlin.math.cos(spawnAngle) * spawnRadius)
                        put("posZ", kotlin.math.sin(spawnAngle) * spawnRadius)
                        put("angle", spawnAngle + Math.PI)
                        put("length", 12L)
                        put("score", 0L)
                        put("kills", 0L)
                    }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                playerRef.update(updates).await()
            } else {
                playerRef.set(
                    buildPlayerCreatePayload(
                        uid = uid,
                        roomId = refreshedRoom.roomCode,
                        visibility = refreshedRoom.visibility,
                        memberUids = refreshedRoom.memberUids,
                        profile = profile,
                        spawnIndex = spawnIdx,
                    )
                ).await()
            }
            Result.success(refreshedRoom)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun resetPlayerForMatchStart(
        roomCode: String,
        posX: Double,
        posZ: Double,
        angle: Double,
    ): Result<Unit> {
        var docPath = "rooms/$roomCode/players"
        return try {
            val uid = requireUserId()
            val playerRef = db.collection("rooms").document(roomCode)
                .collection("players").document(uid)
            docPath = playerRef.path
            playerRef.update(
                mapOf(
                    "alive" to true,
                    "boosting" to false,
                    "posX" to posX.coerceIn(-490.0, 490.0),
                    "posZ" to posZ.coerceIn(-490.0, 490.0),
                    "angle" to angle.coerceIn(-99.0, 99.0),
                    "length" to 12L,
                    "score" to 0L,
                    "kills" to 0L,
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

    suspend fun syncPlayerMembership(room: MultiplayerRoom): Result<Unit> {
        var docPath = "rooms/${room.roomCode}/players"
        return try {
            val uid = requireUserId()
            val playerRef = db.collection("rooms").document(room.roomCode)
                .collection("players").document(uid)
            docPath = playerRef.path
            if (playerRef.get().await().exists()) {
                playerRef.update(
                    mapOf(
                        "memberUids" to room.memberUids,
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

    suspend fun toggleReady(roomCode: String, ready: Boolean): Result<Unit> {
        var docPath = "rooms/$roomCode/players"
        return try {
            val uid = requireUserId()
            val playerRef = db.collection("rooms").document(roomCode)
                .collection("players").document(uid)
            docPath = playerRef.path
            playerRef.update(
                mapOf(
                    "ready" to ready,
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

    suspend fun updateRoomArena(roomCode: String, arena: ArenaTheme): Result<Unit> {
        val docPath = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "arenaId" to arena.id,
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

    suspend fun updateRoomEndless(roomCode: String, endlessMode: Boolean): Result<Unit> {
        val docPath = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "matchDurationSec" to if (endlessMode) 0L else 180L,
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

    suspend fun startCountdown(roomCode: String): Result<Unit> {
        val docPath = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "status" to "countdown",
                    "countdownStartedAt" to FieldValue.serverTimestamp(),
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

    suspend fun startMatch(roomCode: String): Result<Unit> {
        val docPath = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "status" to "playing",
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

    suspend fun updateLivePlayerState(
        roomCode: String,
        posX: Double,
        posZ: Double,
        angle: Double,
        length: Int,
        score: Int,
        kills: Int,
        alive: Boolean,
        boosting: Boolean,
        trailId: String = "standard_spark",
        activeSkill: String = "",
        pickupClaim: String = "",
    ): Result<Unit> {
        var docPath = "rooms/$roomCode/players"
        return try {
            val uid = requireUserId()
            val playerRef = db.collection("rooms").document(roomCode)
                .collection("players").document(uid)
            docPath = playerRef.path
            val baseTrail = trailId.substringBefore('#').ifBlank { "standard_spark" }.take(16)
            val skillPart = activeSkill.take(8)
            val claimPart = pickupClaim.take(10)
            val packedTrail = when {
                claimPart.isNotBlank() -> "$baseTrail#$skillPart#$claimPart"
                skillPart.isNotBlank() -> "$baseTrail#$skillPart"
                else -> baseTrail
            }.take(40)
            playerRef.update(
                mapOf(
                    "posX" to posX.coerceIn(-490.0, 490.0),
                    "posZ" to posZ.coerceIn(-490.0, 490.0),
                    "angle" to angle.coerceIn(-99.0, 99.0),
                    "length" to length.coerceIn(1, 4999).toLong(),
                    "score" to score.coerceIn(0, 9999999).toLong(),
                    "kills" to kills.coerceIn(0, 999).toLong(),
                    "alive" to alive,
                    "boosting" to boosting,
                    "trailId" to packedTrail,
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

    suspend fun finishMatch(roomCode: String, winnerUid: String?, winnerName: String?): Result<Unit> {
        val docPath = "rooms/$roomCode"
        return try {
            requireUserId()
            val payload = buildMap<String, Any> {
                put("status", "finished")
                if (winnerUid != null) put("winnerUid", winnerUid.take(120))
                if (winnerName != null) put("winnerName", winnerName.take(32))
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("rooms").document(roomCode).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun leaveRoom(roomCode: String): Result<Unit> {
        val docPath = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(roomCode)
            val playerRef = roomRef.collection("players").document(uid)
            if (playerRef.get().await().exists()) {
                playerRef.delete().await()
            }
            val roomSnap = roomRef.get().await()
            if (roomSnap.exists()) {
                val room = roomSnap.toObject(MultiplayerRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (room != null && uid in room.memberUids) {
                    val remaining = room.memberUids.filter { it != uid }
                    if (room.hostId == uid && (remaining.isEmpty() || room.status != "playing")) {
                        roomRef.delete().await()
                    } else if (remaining.isNotEmpty()) {
                        roomRef.update(
                            mapOf(
                                "memberUids" to FieldValue.arrayRemove(uid),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun buildPlayerCreatePayload(
        uid: String,
        roomId: String,
        visibility: String,
        memberUids: List<String>,
        profile: UserProfile,
        spawnIndex: Int,
    ): Map<String, Any> {
        val spawnAngle = (spawnIndex % 8) * (Math.PI / 4.0)
        val spawnRadius = 18.0
        return mapOf(
            "userId" to uid,
            "roomId" to roomId,
            "visibility" to visibility,
            "memberUids" to memberUids,
            "displayName" to sanitizeName(profile.displayName),
            "skinId" to profile.equippedSkin,
            "eyeId" to profile.equippedEye,
            "accessoryId" to profile.equippedAccessory,
            "trailId" to profile.equippedTrail,
            "ready" to true,
            "alive" to true,
            "boosting" to false,
            "posX" to kotlin.math.cos(spawnAngle) * spawnRadius,
            "posZ" to kotlin.math.sin(spawnAngle) * spawnRadius,
            "angle" to (spawnAngle + Math.PI),
            "length" to 12L,
            "score" to 0L,
            "kills" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }

    private fun sanitizeName(name: String): String {
        val trimmed = name.trim().take(28)
        return if (trimmed.length >= 2) trimmed else "ViperPlayer"
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString {
            repeat(6) {
                append(chars[Random.nextInt(chars.length)])
            }
        }
    }
}
