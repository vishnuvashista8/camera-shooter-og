package com.example.data

import android.content.Context
import com.example.R
import com.example.data.model.AvatarAccent
import com.example.data.model.CombatEvent
import com.example.data.model.CombatEventType
import com.example.data.model.GameMode
import com.example.data.model.MatchHistoryEntry
import com.example.data.model.Room
import com.example.data.model.RoomPlayer
import com.example.data.model.TeamSide
import com.example.data.model.UserProfile
import com.example.data.model.WeaponType
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class GameRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    private fun sanitizeCallsign(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9 _\\-]"), "")
        return when {
            cleaned.length >= 2 -> cleaned.take(20)
            cleaned.length == 1 -> "${cleaned}1"
            else -> "Pilot"
        }
    }

    // --- User Profile ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(defaultDisplayName: String?): Result<UserProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("users").document(uid)
        return try {
            val snap = docRef.get().await()
            val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (existing != null) return Result.success(existing)

            val callsign = sanitizeCallsign(defaultDisplayName?.substringBefore(" ") ?: "Pilot")
            val payload = mapOf(
                "userId" to uid,
                "callsign" to callsign,
                "avatarColor" to AvatarAccent.CYAN.name,
                "preferredWeapon" to WeaponType.PULSE.name,
                "totalKills" to 0L,
                "totalDeaths" to 0L,
                "matchesPlayed" to 0L,
                "matchesWon" to 0L,
                "xp" to 0L,
                "bestScore" to 0L,
                "bestStreak" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    callsign = callsign,
                    avatarColor = AvatarAccent.CYAN.name,
                    preferredWeapon = WeaponType.PULSE.name
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileLoadout(
        callsign: String,
        avatarColor: AvatarAccent,
        preferredWeapon: WeaponType
    ): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val safeName = sanitizeCallsign(callsign)
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "callsign" to safeName,
                    "avatarColor" to avatarColor.name,
                    "preferredWeapon" to preferredWeapon.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordMatchResult(
        profile: UserProfile,
        roomCode: String,
        mode: String,
        score: Int,
        kills: Int,
        deaths: Int,
        accuracyPct: Int,
        bestStreak: Int,
        result: String,
        xpEarned: Int
    ): Result<Unit> {
        var path = "users/unauthenticated/matchHistory"
        return try {
            val uid = requireUserId()
            val safeRoomCode = roomCode.take(10).ifBlank { "SOLO" }
            val safeMode = mode.takeIf { it in listOf("SKIRMISH", "FFA", "BLITZ", "SOLO_RANGE") } ?: "SOLO_RANGE"
            val safeResult = result.takeIf { it in listOf("VICTORY", "DEFEAT", "DRAW", "COMPLETE") } ?: "COMPLETE"
            val historyRef = db.collection("users").document(uid).collection("matchHistory").document()
            path = historyRef.path
            historyRef.set(
                mapOf(
                    "roomCode" to safeRoomCode,
                    "mode" to safeMode,
                    "score" to score.coerceAtLeast(0).toLong(),
                    "kills" to kills.coerceAtLeast(0).toLong(),
                    "deaths" to deaths.coerceAtLeast(0).toLong(),
                    "accuracyPct" to accuracyPct.coerceIn(0, 100).toLong(),
                    "bestStreak" to bestStreak.coerceAtLeast(0).toLong(),
                    "result" to safeResult,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val userRef = db.collection("users").document(uid)
            path = userRef.path
            userRef.update(
                mapOf(
                    "totalKills" to (profile.totalKills + kills.coerceAtLeast(0)),
                    "totalDeaths" to (profile.totalDeaths + deaths.coerceAtLeast(0)),
                    "matchesPlayed" to (profile.matchesPlayed + 1L),
                    "matchesWon" to (profile.matchesWon + if (safeResult == "VICTORY") 1L else 0L),
                    "xp" to (profile.xp + xpEarned.coerceAtLeast(0)),
                    "bestScore" to maxOf(profile.bestScore, score.toLong()),
                    "bestStreak" to maxOf(profile.bestStreak, bestStreak.toLong()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeMatchHistory(userId: String): Flow<List<MatchHistoryEntry>> = flow {
        val path = "users/$userId/matchHistory"
        emitAll(
            db.collection("users").document(userId).collection("matchHistory")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(MatchHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    // --- Rooms & Lobbies ---

    fun observeOpenRooms(): Flow<List<Room>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("rooms")
                .whereEqualTo("status", "waiting")
                .limit(20)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Room::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, "rooms", uid)
                    throw error
                }
        )
    }

    fun observeRoom(roomId: String): Flow<Room?> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId"
        emitAll(
            db.collection("rooms").document(roomId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(Room::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeRoomPlayers(roomId: String): Flow<List<RoomPlayer>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId/players"
        emitAll(
            db.collection("rooms").document(roomId).collection("players")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomPlayer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.score }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeCombatEvents(roomId: String): Flow<List<CombatEvent>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId/events"
        emitAll(
            db.collection("rooms").document(roomId).collection("events")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(30)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CombatEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun createRoom(
        profile: UserProfile,
        roomName: String,
        mode: GameMode,
        maxPlayers: Int,
        durationSec: Int
    ): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val code = generateRoomCode()
            val roomId = "ROOM_$code"
            val roomRef = db.collection("rooms").document(roomId)
            path = roomRef.path
            val safeName = roomName.trim().ifBlank { "${profile.callsign}'s Arena" }.take(32)
                .let { if (it.length < 2) "AR Arena" else it }

            roomRef.set(
                mapOf(
                    "hostId" to uid,
                    "roomCode" to code,
                    "roomName" to safeName,
                    "mode" to mode.name,
                    "status" to "waiting",
                    "maxPlayers" to maxPlayers.coerceIn(2, 6).toLong(),
                    "durationSec" to durationSec.coerceIn(60, 300).toLong(),
                    "memberUids" to listOf(uid),
                    "teamCyanScore" to 0L,
                    "teamSolarScore" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            joinPlayerDoc(roomId, profile, TeamSide.CYAN, isHostReady = true)
            Result.success(roomId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCodeOrId(codeOrId: String, profile: UserProfile): Result<String> {
        val cleaned = codeOrId.trim().uppercase().removePrefix("ROOM_").replace(Regex("[^A-Z0-9]"), "")
        if (cleaned.length < 4 || cleaned.length > 8) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-character room code."))
        }
        val roomId = "ROOM_$cleaned"
        val roomRef = db.collection("rooms").document(roomId)
        return try {
            val uid = requireUserId()
            val snap = roomRef.get().await()
            val room = snap.toObject(Room::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Room $cleaned not found."))

            if (uid !in room.memberUids) {
                if (room.status != "waiting") {
                    return Result.failure(IllegalStateException("Match already in progress."))
                }
                if (room.memberUids.size >= room.maxPlayers) {
                    return Result.failure(IllegalStateException("Room is full."))
                }
                roomRef.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val nextTeam = if (room.memberUids.size % 2 == 0) TeamSide.CYAN else TeamSide.SOLAR
            val playerDocRef = roomRef.collection("players").document(uid)
            val existingPlayer = playerDocRef.get().await()
            if (!existingPlayer.exists()) {
                joinPlayerDoc(roomId, profile, nextTeam, isHostReady = false)
            }
            Result.success(roomId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    private suspend fun joinPlayerDoc(
        roomId: String,
        profile: UserProfile,
        team: TeamSide,
        isHostReady: Boolean
    ) {
        val uid = requireUserId()
        val spawnAngle = (Random.nextFloat() * 360f)
        val spawnRad = Math.toRadians(spawnAngle.toDouble())
        val dist = 6.0
        val playerRef = db.collection("rooms").document(roomId).collection("players").document(uid)
        playerRef.set(
            mapOf(
                "userId" to uid,
                "roomId" to roomId,
                "callsign" to sanitizeCallsign(profile.callsign),
                "team" to team.name,
                "weapon" to WeaponType.fromRaw(profile.preferredWeapon).name,
                "avatarColor" to AvatarAccent.fromRaw(profile.avatarColor).name,
                "ready" to isHostReady,
                "alive" to true,
                "hp" to 100L,
                "shield" to 100L,
                "score" to 0L,
                "kills" to 0L,
                "deaths" to 0L,
                "streak" to 0L,
                "posX" to (kotlin.math.sin(spawnRad) * dist).coerceIn(-100.0, 100.0),
                "posY" to 0.0,
                "posZ" to (-kotlin.math.cos(spawnRad) * dist).coerceIn(-100.0, 100.0),
                "yawDeg" to 0.0,
                "pitchDeg" to 0.0,
                "lastShotMs" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun updateLobbyPlayer(
        roomId: String,
        callsign: String,
        team: TeamSide,
        weapon: WeaponType,
        avatarColor: AvatarAccent,
        ready: Boolean
    ): Result<Unit> {
        var path = "rooms/$roomId/players"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("rooms").document(roomId).collection("players").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "callsign" to sanitizeCallsign(callsign),
                    "team" to team.name,
                    "weapon" to weapon.name,
                    "avatarColor" to avatarColor.name,
                    "ready" to ready,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun startRoomMatch(roomId: String): Result<Unit> {
        val roomRef = db.collection("rooms").document(roomId)
        return try {
            requireUserId()
            roomRef.update(
                mapOf(
                    "status" to "active",
                    "startedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun finishRoomMatch(
        roomId: String,
        teamCyanScore: Long,
        teamSolarScore: Long,
        winnerId: String?
    ): Result<Unit> {
        val roomRef = db.collection("rooms").document(roomId)
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "status" to "finished",
                "teamCyanScore" to teamCyanScore.coerceAtLeast(0L),
                "teamSolarScore" to teamSolarScore.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!winnerId.isNullOrBlank()) {
                updates["winnerId"] = winnerId.take(128)
            }
            roomRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun syncTeamScores(
        roomId: String,
        teamCyanScore: Long,
        teamSolarScore: Long
    ): Result<Unit> {
        val roomRef = db.collection("rooms").document(roomId)
        return try {
            requireUserId()
            roomRef.update(
                mapOf(
                    "teamCyanScore" to teamCyanScore.coerceAtLeast(0L),
                    "teamSolarScore" to teamSolarScore.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun leaveRoom(roomId: String, isHost: Boolean): Result<Unit> {
        val roomRef = db.collection("rooms").document(roomId)
        return try {
            val uid = requireUserId()
            if (isHost) {
                roomRef.collection("players").document(uid).delete().await()
                roomRef.delete().await()
            } else {
                roomRef.collection("players").document(uid).delete().await()
                roomRef.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayRemove(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun pushPlayerTelemetry(
        roomId: String,
        alive: Boolean,
        hp: Int,
        shield: Int,
        score: Int,
        kills: Int,
        deaths: Int,
        streak: Int,
        posX: Double,
        posY: Double,
        posZ: Double,
        yawDeg: Double,
        pitchDeg: Double,
        lastShotMs: Long
    ): Result<Unit> {
        var path = "rooms/$roomId/players"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("rooms").document(roomId).collection("players").document(uid)
            path = docRef.path
            val normalizedYaw = ((yawDeg % 360.0) + 360.0) % 360.0
            val wrappedYaw = if (normalizedYaw > 180.0) normalizedYaw - 360.0 else normalizedYaw
            docRef.update(
                mapOf(
                    "alive" to alive,
                    "hp" to hp.coerceIn(0, 100).toLong(),
                    "shield" to shield.coerceIn(0, 100).toLong(),
                    "score" to score.coerceIn(0, 100000).toLong(),
                    "kills" to kills.coerceIn(0, 1000).toLong(),
                    "deaths" to deaths.coerceIn(0, 1000).toLong(),
                    "streak" to streak.coerceIn(0, 1000).toLong(),
                    "posX" to posX.coerceIn(-100.0, 100.0),
                    "posY" to posY.coerceIn(-100.0, 100.0),
                    "posZ" to posZ.coerceIn(-100.0, 100.0),
                    "yawDeg" to wrappedYaw.coerceIn(-360.0, 360.0),
                    "pitchDeg" to pitchDeg.coerceIn(-89.0, 89.0),
                    "lastShotMs" to lastShotMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun emitCombatEvent(
        roomId: String,
        type: CombatEventType,
        weapon: WeaponType,
        targetId: String?,
        damage: Int,
        originX: Double,
        originY: Double,
        originZ: Double,
        dirX: Double,
        dirY: Double,
        dirZ: Double
    ): Result<Unit> {
        var path = "rooms/$roomId/events"
        return try {
            val uid = requireUserId()
            val eventRef = db.collection("rooms").document(roomId).collection("events").document()
            path = eventRef.path
            val payload = mutableMapOf<String, Any>(
                "senderId" to uid,
                "roomId" to roomId,
                "type" to type.name,
                "weapon" to weapon.name,
                "damage" to damage.coerceIn(0, 150).toLong(),
                "originX" to originX.coerceIn(-100.0, 100.0),
                "originY" to originY.coerceIn(-100.0, 100.0),
                "originZ" to originZ.coerceIn(-100.0, 100.0),
                "dirX" to dirX.coerceIn(-2.0, 2.0),
                "dirY" to dirY.coerceIn(-2.0, 2.0),
                "dirZ" to dirZ.coerceIn(-2.0, 2.0),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!targetId.isNullOrBlank()) {
                payload["targetId"] = targetId.take(128)
            }
            eventRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun logStreamError(
        error: Throwable,
        op: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: error
        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(toLog, op, path)
        }
    }
}
