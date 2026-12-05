package com.example.data.remote

import android.content.Context
import com.example.config.FolioFirebaseConfig
import com.example.crypto.FolioCrypto
import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage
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
import java.security.SecureRandom

open class RoomValidationException(message: String) : Exception(message)
class RoomCodeCollisionException(message: String) : RoomValidationException(message)

sealed interface JoinEligibility {
    data object AlreadyMember : JoinEligibility
    data class CanJoin(val updatedMembers: List<String>) : JoinEligibility
    data object RoomFull : JoinEligibility
}

data class RoomSnapshotState(
    val doc: FocusRoomDoc? = null,
    val isFromCache: Boolean = true,
)

class FocusRoomRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FolioFirebaseConfig.getFirestore(context)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google before entering a Focus Room.")
    }

    suspend fun createRoom(roomCode: String, password: String): Result<FocusRoomDoc> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            if (!ROOM_CODE_REGEX.matches(roomCode)) {
                throw RoomValidationException("Room code must be exactly 10 digits.")
            }
            if (password.length < 4) {
                throw RoomValidationException("Room password must be at least 4 characters.")
            }

            val passHash = FolioCrypto.derivePassHash(roomCode, password)
            val roomRef = db.collection("rooms").document(roomCode)

            db.runTransaction { tx ->
                val existing = tx.get(roomRef)
                if (existing.exists()) {
                    throw RoomCodeCollisionException("A Focus Room with code $roomCode already exists.")
                }
                tx.set(
                    roomRef,
                    mapOf(
                        "passHash" to passHash,
                        "creatorUid" to uid,
                        "memberUids" to listOf(uid),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            db.collection("rooms").document(roomCode)
                .collection("controls").document(uid)
                .set(
                    mapOf(
                        "targetUid" to uid,
                        "memberUids" to listOf(uid),
                        "syncEnabled" to true,
                        "updatedBy" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()

            val created = roomRef.get().await()
                .toObject(FocusRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: FocusRoomDoc(id = roomCode, passHash = passHash, creatorUid = uid, memberUids = listOf(uid))
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RoomValidationException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoom(roomCode: String, password: String): Result<FocusRoomDoc> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            if (!ROOM_CODE_REGEX.matches(roomCode)) {
                throw RoomValidationException("Room code must be exactly 10 digits.")
            }
            if (password.isBlank()) {
                throw RoomValidationException("Please enter the room password.")
            }

            val expectedHash = FolioCrypto.derivePassHash(roomCode, password)
            val roomRef = db.collection("rooms").document(roomCode)

            val finalMembers = db.runTransaction { tx ->
                val snapshot = tx.get(roomRef)
                if (!snapshot.exists()) {
                    throw RoomValidationException("No Focus Room found for code $roomCode.")
                }
                val storedHash = snapshot.getString("passHash") ?: ""
                if (storedHash != expectedHash) {
                    throw RoomValidationException("Incorrect room password.")
                }
                val currentMembers = (snapshot.get("memberUids") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()

                when (val check = evaluateRoomJoinEligibility(currentMembers, uid)) {
                    JoinEligibility.AlreadyMember -> currentMembers
                    JoinEligibility.RoomFull ->
                        throw RoomValidationException("Room is full — Focus Rooms allow at most 2 members.")
                    is JoinEligibility.CanJoin -> {
                        tx.update(
                            roomRef,
                            mapOf(
                                "memberUids" to check.updatedMembers,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        check.updatedMembers
                    }
                }
            }.await()

            db.collection("rooms").document(roomCode)
                .collection("controls").document(uid)
                .set(
                    mapOf(
                        "targetUid" to uid,
                        "memberUids" to finalMembers,
                        "syncEnabled" to true,
                        "updatedBy" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()

            val joined = roomRef.get().await()
                .toObject(FocusRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: FocusRoomDoc(id = roomCode, passHash = expectedHash, memberUids = finalMembers)
            Result.success(joined)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RoomValidationException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeRoomState(roomCode: String): Flow<RoomSnapshotState> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode"
        emitAll(
            db.collection("rooms").document(roomCode)
                .snapshots()
                .map { snapshot ->
                    val doc = if (!snapshot.exists()) null
                    else snapshot.toObject(FocusRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    RoomSnapshotState(
                        doc = doc,
                        isFromCache = snapshot.metadata.isFromCache,
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeRoom(roomCode: String): Flow<FocusRoomDoc?> = observeRoomState(roomCode).map { it.doc }

    fun observeLiveSlots(roomCode: String): Flow<List<EncryptedSlotDoc>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode/live"
        emitAll(
            db.collection("rooms").document(roomCode).collection("live")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(EncryptedSlotDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeUsageSlots(roomCode: String): Flow<List<EncryptedSlotDoc>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode/usage"
        emitAll(
            db.collection("rooms").document(roomCode).collection("usage")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(EncryptedSlotDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeControls(roomCode: String): Flow<List<SyncControlDoc>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode/controls"
        emitAll(
            db.collection("rooms").document(roomCode).collection("controls")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SyncControlDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun publishTelemetry(
        roomCode: String,
        password: String,
        memberUids: List<String>,
        livePayload: LiveTelemetryPayload,
        recentUsage: List<RecentAppUsage>,
        apps24h: List<RecentAppUsage> = emptyList(),
        includeLive: Boolean = true,
        includeUsage: Boolean = true,
    ): Result<Unit> {
        if (!includeLive && !includeUsage) {
            return Result.success(Unit)
        }
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val safeMembers = if (uid in memberUids) memberUids.take(MAX_ROOM_MEMBERS) else listOf(uid)
        val livePath = "rooms/$roomCode/live/$uid"
        return try {
            val roomRef = db.collection("rooms").document(roomCode)
            if (includeLive && includeUsage) {
                val liveEnc = FolioCrypto.encrypt(
                    FolioCrypto.encodeLivePayload(livePayload),
                    roomCode,
                    password,
                )
                val usageEnc = FolioCrypto.encrypt(
                    FolioCrypto.encodeUsageHistory(
                        entries = recentUsage,
                        updatedAtMs = livePayload.updatedAtMs,
                        screenTime24hMs = livePayload.screenTime24hMs,
                        apps24h = apps24h,
                    ),
                    roomCode,
                    password,
                )
                val batch = db.batch()
                batch.set(
                    roomRef.collection("live").document(uid),
                    mapOf(
                        "uid" to uid,
                        "memberUids" to safeMembers,
                        "enc" to liveEnc,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.set(
                    roomRef.collection("usage").document(uid),
                    mapOf(
                        "uid" to uid,
                        "memberUids" to safeMembers,
                        "enc" to usageEnc,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.commit().await()
            } else if (includeLive) {
                val liveEnc = FolioCrypto.encrypt(
                    FolioCrypto.encodeLivePayload(livePayload),
                    roomCode,
                    password,
                )
                roomRef.collection("live").document(uid).set(
                    mapOf(
                        "uid" to uid,
                        "memberUids" to safeMembers,
                        "enc" to liveEnc,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val usageEnc = FolioCrypto.encrypt(
                    FolioCrypto.encodeUsageHistory(
                        entries = recentUsage,
                        updatedAtMs = livePayload.updatedAtMs,
                        screenTime24hMs = livePayload.screenTime24hMs,
                        apps24h = apps24h,
                    ),
                    roomCode,
                    password,
                )
                roomRef.collection("usage").document(uid).set(
                    mapOf(
                        "uid" to uid,
                        "memberUids" to safeMembers,
                        "enc" to usageEnc,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, livePath)
            Result.failure(e)
        }
    }

    suspend fun setMemberSyncControl(
        roomCode: String,
        targetUid: String,
        memberUids: List<String>,
        syncEnabled: Boolean,
    ): Result<Unit> {
        val path = "rooms/$roomCode/controls/$targetUid"
        return try {
            val uid = requireUserId()
            val safeMembers = memberUids.distinct().take(MAX_ROOM_MEMBERS)
            db.collection("rooms").document(roomCode)
                .collection("controls").document(targetUid)
                .set(
                    mapOf(
                        "targetUid" to targetUid,
                        "memberUids" to safeMembers,
                        "syncEnabled" to syncEnabled,
                        "updatedBy" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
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

    suspend fun leaveRoom(roomCode: String): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(roomCode)
            runCatching { roomRef.collection("live").document(uid).delete().await() }
            runCatching { roomRef.collection("usage").document(uid).delete().await() }
            runCatching { roomRef.collection("controls").document(uid).delete().await() }

            db.runTransaction { tx ->
                val snapshot = tx.get(roomRef)
                if (!snapshot.exists()) return@runTransaction
                val currentMembers = (snapshot.get("memberUids") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (uid !in currentMembers) return@runTransaction
                // Closing the room deletes it for both partners so neither is left orphaned.
                tx.delete(roomRef)
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    companion object {
        const val MAX_ROOM_MEMBERS = 2
        val ROOM_CODE_REGEX = Regex("^[0-9]{10}$")

        fun evaluateRoomJoinEligibility(
            currentMembers: List<String>,
            joiningUid: String,
        ): JoinEligibility {
            return when {
                joiningUid in currentMembers -> JoinEligibility.AlreadyMember
                currentMembers.size >= MAX_ROOM_MEMBERS -> JoinEligibility.RoomFull
                else -> JoinEligibility.CanJoin(currentMembers + joiningUid)
            }
        }

        fun generateTenDigitRoomCode(): String {
            val random = SecureRandom()
            val firstDigit = 1 + random.nextInt(9)
            val rest = buildString {
                repeat(9) { append(random.nextInt(10)) }
            }
            return "$firstDigit$rest"
        }
    }
}
