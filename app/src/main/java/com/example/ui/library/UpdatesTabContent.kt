package com.example.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.DeveloperPopupAd
import com.example.data.remote.PopupAdPolicy
import com.example.data.remote.RegisteredUsernameEntry
import com.example.data.remote.UpdateCheckUiState
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UsernameValidator
import com.example.ui.theme.BrutalistBlack
import com.example.ui.theme.IosBackdrop
import com.example.ui.theme.IosHairlineDivider
import com.example.ui.theme.IosIconBadge
import com.example.ui.theme.IosPrimaryButton
import com.example.ui.theme.IosSection
import com.example.ui.theme.IosSwitch
import com.example.ui.theme.IosTextField
import com.example.ui.theme.IosTintedButton
import com.example.ui.theme.IosTopBar
import com.example.ui.theme.LocalFolioColors

@Composable
fun UpdatesTabContent(
    updateState: UpdateCheckUiState,
    onNavigateBack: () -> Unit,
    onCheckForUpdates: () -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 24.dp,
    isPublisherSignedIn: Boolean = false,
    isPublishing: Boolean = false,
    publishError: String? = null,
    publishSuccessMessage: String? = null,
    onPublishUpdate: ((versionCode: Int, versionName: String, downloadUrl: String, message: String, forceUpdate: Boolean, databaseStopped: Boolean) -> Unit)? = null,
) {
    val c = LocalFolioColors.current
    val context = LocalContext.current
    var linkOpenError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IosTopBar(
            title = "Software Update",
            backLabel = "Settings",
            onBackClick = onNavigateBack,
            backTestTag = "updates_back_button",
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            IosSection(header = "Current Build") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IosIconBadge(
                            icon = Icons.Filled.SystemUpdate,
                            backgroundColor = c.accent,
                            size = 38.dp,
                            iconSize = 21.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Pixora ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleLarge,
                                color = c.primaryInk,
                            )
                            Text(
                                text = "Build ${BuildConfig.VERSION_CODE} • ${stringResource(R.string.founded_by_label)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.secondaryInk,
                            )
                        }
                    }
                    StatusPillBadge(updateState = updateState)
                }

                IosHairlineDivider(startIndent = 16.dp)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    when (updateState) {
                        UpdateCheckUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = c.secondaryInk,
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = "Checking for updates…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.secondaryInk,
                                )
                            }
                        }

                        is UpdateCheckUiState.UpdateAvailable -> {
                            val release = updateState.release
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.NewReleases,
                                        contentDescription = null,
                                        tint = c.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (release.latestVersionCode > 0) {
                                            "Pixora ${release.latestVersionName} (Build ${release.latestVersionCode})"
                                        } else {
                                            "Pixora Update Required"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = c.primaryInk,
                                    )
                                }
                                val displayNotes = release.forceMessage.trim()
                                    .ifBlank { release.releaseNotes.trim() }
                                if (displayNotes.isNotBlank()) {
                                    Text(
                                        text = displayNotes,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = c.secondaryInk,
                                    )
                                }
                            }
                        }

                        is UpdateCheckUiState.UpToDate -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = c.positive,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Pixora ${updateState.currentVersionName} is up to date.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = c.primaryInk,
                                    )
                                }
                                val notes = updateState.latestRelease?.releaseNotes.orEmpty()
                                if (notes.isNotBlank()) {
                                    Text(
                                        text = notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.secondaryInk,
                                    )
                                }
                            }
                        }

                        is UpdateCheckUiState.Error -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = c.negative,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = updateState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.negative,
                                )
                            }
                        }
                    }
                }
            }

            if (updateState is UpdateCheckUiState.UpdateAvailable) {
                val release = updateState.release
                val hasDownloadUrl = UpdateChecker.isValidHttpsUrl(release.downloadUrl)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasDownloadUrl) {
                        IosPrimaryButton(
                            onClick = {
                                linkOpenError = null
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl))
                                    context.startActivity(intent)
                                }.onFailure {
                                    linkOpenError = "No browser app found to open the update link."
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("download_update_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Download Update", style = MaterialTheme.typography.titleMedium)
                        }

                        if (linkOpenError != null) {
                            Text(
                                text = linkOpenError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.negative,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    } else {
                        IosSection {
                            Text(
                                text = "This Pixora update APK is shared directly by the developer. Install the new APK sent to you to update.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.secondaryInk,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }

            IosTintedButton(
                onClick = onCheckForUpdates,
                enabled = updateState !is UpdateCheckUiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("check_updates_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Check for Updates", style = MaterialTheme.typography.titleSmall)
            }

            if (isPublisherSignedIn && onPublishUpdate != null) {
                PublisherBroadcastSection(
                    updateState = updateState,
                    isPublishing = isPublishing,
                    publishError = publishError,
                    publishSuccessMessage = publishSuccessMessage,
                    onPublishUpdate = onPublishUpdate,
                )
            }

            Spacer(modifier = Modifier.height(bottomContentPadding))
        }
    }
}

@Composable
fun DeveloperPanelScreen(
    updateState: UpdateCheckUiState,
    isPublishing: Boolean,
    publishError: String?,
    publishSuccessMessage: String?,
    registeredUsernames: List<RegisteredUsernameEntry> = emptyList(),
    isLoadingUsernames: Boolean = false,
    usernamesError: String? = null,
    lastUsersSyncedAtMs: Long = 0L,
    isUpdatingUsername: Boolean = false,
    usernameUpdateError: String? = null,
    usernameUpdateSuccess: String? = null,
    blockingActionKey: String? = null,
    currentDeveloperUid: String? = null,
    popupAd: DeveloperPopupAd? = null,
    isSavingAd: Boolean = false,
    adError: String? = null,
    adSuccessMessage: String? = null,
    onNavigateBack: () -> Unit,
    onRefreshStatus: () -> Unit,
    onRefreshUsernames: () -> Unit = {},
    onUpdateUsername: (entry: RegisteredUsernameEntry, newUsername: String, onDone: () -> Unit) -> Unit = { _, _, _ -> },
    onToggleUserBlocked: (RegisteredUsernameEntry) -> Unit = {},
    onClearUsernameFeedback: () -> Unit = {},
    onPublishPopupAd: (title: String, message: String, ctaLabel: String, ctaUrl: String) -> Unit = { _, _, _, _ -> },
    onClearPopupAd: () -> Unit = {},
    onPublishUpdate: (versionCode: Int, versionName: String, downloadUrl: String, message: String, forceUpdate: Boolean, databaseStopped: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 24.dp,
) {
    val c = LocalFolioColors.current
    var usernameSearch by remember { mutableStateOf("") }
    var previewPopupAd by remember { mutableStateOf<DeveloperPopupAd?>(null) }
    var editingUserEntry by remember { mutableStateOf<RegisteredUsernameEntry?>(null) }

    LaunchedEffect(Unit) {
        onRefreshUsernames()
    }

    val existingRelease = when (updateState) {
        is UpdateCheckUiState.UpdateAvailable -> updateState.release
        is UpdateCheckUiState.UpToDate -> updateState.latestRelease
        else -> null
    }
    val isCurrentlyBlocking = existingRelease != null && (
        existingRelease.forceUpdate ||
            existingRelease.databaseStopped ||
            existingRelease.minSupportedVersionCode > 0
        )

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IosTopBar(
            title = "Developer Panel",
            backLabel = "Settings",
            onBackClick = onNavigateBack,
            backTestTag = "developer_panel_back_button",
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            IosSection(header = "Live App Gate") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IosIconBadge(
                            icon = if (isCurrentlyBlocking) Icons.Filled.Lock else Icons.Filled.AdminPanelSettings,
                            backgroundColor = if (isCurrentlyBlocking) c.negative else c.positive,
                            size = 38.dp,
                            iconSize = 21.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (isCurrentlyBlocking) "Force Stop Active" else "All Users Active",
                                style = MaterialTheme.typography.titleLarge,
                                color = c.primaryInk,
                            )
                            Text(
                                text = if (existingRelease != null) {
                                    "Server target: v${existingRelease.latestVersionName} (Build ${existingRelease.latestVersionCode}) • DB ${if (existingRelease.databaseStopped) "Stopped" else "Running"}"
                                } else {
                                    "Your build: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.secondaryInk,
                            )
                        }
                    }
                }

                if (existingRelease != null && UpdateChecker.effectiveUpdateMessage(existingRelease).isNotBlank() && isCurrentlyBlocking) {
                    IosHairlineDivider(startIndent = 16.dp)
                    Text(
                        text = "Active user message: ${UpdateChecker.effectiveUpdateMessage(existingRelease)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }

                if (isCurrentlyBlocking) {
                    IosHairlineDivider(startIndent = 16.dp)
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        IosTintedButton(
                            onClick = {
                                onPublishUpdate(
                                    BuildConfig.VERSION_CODE,
                                    BuildConfig.VERSION_NAME,
                                    existingRelease?.downloadUrl.orEmpty(),
                                    "",
                                    false,
                                    false,
                                )
                            },
                            enabled = !isPublishing,
                            tintColor = c.positive,
                            washColor = c.positiveContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("developer_resume_users_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Resume App & Re-enable Sync", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            PublisherBroadcastSection(
                updateState = updateState,
                isPublishing = isPublishing,
                publishError = publishError,
                publishSuccessMessage = publishSuccessMessage,
                onPublishUpdate = onPublishUpdate,
            )

            DeveloperPopupAdSection(
                popupAd = popupAd,
                isSavingAd = isSavingAd,
                adError = adError,
                adSuccessMessage = adSuccessMessage,
                onPublishAd = onPublishPopupAd,
                onClearAd = onClearPopupAd,
                onPreviewAd = { previewPopupAd = it },
            )

            DeveloperUsernamesSection(
                usernames = registeredUsernames,
                isLoading = isLoadingUsernames,
                error = usernamesError,
                lastSyncedAtMs = lastUsersSyncedAtMs,
                updateErrorMessage = if (editingUserEntry == null) usernameUpdateError else null,
                updateSuccessMessage = usernameUpdateSuccess,
                blockingActionKey = blockingActionKey,
                currentDeveloperUid = currentDeveloperUid,
                searchQuery = usernameSearch,
                onSearchQueryChange = { usernameSearch = it },
                onRefresh = onRefreshUsernames,
                onEditUsername = { entry ->
                    onClearUsernameFeedback()
                    editingUserEntry = entry
                },
                onToggleUserBlocked = { entry ->
                    onClearUsernameFeedback()
                    onToggleUserBlocked(entry)
                },
            )

            IosTintedButton(
                onClick = onRefreshStatus,
                enabled = updateState !is UpdateCheckUiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("developer_refresh_status_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Refresh Server Status", style = MaterialTheme.typography.titleSmall)
            }

            Spacer(modifier = Modifier.height(bottomContentPadding))
        }
    }

    val preview = previewPopupAd
    if (preview != null) {
        DeveloperPopupAdDialog(
            ad = preview,
            onDismiss = { previewPopupAd = null },
        )
    }

    val editing = editingUserEntry
    if (editing != null) {
        EditRegisteredUsernameDialog(
            entry = editing,
            isSaving = isUpdatingUsername,
            serverError = usernameUpdateError,
            onDismiss = {
                if (!isUpdatingUsername) {
                    onClearUsernameFeedback()
                    editingUserEntry = null
                }
            },
            onSave = { newUsername ->
                onUpdateUsername(editing, newUsername) {
                    editingUserEntry = null
                }
            },
        )
    }
}

@Composable
private fun DeveloperPopupAdSection(
    popupAd: DeveloperPopupAd?,
    isSavingAd: Boolean,
    adError: String?,
    adSuccessMessage: String?,
    onPublishAd: (title: String, message: String, ctaLabel: String, ctaUrl: String) -> Unit,
    onClearAd: () -> Unit,
    onPreviewAd: (DeveloperPopupAd) -> Unit,
) {
    val c = LocalFolioColors.current
    val stamp = "${popupAd?.adId}_${popupAd?.isActive}"
    var titleText by remember(stamp) { mutableStateOf(popupAd?.title.orEmpty()) }
    var messageText by remember(stamp) { mutableStateOf(popupAd?.message.orEmpty()) }
    var ctaLabelText by remember(stamp) { mutableStateOf(popupAd?.ctaLabel.orEmpty()) }
    var ctaUrlText by remember(stamp) { mutableStateOf(popupAd?.ctaUrl.orEmpty()) }
    var localError by remember { mutableStateOf<String?>(null) }

    val isAdCurrentlyLive = popupAd?.isActive == true && popupAd.title.isNotBlank()

    IosSection(
        header = "User Popup Ad",
        footer = "Shows once per day only when users open the app, and only while an ad is active.",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IosIconBadge(
                        icon = Icons.Filled.Campaign,
                        backgroundColor = if (isAdCurrentlyLive) c.positive else c.secondaryInk,
                        size = 34.dp,
                        iconSize = 18.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isAdCurrentlyLive) "Popup Ad Active" else "No Ad Active",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.primaryInk,
                        )
                        Text(
                            text = if (isAdCurrentlyLive) {
                                "1 popup/day on app open"
                            } else {
                                "Users will not see any ad"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = c.secondaryInk,
                        )
                    }
                }
                Surface(
                    shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                    color = if (isAdCurrentlyLive) c.positiveContainer else c.secondaryFill,
                    border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                ) {
                    Text(
                        text = if (isAdCurrentlyLive) "Live" else "Off",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isAdCurrentlyLive) c.positive else c.secondaryInk,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            IosTextField(
                value = titleText,
                onValueChange = {
                    titleText = it.take(PopupAdPolicy.MAX_TITLE_LENGTH)
                    localError = null
                },
                placeholder = "Ad headline (required)",
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("developer_ad_title_input"),
            )

            IosTextField(
                value = messageText,
                onValueChange = {
                    messageText = it.take(PopupAdPolicy.MAX_MESSAGE_LENGTH)
                    localError = null
                },
                placeholder = "Ad message or announcement body",
                minLines = 2,
                maxLines = 4,
                singleLine = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("developer_ad_message_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IosTextField(
                    value = ctaLabelText,
                    onValueChange = {
                        ctaLabelText = it.take(PopupAdPolicy.MAX_CTA_LABEL_LENGTH)
                        localError = null
                    },
                    placeholder = "Button text (optional)",
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("developer_ad_cta_label_input"),
                )
                IosTextField(
                    value = ctaUrlText,
                    onValueChange = {
                        ctaUrlText = it.take(UpdateChecker.MAX_URL_LENGTH)
                        localError = null
                    },
                    placeholder = "https:// link (optional)",
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("developer_ad_cta_url_input"),
                )
            }

            val err = localError ?: adError
            if (err != null) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                )
            }
            if (adSuccessMessage != null) {
                Text(
                    text = adSuccessMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.positive,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IosTintedButton(
                    onClick = {
                        val previewTitle = titleText.trim().ifBlank { "Sample Ad Headline" }
                        onPreviewAd(
                            DeveloperPopupAd(
                                isActive = true,
                                adId = "preview",
                                title = previewTitle,
                                message = messageText.trim().ifBlank { "This is how your once-per-day popup ad looks when users open Pixora." },
                                ctaLabel = ctaLabelText.trim(),
                                ctaUrl = ctaUrlText.trim(),
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("developer_ad_preview_button"),
                ) {
                    Text("Preview", style = MaterialTheme.typography.titleSmall)
                }

                IosPrimaryButton(
                    onClick = {
                        if (titleText.trim().isEmpty()) {
                            localError = "Enter a headline for the popup ad."
                            return@IosPrimaryButton
                        }
                        if (!UpdateChecker.isValidDownloadUrlOrEmpty(ctaUrlText)) {
                            localError = "Action link must start with https:// or be left blank."
                            return@IosPrimaryButton
                        }
                        localError = null
                        onPublishAd(
                            titleText.trim(),
                            messageText.trim(),
                            ctaLabelText.trim(),
                            ctaUrlText.trim(),
                        )
                    },
                    enabled = !isSavingAd,
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("developer_ad_publish_button"),
                ) {
                    if (isSavingAd) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = if (c.isBrutalist) BrutalistBlack else Color.White,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Put Ad Live", style = MaterialTheme.typography.titleSmall)
                }
            }

            if (isAdCurrentlyLive) {
                IosTintedButton(
                    onClick = onClearAd,
                    enabled = !isSavingAd,
                    tintColor = c.negative,
                    washColor = c.negativeContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("developer_ad_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Turn Off & Remove Ad", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
fun DeveloperPopupAdDialog(
    ad: DeveloperPopupAd,
    onDismiss: () -> Unit,
) {
    val c = LocalFolioColors.current
    val context = LocalContext.current
    var linkError by remember { mutableStateOf<String?>(null) }
    val hasValidUrl = UpdateChecker.isValidHttpsUrl(ad.ctaUrl)

    Dialog(onDismissRequest = onDismiss) {
        IosSection(elevated = true) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                        color = c.accentWash,
                        border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                    ) {
                        Text(
                            text = "Sponsored",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (c.isBrutalist) BrutalistBlack else c.accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("popup_ad_close_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close ad",
                            tint = c.secondaryInk,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                IosIconBadge(
                    icon = Icons.Filled.Campaign,
                    backgroundColor = c.accent,
                    size = 48.dp,
                    iconSize = 24.dp,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = ad.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.primaryInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("popup_ad_title"),
                )

                if (ad.message.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = ad.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.secondaryInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("popup_ad_message"),
                    )
                }

                if (linkError != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = linkError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.negative,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                if (hasValidUrl) {
                    IosPrimaryButton(
                        onClick = {
                            linkError = null
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ad.ctaUrl)))
                            }.onSuccess {
                                onDismiss()
                            }.onFailure {
                                linkError = "No browser found to open link."
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("popup_ad_cta_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = ad.ctaLabel.ifBlank { "Learn More" },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                IosTintedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("popup_ad_dismiss_button"),
                ) {
                    Text(
                        text = if (hasValidUrl) "Close" else ad.ctaLabel.ifBlank { "Got It" },
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeveloperUsernamesSection(
    usernames: List<RegisteredUsernameEntry>,
    isLoading: Boolean,
    error: String?,
    lastSyncedAtMs: Long,
    updateErrorMessage: String?,
    updateSuccessMessage: String?,
    blockingActionKey: String?,
    currentDeveloperUid: String?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onEditUsername: (RegisteredUsernameEntry) -> Unit,
    onToggleUserBlocked: (RegisteredUsernameEntry) -> Unit,
) {
    val c = LocalFolioColors.current
    val normalizedQuery = searchQuery.trim().lowercase().removePrefix("@")
    val filtered = remember(usernames, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            usernames
        } else {
            usernames.filter {
                it.username.contains(normalizedQuery) ||
                    it.displayName.lowercase().contains(normalizedQuery) ||
                    it.uid.lowercase().contains(normalizedQuery)
            }
        }
    }
    val blockedCount = remember(usernames) { usernames.count { it.blocked } }
    val liveStatusLabel = when {
        isLoading -> "Refreshing live data…"
        lastSyncedAtMs > 0L -> {
            val timeText = java.text.SimpleDateFormat("hh:mm:ss a", java.util.Locale.getDefault())
                .format(java.util.Date(lastSyncedAtMs))
            "Live • Synced $timeText"
        }
        else -> "Live sync active"
    }

    IosSection(
        header = "Live Users & Usernames",
        footer = "Real-time user count and handles. Tap Block after any username to immediately stop their Pixora access, or tap Edit to rename.",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IosIconBadge(
                    icon = Icons.Filled.Group,
                    backgroundColor = c.accent,
                    size = 36.dp,
                    iconSize = 19.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isLoading) c.accent else c.positive)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val countSummary = buildString {
                            append("${usernames.size} Total ${if (usernames.size == 1) "User" else "Users"}")
                            if (blockedCount > 0) {
                                append(" • $blockedCount Blocked")
                            }
                        }
                        Text(
                            text = countSummary,
                            style = MaterialTheme.typography.titleMedium,
                            color = c.primaryInk,
                        )
                    }
                    Text(
                        text = liveStatusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                }
            }

            Surface(
                onClick = onRefresh,
                enabled = !isLoading,
                shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                color = c.accentWash,
                border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                modifier = Modifier.testTag("developer_refresh_usernames_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = if (c.isBrutalist) BrutalistBlack else c.accent,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh live user data",
                            tint = if (c.isBrutalist) BrutalistBlack else c.accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isLoading) "Syncing" else "Refresh",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (c.isBrutalist) BrutalistBlack else c.accent,
                    )
                }
            }
        }

        if (updateErrorMessage != null) {
            IosHairlineDivider(startIndent = 16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = c.negative,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = updateErrorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                )
            }
        }

        if (updateSuccessMessage != null) {
            IosHairlineDivider(startIndent = 16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = c.positive,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = updateSuccessMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.positive,
                )
            }
        }

        if (usernames.isNotEmpty()) {
            IosHairlineDivider(startIndent = 16.dp)
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                IosTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = "Filter @username, name, or ID",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("developer_usernames_filter_input"),
                )
            }
        }

        IosHairlineDivider(startIndent = 16.dp)

        when {
            isLoading && usernames.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = c.secondaryInk,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = "Loading live users…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.secondaryInk,
                    )
                }
            }

            error != null && usernames.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = c.negative,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.negative,
                    )
                }
            }

            filtered.isEmpty() -> {
                Text(
                    text = if (usernames.isEmpty()) "No users have registered a username yet." else "No users match \"$searchQuery\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                )
            }

            else -> {
                filtered.forEachIndexed { index, entry ->
                    if (index > 0) {
                        IosHairlineDivider(startIndent = 58.dp)
                    }
                    val rowKey = entry.uid.ifBlank { entry.username }
                    val isBusy = blockingActionKey != null && blockingActionKey == rowKey
                    val isSelfAccount = !currentDeveloperUid.isNullOrBlank() && entry.uid == currentDeveloperUid
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                            .testTag("developer_username_row_${entry.username}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IosIconBadge(
                            icon = if (entry.blocked) Icons.Filled.Block else Icons.Filled.Person,
                            backgroundColor = if (entry.blocked) c.negative else c.positive,
                            size = 30.dp,
                            iconSize = 16.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "@${entry.username}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (entry.blocked) c.negative else c.primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (entry.blocked) {
                                    Surface(
                                        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                                        color = c.negativeContainer,
                                        border = if (c.isBrutalist) BorderStroke(1.dp, BrutalistBlack) else null,
                                    ) {
                                        Text(
                                            text = "Blocked",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.negative,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            val sub = buildString {
                                if (entry.displayName.isNotBlank() &&
                                    !entry.displayName.equals(entry.username, ignoreCase = true)
                                ) {
                                    append(entry.displayName)
                                }
                                if (entry.uid.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append("ID ${entry.uid.take(8)}")
                                }
                            }
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onEditUsername(entry) },
                            modifier = Modifier.testTag("developer_edit_username_${entry.username}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Change username for @${entry.username}",
                                tint = c.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (isSelfAccount) {
                            Surface(
                                shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                                color = c.secondaryFill,
                                border = if (c.isBrutalist) BorderStroke(1.dp, BrutalistBlack) else null,
                            ) {
                                Text(
                                    text = "You",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = c.secondaryInk,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        } else {
                            Surface(
                                onClick = { onToggleUserBlocked(entry) },
                                enabled = blockingActionKey == null,
                                shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                                color = if (entry.blocked) c.positiveContainer else c.negativeContainer,
                                border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .testTag("developer_toggle_block_${entry.username}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            color = if (entry.blocked) c.positive else c.negative,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (entry.blocked) Icons.Filled.LockOpen else Icons.Filled.Block,
                                            contentDescription = if (entry.blocked) {
                                                "Unblock app access for @${entry.username}"
                                            } else {
                                                "Block app access for @${entry.username}"
                                            },
                                            tint = if (entry.blocked) c.positive else c.negative,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Text(
                                        text = if (entry.blocked) "Unblock" else "Block",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (entry.blocked) c.positive else c.negative,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditRegisteredUsernameDialog(
    entry: RegisteredUsernameEntry,
    isSaving: Boolean,
    serverError: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val c = LocalFolioColors.current
    var draftUsername by remember(entry.uid, entry.username) { mutableStateOf(entry.username) }
    val normalized = UsernameValidator.normalize(draftUsername)
    val validationError = UsernameValidator.validate(normalized)
    val isUnchanged = normalized == entry.username.lowercase()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.elevatedSurface,
        titleContentColor = c.primaryInk,
        textContentColor = c.secondaryInk,
        title = {
            Text(
                text = "Change Username",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = buildString {
                        append("Current handle: @${entry.username}")
                        if (entry.displayName.isNotBlank()) {
                            append(" (${entry.displayName})")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.secondaryInk,
                )
                IosTextField(
                    value = draftUsername,
                    onValueChange = { draftUsername = it },
                    placeholder = "new_username",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("developer_edit_username_input"),
                )
                val displayError = serverError ?: validationError
                if (displayError != null) {
                    Text(
                        text = displayError,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.negative,
                    )
                } else if (normalized.isNotBlank()) {
                    Text(
                        text = "New handle: @$normalized",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isUnchanged) c.secondaryInk else c.positive,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(normalized) },
                enabled = !isSaving && validationError == null && !isUnchanged,
                colors = ButtonDefaults.textButtonColors(contentColor = c.accent),
                modifier = Modifier.testTag("developer_save_username_button"),
            ) {
                Text(
                    text = if (isSaving) "Saving…" else "Save",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                colors = ButtonDefaults.textButtonColors(contentColor = c.secondaryInk),
            ) {
                Text("Cancel", style = MaterialTheme.typography.titleMedium)
            }
        },
    )
}

@Composable
internal fun PublisherBroadcastSection(
    updateState: UpdateCheckUiState,
    isPublishing: Boolean,
    publishError: String?,
    publishSuccessMessage: String?,
    onPublishUpdate: (versionCode: Int, versionName: String, downloadUrl: String, message: String, forceUpdate: Boolean, databaseStopped: Boolean) -> Unit,
) {
    val c = LocalFolioColors.current
    val existingRelease = when (updateState) {
        is UpdateCheckUiState.UpdateAvailable -> updateState.release
        is UpdateCheckUiState.UpToDate -> updateState.latestRelease
        else -> null
    }
    val defaultCode = maxOf(BuildConfig.VERSION_CODE + 1, existingRelease?.latestVersionCode ?: (BuildConfig.VERSION_CODE + 1))

    var versionCodeText by remember(existingRelease?.latestVersionCode) {
        mutableStateOf(defaultCode.toString())
    }
    var versionNameText by remember(existingRelease?.latestVersionName) {
        mutableStateOf(
            existingRelease?.latestVersionName?.takeIf { it.isNotBlank() && defaultCode == existingRelease.latestVersionCode }
                ?: defaultCode.toString()
        )
    }
    var messageText by remember(existingRelease?.forceMessage, existingRelease?.releaseNotes) {
        mutableStateOf(
            existingRelease?.forceMessage?.ifBlank { existingRelease.releaseNotes }.orEmpty()
                .ifBlank { "A new Pixora update is required. Please collect the latest APK directly from the developer." }
        )
    }
    var downloadUrlText by remember(existingRelease?.downloadUrl) {
        mutableStateOf(existingRelease?.downloadUrl.orEmpty())
    }
    var forceUpdate by remember(existingRelease?.forceUpdate) {
        mutableStateOf(existingRelease?.forceUpdate ?: true)
    }
    var databaseStopped by remember(existingRelease?.databaseStopped) {
        mutableStateOf(existingRelease?.databaseStopped ?: true)
    }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    IosSection(header = "Developer Broadcast") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IosIconBadge(
                    icon = Icons.Filled.Campaign,
                    backgroundColor = c.warning,
                    size = 34.dp,
                    iconSize = 19.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Send Force Update & Message",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.primaryInk,
                    )
                    Text(
                        text = "Live devices receive an alert notification and older builds are blocked until updated.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IosTextField(
                    value = versionCodeText,
                    onValueChange = { input ->
                        versionCodeText = input.filter { it.isDigit() }.take(6)
                        localValidationError = null
                    },
                    placeholder = "Build # (e.g. 7)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("publisher_version_code_input"),
                )
                IosTextField(
                    value = versionNameText,
                    onValueChange = {
                        versionNameText = it.take(32)
                        localValidationError = null
                    },
                    placeholder = "Version (e.g. 7)",
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("publisher_version_name_input"),
                )
            }

            IosTextField(
                value = messageText,
                onValueChange = {
                    messageText = it.take(UpdateChecker.MAX_NOTES_LENGTH)
                    localValidationError = null
                },
                placeholder = "Message shown on the mandatory update screen & notification",
                minLines = 2,
                maxLines = 4,
                singleLine = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("publisher_message_input"),
            )

            IosTextField(
                value = downloadUrlText,
                onValueChange = {
                    downloadUrlText = it.take(UpdateChecker.MAX_URL_LENGTH)
                    localValidationError = null
                },
                placeholder = "Optional https:// APK link (leave blank for personal APK)",
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("publisher_download_url_input"),
            )

            IosHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Force Update",
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.primaryInk,
                    )
                    Text(
                        text = "Lock builds older than Build ${versionCodeText.ifBlank { "?" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                IosSwitch(
                    checked = forceUpdate,
                    onCheckedChange = { forceUpdate = it },
                    modifier = Modifier.testTag("publisher_force_update_switch"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Stop Database Sync",
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.primaryInk,
                    )
                    Text(
                        text = "Pause background Focus Room sync on blocked builds",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                IosSwitch(
                    checked = databaseStopped,
                    onCheckedChange = { databaseStopped = it },
                    modifier = Modifier.testTag("publisher_db_stop_switch"),
                )
            }

            val errorToShow = localValidationError ?: publishError
            if (errorToShow != null) {
                Text(
                    text = errorToShow,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                )
            }
            if (publishSuccessMessage != null) {
                Text(
                    text = publishSuccessMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.positive,
                )
            }

            IosPrimaryButton(
                onClick = {
                    val code = versionCodeText.toIntOrNull()
                    if (code == null) {
                        localValidationError = "Enter a valid numeric build number."
                        return@IosPrimaryButton
                    }
                    if (!UpdateChecker.isValidDownloadUrlOrEmpty(downloadUrlText)) {
                        localValidationError = "Link must start with https:// or be left blank."
                        return@IosPrimaryButton
                    }
                    localValidationError = null
                    onPublishUpdate(
                        code,
                        versionNameText.trim().ifBlank { code.toString() },
                        downloadUrlText.trim(),
                        messageText.trim(),
                        forceUpdate,
                        databaseStopped,
                    )
                },
                enabled = !isPublishing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("publish_update_button"),
            ) {
                if (isPublishing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = if (c.isBrutalist) BrutalistBlack else Color.White,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Broadcasting…", style = MaterialTheme.typography.titleMedium)
                } else {
                    Text("Broadcast Update to All", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun MandatoryUpdateGateScreen(
    release: AppReleaseInfo,
    isChecking: Boolean,
    onRetryCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    val context = LocalContext.current
    var linkOpenError by remember { mutableStateOf<String?>(null) }
    val hasDownloadUrl = UpdateChecker.isValidHttpsUrl(release.downloadUrl)
    val message = UpdateChecker.effectiveUpdateMessage(release)

    IosBackdrop(grouped = true, modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                IosSection(elevated = true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IosIconBadge(
                            icon = if (release.databaseStopped) Icons.Filled.Lock else Icons.Filled.SystemUpdate,
                            backgroundColor = c.negative,
                            size = 60.dp,
                            iconSize = 30.dp,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Update Required",
                            style = MaterialTheme.typography.headlineMedium,
                            color = c.primaryInk,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val versionSubtext = if (release.latestVersionCode > BuildConfig.VERSION_CODE) {
                            "Pixora v${BuildConfig.VERSION_NAME} → v${release.latestVersionName}"
                        } else {
                            "Pixora v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                        }
                        Text(
                            text = versionSubtext,
                            style = MaterialTheme.typography.labelLarge,
                            color = c.secondaryInk,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        IosHairlineDivider()
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.primaryInk,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("mandatory_update_message"),
                        )
                        Spacer(modifier = Modifier.height(20.dp))

                        if (hasDownloadUrl) {
                            IosPrimaryButton(
                                onClick = {
                                    linkOpenError = null
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl))
                                        context.startActivity(intent)
                                    }.onFailure {
                                        linkOpenError = "No browser app found to open the update link."
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mandatory_download_update_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Download Update", style = MaterialTheme.typography.titleMedium)
                            }
                            if (linkOpenError != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = linkOpenError!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.negative,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            Surface(
                                shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(12.dp),
                                color = c.inputFill,
                                border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Reach out to the developer to receive the new Pixora APK directly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.secondaryInk,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        IosTintedButton(
                            onClick = onRetryCheck,
                            enabled = !isChecking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mandatory_retry_check_button"),
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = if (c.isBrutalist) BrutalistBlack else c.accent,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking…", style = MaterialTheme.typography.titleSmall)
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Check Update Status", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BlockedAccessGateScreen(
    isChecking: Boolean,
    onRetryCheck: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    BackHandler(enabled = true) {
        // Blocking gate cannot be dismissed via back button.
    }

    IosBackdrop(grouped = true, modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IosSection(elevated = true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp)
                            .testTag("blocked_access_popup_card"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IosIconBadge(
                            icon = Icons.Filled.Block,
                            backgroundColor = c.negative,
                            size = 62.dp,
                            iconSize = 32.dp,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Access Blocked",
                            style = MaterialTheme.typography.headlineMedium,
                            color = c.primaryInk,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "The developer has blocked access to you.",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.negative,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("blocked_access_message"),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "You cannot operate Pixora until the developer unblocks your account.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.secondaryInk,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(22.dp))

                        IosPrimaryButton(
                            onClick = onRetryCheck,
                            enabled = !isChecking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("blocked_access_check_button"),
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = if (c.isBrutalist) BrutalistBlack else Color.White,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking…", style = MaterialTheme.typography.titleMedium)
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Check Access Status", style = MaterialTheme.typography.titleMedium)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        IosTintedButton(
                            onClick = onSignOut,
                            enabled = !isChecking,
                            tintColor = c.secondaryInk,
                            washColor = c.secondaryFill,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("blocked_access_sign_out_button"),
                        ) {
                            Text("Sign Out", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPillBadge(updateState: UpdateCheckUiState) {
    val c = LocalFolioColors.current
    val (label, bg, fg) = when (updateState) {
        UpdateCheckUiState.Loading -> Triple(
            "Checking",
            c.secondaryFill,
            if (c.isBrutalist) c.primaryInk else c.secondaryInk,
        )
        is UpdateCheckUiState.UpdateAvailable -> Triple(
            "Available",
            c.accentWash,
            if (c.isBrutalist) BrutalistBlack else c.accent,
        )
        is UpdateCheckUiState.UpToDate -> Triple("Up to Date", c.positiveContainer, c.positive)
        is UpdateCheckUiState.Error -> Triple("Offline", c.negativeContainer, c.negative)
    }

    Surface(
        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
        color = bg,
        border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
