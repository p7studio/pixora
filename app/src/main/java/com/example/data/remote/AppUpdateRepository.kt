package com.example.data.remote

import android.content.Context
import com.example.BuildConfig
import com.example.auth.AuthSessionTracker
import com.example.config.FolioFirebaseConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

data class DeveloperPopupAd(
    val isActive: Boolean = false,
    val adId: String = "",
    val title: String = "",
    val message: String = "",
    val ctaLabel: String = "",
    val ctaUrl: String = "",
    val updatedAtMs: Long = 0L,
)

data class AppReleaseInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val releaseNotes: String,
    val downloadUrl: String = "",
    val updatedAtMs: Long = 0L,
    val forceUpdate: Boolean = false,
    val databaseStopped: Boolean = false,
    val minSupportedVersionCode: Int = 0,
    val forceMessage: String = "",
)

object PopupAdPolicy {
    const val MAX_TITLE_LENGTH = 100
    const val MAX_MESSAGE_LENGTH = 500
    const val MAX_CTA_LABEL_LENGTH = 40

    fun localDayKey(nowMs: Long = System.currentTimeMillis()): String {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = nowMs
        val year = cal.get(java.util.Calendar.YEAR)
        val month = cal.get(java.util.Calendar.MONTH) + 1
        val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun shouldShowOnAppOpen(
        ad: DeveloperPopupAd?,
        lastShownDayKey: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (ad == null || !ad.isActive) return false
        if (ad.title.trim().isEmpty()) return false
        if (!UpdateChecker.isValidDownloadUrlOrEmpty(ad.ctaUrl)) return false
        val todayKey = localDayKey(nowMs)
        return lastShownDayKey != todayKey
    }
}

sealed interface UpdateCheckUiState {
    data object Loading : UpdateCheckUiState
    data class UpToDate(
        val currentVersionCode: Int,
        val currentVersionName: String,
        val latestRelease: AppReleaseInfo?,
    ) : UpdateCheckUiState

    data class UpdateAvailable(
        val currentVersionCode: Int,
        val currentVersionName: String,
        val release: AppReleaseInfo,
    ) : UpdateCheckUiState

    data class Error(val message: String) : UpdateCheckUiState
}

object UpdateChecker {
    const val PUBLISHER_EMAIL = "prabhatrsingh16@gmail.com"
    const val CO_PUBLISHER_EMAIL = "ahmadhassanhaha1@gmail.com"
    val PUBLISHER_EMAILS = setOf(
        PUBLISHER_EMAIL,
        CO_PUBLISHER_EMAIL,
    )
    const val MAX_VERSION_CODE = 100_000
    const val MAX_URL_LENGTH = 500
    const val MAX_NOTES_LENGTH = 1_000

    fun isValidHttpsUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim()
        if (url.length < 12 || url.length > MAX_URL_LENGTH) return false
        if (!url.startsWith("https://")) return false
        if (url.any { it.isWhitespace() || it.code < 0x20 }) return false
        val hostAndPath = url.removePrefix("https://")
        val authority = hostAndPath.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.contains('@')) return false
        val host = authority.substringBefore(':')
        if (host.equals("localhost", ignoreCase = true)) return false
        return host.length >= 4 && host.contains('.') && !host.startsWith('.') && !host.endsWith('.') && !host.contains("..")
    }

    fun isValidDownloadUrlOrEmpty(rawUrl: String): Boolean {
        return rawUrl.isBlank() || isValidHttpsUrl(rawUrl)
    }

    fun isMandatoryUpdate(
        currentVersionCode: Int,
        release: AppReleaseInfo?,
    ): Boolean {
        if (release == null) return false
        if (!isValidDownloadUrlOrEmpty(release.downloadUrl)) return false
        if (release.minSupportedVersionCode > 0) {
            return currentVersionCode < release.minSupportedVersionCode
        }
        if (release.databaseStopped) {
            return true
        }
        return release.forceUpdate &&
            (release.latestVersionCode <= 0 || currentVersionCode < release.latestVersionCode)
    }

    fun isUpdateAvailable(
        currentVersionCode: Int,
        release: AppReleaseInfo?,
    ): Boolean {
        if (release == null) return false
        if (!isValidDownloadUrlOrEmpty(release.downloadUrl)) return false
        return isMandatoryUpdate(currentVersionCode, release) ||
            release.latestVersionCode > currentVersionCode
    }

    fun effectiveUpdateMessage(release: AppReleaseInfo?): String {
        val custom = release?.forceMessage?.trim().orEmpty()
            .ifBlank { release?.releaseNotes?.trim().orEmpty() }
        return custom.ifBlank {
            "Database access has been paused for this version of Pixora. Please install the updated Pixora APK shared with you to continue."
        }
    }

    fun isPublisherAccount(email: String?, isEmailVerified: Boolean): Boolean {
        if (!isEmailVerified) return false
        val normalized = email?.trim()?.lowercase() ?: return false
        return normalized in PUBLISHER_EMAILS
    }

    fun isPublisherUser(user: FirebaseUser?): Boolean {
        if (user == null) return false
        val email = AuthSessionTracker.resolveEmail(user)
        return isPublisherAccount(email, AuthSessionTracker.isVerifiedOrGoogle(user))
    }

    fun resolveCheckState(
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        release: AppReleaseInfo?,
    ): UpdateCheckUiState {
        return if (isUpdateAvailable(currentVersionCode, release) && release != null) {
            UpdateCheckUiState.UpdateAvailable(
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                release = release,
            )
        } else {
            UpdateCheckUiState.UpToDate(
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                latestRelease = release,
            )
        }
    }
}

class AppUpdateRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FolioFirebaseConfig.getFirestore(context)
    )

    fun observeLatestRelease(): Flow<AppReleaseInfo?> = callbackFlow {
        val registration = db.collection(COLLECTION_CONFIG)
            .document(DOC_RELEASE)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(parseReleaseSnapshot(snapshot))
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchLatestRelease(): Result<AppReleaseInfo?> {
        val path = "$COLLECTION_CONFIG/$DOC_RELEASE"
        return try {
            val snapshot = db.collection(COLLECTION_CONFIG)
                .document(DOC_RELEASE)
                .get()
                .await()

            if (!snapshot.exists()) {
                return Result.success(null)
            }

            Result.success(parseReleaseSnapshot(snapshot))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    private fun parseReleaseSnapshot(snapshot: DocumentSnapshot): AppReleaseInfo? {
        if (!snapshot.exists()) return null
        val versionCode = (snapshot.getLong("latestVersionCode")?.toInt() ?: 0).coerceAtLeast(0)
        val forceUpdate = snapshot.getBoolean("forceUpdate") ?: false
        val databaseStopped = snapshot.getBoolean("databaseStopped") ?: false
        val minSupportedVersionCode = (snapshot.getLong("minSupportedVersionCode")?.toInt() ?: 0).coerceAtLeast(0)
        val forceMessage = snapshot.getString("forceMessage")?.trim().orEmpty()

        if (versionCode <= 0 && !forceUpdate && !databaseStopped && minSupportedVersionCode <= 0) {
            return null
        }

        val versionName = snapshot.getString("latestVersionName")?.trim().orEmpty()
            .ifBlank { if (versionCode > 0) versionCode.toString() else "Latest" }
        val releaseNotes = snapshot.getString("releaseNotes")?.trim().orEmpty()
        val downloadUrl = snapshot.getString("downloadUrl")?.trim().orEmpty()
        val updatedAtMs = snapshot.getTimestamp("updatedAt")?.toDate()?.time ?: 0L

        if (!UpdateChecker.isValidDownloadUrlOrEmpty(downloadUrl)) {
            return null
        }

        return AppReleaseInfo(
            latestVersionCode = versionCode,
            latestVersionName = versionName,
            releaseNotes = releaseNotes,
            downloadUrl = downloadUrl,
            updatedAtMs = updatedAtMs,
            forceUpdate = forceUpdate,
            databaseStopped = databaseStopped,
            minSupportedVersionCode = minSupportedVersionCode,
            forceMessage = forceMessage,
        )
    }

    suspend fun publishRelease(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        forceUpdate: Boolean = false,
        databaseStopped: Boolean = false,
        minSupportedVersionCode: Int = 0,
        forceMessage: String = "",
    ): Result<AppReleaseInfo> {
        val path = "$COLLECTION_CONFIG/$DOC_RELEASE"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in with Google to publish an update.")
            if (!UpdateChecker.isPublisherUser(user)) {
                throw IllegalStateException("Only a developer account can publish updates.")
            }
            val allowZeroVersion = databaseStopped || forceUpdate || minSupportedVersionCode > 0
            val minAllowedVersion = if (allowZeroVersion) 0 else 1
            if (versionCode !in minAllowedVersion..UpdateChecker.MAX_VERSION_CODE) {
                throw IllegalArgumentException("Version number must be between $minAllowedVersion and ${UpdateChecker.MAX_VERSION_CODE}.")
            }
            val cleanName = versionName.trim().ifBlank { versionCode.toString() }.take(32)
            val cleanUrl = downloadUrl.trim()
            if (!UpdateChecker.isValidDownloadUrlOrEmpty(cleanUrl)) {
                throw IllegalArgumentException("Enter a valid https:// download link, or leave blank for direct APK sharing.")
            }
            val cleanNotes = releaseNotes.trim().take(UpdateChecker.MAX_NOTES_LENGTH)
            val cleanForceMessage = forceMessage.trim().take(UpdateChecker.MAX_NOTES_LENGTH)
            val cleanMinSupported = minSupportedVersionCode.coerceIn(0, UpdateChecker.MAX_VERSION_CODE)

            val payload = mapOf(
                "latestVersionCode" to versionCode,
                "latestVersionName" to cleanName,
                "releaseNotes" to cleanNotes,
                "downloadUrl" to cleanUrl,
                "forceUpdate" to forceUpdate,
                "databaseStopped" to databaseStopped,
                "minSupportedVersionCode" to cleanMinSupported,
                "forceMessage" to cleanForceMessage,
                "updatedBy" to user.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(COLLECTION_CONFIG)
                .document(DOC_RELEASE)
                .set(payload)
                .await()

            Result.success(
                AppReleaseInfo(
                    latestVersionCode = versionCode,
                    latestVersionName = cleanName,
                    releaseNotes = cleanNotes,
                    downloadUrl = cleanUrl,
                    updatedAtMs = System.currentTimeMillis(),
                    forceUpdate = forceUpdate,
                    databaseStopped = databaseStopped,
                    minSupportedVersionCode = cleanMinSupported,
                    forceMessage = cleanForceMessage,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observePopupAd(): Flow<DeveloperPopupAd?> = callbackFlow {
        val registration = db.collection(COLLECTION_CONFIG)
            .document(DOC_POPUP_AD)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(parsePopupAdSnapshot(snapshot))
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchPopupAd(): Result<DeveloperPopupAd?> {
        val path = "$COLLECTION_CONFIG/$DOC_POPUP_AD"
        return try {
            val snapshot = db.collection(COLLECTION_CONFIG)
                .document(DOC_POPUP_AD)
                .get()
                .await()
            if (!snapshot.exists()) {
                return Result.success(null)
            }
            Result.success(parsePopupAdSnapshot(snapshot))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun publishPopupAd(
        title: String,
        message: String,
        ctaLabel: String = "",
        ctaUrl: String = "",
    ): Result<DeveloperPopupAd> {
        val path = "$COLLECTION_CONFIG/$DOC_POPUP_AD"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in with Google to publish an ad.")
            if (!UpdateChecker.isPublisherUser(user)) {
                throw IllegalStateException("Only a developer account can publish ads.")
            }
            val cleanTitle = title.trim().take(PopupAdPolicy.MAX_TITLE_LENGTH)
            if (cleanTitle.isEmpty()) {
                throw IllegalArgumentException("Enter a headline for the popup ad.")
            }
            val cleanMessage = message.trim().take(PopupAdPolicy.MAX_MESSAGE_LENGTH)
            val cleanCtaLabel = ctaLabel.trim().take(PopupAdPolicy.MAX_CTA_LABEL_LENGTH)
            val cleanCtaUrl = ctaUrl.trim()
            if (!UpdateChecker.isValidDownloadUrlOrEmpty(cleanCtaUrl)) {
                throw IllegalArgumentException("Action link must start with https:// or be left blank.")
            }
            val adId = "ad_${System.currentTimeMillis()}"
            val payload = mapOf(
                "isActive" to true,
                "adId" to adId,
                "title" to cleanTitle,
                "message" to cleanMessage,
                "ctaLabel" to cleanCtaLabel,
                "ctaUrl" to cleanCtaUrl,
                "updatedBy" to user.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(COLLECTION_CONFIG)
                .document(DOC_POPUP_AD)
                .set(payload)
                .await()
            Result.success(
                DeveloperPopupAd(
                    isActive = true,
                    adId = adId,
                    title = cleanTitle,
                    message = cleanMessage,
                    ctaLabel = cleanCtaLabel,
                    ctaUrl = cleanCtaUrl,
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun clearPopupAd(): Result<DeveloperPopupAd> {
        val path = "$COLLECTION_CONFIG/$DOC_POPUP_AD"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in with Google first.")
            if (!UpdateChecker.isPublisherUser(user)) {
                throw IllegalStateException("Only a developer account can remove ads.")
            }
            val payload = mapOf(
                "isActive" to false,
                "adId" to "",
                "title" to "",
                "message" to "",
                "ctaLabel" to "",
                "ctaUrl" to "",
                "updatedBy" to user.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(COLLECTION_CONFIG)
                .document(DOC_POPUP_AD)
                .set(payload)
                .await()
            Result.success(DeveloperPopupAd(isActive = false, updatedAtMs = System.currentTimeMillis()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun parsePopupAdSnapshot(snapshot: DocumentSnapshot): DeveloperPopupAd? {
        if (!snapshot.exists()) return null
        val isActive = snapshot.getBoolean("isActive") ?: false
        val adId = snapshot.getString("adId")?.trim().orEmpty()
        val title = snapshot.getString("title")?.trim().orEmpty()
        val message = snapshot.getString("message")?.trim().orEmpty()
        val ctaLabel = snapshot.getString("ctaLabel")?.trim().orEmpty()
        val ctaUrl = snapshot.getString("ctaUrl")?.trim().orEmpty()
        val updatedAtMs = snapshot.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
        if (!UpdateChecker.isValidDownloadUrlOrEmpty(ctaUrl)) return null
        return DeveloperPopupAd(
            isActive = isActive,
            adId = adId,
            title = title,
            message = message,
            ctaLabel = ctaLabel,
            ctaUrl = ctaUrl,
            updatedAtMs = updatedAtMs,
        )
    }

    companion object {
        const val COLLECTION_CONFIG = "app_config"
        const val DOC_RELEASE = "release"
        const val DOC_POPUP_AD = "popup_ad"
    }
}
