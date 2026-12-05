package com.example.ui.focus

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.FolioCrypto
import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage
import com.example.crypto.UsageHistoryPayload
import com.example.data.local.PersistedRoomSession
import com.example.data.local.RoomSessionStore
import com.example.data.remote.FocusRoomDoc
import com.example.data.remote.FocusRoomRepository
import com.example.data.remote.RoomCodeCollisionException
import com.example.data.remote.SyncControlDoc
import com.example.telemetry.FocusSyncService
import com.example.telemetry.ServiceTelemetrySnapshot
import com.example.telemetry.UsageTelemetryTracker
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class MemberLiveState(
    val uid: String,
    val isSelf: Boolean,
    val live: LiveTelemetryPayload?,
    val recentApps: List<RecentAppUsage>,
    val apps24h: List<RecentAppUsage> = emptyList(),
    val screenTime24hMs: Long = 0L,
    val syncControlEnabled: Boolean,
)

data class ActiveRoomViewState(
    val roomCode: String,
    val memberUids: List<String>,
    val selfState: MemberLiveState,
    val partnerState: MemberLiveState?,
    val localServiceSnapshot: ServiceTelemetrySnapshot,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FocusRoomViewModel(
    private val repository: FocusRoomRepository,
    private val sessionStore: RoomSessionStore,
    val currentUserId: String,
    initialPrefilledCode: String? = null,
) : ViewModel() {

    private val _roomCodeInput = MutableStateFlow(
        initialPrefilledCode?.takeIf { it.isNotBlank() } ?: FocusRoomRepository.generateTenDigitRoomCode()
    )
    val roomCodeInput: StateFlow<String> = _roomCodeInput.asStateFlow()

    private val _passwordInput = MutableStateFlow("")
    val passwordInput: StateFlow<String> = _passwordInput.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _roomClosedNotice = MutableStateFlow<String?>(null)
    val roomClosedNotice: StateFlow<String?> = _roomClosedNotice.asStateFlow()

    private var hasUserEditedCode = !initialPrefilledCode.isNullOrBlank()

    val sessionState: StateFlow<PersistedRoomSession> = sessionStore.sessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = PersistedRoomSession(),
        )

    val activeRoomState: StateFlow<UiState<ActiveRoomViewState?>> = sessionStore.sessionFlow
        .distinctUntilChangedBy { Triple(it.isActive, it.roomCode, it.roomPassword) }
        .flatMapLatest { session ->
            val code = session.roomCode
            val pass = session.roomPassword
            if (!session.isActive || code == null || pass == null) {
                flowOf(UiState.Success(null))
            } else {
                val liveDecryptCache = ConcurrentHashMap<String, LiveTelemetryPayload>()
                val usageDecryptCache = ConcurrentHashMap<String, UsageHistoryPayload>()
                var seenRoomConfirmed = false

                combine(
                    repository.observeRoomState(code),
                    repository.observeLiveSlots(code),
                    repository.observeUsageSlots(code),
                    repository.observeControls(code),
                    FocusSyncService.status,
                ) { roomState, liveDocs, usageDocs, controlDocs, serviceSnap ->
                    val roomDoc = roomState.doc
                    if (roomDoc != null && currentUserId in roomDoc.memberUids) {
                        seenRoomConfirmed = true
                    }
                    val closedOnServer = (!roomState.isFromCache && roomDoc == null) ||
                        (seenRoomConfirmed && roomDoc == null) ||
                        (roomDoc != null && currentUserId !in roomDoc.memberUids)

                    if (closedOnServer) {
                        sessionStore.clearActiveRoom()
                        _passwordInput.value = ""
                        _roomClosedNotice.value = "Room closed — partner disconnected."
                        UiState.Success(null)
                    } else if (roomDoc == null) {
                        UiState.Success(null)
                    } else {
                        val members = roomDoc.memberUids
                        val partnerUid = members.firstOrNull { it != currentUserId }

                        fun decryptLive(uid: String): LiveTelemetryPayload? {
                            val enc = liveDocs.firstOrNull { it.uid == uid }?.enc ?: return null
                            val cacheKey = "$uid|$enc"
                            liveDecryptCache[cacheKey]?.let { return it }
                            return runCatching {
                                val json = FolioCrypto.decrypt(enc, code, pass)
                                FolioCrypto.decodeLivePayload(json)
                            }.getOrNull()?.also { decoded ->
                                if (liveDecryptCache.size > 16) liveDecryptCache.clear()
                                liveDecryptCache[cacheKey] = decoded
                            }
                        }

                        fun decryptUsage(uid: String): UsageHistoryPayload {
                            val enc = usageDocs.firstOrNull { it.uid == uid }?.enc
                                ?: return UsageHistoryPayload()
                            val cacheKey = "$uid|$enc"
                            usageDecryptCache[cacheKey]?.let { return it }
                            return runCatching {
                                val json = FolioCrypto.decrypt(enc, code, pass)
                                FolioCrypto.decodeUsageHistory(json)
                            }.getOrDefault(UsageHistoryPayload()).also { decoded ->
                                if (usageDecryptCache.size > 16) usageDecryptCache.clear()
                                usageDecryptCache[cacheKey] = decoded
                            }
                        }

                        fun controlFor(uid: String): SyncControlDoc? {
                            return controlDocs.firstOrNull { it.targetUid == uid }
                        }

                        val selfLive = decryptLive(currentUserId)
                        val selfUsage = decryptUsage(currentUserId)
                        val selfControl = controlFor(currentUserId)?.syncEnabled ?: serviceSnap.isSyncEnabled

                        val partnerState = partnerUid?.let { pUid ->
                            val partnerLive = decryptLive(pUid)
                            val partnerUsage = decryptUsage(pUid)
                            val partnerRecentClean = partnerUsage.recentApps.filterNot {
                                UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName)
                            }
                            val partnerAppsTodayClean = partnerUsage.apps24h
                                .filterNot { UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName) }
                                .ifEmpty {
                                    partnerRecentClean.sortedByDescending { it.totalDurationMs }
                                }
                            val partnerScreenTimeToday = when {
                                partnerLive != null &&
                                    (partnerLive.updatedAtMs >= partnerUsage.updatedAtMs || partnerUsage.updatedAtMs == 0L) ->
                                    partnerLive.screenTime24hMs
                                partnerUsage.updatedAtMs > 0L -> partnerUsage.screenTime24hMs
                                else -> partnerLive?.screenTime24hMs ?: 0L
                            }
                            MemberLiveState(
                                uid = pUid,
                                isSelf = false,
                                live = partnerLive,
                                recentApps = partnerRecentClean,
                                apps24h = partnerAppsTodayClean,
                                screenTime24hMs = partnerScreenTimeToday,
                                syncControlEnabled = controlFor(pUid)?.syncEnabled ?: true,
                            )
                        }

                        val selfRecentClean = selfUsage.recentApps.filterNot {
                            UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName)
                        }
                        val serviceAppsClean = serviceSnap.apps24h.filterNot {
                            UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName)
                        }
                        val selfAppsTodayClean = when {
                            serviceSnap.isServiceRunning && serviceAppsClean.isNotEmpty() -> serviceAppsClean
                            else -> selfUsage.apps24h
                                .filterNot { UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName) }
                                .ifEmpty {
                                    serviceAppsClean.ifEmpty {
                                        selfRecentClean.sortedByDescending { it.totalDurationMs }
                                    }
                                }
                        }
                        val selfScreenTimeToday = when {
                            serviceSnap.isServiceRunning && serviceSnap.lastSyncedAtMs > 0L ->
                                serviceSnap.screenTime24hMs
                            selfLive != null &&
                                (selfLive.updatedAtMs >= selfUsage.updatedAtMs || selfUsage.updatedAtMs == 0L) ->
                                selfLive.screenTime24hMs
                            selfUsage.updatedAtMs > 0L -> selfUsage.screenTime24hMs
                            else -> serviceSnap.screenTime24hMs
                        }

                        val successState: UiState<ActiveRoomViewState?> = UiState.Success(
                            ActiveRoomViewState(
                                roomCode = code,
                                memberUids = members,
                                selfState = MemberLiveState(
                                    uid = currentUserId,
                                    isSelf = true,
                                    live = selfLive,
                                    recentApps = selfRecentClean,
                                    apps24h = selfAppsTodayClean,
                                    screenTime24hMs = selfScreenTimeToday,
                                    syncControlEnabled = selfControl,
                                ),
                                partnerState = partnerState,
                                localServiceSnapshot = serviceSnap,
                            )
                        )
                        successState
                    }
                }.catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        sessionStore.clearActiveRoom()
                        _roomClosedNotice.value = "Room closed — disconnected cleanly."
                        emit(UiState.Success(null))
                        return@catch
                    }
                    val rootError = firestoreError ?: error
                    emit(UiState.Error(rootError.message ?: "Unable to sync Focus Room."))
                }.flowOn(Dispatchers.Default)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Success(null),
        )

    fun onRoomCodeChanged(value: String) {
        _roomCodeInput.value = value.filter { it in '0'..'9' }.take(10)
        hasUserEditedCode = true
        _actionError.value = null
    }

    fun onPasswordChanged(value: String) {
        _passwordInput.value = value
        _actionError.value = null
    }

    fun generateFreshCode() {
        _roomCodeInput.value = FocusRoomRepository.generateTenDigitRoomCode()
        hasUserEditedCode = false
        _actionError.value = null
    }

    fun ensureGeneratedCodeForCreate() {
        if (hasUserEditedCode || !FocusRoomRepository.ROOM_CODE_REGEX.matches(_roomCodeInput.value)) {
            generateFreshCode()
        }
    }

    fun setConsentAccepted(accepted: Boolean) {
        viewModelScope.launch {
            sessionStore.setConsentAccepted(accepted)
        }
    }

    fun ensureServiceRunningIfActive(context: Context) {
        viewModelScope.launch {
            val session = sessionStore.getSession()
            if (session.isActive && session.consentAccepted) {
                if (!FocusSyncService.status.value.isServiceRunning) {
                    FocusSyncService.start(context)
                } else {
                    FocusSyncService.recheckUnlockState(context)
                }
            }
        }
    }

    fun createRoom(context: Context) {
        if (hasUserEditedCode || !FocusRoomRepository.ROOM_CODE_REGEX.matches(_roomCodeInput.value.trim())) {
            generateFreshCode()
        }
        var code = _roomCodeInput.value.trim()
        val password = _passwordInput.value
        if (!FocusRoomRepository.ROOM_CODE_REGEX.matches(code)) {
            _actionError.value = "Room code must be exactly 10 digits."
            return
        }
        if (password.length < 4) {
            _actionError.value = "Choose a password with at least 4 characters."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            val maxAttempts = 3
            var lastError: Throwable? = null
            var createdCode: String? = null
            for (attempt in 1..maxAttempts) {
                val result = repository.createRoom(code, password)
                if (result.isSuccess) {
                    createdCode = code
                    break
                }
                val err = result.exceptionOrNull()
                lastError = err
                if (err is RoomCodeCollisionException && attempt < maxAttempts) {
                    code = FocusRoomRepository.generateTenDigitRoomCode()
                    _roomCodeInput.value = code
                } else {
                    break
                }
            }
            if (createdCode != null) {
                _roomClosedNotice.value = null
                sessionStore.saveActiveRoom(createdCode, password)
                FocusSyncService.start(context)
            } else {
                _actionError.value = lastError?.message ?: "Could not create room."
            }
            _isBusy.value = false
        }
    }

    fun joinRoom(context: Context) {
        val code = _roomCodeInput.value.trim()
        val password = _passwordInput.value
        if (!FocusRoomRepository.ROOM_CODE_REGEX.matches(code)) {
            _actionError.value = "Enter the 10-digit room code."
            return
        }
        if (password.isBlank()) {
            _actionError.value = "Enter the room password."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            val result = repository.joinRoom(code, password)
            result.onSuccess {
                _roomClosedNotice.value = null
                sessionStore.saveActiveRoom(code, password)
                FocusSyncService.start(context)
            }.onFailure { err ->
                _actionError.value = err.message ?: "Could not join room."
            }
            _isBusy.value = false
        }
    }

    fun toggleMemberSync(
        context: Context,
        roomCode: String,
        targetUid: String,
        memberUids: List<String>,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            _actionError.value = null
            val result = repository.setMemberSyncControl(
                roomCode = roomCode,
                targetUid = targetUid,
                memberUids = memberUids,
                syncEnabled = enabled,
            )
            result.onFailure { err ->
                _actionError.value = err.message ?: "Could not update sync state."
            }
            if (targetUid == currentUserId) {
                sessionStore.setSyncEnabled(enabled)
                val intent = Intent(context, FocusSyncService::class.java).apply {
                    action = FocusSyncService.ACTION_SYNC_TOGGLE
                    putExtra(FocusSyncService.EXTRA_SYNC_ENABLED, enabled)
                }
                context.startService(intent)
            }
        }
    }

    fun retryConnection(context: Context) {
        _actionError.value = null
        ensureServiceRunningIfActive(context)
    }

    fun leaveRoom(context: Context) {
        viewModelScope.launch {
            _isBusy.value = true
            val code = sessionStore.getSession().roomCode
            FocusSyncService.stop(context)
            sessionStore.clearActiveRoom()
            _passwordInput.value = ""
            _roomClosedNotice.value = null
            _isBusy.value = false
            if (!code.isNullOrBlank()) {
                withContext(NonCancellable) {
                    repository.leaveRoom(code)
                }
            }
        }
    }
}
