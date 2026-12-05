package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.credentials.CredentialManager
import com.example.auth.AuthSessionTracker
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.local.PersistedRoomSession
import com.example.data.local.RoomSessionStore
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.AppUpdateRepository
import com.example.data.remote.DeveloperPopupAd
import com.example.data.remote.PopupAdPolicy
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UserProfileRepository
import com.example.telemetry.FocusSyncService
import com.example.telemetry.PermissionChecker
import com.example.telemetry.UpdateNotifier
import com.example.ui.focus.FocusPortalScreen
import com.example.ui.focus.RequiredPermissionsGateScreen
import com.example.ui.library.BlockedAccessGateScreen
import com.example.ui.library.DeveloperPopupAdDialog
import com.example.ui.library.LibraryScreen
import com.example.ui.library.MandatoryUpdateGateScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.FolioTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

object FolioRoutes {
    const val LIBRARY = "library"
    const val FOCUS_BASE = "focus"
    const val FOCUS_PATTERN = "focus?code={code}"

    fun focusRoute(prefilledCode: String?): String {
        return if (prefilledCode.isNullOrBlank()) {
            FOCUS_BASE
        } else {
            "$FOCUS_BASE?code=$prefilledCode"
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val sessionStore = remember(context) { RoomSessionStore(context) }
            val updateRepository = remember(context) { AppUpdateRepository(context) }
            val userProfileRepository = remember(context) { UserProfileRepository(context) }
            val themeMode by sessionStore.themeModeFlow.collectAsStateWithLifecycle(
                initialValue = AppThemeMode.SYSTEM
            )
            val session by sessionStore.sessionFlow.collectAsStateWithLifecycle(
                initialValue = PersistedRoomSession()
            )
            val cachedBlockedUid by sessionStore.blockedAccessUidFlow.collectAsStateWithLifecycle(
                initialValue = null
            )
            val currentUser by AuthSessionTracker.currentUser.collectAsStateWithLifecycle()
            val isDeveloperBypass = UpdateChecker.isPublisherUser(currentUser)
            val scope = rememberCoroutineScope()
            var mandatoryRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
            var checkingMandatoryUpdate by remember { mutableStateOf(false) }
            var remoteUserBlocked by remember(currentUser?.uid) { mutableStateOf(false) }
            var checkingUserBlockStatus by remember { mutableStateOf(false) }
            var activePopupAdDialog by remember { mutableStateOf<DeveloperPopupAd?>(null) }
            var wasInBackground by remember { mutableStateOf(false) }
            var permissionStatus by remember { mutableStateOf(PermissionChecker.getStatus(context)) }

            suspend fun applyUserBlockedState(uid: String, blocked: Boolean, hasLoadedDoc: Boolean) {
                val isPublisherNow = UpdateChecker.isPublisherUser(AuthSessionTracker.refresh())
                if (isPublisherNow) {
                    remoteUserBlocked = false
                    return
                }
                remoteUserBlocked = blocked
                if (blocked) {
                    runCatching { sessionStore.setBlockedAccessUid(uid) }
                    activePopupAdDialog = null
                    if (FocusSyncService.status.value.isServiceRunning) {
                        FocusSyncService.stop(context)
                    }
                } else if (hasLoadedDoc) {
                    runCatching { sessionStore.clearBlockedAccessUid() }
                }
            }

            suspend fun refreshUserBlockStatus(forceServer: Boolean = true) {
                val uid = AuthSessionTracker.refresh()?.uid ?: return
                checkingUserBlockStatus = true
                userProfileRepository.fetchOwnProfile(uid, forceServer = forceServer)
                    .onSuccess { profile ->
                        if (profile != null) {
                            applyUserBlockedState(uid = uid, blocked = profile.blocked, hasLoadedDoc = true)
                        } else {
                            applyUserBlockedState(uid = uid, blocked = false, hasLoadedDoc = true)
                        }
                    }
                checkingUserBlockStatus = false
            }

            suspend fun applyRemoteRelease(remote: AppReleaseInfo?) {
                runCatching {
                    sessionStore.saveCachedRelease(remote, System.currentTimeMillis())
                }
                val isPublisherNow = UpdateChecker.isPublisherUser(AuthSessionTracker.refresh())
                if (UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, remote) && !isPublisherNow) {
                    mandatoryRelease = remote
                    if (FocusSyncService.status.value.isServiceRunning) {
                        FocusSyncService.stop(context)
                    }
                } else {
                    mandatoryRelease = null
                }
                if (!isPublisherNow) {
                    UpdateNotifier.maybeNotifyUpdate(context, sessionStore, remote)
                }
            }

            suspend fun refreshMandatoryReleaseGate() {
                checkingMandatoryUpdate = true
                val isPublisherNow = UpdateChecker.isPublisherUser(AuthSessionTracker.refresh())
                val cached = runCatching { sessionStore.loadCachedRelease()?.release }.getOrNull()
                if (UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, cached) && !isPublisherNow) {
                    mandatoryRelease = cached
                    if (FocusSyncService.status.value.isServiceRunning) {
                        FocusSyncService.stop(context)
                    }
                }
                updateRepository.fetchLatestRelease()
                    .onSuccess { remote ->
                        applyRemoteRelease(remote)
                    }
                checkingMandatoryUpdate = false
            }

