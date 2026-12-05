package com.example.telemetry

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.config.FolioFirebaseConfig
import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage
import com.example.data.local.RoomSessionStore
import com.example.data.remote.AppUpdateRepository
import com.example.data.remote.FocusRoomRepository
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UserProfileRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ServiceTelemetrySnapshot(
    val isServiceRunning: Boolean = false,
    val isScreenLocked: Boolean = false,
    val isInCall: Boolean = false,
    val isSyncEnabled: Boolean = true,
    val currentAppLabel: String = "",
    val currentPackage: String = "",
    val appOpenedAtMs: Long = 0L,
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val screenTime24hMs: Long = 0L,
    val apps24h: List<RecentAppUsage> = emptyList(),
    val lastSyncedAtMs: Long = 0L,
    val lastLocalUpdateAtMs: Long = 0L,
)

private data class PreparedTelemetryPush(
    val roomCode: String,
    val password: String,
    val memberUids: List<String>,
    val livePayload: LiveTelemetryPayload,
    val plan: PublishPlan,
    val orderedRecent: List<RecentAppUsage>,
    val ordered24h: List<RecentAppUsage>,
)

class FocusSyncService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val publishMutex = Mutex()

    private lateinit var sessionStore: RoomSessionStore
    private lateinit var repository: FocusRoomRepository
    private lateinit var tracker: UsageTelemetryTracker

    private var stateMachine = SyncCadenceStateMachine()
    private var activeRoomCode: String? = null
    private var activePassword: String? = null
    private var currentMemberUids: List<String> = emptyList()

    private var cadenceJob: Job? = null
    private var unlockPollJob: Job? = null
    private var callMonitorJob: Job? = null
    private var roomObserverJob: Job? = null
    private var controlObserverJob: Job? = null
    private var releaseObserverJob: Job? = null
    private var userBlockObserverJob: Job? = null
    private var watchdogJob: Job? = null
    private var screenReceiverRegistered = false
    private var audioManager: AudioManager? = null
    private var audioModeListener: AudioManager.OnModeChangedListener? = null
    private var syncWakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var lockStateEpoch: Long = 0L
    @Volatile
    private var consecutivePushFailures: Int = 0
    @Volatile
    private var pendingUnlockSyncFlush: Boolean = false
    @Volatile
    private var pendingControlEnableUntilMs: Long = 0L
    @Volatile
    private var lastPushCompletedAtMs: Long = 0L
    @Volatile
    private var lastPushStartedAtMs: Long = 0L
    @Volatile
    private var explicitlyStopped: Boolean = false

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val now = System.currentTimeMillis()
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    val epoch = ++lockStateEpoch
                    pendingUnlockSyncFlush = false
                    pendingControlEnableUntilMs = 0L
                    unlockPollJob?.cancel()
                    unlockPollJob = null
                    cadenceJob?.cancel()
                    cadenceJob = null
                    val initialCall = tracker.isDeviceInCall()
                    stateMachine.onScreenOff(now, isInCall = initialCall)
                    updateLocalStatus(now)
                    startLockedCallMonitor(burstCheckOnLock = true)
                    serviceScope.launch {
                        withContext(NonCancellable) {
                            val prepared = stateMutex.withLock {
                                if (lockStateEpoch != epoch) return@withLock null
                                refreshDeviceStats(now)
                                if (lockStateEpoch != epoch) return@withLock null
                                val refreshedCall = tracker.isDeviceInCall()
                                val refreshedLocked = stateMachine.onScreenOff(now, isInCall = refreshedCall)
                                updateLocalStatus(now)
                                preparePushLocked(refreshedLocked, PublishPlan(writeLive = true, writeUsage = true))
                            }
                            if (prepared != null) {
                                executePreparedPush(prepared)
                            }
                        }
                    }
                }
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_USER_UNLOCKED -> {
                    handleDeviceUnlocked(now, trustedUnlock = true)
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (!tracker.isDeviceLockedOrScreenOff()) {
                        handleDeviceUnlocked(now, trustedUnlock = true)
                    } else {
                        startUnlockPollLoop()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        sessionStore = RoomSessionStore(applicationContext)
        repository = FocusRoomRepository(FolioFirebaseConfig.getFirestore(applicationContext))
        tracker = UsageTelemetryTracker(applicationContext)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        syncWakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pixora:FocusSyncTick")?.apply {
                setReferenceCounted(false)
            }
        }.getOrNull()
        ensureNotificationChannel()
        registerScreenReceiver()
        registerAudioModeListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SYNC) {
            explicitlyStopped = true
            stopAndTeardown()
            return START_NOT_STICKY
        }

        // Call startForeground immediately on every start/recover intent so Android 12+ never raises
        // ForegroundServiceDidNotStartInTimeException when started from background Watchdog/Boot.
        startDiscreetForeground()

        when (intent?.action) {
            ACTION_RECOVER_SYNC -> {
                explicitlyStopped = false
                if (activeRoomCode != null) {
                    serviceScope.launch {
                        recoverSyncIfStale()
                    }
                    return START_STICKY
                }
            }
            ACTION_CHECK_UNLOCK_STATE -> {
                if (activeRoomCode != null) {
                    val now = System.currentTimeMillis()
                    if (!tracker.isDeviceLockedOrScreenOff()) {
                        if (stateMachine.isScreenLocked ||
                            pendingUnlockSyncFlush ||
                            (stateMachine.isSyncEnabled && cadenceJob?.isActive != true)
                        ) {
                            handleDeviceUnlocked(now, trustedUnlock = true)
                        }
                    } else if (stateMachine.isScreenLocked && tracker.isScreenInteractive()) {
                        startUnlockPollLoop()
                    }
                    return START_STICKY
                }
            }
            ACTION_SYNC_TOGGLE -> {
                val enabled = intent.getBooleanExtra(EXTRA_SYNC_ENABLED, true)
                serviceScope.launch {
                    val prepared = stateMutex.withLock {
                        val now = System.currentTimeMillis()
                        refreshDeviceStats(now)
                        sessionStore.setSyncEnabled(enabled)
                        val payload = stateMachine.setSyncEnabled(enabled, now)
                        updateLocalStatus(now)
                        val prep = preparePushLocked(payload, PublishPlan(writeLive = true, writeUsage = true))
                        if (stateMachine.shouldRunPeriodicLoop()) {
                            startCadenceLoop()
                        } else {
                            cadenceJob?.cancel()
                            cadenceJob = null
                        }
                        prep
                    }
                    if (prepared != null) {
                        executePreparedPush(prepared)
                    }
                }
                return START_STICKY
            }
        }

        serviceScope.launch {
            val isPublisher = UpdateChecker.isPublisherUser(Firebase.auth.currentUser)
            val currentUid = Firebase.auth.currentUser?.uid
            val cachedBlockedUid = runCatching { sessionStore.getBlockedAccessUid() }.getOrNull()
            if (!isPublisher && currentUid != null && cachedBlockedUid == currentUid) {
                stopAndTeardown()
                return@launch
            }
            val cachedRelease = runCatching { sessionStore.loadCachedRelease()?.release }.getOrNull()
            if (!isPublisher && UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, cachedRelease)) {
                stopAndTeardown()
                return@launch
            }
            if (!PermissionChecker.canUseApp(PermissionChecker.getStatus(applicationContext))) {
                stopAndTeardown()
                return@launch
            }

            // Refresh release gate asynchronously so initial 6s room sync starts in <50ms without blocking
            serviceScope.launch {
                val remoteRelease = runCatching {
                    withTimeoutOrNull(6_000L) {
                        AppUpdateRepository(applicationContext).fetchLatestRelease().getOrNull()
                    }
                }.getOrNull()
                if (remoteRelease != null) {
                    runCatching { sessionStore.saveCachedRelease(remoteRelease, System.currentTimeMillis()) }
                    if (!isPublisher && UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, remoteRelease)) {
                        stopAndTeardown()
                    }
                }
            }

            val initialPush = stateMutex.withLock {
                val session = sessionStore.getSession()
                val uid = Firebase.auth.currentUser?.uid
                if (!session.isActive || !session.consentAccepted || uid.isNullOrBlank()) {
                    stopAndTeardown()
                    return@withLock null
                }
                val roomCode = session.roomCode!!
                val password = session.roomPassword!!
                val history = sessionStore.loadUsageHistory()
                    .filterNot { UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName) }

                activeRoomCode = roomCode
                activePassword = password
                stateMachine = SyncCadenceStateMachine(history)
                val now = System.currentTimeMillis()
                refreshDeviceStats(now)
                val initialCall = tracker.isDeviceInCall()
                if (tracker.isDeviceLockedOrScreenOff()) {
                    stateMachine.setSyncEnabled(session.syncEnabled, now)
                    stateMachine.onScreenOff(now, isInCall = initialCall)
                    startLockedCallMonitor(burstCheckOnLock = true)
                    if (tracker.isScreenInteractive()) {
                        startUnlockPollLoop()
                    }
                } else {
                    pendingUnlockSyncFlush = true
                    pendingControlEnableUntilMs = now + 8_000L
                    stateMachine.onDeviceUnlocked(now, isInCall = initialCall)
                    if (!session.syncEnabled) {
                        sessionStore.setSyncEnabled(true)
                    }
                }
                currentMemberUids = listOf(uid)

                explicitlyStopped = false
                observeRoomMembership(roomCode, uid)
                observeSelfSyncControl(roomCode, uid)
                observeReleaseGate()
                observeUserBlockGate(uid)
                startWatchdogLoop()
                SyncWatchdogReceiver.scheduleNext(applicationContext)

                val prep = if (stateMachine.isScreenLocked) {
                    val lockedPayload = stateMachine.buildLivePayload(
                        now,
                        PermissionChecker.hasUsageStatsPermission(applicationContext),
                    )
                    updateLocalStatus(now)
                    preparePushLocked(lockedPayload, PublishPlan(writeLive = true, writeUsage = true))
                } else {
                    sampleAndPreparePushLocked(forcePush = true, trustUnlocked = true)
                }
                if (stateMachine.shouldRunPeriodicLoop()) {
                    startCadenceLoop()
                }
                prep
            }
            if (initialPush != null) {
                executePreparedPush(initialPush)
            }
        }

        return START_STICKY
    }

    private fun refreshDeviceStats(nowMs: Long) {
        val battery = tracker.readBatteryStatus()
        val usage24h = tracker.compute24hScreenTimeAndRecents(nowMs)
        val inCall = tracker.isDeviceInCall()
        stateMachine.updateDeviceStats(
            batteryPercent = battery.percent,
            isCharging = battery.isCharging,
            snapshot24h = usage24h,
            isInCall = inCall,
            nowMs = nowMs,
        )
    }

    private fun startLockedCallMonitor(burstCheckOnLock: Boolean = false) {
        callMonitorJob?.cancel()
        callMonitorJob = serviceScope.launch {
            var checks = 0
            while (isActive && stateMachine.isScreenLocked && activeRoomCode != null) {
                val shouldKeepPolling = stateMachine.isInCall || (burstCheckOnLock && checks < 5)
                if (!shouldKeepPolling) break
                delay(if (burstCheckOnLock && checks < 5) 1_000L else 2_000L)
                checks++
                if (!isActive || !stateMachine.isScreenLocked) break
                val inCallNow = tracker.isDeviceInCall()
                if (inCallNow != stateMachine.isInCall) {
                    handleCallModeChange()
                }
            }
        }
    }

    private fun handleCallModeChange() {
        val code = activeRoomCode ?: return
        serviceScope.launch {
            val prepared = stateMutex.withLock {
                if (activeRoomCode != code) return@withLock null
                val now = System.currentTimeMillis()
                val inCallNow = tracker.isDeviceInCall()
                val callChanged = stateMachine.updateCallState(inCallNow, now)
                if (!callChanged) return@withLock null
                refreshDeviceStats(now)
                updateLocalStatus(now)
                val payload = stateMachine.buildLivePayload(
                    now,
                    PermissionChecker.hasUsageStatsPermission(applicationContext),
                )
                val prep = preparePushLocked(payload, PublishPlan(writeLive = true, writeUsage = false))
                if (stateMachine.isScreenLocked && stateMachine.isInCall && callMonitorJob?.isActive != true) {
                    startLockedCallMonitor(burstCheckOnLock = false)
                }
                prep
            }
            if (prepared != null) {
                executePreparedPush(prepared)
            }
        }
    }

    private fun startUnlockPollLoop() {
        unlockPollJob?.cancel()
        unlockPollJob = serviceScope.launch {
            var iteration = 0
            while (isActive && stateMachine.isScreenLocked && tracker.isScreenInteractive()) {
                delay(if (iteration < 40) 250L else 750L)
                iteration++
                if (!isActive || !stateMachine.isScreenLocked) break
                if (!tracker.isDeviceLockedOrScreenOff()) {
                    handleDeviceUnlocked(System.currentTimeMillis(), trustedUnlock = true)
                    break
                }
            }
        }
    }

    private fun handleDeviceUnlocked(now: Long, trustedUnlock: Boolean = true) {
        val epoch = ++lockStateEpoch
        unlockPollJob?.cancel()
        unlockPollJob = null
        callMonitorJob?.cancel()
        callMonitorJob = null
        consecutivePushFailures = 0
        pendingUnlockSyncFlush = true
        pendingControlEnableUntilMs = now + 8_000L
        stateMachine.onDeviceUnlocked(now, isInCall = tracker.isDeviceInCall())
        updateLocalStatus(now)

        serviceScope.launch {
            var roomCode: String? = null
            var uid: String? = null
            var members: List<String> = emptyList()

            val firstPush = stateMutex.withLock {
                if (lockStateEpoch != epoch) return@withLock null
                roomCode = activeRoomCode
                uid = Firebase.auth.currentUser?.uid
                if (roomCode == null || uid == null) return@withLock null
                members = currentMemberUids.ifEmpty { listOf(uid!!) }

                val unlockedAt = System.currentTimeMillis()
                refreshDeviceStats(unlockedAt)
                stateMachine.onDeviceUnlocked(unlockedAt, isInCall = tracker.isDeviceInCall())
                sessionStore.setSyncEnabled(true)
                updateLocalStatus(unlockedAt)

                val prep = sampleAndPreparePushLocked(forcePush = true, trustUnlocked = trustedUnlock)
                startCadenceLoop()
                prep
            }
            if (firstPush != null) {
                executePreparedPush(firstPush)
            }

            val resolvedRoom = roomCode ?: return@launch
            val resolvedUid = uid ?: return@launch
            val controlResult = withTimeoutOrNull(8_000L) {
                repository.setMemberSyncControl(
                    roomCode = resolvedRoom,
                    targetUid = resolvedUid,
                    memberUids = members,
                    syncEnabled = true,
                )
            }
            if (controlResult?.isSuccess != true && lockStateEpoch == epoch) {
                delay(1_200L)
                if (lockStateEpoch == epoch) {
                    withTimeoutOrNull(8_000L) {
                        repository.setMemberSyncControl(
                            roomCode = resolvedRoom,
                            targetUid = resolvedUid,
                            memberUids = members,
                            syncEnabled = true,
                        )
                    }
                }
            }
            pendingControlEnableUntilMs = 0L

            // Follow up shortly after keyguard dismissal so resumed foreground app settles
            delay(950L)
            if (lockStateEpoch != epoch) return@launch
            if (tracker.isDeviceLockedOrScreenOff() && tracker.isScreenInteractive()) {
                delay(600L)
            }
            val followUpPush = stateMutex.withLock {
                if (lockStateEpoch == epoch &&
                    stateMachine.shouldRunPeriodicLoop() &&
                    !tracker.isDeviceLockedOrScreenOff()
                ) {
                    sampleAndPreparePushLocked(forcePush = pendingUnlockSyncFlush, trustUnlocked = false)
                } else {
                    null
                }
            }
            if (followUpPush != null) {
                executePreparedPush(followUpPush)
            }
        }
    }

    private fun observeRoomMembership(roomCode: String, uid: String) {
        roomObserverJob?.cancel()
        roomObserverJob = serviceScope.launch {
            var seenConfirmedRoom = false
            repository.observeRoomState(roomCode)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "Room observer error", e)
                }
                .collect { roomState ->
                    val room = roomState.doc
                    if (room != null && uid in room.memberUids) {
                        seenConfirmedRoom = true
                    }
                    val roomClosed = (!roomState.isFromCache && room == null) ||
                        (seenConfirmedRoom && room == null) ||
                        (room != null && uid !in room.memberUids)
                    if (roomClosed) {
                        explicitlyStopped = true
                        runCatching { sessionStore.clearActiveRoom() }
                        stopAndTeardown()
                        return@collect
                    }
                    if (room == null) return@collect
                    val changed = currentMemberUids != room.memberUids
                    currentMemberUids = room.memberUids
                    if (changed) {
                        val prepared = stateMutex.withLock {
                            sampleAndPreparePushLocked(forcePush = true, trustUnlocked = false)
                        }
                        if (prepared != null) {
                            executePreparedPush(prepared)
                        }
                    }
                }
        }
    }

    private fun startWatchdogLoop() {
        if (watchdogJob?.isActive == true) return
        watchdogJob = serviceScope.launch {
            while (isActive && !explicitlyStopped) {
                delay(WATCHDOG_CHECK_INTERVAL_MS)
                if (!isActive || explicitlyStopped) break
                if (activeRoomCode == null) continue
                try {
                    recoverSyncIfStale()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Watchdog loop recovery error", t)
                }
            }
        }
    }

    private suspend fun recoverSyncIfStale() {
        if (explicitlyStopped || activeRoomCode == null) return
        if (!PermissionChecker.canUseApp(PermissionChecker.getStatus(applicationContext))) {
            stopAndTeardown()
            return
        }
        val now = System.currentTimeMillis()
        val lockedNow = tracker.isDeviceLockedOrScreenOff()
        val inCallNow = tracker.isDeviceInCall()

        if (!lockedNow && stateMachine.isScreenLocked) {
            handleDeviceUnlocked(now, trustedUnlock = true)
            return
        }

        val lastAttemptAge = if (lastPushStartedAtMs > 0L) now - lastPushStartedAtMs else Long.MAX_VALUE
        val lastSuccessAge = if (lastPushCompletedAtMs > 0L) now - lastPushCompletedAtMs else Long.MAX_VALUE

        if (!lockedNow && stateMachine.isSyncEnabled) {
            val cadenceDead = cadenceJob?.isActive != true
            val staleRemote = lastSuccessAge > (SYNC_INTERVAL_MS + 1_500L) && lastAttemptAge > SYNC_INTERVAL_MS
            if (cadenceDead || staleRemote) {
                if (lastAttemptAge > 12_000L) {
                    cadenceJob?.cancel()
                    cadenceJob = null
                }
                val prepared = stateMutex.withLock {
                    if (!stateMachine.shouldRunPeriodicLoop()) {
                        stateMachine.onDeviceUnlocked(System.currentTimeMillis(), isInCall = inCallNow)
                    }
                    val prep = sampleAndPreparePushLocked(forcePush = true, trustUnlocked = true)
                    startCadenceLoop()
                    prep
                }
                if (prepared != null) {
                    executePreparedPush(prepared)
                }
            }
        } else if (lockedNow && inCallNow && lastSuccessAge > SYNC_INTERVAL_MS && lastAttemptAge > SYNC_INTERVAL_MS) {
            val prepared = stateMutex.withLock {
                refreshDeviceStats(now)
                val payload = stateMachine.buildLivePayload(
                    now,
                    PermissionChecker.hasUsageStatsPermission(applicationContext),
                )
                updateLocalStatus(now)
                preparePushLocked(payload, PublishPlan(writeLive = true, writeUsage = false))
            }
            if (prepared != null) {
                executePreparedPush(prepared)
            }
        }
    }

    private fun observeReleaseGate() {
        releaseObserverJob?.cancel()
        releaseObserverJob = serviceScope.launch {
            AppUpdateRepository(applicationContext).observeLatestRelease()
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "Release observer error", e)
                }
                .collect { release ->
                    runCatching {
                        sessionStore.saveCachedRelease(release, System.currentTimeMillis())
                    }
                    val isPublisherNow = UpdateChecker.isPublisherUser(Firebase.auth.currentUser)
                    if (!isPublisherNow) {
                        UpdateNotifier.maybeNotifyUpdate(applicationContext, sessionStore, release)
                        if (UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, release)) {
                            stopAndTeardown()
                        }
                    }
                }
        }
    }

    private fun observeUserBlockGate(uid: String) {
        userBlockObserverJob?.cancel()
        userBlockObserverJob = serviceScope.launch {
            UserProfileRepository(applicationContext).observeProfile(uid)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "User block observer error", e)
                }
                .collect { profile ->
                    val isPublisherNow = UpdateChecker.isPublisherUser(Firebase.auth.currentUser)
                    if (isPublisherNow) return@collect
                    if (profile?.blocked == true) {
                        runCatching { sessionStore.setBlockedAccessUid(uid) }
                        stopAndTeardown()
                    } else if (profile != null) {
                        runCatching { sessionStore.clearBlockedAccessUid() }
                    }
                }
        }
    }

    private fun observeSelfSyncControl(roomCode: String, uid: String) {
        controlObserverJob?.cancel()
        controlObserverJob = serviceScope.launch {
            repository.observeControls(roomCode)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "Control observer error", e)
                }
                .collect { controls ->
                    val myControl = controls.firstOrNull { it.targetUid == uid } ?: return@collect
                    if (!myControl.syncEnabled && System.currentTimeMillis() < pendingControlEnableUntilMs) {
                        return@collect
                    }
                    val prepared = stateMutex.withLock {
                        if (myControl.syncEnabled != stateMachine.isSyncEnabled) {
                            val now = System.currentTimeMillis()
                            refreshDeviceStats(now)
                            sessionStore.setSyncEnabled(myControl.syncEnabled)
                            val payload = stateMachine.setSyncEnabled(myControl.syncEnabled, now)
                            updateLocalStatus(now)
                            val prep = preparePushLocked(payload, PublishPlan(writeLive = true, writeUsage = true))
                            if (stateMachine.shouldRunPeriodicLoop()) {
                                startCadenceLoop()
                            } else {
                                cadenceJob?.cancel()
                                cadenceJob = null
                            }
                            prep
                        } else {
                            null
                        }
                    }
                    if (prepared != null) {
                        executePreparedPush(prepared)
                    }
                }
        }
    }

    private fun startCadenceLoop() {
        if (cadenceJob?.isActive == true) return
        cadenceJob = serviceScope.launch {
            var lastTickStartedAtMs = System.currentTimeMillis()
            while (isActive && stateMachine.shouldRunPeriodicLoop()) {
                val jitter = (kotlin.random.Random.nextDouble() * 2.0) - 1.0
                val baseDelayMs = SyncCadenceStateMachine.computeRetryDelayMs(consecutivePushFailures, jitter)
                val targetDelayMs = if (pendingUnlockSyncFlush && consecutivePushFailures <= 4) {
                    minOf(baseDelayMs, 1_500L)
                } else {
                    baseDelayMs
                }
                val elapsedSinceLastTick = (System.currentTimeMillis() - lastTickStartedAtMs).coerceAtLeast(0L)
                val waitMs = if (consecutivePushFailures == 0) {
                    (targetDelayMs - elapsedSinceLastTick).coerceIn(1_000L, targetDelayMs)
                } else {
                    targetDelayMs
                }
                delay(waitMs)
                if (!isActive) break
                lastTickStartedAtMs = System.currentTimeMillis()

                try {
                    var shouldExitLoop = false
                    val prepared = stateMutex.withLock {
                        if (!stateMachine.shouldRunPeriodicLoop()) {
                            shouldExitLoop = true
                            return@withLock null
                        }
                        if (tracker.isDeviceLockedOrScreenOff()) {
                            val now = System.currentTimeMillis()
                            refreshDeviceStats(now)
                            val lockedPayload = stateMachine.onScreenOff(now, isInCall = tracker.isDeviceInCall())
                            updateLocalStatus(now)
                            startLockedCallMonitor(burstCheckOnLock = true)
                            shouldExitLoop = true
                            return@withLock preparePushLocked(
                                lockedPayload,
                                PublishPlan(writeLive = true, writeUsage = true),
                            )
                        }
                        sampleAndPreparePushLocked(forcePush = pendingUnlockSyncFlush, trustUnlocked = false)
                    }
                    if (prepared != null) {
                        executePreparedPush(prepared)
                    }
                    if (shouldExitLoop) {
                        cadenceJob = null
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Cadence tick error; continuing 6s sync", t)
                }
            }
        }
    }

    private suspend fun sampleAndPreparePushLocked(
        forcePush: Boolean,
        trustUnlocked: Boolean = false,
    ): PreparedTelemetryPush? {
        val now = System.currentTimeMillis()
        refreshDeviceStats(now)
        val sample = tracker.sampleCurrentForeground(now, assumeUnlocked = trustUnlocked)

        if (sample.isScreenLocked) {
            val lockedPayload = stateMachine.onScreenOff(now, isInCall = sample.isInCall)
            updateLocalStatus(now)
            startLockedCallMonitor(burstCheckOnLock = true)
            cadenceJob?.cancel()
            cadenceJob = null
            return preparePushLocked(lockedPayload, PublishPlan(writeLive = true, writeUsage = true))
        }

        stateMachine.updateCallState(sample.isInCall, now)
        val switched = stateMachine.onForegroundAppSample(
            packageName = sample.packageName,
            appLabel = sample.appLabel,
            eventOpenedAtMs = sample.appOpenedAtMs,
            nowMs = now,
            hasUsagePermission = sample.hasUsagePermission,
        )

        updateLocalStatus(now)

        val plan = stateMachine.planNextPublish(
            nowMs = now,
            hasUsagePermission = sample.hasUsagePermission,
            memberCount = currentMemberUids.size.coerceAtLeast(1),
            forcePush = forcePush,
            appSwitched = switched,
        )

        if (!plan.shouldWriteAny) return null
        val livePayload = stateMachine.buildLivePayload(now, sample.hasUsagePermission)
        return preparePushLocked(livePayload, plan)
    }

    private suspend fun preparePushLocked(
        livePayload: LiveTelemetryPayload,
        plan: PublishPlan,
    ): PreparedTelemetryPush? {
        if (!plan.shouldWriteAny) return null
        val roomCode = activeRoomCode ?: return null
        val password = activePassword ?: return null
        val uid = Firebase.auth.currentUser?.uid ?: return null
        val members = currentMemberUids.ifEmpty { listOf(uid) }
        val orderedRecent = if (plan.writeUsage) stateMachine.orderedRecentApps() else emptyList()
        val ordered24h = if (plan.writeUsage) stateMachine.ordered24hApps() else emptyList()
        if (plan.writeUsage) {
            runCatching {
                sessionStore.saveUsageHistory(
                    entries = orderedRecent,
                    updatedAtMs = livePayload.updatedAtMs,
                    screenTime24hMs = livePayload.screenTime24hMs,
                    apps24h = ordered24h,
                )
            }
        }
        return PreparedTelemetryPush(
            roomCode = roomCode,
            password = password,
            memberUids = members,
            livePayload = livePayload,
            plan = plan,
            orderedRecent = orderedRecent,
            ordered24h = ordered24h,
        )
    }

    private suspend fun executePreparedPush(prepared: PreparedTelemetryPush) {
        if (!prepared.plan.shouldWriteAny) return
        publishMutex.withLock {
            if (explicitlyStopped || activeRoomCode != prepared.roomCode) return@withLock
            withSyncWakeLock {
                lastPushStartedAtMs = System.currentTimeMillis()
                val result = withTimeoutOrNull(7_500L) {
                    repository.publishTelemetry(
                        roomCode = prepared.roomCode,
                        password = prepared.password,
                        memberUids = prepared.memberUids,
                        livePayload = prepared.livePayload,
                        recentUsage = prepared.orderedRecent,
                        apps24h = prepared.ordered24h,
                        includeLive = prepared.plan.writeLive,
                        includeUsage = prepared.plan.writeUsage,
                    )
                } ?: Result.failure(IllegalStateException("Telemetry sync timed out after 7.5s"))

                if (result.isSuccess) {
                    consecutivePushFailures = 0
                    val completedNow = System.currentTimeMillis()
                    lastPushCompletedAtMs = maxOf(lastPushCompletedAtMs, completedNow)
                    if (prepared.plan.writeLive && !prepared.livePayload.isScreenLocked) {
                        pendingUnlockSyncFlush = false
                    }
                    stateMutex.withLock {
                        stateMachine.markPublished(
                            nowMs = prepared.livePayload.updatedAtMs,
                            hasUsagePermission = prepared.livePayload.hasUsagePermission,
                            memberCount = prepared.memberUids.size,
                            wroteLive = prepared.plan.writeLive,
                            wroteUsage = prepared.plan.writeUsage,
                        )
                    }
                    _status.value = _status.value.copy(
                        lastSyncedAtMs = maxOf(_status.value.lastSyncedAtMs, lastPushCompletedAtMs)
                    )
                    SyncWatchdogReceiver.scheduleNext(applicationContext)
                } else {
                    consecutivePushFailures = (consecutivePushFailures + 1).coerceAtMost(6)
                    SyncWatchdogReceiver.scheduleNext(applicationContext)
                }
            }
        }
    }

    private inline fun <T> withSyncWakeLock(block: () -> T): T {
        val wl = syncWakeLock
        val acquired = runCatching {
            if (wl != null && !wl.isHeld) {
                wl.acquire(9_000L)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        return try {
            block()
        } finally {
            if (acquired) {
                runCatching {
                    if (wl != null && wl.isHeld) wl.release()
                }
            }
        }
    }

    private fun updateLocalStatus(now: Long) {
        val localNow = maxOf(now, System.currentTimeMillis())
        _status.value = ServiceTelemetrySnapshot(
            isServiceRunning = true,
            isScreenLocked = stateMachine.isScreenLocked,
            isInCall = stateMachine.isInCall,
            isSyncEnabled = stateMachine.isSyncEnabled,
            currentAppLabel = stateMachine.currentAppLabel,
            currentPackage = stateMachine.currentPackage,
            appOpenedAtMs = if (stateMachine.isScreenLocked && stateMachine.isInCall && stateMachine.callStartedAtMs > 0L) {
                stateMachine.callStartedAtMs
            } else {
                stateMachine.appOpenedAtMs
            },
            batteryPercent = stateMachine.batteryPercent,
            isCharging = stateMachine.isCharging,
            screenTime24hMs = stateMachine.screenTime24hMs,
            apps24h = stateMachine.ordered24hApps(),
            lastSyncedAtMs = maxOf(_status.value.lastSyncedAtMs, lastPushCompletedAtMs),
            lastLocalUpdateAtMs = maxOf(_status.value.lastLocalUpdateAtMs, localNow),
        )
    }

    private fun startDiscreetForeground() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.sync_notification_title))
            .setContentText(getString(R.string.sync_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        _status.value = _status.value.copy(isServiceRunning = true)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.sync_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.sync_notification_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        screenReceiverRegistered = true
    }

    private fun registerAudioModeListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = audioManager ?: return
            if (audioModeListener != null) return
            val listener = AudioManager.OnModeChangedListener { _ ->
                handleCallModeChange()
            }
            runCatching {
                am.addOnModeChangedListener(ContextCompat.getMainExecutor(this), listener)
                audioModeListener = listener
            }
        }
    }

    private fun stopAndTeardown() {
        explicitlyStopped = true
        unlockPollJob?.cancel()
        unlockPollJob = null
        callMonitorJob?.cancel()
        callMonitorJob = null
        cadenceJob?.cancel()
        cadenceJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        roomObserverJob?.cancel()
        controlObserverJob?.cancel()
        releaseObserverJob?.cancel()
        releaseObserverJob = null
        userBlockObserverJob?.cancel()
        userBlockObserverJob = null
        SyncWatchdogReceiver.cancel(applicationContext)
        _status.value = ServiceTelemetrySnapshot(isServiceRunning = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!explicitlyStopped && activeRoomCode != null) {
            SyncWatchdogReceiver.scheduleNext(applicationContext, 1_500L)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenStateReceiver) }
            screenReceiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioModeListener?.let { listener ->
                runCatching { audioManager?.removeOnModeChangedListener(listener) }
            }
            audioModeListener = null
        }
        runCatching {
            if (syncWakeLock?.isHeld == true) syncWakeLock?.release()
        }
        serviceScope.cancel()
        _status.value = ServiceTelemetrySnapshot(isServiceRunning = false)
        if (!explicitlyStopped && activeRoomCode != null) {
            SyncWatchdogReceiver.scheduleNext(applicationContext, 1_500L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "FocusSyncService"
        private const val CHANNEL_ID = "folio_study_sync"
        private const val NOTIFICATION_ID = 4041
        const val SYNC_INTERVAL_MS = 6_000L
        private const val WATCHDOG_CHECK_INTERVAL_MS = 2_500L

        const val ACTION_START_SYNC = "com.example.telemetry.ACTION_START_SYNC"
        const val ACTION_STOP_SYNC = "com.example.telemetry.ACTION_STOP_SYNC"
        const val ACTION_SYNC_TOGGLE = "com.example.telemetry.ACTION_SYNC_TOGGLE"
        const val ACTION_CHECK_UNLOCK_STATE = "com.example.telemetry.ACTION_CHECK_UNLOCK_STATE"
        const val ACTION_RECOVER_SYNC = "com.example.telemetry.ACTION_RECOVER_SYNC"
        const val EXTRA_SYNC_ENABLED = "extra_sync_enabled"

        private val _status = MutableStateFlow(ServiceTelemetrySnapshot())
        val status: StateFlow<ServiceTelemetrySnapshot> = _status.asStateFlow()

        private fun sendForegroundAction(context: Context, actionName: String) {
            val intent = Intent(context, FocusSyncService::class.java).apply {
                action = actionName
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to dispatch $actionName to FocusSyncService", err)
            }
        }

        fun start(context: Context) {
            sendForegroundAction(context, ACTION_START_SYNC)
        }

        fun recheckUnlockState(context: Context) {
            sendForegroundAction(context, ACTION_CHECK_UNLOCK_STATE)
        }

        fun recoverStaleSync(context: Context) {
            sendForegroundAction(context, ACTION_RECOVER_SYNC)
        }

        fun stop(context: Context) {
            SyncWatchdogReceiver.cancel(context)
            val intent = Intent(context, FocusSyncService::class.java).apply {
                action = ACTION_STOP_SYNC
            }
            runCatching { context.startService(intent) }
        }
    }
}
