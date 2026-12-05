package com.example.ui.focus

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthSessionTracker
import com.example.auth.GoogleSignInButton
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.config.FolioFirebaseConfig
import com.example.crypto.RecentAppUsage
import com.example.data.local.RoomSessionStore
import com.example.data.remote.FocusRoomRepository
import com.example.telemetry.FocusSyncService
import com.example.telemetry.PermissionChecker
import com.example.telemetry.ServiceTelemetrySnapshot
import com.example.telemetry.UsageTelemetryTracker
import com.example.ui.library.ProfileLoadState
import com.example.ui.library.ProfileViewModel
import com.example.ui.theme.AppleCard
import com.example.ui.theme.AppleSegmentedControl
import com.example.ui.theme.BrutalistBlack
import com.example.ui.theme.BrutalistOffWhite
import com.example.ui.theme.IosAlertDialog
import com.example.ui.theme.IosBackdrop
import com.example.ui.theme.IosHairlineDivider
import com.example.ui.theme.IosIconBadge
import com.example.ui.theme.IosIconButton
import com.example.ui.theme.IosPrimaryButton
import com.example.ui.theme.IosSection
import com.example.ui.theme.IosSwitch
import com.example.ui.theme.IosTextField
import com.example.ui.theme.IosTintedButton
import com.example.ui.theme.IosTopBar
import com.example.ui.theme.LocalFolioColors
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import java.util.Locale

private enum class ScreenTimeSheetTarget {
    PARTNER,
    SELF,
}

private enum class RoomEntryMode {
    CREATE,
    JOIN,
}

private enum class RecentAppsOwner {
    PARTNER,
    MINE,
}