            suspend fun checkPopupAdOnAppOpen() {
                if (UpdateChecker.isPublisherUser(AuthSessionTracker.refresh())) return
                val activeUid = AuthSessionTracker.refresh()?.uid
                if (remoteUserBlocked || (activeUid != null && cachedBlockedUid == activeUid)) return
                if (mandatoryRelease != null) return
                if (!PermissionChecker.canUseApp(PermissionChecker.getStatus(context))) return
                val now = System.currentTimeMillis()
                val todayKey = PopupAdPolicy.localDayKey(now)
                val lastShownDayKey = runCatching { sessionStore.getLastPopupAdDayKey() }.getOrNull()
                if (lastShownDayKey == todayKey) return
                val remoteAd = runCatching { updateRepository.fetchPopupAd().getOrNull() }.getOrNull()
                if (PopupAdPolicy.shouldShowOnAppOpen(remoteAd, lastShownDayKey, now)) {
                    runCatching { sessionStore.setLastPopupAdDayKey(todayKey) }
                    activePopupAdDialog = remoteAd
                }
            }

            val credentialManager = remember(context) { CredentialManager.create(context) }

            LaunchedEffect(Unit) {
                if (AuthSessionTracker.currentUser.value == null) {
                    attemptAutoSignIn(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = { AuthSessionTracker.refresh() },
                        onUnauthenticated = {},
                        scope = scope,
                    )
                }
                permissionStatus = PermissionChecker.getStatus(context)
                refreshMandatoryReleaseGate()
                checkPopupAdOnAppOpen()
                updateRepository.observeLatestRelease().collect { remote ->
                    applyRemoteRelease(remote)
                }
            }

            LaunchedEffect(currentUser?.uid) {
                val uid = currentUser?.uid
                if (uid.isNullOrBlank()) {
                    remoteUserBlocked = false
                    return@LaunchedEffect
                }
                refreshUserBlockStatus(forceServer = true)
                userProfileRepository.observeProfile(uid)
                    .catch { err ->
                        if (err is CancellationException) throw err
                    }
                    .collect { profile ->
                        if (profile != null) {
                            applyUserBlockedState(uid = uid, blocked = profile.blocked, hasLoadedDoc = true)
                        } else {
                            applyUserBlockedState(uid = uid, blocked = false, hasLoadedDoc = true)
                        }
                    }
            }

