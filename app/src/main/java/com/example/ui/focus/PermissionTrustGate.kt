package com.example.ui.focus

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.telemetry.PermissionChecker
import com.example.telemetry.TelemetryPermissionStatus
import com.example.ui.theme.BrutalistBlack
import com.example.ui.theme.IosBackdrop
import com.example.ui.theme.IosHairlineDivider
import com.example.ui.theme.IosIconBadge
import com.example.ui.theme.IosPrimaryButton
import com.example.ui.theme.IosSection
import com.example.ui.theme.IosSwitch
import com.example.ui.theme.IosTintedButton
import com.example.ui.theme.LocalFolioColors
import kotlinx.coroutines.delay

@Composable
fun RequiredPermissionsGateScreen(
    status: TelemetryPermissionStatus,
    onRefreshStatus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = LocalWindowInfo.current
    val c = LocalFolioColors.current

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { onRefreshStatus() },
    )

    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            onRefreshStatus()
        }
    }

    LaunchedEffect(status.requiredGranted) {
        while (!status.requiredGranted) {
            delay(1_200L)
            onRefreshStatus()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                onRefreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    IosBackdrop(grouped = true, modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IosIconBadge(
                        icon = Icons.Filled.Shield,
                        backgroundColor = c.accent,
                        size = 56.dp,
                        iconSize = 28.dp,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "6-Second Sync Permissions Required",
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.primaryInk,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "To keep Focus Room syncing continuously every 6 seconds in the background, grant both required permissions below before using Pixora.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.secondaryInk,
                        textAlign = TextAlign.Center,
                    )
                }

                IosSection(
                    header = "Required to Use Pixora",
                    footer = "Tap each toggle to open Android Settings, allow access for Pixora, and return here.",
                ) {
                    PermissionSwitchRow(
                        title = "App Usage Access",
                        description = if (status.usageAccessGranted) {
                            "Granted • Active app & real 24h screen time ready"
                        } else {
                            "Required • Detects foreground app & screen time"
                        },
                        granted = status.usageAccessGranted,
                        icon = Icons.Filled.QueryStats,
                        badgeColor = if (status.usageAccessGranted) c.positive else c.accent,
                        onAction = { PermissionChecker.openUsageAccessSettings(context) },
                        testTag = "app_gate_perm_usage_access",
                    )
                    IosHairlineDivider(startIndent = 60.dp)
                    PermissionSwitchRow(
                        title = "Unrestricted Battery",
                        description = if (status.batteryUnrestricted) {
                            "Granted • Background 6-second sync stays alive"
                        } else {
                            "Required • Prevents Android from pausing 6s sync"
                        },
                        granted = status.batteryUnrestricted,
                        icon = Icons.Filled.BatteryChargingFull,
                        badgeColor = if (status.batteryUnrestricted) c.positive else c.warning,
                        onAction = { PermissionChecker.openBatteryOptimizationSettings(context) },
                        testTag = "app_gate_perm_battery",
                    )
                }

                IosSection(header = "Optional") {
                    PermissionSwitchRow(
                        title = "Notifications (Optional)",
                        description = "Update alerts & ongoing sync indicator. App works without it.",
                        granted = status.notificationsGranted,
                        icon = Icons.Filled.NotificationsActive,
                        badgeColor = c.secondaryInk,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                PermissionChecker.openNotificationSettings(context)
                            }
                        },
                        testTag = "app_gate_perm_notifications",
                    )
                }

                val missingList = buildList {
                    if (!status.usageAccessGranted) add("App Usage Access")
                    if (!status.batteryUnrestricted) add("Unrestricted Battery")
                }
                if (missingList.isNotEmpty()) {
                    Surface(
                        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(14.dp),
                        color = c.negativeContainer,
                        border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Locked until granted: ${missingList.joinToString(" & ")}",
                            style = MaterialTheme.typography.labelLarge,
                            color = c.negative,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                IosPrimaryButton(
                    onClick = onRefreshStatus,
                    enabled = PermissionChecker.canUseApp(status),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app_gate_continue_button"),
                ) {
                    Text(
                        text = if (PermissionChecker.canUseApp(status)) {
                            "Continue to Pixora"
                        } else {
                            "Grant Required Permissions Above"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                IosTintedButton(
                    onClick = onRefreshStatus,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app_gate_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Check Permissions", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
fun PermissionTrustGate(
    consentAccepted: Boolean,
    onConsentToggle: (Boolean) -> Unit,
    onProceed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val c = LocalFolioColors.current
    var status by remember { mutableStateOf(PermissionChecker.getStatus(context)) }

    // Re-check permissions automatically whenever returning from Android System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = PermissionChecker.getStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { status = PermissionChecker.getStatus(context) },
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Consent & Live Sync",
                    style = MaterialTheme.typography.displaySmall,
                    color = c.primaryInk,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "You choose what to share.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            IosIconBadge(
                icon = Icons.Filled.Shield,
                backgroundColor = c.accent,
                size = 44.dp,
                iconSize = 23.dp,
            )
        }

        IosSection(header = "Required Permissions") {
            PermissionSwitchRow(
                title = "App Usage Access",
                description = "Shares active app & open timer.",
                granted = status.usageAccessGranted,
                icon = Icons.Filled.QueryStats,
                badgeColor = c.accent,
                onAction = { PermissionChecker.openUsageAccessSettings(context) },
                testTag = "perm_usage_access",
            )
            IosHairlineDivider(startIndent = 60.dp)
            PermissionSwitchRow(
                title = "Unrestricted Battery",
                description = "Keeps encrypted 6s sync active.",
                granted = status.batteryUnrestricted,
                icon = Icons.Filled.BatteryChargingFull,
                badgeColor = c.positive,
                onAction = { PermissionChecker.openBatteryOptimizationSettings(context) },
                testTag = "perm_battery",
            )
            IosHairlineDivider(startIndent = 60.dp)
            PermissionSwitchRow(
                title = "Study Notification (Optional)",
                description = "Optional • Update alerts & sync status. App works without it.",
                granted = status.notificationsGranted,
                icon = Icons.Filled.NotificationsActive,
                badgeColor = c.warning,
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        PermissionChecker.openNotificationSettings(context)
                    }
                },
                testTag = "perm_notifications",
            )
        }

        IosSection(header = "Privacy & Encryption") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                IosIconBadge(
                    icon = Icons.Filled.Lock,
                    backgroundColor = c.secondaryInk,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "End-to-End Encrypted",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.primaryInk,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Only active app name, open duration, lock state, battery level, and 24h screen time are shared with your 1 room partner using AES-256-GCM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Never collected: messages, keystrokes, photos, camera, or mic.",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.positive,
                    )
                }
            }
        }

        IosSection(header = "Confirmation") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onConsentToggle(!consentAccepted) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("consent_checkbox_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Enable encrypted 6-second Focus Room live sync",
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.primaryInk,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                IosSwitch(
                    checked = consentAccepted,
                    onCheckedChange = onConsentToggle,
                    modifier = Modifier.testTag("consent_checkbox"),
                )
            }
        }

        val canProceed = canEnableLiveSync(status, consentAccepted)
        IosPrimaryButton(
            onClick = onProceed,
            enabled = canProceed,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("proceed_consent_button"),
        ) {
            Text(
                text = if (canProceed) {
                    "Opt-In & Start Sync"
                } else {
                    "Grant Permissions & Consent Above"
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

fun canEnableLiveSync(
    status: TelemetryPermissionStatus,
    consentAccepted: Boolean,
): Boolean {
    return status.requiredGranted && consentAccepted
}

@Composable
private fun PermissionSwitchRow(
    title: String,
    description: String,
    granted: Boolean,
    icon: ImageVector,
    badgeColor: Color,
    onAction: () -> Unit,
    testTag: String,
) {
    val c = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAction)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosIconBadge(
            icon = icon,
            backgroundColor = badgeColor,
            size = 32.dp,
            iconSize = 18.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = c.primaryInk,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = c.secondaryInk,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        IosSwitch(
            checked = granted,
            onCheckedChange = { onAction() },
            modifier = Modifier.testTag(testTag),
        )
    }
}