@Composable
fun FocusPortalScreen(
    prefilledRoomCode: String?,
    onNavigateBackToLibrary: () -> Unit,
) {
    // Pressing Back NEVER disconnects from the room — it returns safely to Library Shelf
    BackHandler {
        onNavigateBackToLibrary()
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val c = LocalFolioColors.current

    val currentUser by AuthSessionTracker.currentUser.collectAsStateWithLifecycle()
    var authError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { AuthSessionTracker.refresh() },
                onUnauthenticated = {},
                scope = scope,
            )
        }
    }

    IosBackdrop(
        grouped = true,
        modifier = Modifier.fillMaxSize(),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                IosTopBar(
                    title = "Focus Room",
                    backLabel = "Library",
                    onBackClick = onNavigateBackToLibrary,
                    backTestTag = "back_to_library_button",
                    includeStatusBarInsets = true,
                    trailing = {
                        if (currentUser != null) {
                            IosIconButton(
                                onClick = {
                                    signOut(credentialManager, scope)
                                },
                                icon = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out",
                                tint = c.secondaryInk,
                                modifier = Modifier.testTag("sign_out_button"),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                val user = currentUser
                val profileVm: ProfileViewModel = viewModel()
                val profileState by profileVm.profileState.collectAsStateWithLifecycle()

                if (user == null) {
                    AuthGateCard(
                        authError = authError,
                        onAuthSuccess = {
                            authError = null
                            AuthSessionTracker.refresh()
                            profileVm.refreshAuth()
                        },
                        onAuthError = { authError = it },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = 520.dp)
                            .padding(16.dp),
                    )
                } else {
                    val claimedUsername = (profileState as? ProfileLoadState.Loaded)?.profile?.username
                    key(user.uid) {
                        val viewModel: FocusRoomViewModel = viewModel(
                            key = user.uid,
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY])
                                    FocusRoomViewModel(
                                        repository = FocusRoomRepository(FolioFirebaseConfig.getFirestore(app)),
                                        sessionStore = RoomSessionStore(app),
                                        currentUserId = user.uid,
                                        initialPrefilledCode = prefilledRoomCode,
                                    )
                                }
                            },
                        )
                        AuthenticatedFocusFlow(
                            viewModel = viewModel,
                            initialHasPrefilledCode = !prefilledRoomCode.isNullOrBlank(),
                            selfUsername = claimedUsername,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .widthIn(max = 720.dp)
                                .fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthGateCard(
    authError: String?,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    AppleCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        elevated = true,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IosIconBadge(
                icon = Icons.Filled.Lock,
                backgroundColor = c.accent,
                size = 56.dp,
                iconSize = 28.dp,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Sign In Required",
                style = MaterialTheme.typography.headlineMedium,
                color = c.primaryInk,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Sign in with Google to enter or create a private 2-person Focus Room.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.secondaryInk,
                textAlign = TextAlign.Center,
            )
            if (authError != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = authError,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            GoogleSignInButton(
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
            )
        }
    }
}

@Composable
private fun AuthenticatedFocusFlow(
    viewModel: FocusRoomViewModel,
    initialHasPrefilledCode: Boolean,
    selfUsername: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val c = LocalFolioColors.current
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val roomUiState by viewModel.activeRoomState.collectAsStateWithLifecycle()

    var permissionStatus by remember { mutableStateOf(PermissionChecker.getStatus(context)) }
    var passedTrustGate by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = PermissionChecker.getStatus(context)
                viewModel.ensureServiceRunningIfActive(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(session.isActive, session.consentAccepted, permissionStatus.allGranted) {
        if (session.isActive && session.consentAccepted && permissionStatus.allGranted) {
            passedTrustGate = true
            viewModel.ensureServiceRunningIfActive(context)
        }
    }

    val gateSatisfied = passedTrustGate && session.consentAccepted && permissionStatus.allGranted

    if (!gateSatisfied) {
        PermissionTrustGate(
            consentAccepted = session.consentAccepted,
            onConsentToggle = { viewModel.setConsentAccepted(it) },
            onProceed = {
                permissionStatus = PermissionChecker.getStatus(context)
                if (canEnableLiveSync(permissionStatus, session.consentAccepted)) {
                    passedTrustGate = true
                    viewModel.ensureServiceRunningIfActive(context)
                }
            },
            modifier = modifier,
        )
    } else {
        when (val state = roomUiState) {
            UiState.Loading -> {
                RoomEntryCard(
                    viewModel = viewModel,
                    defaultJoinTab = initialHasPrefilledCode,
                    modifier = modifier,
                )
            }
            is UiState.Error -> {
                Column(
                    modifier = modifier.padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = state.message,
                        color = c.negative,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    IosPrimaryButton(
                        onClick = { viewModel.retryConnection(context) },
                        modifier = Modifier.fillMaxWidth(0.7f),
                    ) {
                        Text("Retry Connection", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { viewModel.leaveRoom(context) }) {
                        Text("Disconnect", color = c.negative)
                    }
                }
            }
            is UiState.Success -> {
                val activeRoom = state.data
                if (activeRoom == null) {
                    RoomEntryCard(
                        viewModel = viewModel,
                        defaultJoinTab = initialHasPrefilledCode,
                        modifier = modifier,
                    )
                } else {
                    ActiveFocusRoomDashboard(
                        room = activeRoom,
                        selfUsername = selfUsername,
                        onToggleSync = { targetUid, enabled ->
                            viewModel.toggleMemberSync(
                                context = context,
                                roomCode = activeRoom.roomCode,
                                targetUid = targetUid,
                                memberUids = activeRoom.memberUids,
                                enabled = enabled,
                            )
                        },
                        onDisconnectConfirmed = { viewModel.leaveRoom(context) },
                        modifier = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomEntryCard(
    viewModel: FocusRoomViewModel,
    defaultJoinTab: Boolean,
    modifier: Modifier = Modifier,
) {
    val roomCode by viewModel.roomCodeInput.collectAsStateWithLifecycle()
    val password by viewModel.passwordInput.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val error by viewModel.actionError.collectAsStateWithLifecycle()
    val roomClosedNotice by viewModel.roomClosedNotice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = LocalFolioColors.current

    LaunchedEffect(roomClosedNotice) {
        if (roomClosedNotice != null && FocusSyncService.status.value.isServiceRunning) {
            FocusSyncService.stop(context)
        }
    }

    var entryMode by remember {
        mutableStateOf(if (defaultJoinTab) RoomEntryMode.JOIN else RoomEntryMode.CREATE)
    }
    var showPassword by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "2-Person Focus Room",
            style = MaterialTheme.typography.displaySmall,
            color = c.primaryInk,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        if (roomClosedNotice != null) {
            AppleCard(
                shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = roomClosedNotice!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        IosSection(
            elevated = true,
            footer = "Once connected, your room stays active until you tap Disconnect. Activity is encrypted end-to-end.",
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                AppleSegmentedControl(
                    options = listOf(
                        RoomEntryMode.CREATE to "Create Room",
                        RoomEntryMode.JOIN to "Join Room",
                    ),
                    selected = entryMode,
                    onSelect = { selectedMode ->
                        entryMode = selectedMode
                        if (selectedMode == RoomEntryMode.CREATE) {
                            viewModel.ensureGeneratedCodeForCreate()
                        }
                    },
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (entryMode == RoomEntryMode.CREATE) {
                    IosTextField(
                        value = roomCode,
                        onValueChange = {},
                        readOnly = true,
                        label = "Generated 10-Digit Room Code",
                        placeholder = "0000000000",
                        singleLine = true,
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Room Code", roomCode))
                                    },
                                    modifier = Modifier.testTag("copy_generated_code_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy room code",
                                        tint = c.secondaryInk,
                                    )
                                }
                                IconButton(
                                    onClick = viewModel::generateFreshCode,
                                    modifier = Modifier.testTag("refresh_room_code_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Generate another 10-digit room code",
                                        tint = c.accent,
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("room_code_generated_field"),
                    )
                } else {
                    IosTextField(
                        value = roomCode,
                        onValueChange = viewModel::onRoomCodeChanged,
                        label = "10-Digit Room Code",
                        placeholder = "Enter 10 digits",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("room_code_input"),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                IosTextField(
                    value = password,
                    onValueChange = viewModel::onPasswordChanged,
                    label = "Room Encryption Password",
                    placeholder = "Enter shared password",
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password visibility",
                                tint = c.secondaryInk,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_password_input"),
                )

                if (error != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.negative,
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                IosPrimaryButton(
                    onClick = {
                        if (entryMode == RoomEntryMode.JOIN) {
                            viewModel.joinRoom(context)
                        } else {
                            viewModel.createRoom(context)
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_submit_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = if (entryMode == RoomEntryMode.JOIN) "Join Focus Room" else "Create & Connect",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveFocusRoomDashboard(
    room: ActiveRoomViewState,
    selfUsername: String?,
    onToggleSync: (targetUid: String, enabled: Boolean) -> Unit,
    onDisconnectConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val c = LocalFolioColors.current
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var recentOwner by remember { mutableStateOf(RecentAppsOwner.PARTNER) }
    var screenTimeSheetTarget by remember { mutableStateOf<ScreenTimeSheetTarget?>(null) }

    val activeRecents = if (recentOwner == RecentAppsOwner.MINE || room.partnerState == null) {
        room.selfState.recentApps
    } else {
        room.partnerState.recentApps
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            AppleCard(
                shape = RoundedCornerShape(18.dp),
                elevated = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "ROOM ${room.roomCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.accent,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Group,
                                contentDescription = null,
                                tint = c.positive,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${room.memberUids.size}/2 Connected",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.primaryInk,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Room Code", room.roomCode))
                            },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copy room code",
                                tint = c.accent,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IosTintedButton(
                            onClick = { showDisconnectConfirm = true },
                            tintColor = c.negative,
                            washColor = c.negativeContainer,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("leave_room_button"),
                        ) {
                            Text(
                                text = "Disconnect",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        // Partner Activity Card
        item {
            val partner = room.partnerState
            if (partner == null) {
                AppleCard(
                    shape = RoundedCornerShape(18.dp),
                    elevated = true,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Waiting for Partner",
                            style = MaterialTheme.typography.titleLarge,
                            color = c.primaryInk,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Share code ${room.roomCode} and your room password. Your session stays connected until you tap Disconnect.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.secondaryInk,
                        )
                    }
                }
            } else {
                MemberActivityCard(
                    title = "Partner Focus",
                    memberState = partner,
                    onToggleSync = { enabled -> onToggleSync(partner.uid, enabled) },
                    onOpen24hScreenTime = { screenTimeSheetTarget = ScreenTimeSheetTarget.PARTNER },
                    testTagPrefix = "partner",
                )
            }
        }

        // Self Live Activity Card
        item {
            MemberActivityCard(
                title = if (!selfUsername.isNullOrBlank()) "Your Device (@$selfUsername)" else "Your Device",
                memberState = room.selfState,
                fallbackSnapshot = room.localServiceSnapshot,
                onToggleSync = { enabled -> onToggleSync(room.selfState.uid, enabled) },
                onOpen24hScreenTime = { screenTimeSheetTarget = ScreenTimeSheetTarget.SELF },
                testTagPrefix = "self",
            )
        }

        // Recent Apps Section Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "RECENT APPS",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryInk,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                if (room.partnerState != null) {
                    AppleSegmentedControl(
                        options = listOf(
                            RecentAppsOwner.PARTNER to "Partner",
                            RecentAppsOwner.MINE to "Mine",
                        ),
                        selected = recentOwner,
                        onSelect = { recentOwner = it },
                    )
                }
            }
        }

        if (activeRecents.isEmpty()) {
            item {
                AppleCard(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No app activity recorded yet in this session.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.secondaryInk,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(activeRecents, key = { "${it.packageName}_${it.lastUsedAtMs}" }) { appUsage ->
                RecentAppRow(entry = appUsage)
            }
        }
    }

    val sheetTarget = screenTimeSheetTarget
    if (sheetTarget != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { screenTimeSheetTarget = null },
            sheetState = sheetState,
            containerColor = when {
                c.isBrutalist -> BrutalistOffWhite
                c.isLight -> Color(0xF5F4F7FC)
                else -> Color(0xF213151A)
            },
            contentColor = c.primaryInk,
            shape = if (c.isBrutalist) {
                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
            } else {
                RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            },
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    color = if (c.isBrutalist) BrutalistBlack else c.tertiaryInk.copy(alpha = 0.45f),
                )
            },
        ) {
            ScreenTime24hSheetContent(
                room = room,
                target = sheetTarget,
                onSelectTarget = { screenTimeSheetTarget = it },
                onClose = { screenTimeSheetTarget = null },
            )
        }
    }

    if (showDisconnectConfirm) {
        IosAlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = "Disconnect Room?",
            message = "This stops live syncing and disconnects you from room ${room.roomCode}.",
            confirmLabel = "Disconnect",
            confirmDestructive = true,
            dismissLabel = "Stay",
            onConfirm = {
                showDisconnectConfirm = false
                onDisconnectConfirmed()
            },
        )
    }
}

@Composable
private fun ScreenTime24hSheetContent(
    room: ActiveRoomViewState,
    target: ScreenTimeSheetTarget,
    onSelectTarget: (ScreenTimeSheetTarget) -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalFolioColors.current
    val partner = room.partnerState
    val showPartner = target == ScreenTimeSheetTarget.PARTNER && partner != null
    val memberState = if (showPartner) partner else room.selfState
    val fallback = if (showPartner) null else room.localServiceSnapshot
    val total24hMs = when {
        !showPartner && fallback != null && fallback.isServiceRunning && fallback.lastSyncedAtMs > 0L ->
            fallback.screenTime24hMs
        memberState.live != null -> memberState.live.screenTime24hMs
        memberState.screenTime24hMs > 0L -> memberState.screenTime24hMs
        else -> fallback?.screenTime24hMs ?: 0L
    }
    val breakdown = remember(memberState.apps24h, fallback?.apps24h, memberState.recentApps) {
        val source = when {
            !showPartner && fallback != null && fallback.isServiceRunning && fallback.apps24h.isNotEmpty() -> fallback.apps24h
            memberState.apps24h.isNotEmpty() -> memberState.apps24h
            fallback != null && fallback.apps24h.isNotEmpty() -> fallback.apps24h
            else -> memberState.recentApps
        }
        source
            .filterNot { UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName) }
            .sortedByDescending { it.totalDurationMs }
    }
    val maxAppDurationMs = (breakdown.maxOfOrNull { it.totalDurationMs } ?: 1L).coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Screen Time",
                style = MaterialTheme.typography.headlineMedium,
                color = c.primaryInk,
            )
            TextButton(onClick = onClose) {
                Text("Done", color = c.accent, style = MaterialTheme.typography.titleMedium)
            }
        }

        if (partner != null) {
            Spacer(modifier = Modifier.height(8.dp))
            AppleSegmentedControl(
                options = listOf(
                    ScreenTimeSheetTarget.PARTNER to "Partner",
                    ScreenTimeSheetTarget.SELF to "Your Device",
                ),
                selected = if (showPartner) ScreenTimeSheetTarget.PARTNER else ScreenTimeSheetTarget.SELF,
                onSelect = onSelectTarget,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        AppleCard(
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = if (showPartner) "PARTNER • TODAY" else "YOUR DEVICE • TODAY",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.secondaryInk,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatDuration(total24hMs),
                        style = MaterialTheme.typography.displaySmall,
                        color = c.primaryInk,
                    )
                }
                Surface(
                    shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                    color = c.accentWash,
                    border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                ) {
                    Text(
                        text = "${breakdown.size} apps",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (c.isBrutalist) BrutalistBlack else c.accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (breakdown.isEmpty()) {
            AppleCard(
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "No screen time recorded yet today.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(breakdown, key = { "24h_${it.packageName}" }) { item ->
                    val fraction = (item.totalDurationMs.toFloat() / maxAppDurationMs.toFloat())
                        .coerceIn(0.04f, 1f)
                    AppleCard(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.appLabel.ifBlank { item.packageName },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = c.primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatDuration(item.totalDurationMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = c.secondaryInk,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            val barShape = if (c.isBrutalist) RoundedCornerShape(2.dp) else RoundedCornerShape(50)
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (c.isBrutalist) 7.dp else 5.dp)
                                    .clip(barShape)
                                    .then(if (c.isBrutalist) Modifier.border(1.dp, BrutalistBlack, barShape) else Modifier),
                                color = c.accent,
                                trackColor = c.progressTrack,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberActivityCard(
    title: String,
    memberState: MemberLiveState,
    fallbackSnapshot: ServiceTelemetrySnapshot? = null,
    onToggleSync: (Boolean) -> Unit,
    onOpen24hScreenTime: () -> Unit,
    testTagPrefix: String,
) {
    val c = LocalFolioColors.current
    val live = memberState.live
    val freshLocal = fallbackSnapshot?.takeIf {
        it.isServiceRunning && (
            live == null ||
                maxOf(it.lastSyncedAtMs, it.lastLocalUpdateAtMs) >= live.updatedAtMs ||
                (!it.isScreenLocked && live.isScreenLocked)
            )
    }
    val isLocked = freshLocal?.isScreenLocked
        ?: live?.isScreenLocked
        ?: fallbackSnapshot?.isScreenLocked
        ?: false
    val isPaused = if (freshLocal != null) {
        !freshLocal.isSyncEnabled || !memberState.syncControlEnabled
    } else {
        !memberState.syncControlEnabled || (live?.syncPaused ?: false)
    }
    val isInCall = !isPaused && (
        if (freshLocal != null) {
            freshLocal.isInCall
        } else {
            live?.isInCall ?: fallbackSnapshot?.isInCall ?: false
        }
    )
    val batteryPercent = live?.batteryPercent?.takeIf { it in 0..100 }
        ?: fallbackSnapshot?.batteryPercent?.takeIf { it in 0..100 }
        ?: -1
    val isCharging = if (live != null && live.batteryPercent >= 0) {
        live.isCharging
    } else {
        fallbackSnapshot?.isCharging ?: false
    }
    val screenTime24hMs = when {
        freshLocal != null && freshLocal.lastSyncedAtMs > 0L -> freshLocal.screenTime24hMs
        live != null -> live.screenTime24hMs
        memberState.screenTime24hMs > 0L -> memberState.screenTime24hMs
        else -> fallbackSnapshot?.screenTime24hMs ?: 0L
    }
    val rawCallApp = when {
        freshLocal != null && freshLocal.currentAppLabel.isNotBlank() && freshLocal.currentAppLabel != "Screen Locked" -> freshLocal.currentAppLabel
        live != null && live.appLabel.isNotBlank() && live.appLabel != "Screen Locked" -> live.appLabel
        fallbackSnapshot != null && fallbackSnapshot.currentAppLabel.isNotBlank() && fallbackSnapshot.currentAppLabel != "Screen Locked" -> fallbackSnapshot.currentAppLabel
        else -> ""
    }
    // Keep active calls visible even when the screen is locked; otherwise surface "Screen Locked" clearly
    val appLabel = when {
        isLocked && isInCall -> if (rawCallApp.isNotBlank()) "On Call • $rawCallApp" else "On a Call"
        isLocked -> "Screen Locked"
        isPaused -> "Sync Paused"
        freshLocal != null && freshLocal.currentAppLabel.isNotBlank() -> freshLocal.currentAppLabel
        live != null && live.appLabel.isNotBlank() -> live.appLabel
        fallbackSnapshot != null && fallbackSnapshot.currentAppLabel.isNotBlank() -> fallbackSnapshot.currentAppLabel
        else -> "Waiting for telemetry…"
    }
    val packageName = when {
        isPaused -> ""
        isLocked && !isInCall -> ""
        freshLocal != null && freshLocal.currentPackage.isNotBlank() -> freshLocal.currentPackage
        else -> live?.packageName ?: fallbackSnapshot?.currentPackage ?: ""
    }
    val openedAtMs = when {
        freshLocal != null && freshLocal.appOpenedAtMs > 0L -> freshLocal.appOpenedAtMs
        else -> live?.appOpenedAtMs ?: fallbackSnapshot?.appOpenedAtMs ?: 0L
    }
    val timerActive = !isPaused && openedAtMs > 0L && (!isLocked || isInCall)
    val updatedAtMs = when {
        freshLocal != null && freshLocal.lastSyncedAtMs > 0L -> freshLocal.lastSyncedAtMs
        live != null -> live.updatedAtMs
        else -> fallbackSnapshot?.lastSyncedAtMs ?: 0L
    }
    val statusAccent = when {
        isInCall -> c.positive
        isLocked -> c.negative
        isPaused -> c.secondaryInk
        else -> c.positive
    }
    val statusHeadline = when {
        isLocked && isInCall -> "Locked • On Call"
        isLocked -> "Locked"
        isPaused -> "Paused"
        isInCall -> "Unlocked • On Call"
        else -> "Unlocked"
    }

    val displayTitle = if (title == "Your iPhone") "Your Device" else title

    AppleCard(
        shape = RoundedCornerShape(22.dp),
        elevated = true,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Card Header Row with native iOS Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = c.primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (memberState.syncControlEnabled) "Sync" else "Off",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IosSwitch(
                        checked = memberState.syncControlEnabled,
                        onCheckedChange = onToggleSync,
                        modifier = Modifier.testTag("${testTagPrefix}_sync_switch"),
                    )
                }
            }

            IosHairlineDivider(startIndent = 16.dp)

            // Centered Status Hero
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val heroStatusShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else CircleShape
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(heroStatusShape)
                        .background(statusAccent.copy(alpha = if (c.isBrutalist) 0.18f else 0.14f))
                        .then(if (c.isBrutalist) Modifier.border(2.dp, BrutalistBlack, heroStatusShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            isInCall -> Icons.Filled.Call
                            isLocked -> Icons.Filled.Lock
                            isPaused -> Icons.Filled.PauseCircle
                            else -> Icons.Filled.LockOpen
                        },
                        contentDescription = when {
                            isLocked && isInCall -> "Device is locked on a call"
                            isInCall -> "Device is on a call"
                            isLocked -> "Device is locked"
                            else -> "Device is unlocked"
                        },
                        tint = statusAccent,
                        modifier = Modifier.size(28.dp),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = statusHeadline,
                    style = MaterialTheme.typography.displaySmall,
                    color = c.primaryInk,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(12.dp),
                    color = c.inputFill,
                    border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IosIconBadge(
                            icon = when {
                                isInCall -> Icons.Filled.Call
                                isLocked -> Icons.Filled.Lock
                                isPaused -> Icons.Filled.PauseCircle
                                else -> Icons.Filled.Apps
                            },
                            backgroundColor = when {
                                isInCall -> c.positive
                                isLocked -> c.negative
                                else -> c.accent
                            },
                            size = 30.dp,
                            iconSize = 17.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = appLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = c.primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (packageName.isNotBlank()) {
                                Text(
                                    text = packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = c.secondaryInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isInCall) "On call for " else "Open for ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.secondaryInk,
                    )
                    LiveDurationTicker(
                        appOpenedAtMs = openedAtMs,
                        active = timerActive,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiveSyncStatusDotPill(
                        updatedAtMs = updatedAtMs,
                        isPaused = isPaused,
                        isScreenLocked = isLocked,
                        dotColor = if (isPaused) c.negative else c.positive,
                        textColor = c.secondaryInk,
                        modifier = Modifier.testTag("${testTagPrefix}_lock_status_pill"),
                    )

                    if (isInCall) {
                        TelemetryMetricPill(
                            icon = Icons.Filled.Call,
                            text = "On Call",
                            accentColor = c.positive,
                            containerColor = c.positiveContainer,
                            contentDescription = "Active call",
                            modifier = Modifier.testTag("${testTagPrefix}_call_status_pill"),
                        )
                    }

                    val batteryLabel = when {
                        batteryPercent < 0 -> "Battery --%"
                        isCharging -> "$batteryPercent% Charging"
                        else -> "$batteryPercent%"
                    }
                    val batteryAccent = when {
                        batteryPercent < 0 -> c.secondaryInk
                        isCharging -> c.positive
                        batteryPercent <= 20 -> c.negative
                        else -> c.accent
                    }
                    TelemetryMetricPill(
                        icon = if (isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                        text = batteryLabel,
                        accentColor = batteryAccent,
                        containerColor = c.inputFill,
                        contentDescription = "Battery $batteryLabel",
                        modifier = Modifier.testTag("${testTagPrefix}_battery_pill"),
                    )
                }
            }

            IosHairlineDivider(startIndent = 16.dp)

            // Native iOS Disclosure Row for 24h Screen Time
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clickable(onClick = onOpen24hScreenTime)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("${testTagPrefix}_screentime_24h_button"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Today Screen Time",
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.primaryInk,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatDuration(screenTime24hMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "View today's breakdown",
                    tint = if (c.isBrutalist) c.primaryInk else c.tertiaryInk,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun LiveSyncStatusDotPill(
    updatedAtMs: Long,
    isPaused: Boolean,
    isScreenLocked: Boolean,
    dotColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    var nowMs by remember(updatedAtMs, isPaused) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(updatedAtMs, isPaused, isScreenLocked) {
        if (isPaused || updatedAtMs <= 0L) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(3_000L)
        }
    }

    val syncStatusText = when {
        isPaused -> "Sync Paused"
        updatedAtMs > 0L -> "Synced ${formatRelativeAgoAt(updatedAtMs, nowMs)}"
        else -> "Waiting to sync"
    }

    Surface(
        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
        color = c.inputFill,
        border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(if (c.isBrutalist) 8.dp else 7.dp)
                    .clip(if (c.isBrutalist) RoundedCornerShape(1.dp) else CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = syncStatusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (c.isBrutalist) c.primaryInk else textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TelemetryMetricPill(
    icon: ImageVector,
    text: String,
    accentColor: Color,
    containerColor: Color,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    Surface(
        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
        color = containerColor,
        border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = accentColor,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Isolated 1-second timer composable so parent screens and LazyColumn do not recompose every second.
 */
@Composable
fun LiveDurationTicker(
    appOpenedAtMs: Long,
    active: Boolean,
) {
    val c = LocalFolioColors.current
    var nowMs by remember(appOpenedAtMs, active) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(appOpenedAtMs, active) {
        if (!active || appOpenedAtMs <= 0L) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val text = if (!active || appOpenedAtMs <= 0L) {
        "--m --s"
    } else {
        formatDuration((nowMs - appOpenedAtMs).coerceAtLeast(0L))
    }

    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = if (active) c.primaryInk else c.secondaryInk,
    )
}

@Composable
private fun RecentAppRow(entry: RecentAppUsage) {
    val c = LocalFolioColors.current
    AppleCard(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.appLabel.ifBlank { entry.packageName },
                    style = MaterialTheme.typography.titleSmall,
                    color = c.primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${entry.packageName} • ${entry.sessionCount}x",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatDuration(entry.totalDurationMs),
                    style = MaterialTheme.typography.labelLarge,
                    color = c.accent,
                )
                Text(
                    text = formatRelativeAgo(entry.lastUsedAtMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.secondaryInk,
                )
            }
        }
    }
}

fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%dh %02dm", hours, minutes)
    } else {
        String.format(Locale.US, "%02dm %02ds", minutes, seconds)
    }
}

private fun formatRelativeAgo(timestampMs: Long): String {
    return formatRelativeAgoAt(timestampMs, System.currentTimeMillis())
}

private fun formatRelativeAgoAt(timestampMs: Long, nowMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 15L -> "Just now"
        diffSec < 60L -> "${diffSec}s ago"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        else -> "${diffSec / 3600L}h ago"
    }
}
