package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.config.FolioFirebaseConfig
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UsernameTakenException(message: String) : Exception(message)
class UsernameValidationException(message: String) : Exception(message)

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    val uid: String = "",
    val username: String = "",
    val displayName: String = "",
    val blocked: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

data class RegisteredUsernameEntry(
    val username: String,
    val displayName: String = "",
    val uid: String = "",
    val claimedAtMs: Long = 0L,
    val blocked: Boolean = false,
)

object UsernameValidator {
    val USERNAME_REGEX = Regex("^[a-z0-9_]{3,20}$")

    fun normalize(raw: String): String {
        return raw.trim().lowercase().removePrefix("@")
    }

    /**
     * Returns a user-facing validation error, or null if valid.
     */
    fun validate(raw: String): String? {
        val normalized = normalize(raw)
        return when {
            normalized.length < 3 -> "Username must be at least 3 characters."
            normalized.length > 20 -> "Username can be at most 20 characters."
            !USERNAME_REGEX.matches(normalized) ->
                "Use only lowercase letters, numbers, and underscores (_)."
            else -> null
        }
    }
}

class UserProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FolioFirebaseConfig.getFirestore(context)
    )

    fun observeProfile(uid: String): Flow<UserProfileDoc?> = flow {
        val path = "$COLLECTION_USERS/$uid"
        emitAll(
            db.collection(COLLECTION_USERS).document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfileDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchOwnProfile(
        uid: String,
        forceServer: Boolean = true,
    ): Result<UserProfileDoc?> {
        if (uid.isBlank()) return Result.success(null)
        val path = "$COLLECTION_USERS/$uid"
        return try {
            val source = if (forceServer) Source.SERVER else Source.DEFAULT
            val snap = runCatching {
                db.collection(COLLECTION_USERS).document(uid).get(source).await()
            }.getOrElse { err ->
                if (forceServer) {
                    db.collection(COLLECTION_USERS).document(uid).get(Source.DEFAULT).await()
                } else {
                    throw err
                }
            }
            val profile = if (!snap.exists()) {
                null
            } else {
                snap.toObject(
                    UserProfileDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun checkAvailability(rawUsername: String): Result<Boolean> {
        val normalized = UsernameValidator.normalize(rawUsername)
        val validationError = UsernameValidator.validate(normalized)
        if (validationError != null) {
            return Result.failure(UsernameValidationException(validationError))
        }
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please sign in with Google first."))
        val path = "$COLLECTION_USERNAMES/$normalized"
        return try {
            val snap = db.collection(COLLECTION_USERNAMES).document(normalized).get().await()
            val available = !snap.exists() || snap.getString("uid") == uid
            Result.success(available)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun claimUsername(
        rawUsername: String,
        displayNameOverride: String? = null,
    ): Result<UserProfileDoc> {
        val normalized = UsernameValidator.normalize(rawUsername)
        val validationError = UsernameValidator.validate(normalized)
        if (validationError != null) {
            return Result.failure(UsernameValidationException(validationError))
        }
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Please sign in with Google first."))
        val uid = user.uid
        val cleanDisplayName = (displayNameOverride ?: user.displayName ?: normalized)
            .trim()
            .take(60)

        val userRef = db.collection(COLLECTION_USERS).document(uid)
        val newHandleRef = db.collection(COLLECTION_USERNAMES).document(normalized)
        val path = "$COLLECTION_USERNAMES/$normalized"

        return try {
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val handleSnap = tx.get(newHandleRef)

                if (handleSnap.exists() && handleSnap.getString("uid") != uid) {
                    throw UsernameTakenException("@$normalized is already taken. Choose another username.")
                }

                val previousUsername = userSnap.getString("username")?.trim()?.lowercase()
                if (!previousUsername.isNullOrBlank() && previousUsername != normalized) {
                    tx.delete(db.collection(COLLECTION_USERNAMES).document(previousUsername))
                }

                if (!handleSnap.exists()) {
                    tx.set(
                        newHandleRef,
                        mapOf(
                            "uid" to uid,
                            "username" to normalized,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                if (userSnap.exists()) {
                    if (userSnap.getBoolean("blocked") == true) {
                        throw IllegalStateException("The developer has blocked access to you.")
                    }
                    tx.update(
                        userRef,
                        mapOf(
                            "username" to normalized,
                            "displayName" to cleanDisplayName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.set(
                        userRef,
                        mapOf(
                            "uid" to uid,
                            "username" to normalized,
                            "displayName" to cleanDisplayName,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }.await()

            Result.success(
                UserProfileDoc(
                    uid = uid,
                    username = normalized,
                    displayName = cleanDisplayName,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: UsernameTakenException) {
            Result.failure(e)
        } catch (e: UsernameValidationException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeAllRegisteredUsers(): Flow<List<RegisteredUsernameEntry>> {
        val usersFlow = db.collection(COLLECTION_USERS).snapshots()
        val handlesFlow = db.collection(COLLECTION_USERNAMES).snapshots()
        return combine(usersFlow, handlesFlow) { usersSnap, handlesSnap ->
            mergeFromSnapshots(usersSnap, handlesSnap)
        }
    }

    suspend fun fetchAllRegisteredUsernames(
        forceServer: Boolean = true,
    ): Result<List<RegisteredUsernameEntry>> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Please sign in with Google first."))
        if (!UpdateChecker.isPublisherUser(user)) {
            return Result.failure(IllegalStateException("Developer access is restricted to $PUBLISHER_EMAIL_HINT."))
        }
        val path = COLLECTION_USERNAMES
        return try {
            val source = if (forceServer) Source.SERVER else Source.DEFAULT
            val usersSnap = runCatching { db.collection(COLLECTION_USERS).get(source).await() }
                .getOrElse {
                    if (forceServer) runCatching { db.collection(COLLECTION_USERS).get(Source.DEFAULT).await() }.getOrNull() else null
                }
            val handlesSnap = runCatching { db.collection(COLLECTION_USERNAMES).get(source).await() }
                .getOrElse {
                    if (forceServer) db.collection(COLLECTION_USERNAMES).get(Source.DEFAULT).await() else throw it
                }

            Result.success(mergeFromSnapshots(usersSnap, handlesSnap))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateUsername(
        targetUid: String,
        currentUsername: String,
        newRawUsername: String,
        displayName: String = "",
    ): Result<RegisteredUsernameEntry> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Please sign in with Google first."))
        if (!UpdateChecker.isPublisherUser(user)) {
            return Result.failure(IllegalStateException("Developer access is restricted to $PUBLISHER_EMAIL_HINT."))
        }
        val cleanNew = UsernameValidator.normalize(newRawUsername)
        val validationError = UsernameValidator.validate(cleanNew)
        if (validationError != null) {
            return Result.failure(UsernameValidationException(validationError))
        }
        val cleanOld = UsernameValidator.normalize(currentUsername)

        val resolvedUid = if (targetUid.isNotBlank()) {
            targetUid.trim()
        } else if (cleanOld.isNotBlank()) {
            runCatching {
                db.collection(COLLECTION_USERNAMES).document(cleanOld).get().await().getString("uid").orEmpty()
            }.getOrDefault("")
        } else {
            ""
        }
        if (resolvedUid.isBlank()) {
            return Result.failure(IllegalStateException("User ID could not be resolved for @$cleanOld."))
        }

        val userRef = db.collection(COLLECTION_USERS).document(resolvedUid)
        val newHandleRef = db.collection(COLLECTION_USERNAMES).document(cleanNew)
        val path = "$COLLECTION_USERS/$resolvedUid"

        return try {
            var finalDisplayName = displayName.trim().take(60)
            var isBlockedNow = false
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val newHandleSnap = tx.get(newHandleRef)
                isBlockedNow = userSnap.getBoolean("blocked") == true
                val previousUsername = (userSnap.getString("username")?.trim()?.lowercase())
                    ?.ifBlank { cleanOld }
                    ?: cleanOld
                val oldHandleRef = if (previousUsername.isNotBlank() && previousUsername != cleanNew) {
                    db.collection(COLLECTION_USERNAMES).document(previousUsername)
                } else {
                    null
                }
                val oldHandleSnap = oldHandleRef?.let { tx.get(it) }

                if (newHandleSnap.exists() && newHandleSnap.getString("uid") != resolvedUid) {
                    throw UsernameTakenException("@$cleanNew is already taken by another user.")
                }

                if (oldHandleSnap != null && oldHandleSnap.exists()) {
                    val ownerUid = oldHandleSnap.getString("uid").orEmpty()
                    if (ownerUid.isBlank() || ownerUid == resolvedUid) {
                        tx.delete(oldHandleRef)
                    }
                }

                if (!newHandleSnap.exists()) {
                    tx.set(
                        newHandleRef,
                        mapOf(
                            "uid" to resolvedUid,
                            "username" to cleanNew,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                val existingDisplay = userSnap.getString("displayName")?.trim().orEmpty()
                val safeDisplay = existingDisplay.ifBlank { finalDisplayName }.ifBlank { cleanNew }.take(60)
                finalDisplayName = safeDisplay

                if (userSnap.exists()) {
                    tx.update(
                        userRef,
                        mapOf(
                            "username" to cleanNew,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.set(
                        userRef,
                        mapOf(
                            "uid" to resolvedUid,
                            "username" to cleanNew,
                            "displayName" to safeDisplay,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }.await()

            Result.success(
                RegisteredUsernameEntry(
                    username = cleanNew,
                    displayName = finalDisplayName,
                    uid = resolvedUid,
                    claimedAtMs = System.currentTimeMillis(),
                    blocked = isBlockedNow,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: UsernameTakenException) {
            Result.failure(e)
        } catch (e: UsernameValidationException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun adminSetUserBlocked(
        targetUid: String,
        username: String,
        displayName: String = "",
        blocked: Boolean,
    ): Result<RegisteredUsernameEntry> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Please sign in with Google first."))
        if (!UpdateChecker.isPublisherUser(user)) {
            return Result.failure(IllegalStateException("Developer access is restricted to $PUBLISHER_EMAIL_HINT."))
        }
        val cleanHandle = UsernameValidator.normalize(username)
        val resolvedUid = if (targetUid.isNotBlank()) {
            targetUid.trim()
        } else if (cleanHandle.isNotBlank()) {
            runCatching {
                db.collection(COLLECTION_USERNAMES).document(cleanHandle).get().await().getString("uid").orEmpty()
            }.getOrDefault("")
        } else {
            ""
        }
        if (resolvedUid.isBlank()) {
            return Result.failure(IllegalStateException("User ID could not be resolved for @$cleanHandle."))
        }
        if (blocked && resolvedUid == user.uid) {
            return Result.failure(IllegalStateException("You cannot block your own developer account."))
        }

        val userRef = db.collection(COLLECTION_USERS).document(resolvedUid)
        val path = "$COLLECTION_USERS/$resolvedUid"

        return try {
            var finalUsername = cleanHandle
            var finalDisplayName = displayName.trim().take(60)
            var existingClaimedAtMs = System.currentTimeMillis()
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val storedUsername = userSnap.getString("username")?.trim()?.lowercase().orEmpty()
                val safeUsername = storedUsername.ifBlank { cleanHandle }
                if (UsernameValidator.validate(safeUsername) != null) {
                    throw IllegalStateException("Valid username missing for user ${resolvedUid.take(8)}.")
                }
                finalUsername = safeUsername
                val storedDisplay = userSnap.getString("displayName")?.trim().orEmpty()
                finalDisplayName = storedDisplay.ifBlank { finalDisplayName }.ifBlank { safeUsername }.take(60)
                existingClaimedAtMs = (userSnap.getTimestamp("createdAt") ?: userSnap.getTimestamp("updatedAt"))
                    ?.toDate()?.time ?: existingClaimedAtMs

                if (userSnap.exists()) {
                    tx.update(
                        userRef,
                        mapOf(
                            "blocked" to blocked,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.set(
                        userRef,
                        mapOf(
                            "uid" to resolvedUid,
                            "username" to safeUsername,
                            "displayName" to finalDisplayName,
                            "blocked" to blocked,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }.await()

            Result.success(
                RegisteredUsernameEntry(
                    username = finalUsername,
                    displayName = finalDisplayName,
                    uid = resolvedUid,
                    claimedAtMs = existingClaimedAtMs,
                    blocked = blocked,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun mergeFromSnapshots(
        usersSnap: QuerySnapshot?,
        handlesSnap: QuerySnapshot,
    ): List<RegisteredUsernameEntry> {
        val userEntries = usersSnap?.documents?.mapNotNull { doc ->
            val uname = doc.getString("username")?.trim()?.lowercase().orEmpty()
            if (uname.isBlank()) return@mapNotNull null
            val uid = doc.getString("uid")?.takeIf { it.isNotBlank() } ?: doc.id
            val displayName = doc.getString("displayName")?.trim().orEmpty()
            val ts = (doc.getTimestamp("createdAt") ?: doc.getTimestamp("updatedAt"))?.toDate()?.time ?: 0L
            val isBlocked = doc.getBoolean("blocked") == true
            RegisteredUsernameEntry(
                username = uname,
                displayName = displayName,
                uid = uid,
                claimedAtMs = ts,
                blocked = isBlocked,
            )
        }.orEmpty()

        val handleEntries = handlesSnap.documents.mapNotNull { doc ->
            val uname = doc.getString("username")?.trim()?.lowercase().orEmpty()
                .ifBlank { doc.id.trim().lowercase() }
            if (uname.isBlank()) return@mapNotNull null
            val uid = doc.getString("uid").orEmpty()
            val ts = doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L
            RegisteredUsernameEntry(
                username = uname,
                displayName = "",
                uid = uid,
                claimedAtMs = ts,
            )
        }

        return mergeRegisteredUsernames(userEntries, handleEntries)
    }

    companion object {
        const val COLLECTION_USERS = "users"
        const val COLLECTION_USERNAMES = "usernames"
        private val PUBLISHER_EMAIL_HINT = UpdateChecker.PUBLISHER_EMAILS.joinToString(", ")

        fun mergeRegisteredUsernames(
            userProfiles: List<RegisteredUsernameEntry>,
            reservedHandles: List<RegisteredUsernameEntry>,
        ): List<RegisteredUsernameEntry> {
            val merged = LinkedHashMap<String, RegisteredUsernameEntry>()
            userProfiles.forEach { entry ->
                val clean = entry.username.trim().lowercase()
                if (clean.isNotBlank()) {
                    merged[clean] = entry.copy(username = clean)
                }
            }
            reservedHandles.forEach { entry ->
                val clean = entry.username.trim().lowercase()
                if (clean.isNotBlank()) {
                    val existing = merged[clean]
                    if (existing == null) {
                        merged[clean] = entry.copy(username = clean)
                    } else {
                        merged[clean] = existing.copy(
                            uid = existing.uid.ifBlank { entry.uid },
                            claimedAtMs = if (existing.claimedAtMs > 0L) existing.claimedAtMs else entry.claimedAtMs,
                        )
                    }
                }
            }
            return merged.values.sortedBy { it.username }
        }
    }
}
