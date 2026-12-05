package com.example.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.AuthSessionTracker
import com.example.data.remote.UserProfileDoc
import com.example.data.remote.UserProfileRepository
import com.example.data.remote.UsernameValidator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProfileLoadState {
    data object SignedOut : ProfileLoadState
    data object Loading : ProfileLoadState
    data class Loaded(val profile: UserProfileDoc?) : ProfileLoadState
    data class Error(val message: String) : ProfileLoadState
}

sealed interface UsernameAvailability {
    data object Idle : UsernameAvailability
    data object Checking : UsernameAvailability
    data class Available(val normalized: String) : UsernameAvailability
    data class Taken(val normalized: String) : UsernameAvailability
    data class Invalid(val reason: String) : UsernameAvailability
    data class Error(val message: String) : UsernameAvailability
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val repository = UserProfileRepository(application)

    val currentUser: StateFlow<FirebaseUser?> = AuthSessionTracker.currentUser

    val profileState: StateFlow<ProfileLoadState> = currentUser
        .distinctUntilChangedBy { it?.uid }
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(ProfileLoadState.SignedOut)
            } else {
                repository.observeProfile(user.uid)
                    .map<UserProfileDoc?, ProfileLoadState> { ProfileLoadState.Loaded(it) }
                    .catch { emit(ProfileLoadState.Error(it.message ?: "Unable to load profile.")) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = if (AuthSessionTracker.currentUser.value == null) {
                ProfileLoadState.SignedOut
            } else {
                ProfileLoadState.Loading
            },
        )

    private val _usernameInput = MutableStateFlow("")
    val usernameInput: StateFlow<String> = _usernameInput.asStateFlow()

    private val _availability = MutableStateFlow<UsernameAvailability>(UsernameAvailability.Idle)
    val availability: StateFlow<UsernameAvailability> = _availability.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError.asStateFlow()

    private val _saveSuccessMessage = MutableStateFlow<String?>(null)
    val saveSuccessMessage: StateFlow<String?> = _saveSuccessMessage.asStateFlow()

    private var availabilityCheckJob: Job? = null

    fun refreshAuth() {
        AuthSessionTracker.refresh()
    }

    fun prefillIfEmpty(existingUsername: String?) {
        if (_usernameInput.value.isBlank() && !existingUsername.isNullOrBlank()) {
            _usernameInput.value = existingUsername
        }
    }

    fun onUsernameInputChanged(raw: String) {
        val cleaned = raw.lowercase()
            .filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
            .take(20)
        _usernameInput.value = cleaned
        _saveError.value = null
        _saveSuccessMessage.value = null

        availabilityCheckJob?.cancel()
        if (cleaned.isEmpty()) {
            _availability.value = UsernameAvailability.Idle
            return
        }

        val validationError = UsernameValidator.validate(cleaned)
        if (validationError != null) {
            _availability.value = UsernameAvailability.Invalid(validationError)
            return
        }

        val currentOwned = (profileState.value as? ProfileLoadState.Loaded)?.profile?.username
        if (cleaned == currentOwned) {
            _availability.value = UsernameAvailability.Available(cleaned)
            return
        }

        _availability.value = UsernameAvailability.Checking
        availabilityCheckJob = viewModelScope.launch {
            delay(350L)
            repository.checkAvailability(cleaned)
                .onSuccess { isFree ->
                    if (_usernameInput.value == cleaned) {
                        _availability.value = if (isFree) {
                            UsernameAvailability.Available(cleaned)
                        } else {
                            UsernameAvailability.Taken(cleaned)
                        }
                    }
                }
                .onFailure { err ->
                    if (_usernameInput.value == cleaned) {
                        _availability.value = UsernameAvailability.Error(
                            err.message ?: "Could not verify availability."
                        )
                    }
                }
        }
    }

    fun claimUsername(onClaimed: () -> Unit = {}) {
        val normalized = UsernameValidator.normalize(_usernameInput.value)
        val validationError = UsernameValidator.validate(normalized)
        if (validationError != null) {
            _saveError.value = validationError
            return
        }

        viewModelScope.launch {
            _isSaving.value = true
            _saveError.value = null
            _saveSuccessMessage.value = null

            repository.claimUsername(normalized)
                .onSuccess { profile ->
                    _usernameInput.value = profile.username
                    _availability.value = UsernameAvailability.Available(profile.username)
                    _saveSuccessMessage.value = "Username @${profile.username} is yours."
                    onClaimed()
                }
                .onFailure { err ->
                    _saveError.value = err.message ?: "Could not reserve username."
                }

            _isSaving.value = false
        }
    }
}
