package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.crypto.FolioCrypto
import com.example.crypto.RecentAppUsage
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.UpdateChecker
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.folioDataStore by preferencesDataStore(name = "folio_session")

data class PersistedRoomSession(
    val roomCode: String? = null,
    val roomPassword: String? = null,
    val consentAccepted: Boolean = false,
    val syncEnabled: Boolean = true,
) {
    val isActive: Boolean
        get() = !roomCode.isNullOrBlank() && !roomPassword.isNullOrBlank()
}

data class CachedReleaseState(
    val release: AppReleaseInfo?,
    val fetchedAtMs: Long,
)

class RoomSessionStore(private val context: Context) {
    private val keyRoomCode = stringPreferencesKey("active_room_code")
    private val keyRoomPassword = stringPreferencesKey("active_room_password")
    private val keyConsentAccepted = booleanPreferencesKey("consent_accepted")
    private val keySyncEnabled = booleanPreferencesKey("sync_enabled")
    private val keyUsageHistory = stringPreferencesKey("recent_usage_json")
    private val keyThemeMode = stringPreferencesKey("app_theme_mode")
    private val keyReleaseVersionCode = intPreferencesKey("release_version_code")
    private val keyReleaseVersionName = stringPreferencesKey("release_version_name")
    private val keyReleaseNotes = stringPreferencesKey("release_notes")
    private val keyReleaseDownloadUrl = stringPreferencesKey("release_download_url")
    private val keyReleaseUpdatedAtMs = longPreferencesKey("release_updated_at_ms")
    private val keyReleaseCheckedAtMs = longPreferencesKey("release_checked_at_ms")
    private val keyReleaseForceUpdate = booleanPreferencesKey("release_force_update")
    private val keyReleaseDatabaseStopped = booleanPreferencesKey("release_database_stopped")
    private val keyReleaseMinSupportedVersionCode = intPreferencesKey("release_min_supported_version_code")
    private val keyReleaseForceMessage = stringPreferencesKey("release_force_message")
    private val keyLastNotifiedReleaseStamp = stringPreferencesKey("last_notified_release_stamp")
    private val keyLastPopupAdDayKey = stringPreferencesKey("last_popup_ad_day_key")
    private val keyBlockedAccessUid = stringPreferencesKey("blocked_access_uid")

    val blockedAccessUidFlow: Flow<String?> = context.folioDataStore.data.map { prefs ->
        prefs[keyBlockedAccessUid]
    }

    val themeModeFlow: Flow<AppThemeMode> = context.folioDataStore.data.map { prefs ->
        AppThemeMode.fromRaw(prefs[keyThemeMode])
    }

    val sessionFlow: Flow<PersistedRoomSession> = context.folioDataStore.data.map { prefs ->
        PersistedRoomSession(
            roomCode = prefs[keyRoomCode],
            roomPassword = prefs[keyRoomPassword],
            consentAccepted = prefs[keyConsentAccepted] ?: false,
            syncEnabled = prefs[keySyncEnabled] ?: true,
        )
    }

    suspend fun getSession(): PersistedRoomSession = sessionFlow.first()

    suspend fun saveActiveRoom(roomCode: String, password: String) {
        context.folioDataStore.edit { prefs ->
            prefs[keyRoomCode] = roomCode
            prefs[keyRoomPassword] = password
            prefs[keySyncEnabled] = true
        }
    }

    suspend fun setConsentAccepted(accepted: Boolean) {
        context.folioDataStore.edit { prefs ->
            prefs[keyConsentAccepted] = accepted
        }
    }

