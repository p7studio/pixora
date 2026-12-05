package com.example.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.auth.AuthSessionTracker
import com.example.data.local.RoomSessionStore
import com.example.data.remote.AppUpdateRepository
import com.example.data.remote.DeveloperPopupAd
import com.example.data.remote.RegisteredUsernameEntry
import com.example.data.remote.UpdateCheckUiState
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UserProfileRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class UpdatesViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val repository = AppUpdateRepository(application)
    private val userProfileRepository = UserProfileRepository(application)
    private val sessionStore = RoomSessionStore(application)
    private val auth: FirebaseAuth = Firebase.auth

    private val _updateState = MutableStateFlow<UpdateCheckUiState>(UpdateCheckUiState.Loading)
    val updateState: StateFlow<UpdateCheckUiState> = _updateState.asStateFlow()

    private val _isPublisherSignedIn = MutableStateFlow(checkPublisherSignedIn())
    val isPublisherSignedIn: StateFlow<Boolean> = _isPublisherSignedIn.asStateFlow()

    private val _isPublishing = MutableStateFlow(false)
    val isPublishing: StateFlow<Boolean> = _isPublishing.asStateFlow()

    private val _publishError = MutableStateFlow<String?>(null)
    val publishError: StateFlow<String?> = _publishError.asStateFlow()

    private val _publishSuccessMessage = MutableStateFlow<String?>(null)
    val publishSuccessMessage: StateFlow<String?> = _publishSuccessMessage.asStateFlow()

    private val _registeredUsernames = MutableStateFlow<List<RegisteredUsernameEntry>>(emptyList())
    val registeredUsernames: StateFlow<List<RegisteredUsernameEntry>> = _registeredUsernames.asStateFlow()

    private val _isLoadingUsernames = MutableStateFlow(false)
    val isLoadingUsernames: StateFlow<Boolean> = _isLoadingUsernames.asStateFlow()

    private val _usernamesError = MutableStateFlow<String?>(null)
    val usernamesError: StateFlow<String?> = _usernamesError.asStateFlow()

    private val _lastUsersSyncedAtMs = MutableStateFlow(0L)
    val lastUsersSyncedAtMs: StateFlow<Long> = _lastUsersSyncedAtMs.asStateFlow()

    private val _isUpdatingUsername = MutableStateFlow(false)
    val isUpdatingUsername: StateFlow<Boolean> = _isUpdatingUsername.asStateFlow()

    private val _usernameUpdateError = MutableStateFlow<String?>(null)
    val usernameUpdateError: StateFlow<String?> = _usernameUpdateError.asStateFlow()

    private val _usernameUpdateSuccess = MutableStateFlow<String?>(null)
    val usernameUpdateSuccess: StateFlow<String?> = _usernameUpdateSuccess.asStateFlow()

    private val _blockingActionKey = MutableStateFlow<String?>(null)
    val blockingActionKey: StateFlow<String?> = _blockingActionKey.asStateFlow()

    private val _popupAd = MutableStateFlow<DeveloperPopupAd?>(null)
    val popupAd: StateFlow<DeveloperPopupAd?> = _popupAd.asStateFlow()

    private val _isSavingAd = MutableStateFlow(false)
    val isSavingAd: StateFlow<Boolean> = _isSavingAd.asStateFlow()

    private val _adError = MutableStateFlow<String?>(null)
    val adError: StateFlow<String?> = _adError.asStateFlow()

    private val _adSuccessMessage = MutableStateFlow<String?>(null)
    val adSuccessMessage: StateFlow<String?> = _adSuccessMessage.asStateFlow()

    private var liveUsersObserverJob: Job? = null

    init {
        viewModelScope.launch {
            AuthSessionTracker.currentUser.collect { user ->
                val isPub = UpdateChecker.isPublisherUser(user)
                _isPublisherSignedIn.value = isPub
                if (isPub) {
                    startLiveUsersObserver()
                    loadRegisteredUsernames()
                    loadPopupAd()
                } else {
                    stopLiveUsersObserver()
                    _registeredUsernames.value = emptyList()
                    _usernamesError.value = null
                    _lastUsersSyncedAtMs.value = 0L
                }
            }
        }
        refreshUpdates(forceRefresh = false)
        observeRealtimeUpdates()
    }

    fun refreshPublisherStatus() {
        AuthSessionTracker.refresh()
        val isPub = checkPublisherSignedIn()
        _isPublisherSignedIn.value = isPub
        if (isPub) {
            startLiveUsersObserver()
            if (_registeredUsernames.value.isEmpty() && !_isLoadingUsernames.value) {
                loadRegisteredUsernames()
            }
            if (_popupAd.value == null) {
                loadPopupAd()
            }
        } else {
            stopLiveUsersObserver()
        }
    }

    fun refreshRegisteredUsernames() {
        startLiveUsersObserver()
        loadRegisteredUsernames()
    }

    fun clearUsernameFeedback() {
        _usernameUpdateError.value = null
        _usernameUpdateSuccess.value = null
    }

    fun adminUpdateUsername(
        entry: RegisteredUsernameEntry,
        newUsername: String,
        onUpdated: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _isUpdatingUsername.value = true
            _usernameUpdateError.value = null
            _usernameUpdateSuccess.value = null
            userProfileRepository.adminUpdateUsername(
                targetUid = entry.uid,
                currentUsername = entry.username,
                newRawUsername = newUsername,
                displayName = entry.displayName,
            ).onSuccess { updated ->
                val updatedList = _registeredUsernames.value
                    .filterNot {
                        (entry.uid.isNotBlank() && it.uid == entry.uid) ||
                            it.username.equals(entry.username, ignoreCase = true)
                    }
                    .plus(updated)
                    .sortedBy { it.username }
                _registeredUsernames.value = updatedList
                _lastUsersSyncedAtMs.value = System.currentTimeMillis()
                _usernameUpdateSuccess.value = "Updated @${entry.username} -> @${updated.username}"
                onUpdated()
            }.onFailure { err ->
                _usernameUpdateError.value = err.message ?: "Unable to update username."
            }
            _isUpdatingUsername.value = false
        }
    }

    fun toggleUserBlocked(entry: RegisteredUsernameEntry) {
        val actionKey = entry.uid.ifBlank { entry.username }
        val targetBlocked = !entry.blocked
        viewModelScope.launch {
            _blockingActionKey.value = actionKey
            _usernameUpdateError.value = null
            _usernameUpdateSuccess.value = null
            userProfileRepository.adminSetUserBlocked(
                targetUid = entry.uid,
                username = entry.username,
                displayName = entry.displayName,
                blocked = targetBlocked,
            ).onSuccess { updated ->
                val updatedList = _registeredUsernames.value
                    .filterNot {
                        (updated.uid.isNotBlank() && it.uid == updated.uid) ||
                            it.username.equals(updated.username, ignoreCase = true)
                    }
                    .plus(updated)
                    .sortedBy { it.username }
                _registeredUsernames.value = updatedList
                _lastUsersSyncedAtMs.value = System.currentTimeMillis()
                _usernameUpdateSuccess.value = if (updated.blocked) {
                    "Blocked app access for @${updated.username}."
                } else {
                    "Restored app access for @${updated.username}."
                }
            }.onFailure { err ->
                _usernameUpdateError.value = err.message ?: "Unable to update block status."
            }
            _blockingActionKey.value = null
        }
    }

    fun checkForUpdates() {
        refreshUpdates(forceRefresh = true)
        if (_isPublisherSignedIn.value) {
            startLiveUsersObserver()
            loadRegisteredUsernames()
            loadPopupAd()
        }
    }

    private fun startLiveUsersObserver() {
        if (liveUsersObserverJob?.isActive == true) return
        if (!checkPublisherSignedIn()) return
        liveUsersObserverJob = viewModelScope.launch {
            userProfileRepository.observeAllRegisteredUsers()
                .catch { /* Explicit refresh handles surface error reporting */ }
                .collect { entries ->
                    _registeredUsernames.value = entries
                    _lastUsersSyncedAtMs.value = System.currentTimeMillis()
                    _usernamesError.value = null
                }
        }
    }

    private fun stopLiveUsersObserver() {
        liveUsersObserverJob?.cancel()
        liveUsersObserverJob = null
    }

    private fun loadPopupAd() {
        viewModelScope.launch {
            repository.fetchPopupAd().onSuccess { ad ->
                _popupAd.value = ad
            }
        }
    }

    fun publishPopupAd(
        title: String,
        message: String,
        ctaLabel: String,
        ctaUrl: String,
    ) {
        viewModelScope.launch {
            _isSavingAd.value = true
            _adError.value = null
            _adSuccessMessage.value = null
            repository.publishPopupAd(title, message, ctaLabel, ctaUrl)
                .onSuccess { ad ->
                    _popupAd.value = ad
                    _adSuccessMessage.value = "Popup ad published! Users will see it once per day when opening Pixora."
                }
                .onFailure { err ->
                    _adError.value = err.message ?: "Unable to publish popup ad."
                }
            _isSavingAd.value = false
        }
    }

    fun clearPopupAd() {
        viewModelScope.launch {
            _isSavingAd.value = true
            _adError.value = null
            _adSuccessMessage.value = null
            repository.clearPopupAd()
                .onSuccess { cleared ->
                    _popupAd.value = cleared
                    _adSuccessMessage.value = "Active popup ad turned off."
                }
                .onFailure { err ->
                    _adError.value = err.message ?: "Unable to remove popup ad."
                }
            _isSavingAd.value = false
        }
    }

    private fun loadRegisteredUsernames() {
        if (!checkPublisherSignedIn()) {
            _registeredUsernames.value = emptyList()
            return
        }
        viewModelScope.launch {
            _isLoadingUsernames.value = true
            _usernamesError.value = null
            userProfileRepository.fetchAllRegisteredUsernames(forceServer = true)
                .onSuccess { entries ->
                    _registeredUsernames.value = entries
                    _lastUsersSyncedAtMs.value = System.currentTimeMillis()
                }
                .onFailure { err ->
                    _usernamesError.value = err.message ?: "Unable to load registered usernames."
                }
            _isLoadingUsernames.value = false
        }
    }

    fun publishUpdateBroadcast(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        message: String,
        forceUpdate: Boolean,
        databaseStopped: Boolean,
    ) {
        viewModelScope.launch {
            _isPublishing.value = true
            _publishError.value = null
            _publishSuccessMessage.value = null

            val minSupported = if (forceUpdate && versionCode > 0) versionCode else 0
            val result = repository.publishRelease(
                versionCode = versionCode,
                versionName = versionName,
                downloadUrl = downloadUrl,
                releaseNotes = message,
                forceUpdate = forceUpdate,
                databaseStopped = databaseStopped,
                minSupportedVersionCode = minSupported,
                forceMessage = message,
            )
            result.onSuccess { published ->
                runCatching {
                    sessionStore.saveCachedRelease(published, System.currentTimeMillis())
                }
                _updateState.value = UpdateChecker.resolveCheckState(
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    release = published,
                )
                _publishSuccessMessage.value = buildString {
                    append("Broadcast published for build ${published.latestVersionName}.")
                    if (databaseStopped || forceUpdate) {
                        append(" Older versions are now blocked with your message.")
                    }
                }
            }.onFailure { err ->
                _publishError.value = err.message ?: "Could not broadcast update."
            }
            _isPublishing.value = false
        }
    }

    private fun checkPublisherSignedIn(): Boolean {
        val user = AuthSessionTracker.refresh() ?: auth.currentUser
        return UpdateChecker.isPublisherUser(user)
    }

    private fun observeRealtimeUpdates() {
        viewModelScope.launch {
            repository.observeLatestRelease()
                .catch { /* Handled by explicit refresh fallback */ }
                .collect { release ->
                    val now = System.currentTimeMillis()
                    runCatching { sessionStore.saveCachedRelease(release, now) }
                    _updateState.value = UpdateChecker.resolveCheckState(
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        release = release,
                    )
                }
        }
    }

    private fun refreshUpdates(forceRefresh: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val cached = runCatching { sessionStore.loadCachedRelease() }.getOrNull()
            if (!forceRefresh && cached != null && isReleaseCacheFresh(cached.fetchedAtMs, now)) {
                _updateState.value = UpdateChecker.resolveCheckState(
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    release = cached.release,
                )
                return@launch
            }

            _updateState.value = UpdateCheckUiState.Loading
            repository.fetchLatestRelease()
                .onSuccess { release ->
                    runCatching { sessionStore.saveCachedRelease(release, now) }
                    _updateState.value = UpdateChecker.resolveCheckState(
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        release = release,
                    )
                }
                .onFailure { err ->
                    if (cached != null) {
                        _updateState.value = UpdateChecker.resolveCheckState(
                            currentVersionCode = BuildConfig.VERSION_CODE,
                            currentVersionName = BuildConfig.VERSION_NAME,
                            release = cached.release,
                        )
                    } else {
                        _updateState.value = UpdateCheckUiState.Error(
                            err.message ?: "Unable to check for updates right now."
                        )
                    }
                }
        }
    }

    companion object {
        const val RELEASE_CACHE_TTL_MS = 6 * 60 * 60 * 1000L

        fun isReleaseCacheFresh(fetchedAtMs: Long, nowMs: Long): Boolean {
            return fetchedAtMs in 1..nowMs && (nowMs - fetchedAtMs) < RELEASE_CACHE_TTL_MS
        }
    }
}