            LaunchedEffect(permissionStatus.requiredGranted) {
                if (permissionStatus.requiredGranted) {
                    checkPopupAdOnAppOpen()
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            wasInBackground = true
                        }
                        Lifecycle.Event.ON_START -> {
                            permissionStatus = PermissionChecker.getStatus(context)
                            if (wasInBackground) {
                                wasInBackground = false
                                scope.launch {
                                    refreshUserBlockStatus(forceServer = true)
                                    refreshMandatoryReleaseGate()
                                    checkPopupAdOnAppOpen()
                                }
                            }
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            permissionStatus = PermissionChecker.getStatus(context)
                            scope.launch {
                                refreshUserBlockStatus(forceServer = false)
                                refreshMandatoryReleaseGate()
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Keep active room service alive automatically across resume & restarts until Disconnect
            val effectiveUserBlocked = !isDeveloperBypass &&
                currentUser?.uid != null &&
                (remoteUserBlocked || cachedBlockedUid == currentUser?.uid)
            val effectiveBlockingRelease = if (isDeveloperBypass) null else mandatoryRelease
            val canUseApp = PermissionChecker.canUseApp(permissionStatus)
            KeepActiveRoomServiceAlive(
                session = session,
                blockedByGate = effectiveUserBlocked || effectiveBlockingRelease != null || !canUseApp,
                hasRequiredPermissions = canUseApp,
            )

            FolioTheme(themeMode = themeMode) {
                val blockingRelease = effectiveBlockingRelease
                when {
                    effectiveUserBlocked -> {
                        BlockedAccessGateScreen(
                            isChecking = checkingUserBlockStatus,
                            onRetryCheck = {
                                scope.launch { refreshUserBlockStatus(forceServer = true) }
                            },
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = {
                                        remoteUserBlocked = false
                                    },
                                )
                            },
                        )
                    }
                    blockingRelease != null -> {
                        MandatoryUpdateGateScreen(
                            release = blockingRelease,
                            isChecking = checkingMandatoryUpdate,
                            onRetryCheck = {
                                scope.launch { refreshMandatoryReleaseGate() }
                            },
                        )
                    }
                    !canUseApp -> {
                        RequiredPermissionsGateScreen(
                            status = permissionStatus,
                            onRefreshStatus = {
                                permissionStatus = PermissionChecker.getStatus(context)
                            },
                        )
                    }
                    else -> {
                        FolioNavHost(
                            themeMode = themeMode,
                            onThemeModeChange = { mode ->
                                scope.launch { sessionStore.setThemeMode(mode) }
                            },
                        )
                        val adToShow = activePopupAdDialog
                        if (adToShow != null) {
                            DeveloperPopupAdDialog(
                                ad = adToShow,
                                onDismiss = { activePopupAdDialog = null },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeepActiveRoomServiceAlive(
    session: PersistedRoomSession,
    blockedByGate: Boolean,
    hasRequiredPermissions: Boolean,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(session.isActive, session.consentAccepted, blockedByGate, hasRequiredPermissions) {
        if (blockedByGate || !hasRequiredPermissions) {
            if (FocusSyncService.status.value.isServiceRunning) {
                FocusSyncService.stop(context)
            }
            return@LaunchedEffect
        }
        if (session.isActive && session.consentAccepted) {
            if (!FocusSyncService.status.value.isServiceRunning) {
                FocusSyncService.start(context)
            } else {
                FocusSyncService.recoverStaleSync(context)
            }
        }
    }

    DisposableEffect(lifecycleOwner, session.isActive, session.consentAccepted, blockedByGate, hasRequiredPermissions) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                !blockedByGate &&
                hasRequiredPermissions &&
                session.isActive &&
                session.consentAccepted &&
                PermissionChecker.canUseApp(PermissionChecker.getStatus(context))
            ) {
                if (!FocusSyncService.status.value.isServiceRunning) {
                    FocusSyncService.start(context)
                } else {
                    FocusSyncService.recheckUnlockState(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun FolioNavHost(
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = FolioRoutes.LIBRARY,
    ) {
        composable(FolioRoutes.LIBRARY) {
            LibraryScreen(
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                onOpenFocusPortal = { prefilledCode ->
                    navController.navigate(FolioRoutes.focusRoute(prefilledCode)) {
                        launchSingleTop = true
                    }
                }
            )
        }
        composable(
            route = FolioRoutes.FOCUS_PATTERN,
            arguments = listOf(
                navArgument("code") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            ),
            enterTransition = { androidx.compose.animation.EnterTransition.None },
        ) { backStackEntry ->
            val code = backStackEntry.arguments?.getString("code")
            FocusPortalScreen(
                prefilledRoomCode = code,
                onNavigateBackToLibrary = {
                    navController.popBackStack()
                },
            )
        }
    }
}