    suspend fun setSyncEnabled(enabled: Boolean) {
        context.folioDataStore.edit { prefs ->
            prefs[keySyncEnabled] = enabled
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.folioDataStore.edit { prefs ->
            prefs[keyThemeMode] = mode.name
        }
    }

    suspend fun clearActiveRoom() {
        context.folioDataStore.edit { prefs ->
            prefs.remove(keyRoomCode)
            prefs.remove(keyRoomPassword)
            prefs.remove(keyUsageHistory)
            prefs[keySyncEnabled] = true
        }
    }

    suspend fun saveUsageHistory(
        entries: List<RecentAppUsage>,
        updatedAtMs: Long,
        screenTime24hMs: Long = entries.sumOf { it.totalDurationMs },
        apps24h: List<RecentAppUsage> = emptyList(),
    ) {
        val json = FolioCrypto.encodeUsageHistory(entries, updatedAtMs, screenTime24hMs, apps24h)
        context.folioDataStore.edit { prefs ->
            prefs[keyUsageHistory] = json
        }
    }

    suspend fun loadUsageHistory(): List<RecentAppUsage> {
        val raw = context.folioDataStore.data.first()[keyUsageHistory] ?: return emptyList()
        return runCatching { FolioCrypto.decodeUsageHistory(raw).recentApps }.getOrDefault(emptyList())
    }

    suspend fun saveCachedRelease(release: AppReleaseInfo?, fetchedAtMs: Long) {
        context.folioDataStore.edit { prefs ->
            prefs[keyReleaseCheckedAtMs] = fetchedAtMs
            if (release != null) {
                prefs[keyReleaseVersionCode] = release.latestVersionCode
                prefs[keyReleaseVersionName] = release.latestVersionName
                prefs[keyReleaseNotes] = release.releaseNotes
                prefs[keyReleaseDownloadUrl] = release.downloadUrl
                prefs[keyReleaseUpdatedAtMs] = release.updatedAtMs
                prefs[keyReleaseForceUpdate] = release.forceUpdate
                prefs[keyReleaseDatabaseStopped] = release.databaseStopped
                prefs[keyReleaseMinSupportedVersionCode] = release.minSupportedVersionCode
                prefs[keyReleaseForceMessage] = release.forceMessage
            } else {
                prefs.remove(keyReleaseVersionCode)
                prefs.remove(keyReleaseVersionName)
                prefs.remove(keyReleaseNotes)
                prefs.remove(keyReleaseDownloadUrl)
                prefs.remove(keyReleaseUpdatedAtMs)
                prefs.remove(keyReleaseForceUpdate)
                prefs.remove(keyReleaseDatabaseStopped)
                prefs.remove(keyReleaseMinSupportedVersionCode)
                prefs.remove(keyReleaseForceMessage)
            }
        }
    }

    suspend fun loadCachedRelease(): CachedReleaseState? {
        val prefs = context.folioDataStore.data.first()
        val checkedAt = prefs[keyReleaseCheckedAtMs] ?: return null
        val versionCode = prefs[keyReleaseVersionCode] ?: 0
        val downloadUrl = prefs[keyReleaseDownloadUrl].orEmpty()
        val forceUpdate = prefs[keyReleaseForceUpdate] ?: false
        val databaseStopped = prefs[keyReleaseDatabaseStopped] ?: false
        val minSupported = prefs[keyReleaseMinSupportedVersionCode] ?: 0
        val forceMessage = prefs[keyReleaseForceMessage].orEmpty()
        val hasMetadata = versionCode > 0 || forceUpdate || databaseStopped || minSupported > 0
        val release = if (hasMetadata && UpdateChecker.isValidDownloadUrlOrEmpty(downloadUrl)) {
            AppReleaseInfo(
                latestVersionCode = versionCode,
                latestVersionName = prefs[keyReleaseVersionName].orEmpty()
                    .ifBlank { if (versionCode > 0) versionCode.toString() else "Latest" },
                releaseNotes = prefs[keyReleaseNotes].orEmpty(),
                downloadUrl = downloadUrl,
                updatedAtMs = prefs[keyReleaseUpdatedAtMs] ?: 0L,
                forceUpdate = forceUpdate,
                databaseStopped = databaseStopped,
                minSupportedVersionCode = minSupported,
                forceMessage = forceMessage,
            )
        } else {
            null
        }
        return CachedReleaseState(release = release, fetchedAtMs = checkedAt)
    }

    suspend fun getLastNotifiedReleaseStamp(): String? {
        return context.folioDataStore.data.first()[keyLastNotifiedReleaseStamp]
    }

    suspend fun setLastNotifiedReleaseStamp(stamp: String) {
        context.folioDataStore.edit { prefs ->
            prefs[keyLastNotifiedReleaseStamp] = stamp
        }
    }

    suspend fun getLastPopupAdDayKey(): String? {
        return context.folioDataStore.data.first()[keyLastPopupAdDayKey]
    }

    suspend fun setLastPopupAdDayKey(dayKey: String) {
        context.folioDataStore.edit { prefs ->
            prefs[keyLastPopupAdDayKey] = dayKey
        }
    }

    suspend fun getBlockedAccessUid(): String? {
        return context.folioDataStore.data.first()[keyBlockedAccessUid]
    }

    suspend fun setBlockedAccessUid(uid: String) {
        context.folioDataStore.edit { prefs ->
            prefs[keyBlockedAccessUid] = uid
        }
    }

    suspend fun clearBlockedAccessUid() {
        context.folioDataStore.edit { prefs ->
            prefs.remove(keyBlockedAccessUid)
        }
    }
}
