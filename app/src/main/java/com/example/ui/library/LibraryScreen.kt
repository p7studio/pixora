package com.example.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.auth.GoogleSignInButton
import com.example.data.local.BookEntity
import com.example.data.local.BookStatus
import com.example.data.local.CoverImageStorage
import com.example.data.local.CoverTheme
import com.example.data.remote.UpdateCheckUiState
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppleCard
import com.example.ui.theme.AppleSegmentedControl
import com.example.ui.theme.BrutalistBlack
import com.example.ui.theme.BrutalistCardSurface
import com.example.ui.theme.BrutalistElectricYellow
import com.example.ui.theme.BrutalistOffWhite
import com.example.ui.theme.IosAlertDialog
import com.example.ui.theme.IosBackdrop
import com.example.ui.theme.IosBottomTabBar
import com.example.ui.theme.IosGroupedRow
import com.example.ui.theme.IosHairlineDivider
import com.example.ui.theme.IosIconButton
import com.example.ui.theme.IosLargeNavHeader
import com.example.ui.theme.IosPrimaryButton
import com.example.ui.theme.IosSearchBar
import com.example.ui.theme.IosSection
import com.example.ui.theme.IosSwitch
import com.example.ui.theme.IosTabItem
import com.example.ui.theme.IosTextField
import com.example.ui.theme.IosTintedButton
import com.example.ui.theme.LocalFolioColors
import kotlinx.coroutines.launch

private enum class HomeTab {
    SHELF,
    SETTINGS,
}

private enum class SettingsSubPage {
    NONE,
    PROFILE,
    UPDATES,
    DEVELOPER_PANEL,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onOpenFocusPortal: (prefilledCode: String?) -> Unit,
    viewModel: LibraryViewModel = viewModel(),
    updatesViewModel: UpdatesViewModel = viewModel(),
    profileViewModel: ProfileViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updatesViewModel.updateState.collectAsStateWithLifecycle()
    val isPublisherSignedIn by updatesViewModel.isPublisherSignedIn.collectAsStateWithLifecycle()
    val isPublishing by updatesViewModel.isPublishing.collectAsStateWithLifecycle()
    val publishError by updatesViewModel.publishError.collectAsStateWithLifecycle()
    val publishSuccessMessage by updatesViewModel.publishSuccessMessage.collectAsStateWithLifecycle()
    val registeredUsernames by updatesViewModel.registeredUsernames.collectAsStateWithLifecycle()
    val isLoadingUsernames by updatesViewModel.isLoadingUsernames.collectAsStateWithLifecycle()
    val usernamesError by updatesViewModel.usernamesError.collectAsStateWithLifecycle()
    val lastUsersSyncedAtMs by updatesViewModel.lastUsersSyncedAtMs.collectAsStateWithLifecycle()
    val isUpdatingUsername by updatesViewModel.isUpdatingUsername.collectAsStateWithLifecycle()
    val usernameUpdateError by updatesViewModel.usernameUpdateError.collectAsStateWithLifecycle()
    val usernameUpdateSuccess by updatesViewModel.usernameUpdateSuccess.collectAsStateWithLifecycle()
    val blockingActionKey by updatesViewModel.blockingActionKey.collectAsStateWithLifecycle()
    val popupAd by updatesViewModel.popupAd.collectAsStateWithLifecycle()
    val isSavingAd by updatesViewModel.isSavingAd.collectAsStateWithLifecycle()
    val adError by updatesViewModel.adError.collectAsStateWithLifecycle()
    val adSuccessMessage by updatesViewModel.adSuccessMessage.collectAsStateWithLifecycle()
    val currentUser by profileViewModel.currentUser.collectAsStateWithLifecycle()
    val profileState by profileViewModel.profileState.collectAsStateWithLifecycle()
    val pendingRoomJoinCode by viewModel.pendingRoomJoinCode.collectAsStateWithLifecycle()
    val joinRoomBusy by viewModel.joinRoomBusy.collectAsStateWithLifecycle()
    val joinRoomError by viewModel.joinRoomError.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    val c = LocalFolioColors.current

    var activeTab by rememberSaveable { mutableStateOf(HomeTab.SHELF) }
    var settingsSubPage by rememberSaveable { mutableStateOf(SettingsSubPage.NONE) }
    var editingBook by remember { mutableStateOf<BookEntity?>(null) }
    var isCreatingNewBook by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showSupportDialog by remember { mutableStateOf(false) }

    val hasAvailableUpdate = updateState is UpdateCheckUiState.UpdateAvailable
    val currentUsername = (profileState as? ProfileLoadState.Loaded)?.profile?.username

    BackHandler(enabled = activeTab == HomeTab.SETTINGS && settingsSubPage != SettingsSubPage.NONE) {
        settingsSubPage = SettingsSubPage.NONE
    }

    BackHandler(enabled = activeTab == HomeTab.SETTINGS && settingsSubPage == SettingsSubPage.NONE) {
        activeTab = HomeTab.SHELF
    }

    val tabs = remember(hasAvailableUpdate) {
        listOf(
            IosTabItem(
                key = HomeTab.SHELF,
                label = "Library",
                activeIcon = Icons.AutoMirrored.Filled.MenuBook,
                inactiveIcon = Icons.Outlined.MenuBook,
                testTag = "tab_shelf",
            ),
            IosTabItem(
                key = HomeTab.SETTINGS,
                label = "Settings",
                activeIcon = Icons.Filled.Settings,
                inactiveIcon = Icons.Outlined.Settings,
                showDot = hasAvailableUpdate,
                testTag = "tab_settings",
            ),
        )
    }

    IosBackdrop(
        grouped = true,
        modifier = Modifier.fillMaxSize(),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                IosBottomTabBar(
                    items = tabs,
                    selected = activeTab,
                    onSelect = { selected ->
                        settingsSubPage = SettingsSubPage.NONE
                        activeTab = selected
                        if (selected == HomeTab.SETTINGS) {
                            profileViewModel.refreshAuth()
                            updatesViewModel.refreshPublisherStatus()
                        }
                    },
                )
            },
        ) { innerPadding ->
            val bottomTabClearance = innerPadding.calculateBottomPadding()
            AnimatedContent(
                targetState = activeTab to settingsSubPage,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "homeTabTransition",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) { (tab, subPage) ->
                when {
                    tab == HomeTab.SETTINGS && subPage == SettingsSubPage.UPDATES -> {
                        UpdatesTabContent(
                            updateState = updateState,
                            onNavigateBack = { settingsSubPage = SettingsSubPage.NONE },
                            onCheckForUpdates = updatesViewModel::checkForUpdates,
                            bottomContentPadding = bottomTabClearance,
                            isPublisherSignedIn = isPublisherSignedIn,
                            isPublishing = isPublishing,
                            publishError = publishError,
                            publishSuccessMessage = publishSuccessMessage,
                            onPublishUpdate = updatesViewModel::publishUpdateBroadcast,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    tab == HomeTab.SETTINGS && subPage == SettingsSubPage.DEVELOPER_PANEL && isPublisherSignedIn -> {
                        DeveloperPanelScreen(
                            updateState = updateState,
                            isPublishing = isPublishing,
                            publishError = publishError,
                            publishSuccessMessage = publishSuccessMessage,
                            registeredUsernames = registeredUsernames,
                            isLoadingUsernames = isLoadingUsernames,
                            usernamesError = usernamesError,
                            lastUsersSyncedAtMs = lastUsersSyncedAtMs,
                            isUpdatingUsername = isUpdatingUsername,
                            usernameUpdateError = usernameUpdateError,
                            usernameUpdateSuccess = usernameUpdateSuccess,
                            blockingActionKey = blockingActionKey,
                            currentDeveloperUid = currentUser?.uid,
                            popupAd = popupAd,
                            isSavingAd = isSavingAd,
                            adError = adError,
                            adSuccessMessage = adSuccessMessage,
                            onNavigateBack = { settingsSubPage = SettingsSubPage.NONE },
                            onRefreshStatus = updatesViewModel::checkForUpdates,
                            onRefreshUsernames = updatesViewModel::refreshRegisteredUsernames,
                            onUpdateUsername = updatesViewModel::adminUpdateUsername,
                            onToggleUserBlocked = updatesViewModel::toggleUserBlocked,
                            onClearUsernameFeedback = updatesViewModel::clearUsernameFeedback,
                            onPublishPopupAd = updatesViewModel::publishPopupAd,
                            onClearPopupAd = updatesViewModel::clearPopupAd,
                            onPublishUpdate = updatesViewModel::publishUpdateBroadcast,
                            bottomContentPadding = bottomTabClearance,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    tab == HomeTab.SETTINGS && subPage == SettingsSubPage.PROFILE -> {
                        val usernameInput by profileViewModel.usernameInput.collectAsStateWithLifecycle()
                        val availability by profileViewModel.availability.collectAsStateWithLifecycle()
                        val isSavingProfile by profileViewModel.isSaving.collectAsStateWithLifecycle()
                        val profileSaveError by profileViewModel.saveError.collectAsStateWithLifecycle()
                        val profileSaveSuccess by profileViewModel.saveSuccessMessage.collectAsStateWithLifecycle()

                        ProfileScreen(
                            currentUser = currentUser,
                            profileState = profileState,
                            usernameInput = usernameInput,
                            availability = availability,
                            isSaving = isSavingProfile,
                            saveError = profileSaveError,
                            saveSuccessMessage = profileSaveSuccess,
                            onNavigateBack = { settingsSubPage = SettingsSubPage.NONE },
                            onAuthSuccess = {
                                profileViewModel.refreshAuth()
                                updatesViewModel.refreshPublisherStatus()
                            },
                            onUsernameInputChanged = profileViewModel::onUsernameInputChanged,
                            onClaimUsername = { profileViewModel.claimUsername() },
                            onPrefillUsername = profileViewModel::prefillIfEmpty,
                            bottomContentPadding = bottomTabClearance,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    tab == HomeTab.SETTINGS -> {
                        SettingsTabContent(
                            themeMode = themeMode,
                            onThemeModeChange = onThemeModeChange,
                            currentUsername = currentUsername,
                            isSignedIn = currentUser != null,
                            isPublisherSignedIn = isPublisherSignedIn,
                            hasAvailableUpdate = hasAvailableUpdate,
                            onOpenProfile = {
                                profileViewModel.refreshAuth()
                                updatesViewModel.refreshPublisherStatus()
                                settingsSubPage = SettingsSubPage.PROFILE
                            },
                            onOpenDeveloperPanel = {
                                updatesViewModel.refreshPublisherStatus()
                                settingsSubPage = SettingsSubPage.DEVELOPER_PANEL
                            },
                            onOpenUpdates = {
                                updatesViewModel.refreshPublisherStatus()
                                settingsSubPage = SettingsSubPage.UPDATES
                            },
                            onOpenAbout = { showAboutDialog = true },
                            onOpenSupport = { showSupportDialog = true },
                            bottomContentPadding = bottomTabClearance,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    else -> {
                        ShelfTabContent(
                            state = state,
                            onSearchQueryChanged = viewModel::onSearchQueryChanged,
                            onFilterSelected = viewModel::onFilterSelected,
                            onAddBook = { isCreatingNewBook = true },
                            onBookClick = { editingBook = it },
                            onOpenFocusPortal = { onOpenFocusPortal(null) },
                            bottomContentPadding = bottomTabClearance,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        IosAlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = "About Pixora",
            message = "A quiet personal reading shelf and book tracker.\n\nVersion ${stringResource(R.string.app_version_number)} • Founded ${stringResource(R.string.app_created_date)}\n${stringResource(R.string.founded_by_label)}",
            confirmLabel = "Done",
            dismissLabel = null,
            onConfirm = { showAboutDialog = false },
        )
    }

    if (showSupportDialog) {
        IosAlertDialog(
            onDismissRequest = { showSupportDialog = false },
            title = "Support",
            message = stringResource(R.string.reach_support_note),
            confirmLabel = "Done",
            dismissLabel = null,
            onConfirm = { showSupportDialog = false },
        )
    }

    val joinCode = pendingRoomJoinCode
    if (joinCode != null) {
        SearchRoomPasswordDialog(
            roomCode = joinCode,
            isSignedIn = currentUser != null,
            isBusy = joinRoomBusy,
            error = joinRoomError,
            onAuthSuccess = {
                profileViewModel.refreshAuth()
            },
            onDismiss = viewModel::dismissPendingRoomPrompt,
            onConfirmPassword = { password ->
                viewModel.submitPendingRoomPassword(password) { joinedCode ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenFocusPortal(joinedCode)
                }
            },
        )
    }

    if (isCreatingNewBook || editingBook != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                isCreatingNewBook = false
                editingBook = null
            },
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
            BookEditorSheet(
                existingBook = editingBook,
                onCleanupUnusedCover = viewModel::cleanupAbandonedCover,
                onDismiss = {
                    isCreatingNewBook = false
                    editingBook = null
                },
                onSave = { updated ->
                    viewModel.saveBook(updated)
                    isCreatingNewBook = false
                    editingBook = null
                },
                onDelete = { id ->
                    viewModel.deleteBook(id)
                    isCreatingNewBook = false
                    editingBook = null
                },
            )
        }
    }
}

@Composable
private fun ShelfTabContent(
    state: LibraryUiState,
    onSearchQueryChanged: (String) -> Unit,
    onFilterSelected: (BookStatus) -> Unit,
    onAddBook: () -> Unit,
    onBookClick: (BookEntity) -> Unit,
    onOpenFocusPortal: () -> Unit,
    bottomContentPadding: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    BoxWithConstraints(modifier = modifier) {
        val isWide = maxWidth >= 680.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
                .align(Alignment.TopCenter),
        ) {
            IosLargeNavHeader(
                title = "Reading Shelf",
                titleTestTag = "pixora_logo_header",
                onTitleLongClick = onOpenFocusPortal,
                actions = {
                    IosIconButton(
                        onClick = onAddBook,
                        icon = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.add_volume_cd),
                        modifier = Modifier.testTag("add_book_button"),
                    )
                },
            )

            IosSearchBar(
                value = state.searchQuery,
                onValueChange = onSearchQueryChanged,
                placeholder = "Search books",
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .testTag("book_search_input"),
            )

            Spacer(modifier = Modifier.height(12.dp))

            ReadingLedgerCard(
                totalBooks = state.totalBooks,
                totalPagesRead = state.totalPagesRead,
                completedBooks = state.completedBooks,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            Spacer(modifier = Modifier.height(10.dp))

            val chipShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
            val chipSelectedBg = if (c.isBrutalist) BrutalistElectricYellow else c.accent
            val chipSelectedInk = when {
                c.isBrutalist -> BrutalistBlack
                c.isLight -> Color.White
                else -> Color(0xFF041C0A)
            }
            val chipUnselectedBg = if (c.isBrutalist) BrutalistCardSurface else c.inputFill
            val chipUnselectedInk = if (c.isBrutalist) c.primaryInk else c.secondaryInk
            val chipBorderWidth = if (c.isBrutalist) 1.5.dp else 1.dp

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.selectedStatusFilter == null,
                        onClick = {
                            state.selectedStatusFilter?.let { onFilterSelected(it) }
                        },
                        shape = chipShape,
                        label = {
                            Text(
                                text = "All",
                                fontWeight = if (c.isBrutalist) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = chipSelectedBg,
                            selectedLabelColor = chipSelectedInk,
                            containerColor = chipUnselectedBg,
                            labelColor = chipUnselectedInk,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = state.selectedStatusFilter == null,
                            borderColor = c.glassBorder,
                            selectedBorderColor = if (c.isBrutalist) BrutalistBlack else c.accent,
                            borderWidth = chipBorderWidth,
                            selectedBorderWidth = chipBorderWidth,
                        ),
                    )
                }
                items(BookStatus.entries) { status ->
                    FilterChip(
                        selected = state.selectedStatusFilter == status,
                        onClick = { onFilterSelected(status) },
                        shape = chipShape,
                        label = {
                            Text(
                                text = status.label,
                                fontWeight = if (c.isBrutalist) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = chipSelectedBg,
                            selectedLabelColor = chipSelectedInk,
                            containerColor = chipUnselectedBg,
                            labelColor = chipUnselectedInk,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = state.selectedStatusFilter == status,
                            borderColor = c.glassBorder,
                            selectedBorderColor = if (c.isBrutalist) BrutalistBlack else c.accent,
                            borderWidth = chipBorderWidth,
                            selectedBorderWidth = chipBorderWidth,
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (state.books.isEmpty()) {
                EmptyShelfState(
                    onAddBook = onAddBook,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = bottomContentPadding + 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isWide) {
                        val rows = state.books.chunked(2)
                        items(rows, key = { pair -> pair.first().id }, contentType = { "book" }) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { book ->
                                    BookShelfCard(
                                        book = book,
                                        onClick = { onBookClick(book) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        items(state.books, key = { it.id }, contentType = { "book" }) { book ->
                            BookShelfCard(
                                book = book,
                                onClick = { onBookClick(book) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    currentUsername: String?,
    isSignedIn: Boolean,
    isPublisherSignedIn: Boolean,
    hasAvailableUpdate: Boolean,
    onOpenProfile: () -> Unit,
    onOpenDeveloperPanel: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSupport: () -> Unit,
    bottomContentPadding: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState()),
        ) {
            IosLargeNavHeader(title = "Settings")

            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                IosSection(
                    header = "Account",
                    footer = "Sign in with Google to claim and keep your unique @username.",
                ) {
                    IosGroupedRow(
                        title = "Profile",
                        subtitle = if (isSignedIn) "Account & unique @username" else "Sign in with Google",
                        leadingIcon = Icons.Filled.Person,
                        leadingBadgeColor = c.accent,
                        trailingValue = currentUsername?.let { "@$it" } ?: if (isSignedIn) "Claim handle" else "Signed out",
                        showChevron = true,
                        onClick = onOpenProfile,
                        modifier = Modifier.testTag("menu_profile"),
                    )
                }

                if (isPublisherSignedIn) {
                    IosSection(
                        header = "Developer",
                        footer = "Visible only to authorized developer accounts. Force-stop all user builds and push mandatory update alerts.",
                    ) {
                        IosGroupedRow(
                            title = "Developer Panel",
                            subtitle = "Force stop users, broadcast update & message",
                            leadingIcon = Icons.Filled.AdminPanelSettings,
                            leadingBadgeColor = c.negative,
                            showChevron = true,
                            onClick = onOpenDeveloperPanel,
                            modifier = Modifier.testTag("menu_developer_panel"),
                        )
                    }
                }

                val systemDark = isSystemInDarkTheme()
                IosSection(
                    header = "Appearance",
                    footer = "Choose Light, Dark, or Brutalist UI, or match your device appearance.",
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        AppleSegmentedControl<AppThemeMode?>(
                            options = listOf(
                                AppThemeMode.LIGHT to "Light",
                                AppThemeMode.DARK to "Dark",
                                AppThemeMode.BRUTALIST to "Brutalist UI",
                            ),
                            selected = themeMode.takeIf { it != AppThemeMode.SYSTEM },
                            onSelect = { chosen ->
                                if (chosen != null) onThemeModeChange(chosen)
                            },
                            modifier = Modifier.testTag("theme_segmented_control"),
                        )
                    }
                    IosHairlineDivider(startIndent = 16.dp)
                    IosGroupedRow(
                        title = "Auto (Match System)",
                        subtitle = if (themeMode == AppThemeMode.SYSTEM) "Following device light/dark mode" else "Using selected theme",
                        trailing = {
                            IosSwitch(
                                checked = themeMode == AppThemeMode.SYSTEM,
                                onCheckedChange = { useSystem ->
                                    if (useSystem) {
                                        onThemeModeChange(AppThemeMode.SYSTEM)
                                    } else {
                                        onThemeModeChange(
                                            if (systemDark) AppThemeMode.DARK else AppThemeMode.LIGHT
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("theme_auto_switch"),
                            )
                        },
                    )
                }

                IosSection(header = "General") {
                    IosGroupedRow(
                        title = "Software Update",
                        leadingIcon = Icons.Filled.SystemUpdate,
                        leadingBadgeColor = c.positive,
                        trailing = {
                            if (hasAvailableUpdate) {
                                val badgeShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
                                Surface(
                                    shape = badgeShape,
                                    color = if (c.isBrutalist) BrutalistElectricYellow else c.accent,
                                    border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                                ) {
                                    Text(
                                        text = "New",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            c.isBrutalist -> BrutalistBlack
                                            c.isLight -> Color.White
                                            else -> Color(0xFF041C0A)
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            } else {
                                Text(
                                    text = "v${stringResource(R.string.app_version_number)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.secondaryInk,
                                )
                            }
                        },
                        showChevron = true,
                        onClick = onOpenUpdates,
                        modifier = Modifier.testTag("menu_updates"),
                    )
                    IosHairlineDivider(startIndent = 58.dp)
                    IosGroupedRow(
                        title = "About Pixora",
                        leadingIcon = Icons.Filled.Info,
                        leadingBadgeColor = c.secondaryInk,
                        showChevron = true,
                        onClick = onOpenAbout,
                        modifier = Modifier.testTag("menu_about"),
                    )
                    IosHairlineDivider(startIndent = 58.dp)
                    IosGroupedRow(
                        title = "Reach Support",
                        leadingIcon = Icons.AutoMirrored.Filled.HelpOutline,
                        leadingBadgeColor = c.warning,
                        showChevron = true,
                        onClick = onOpenSupport,
                        modifier = Modifier.testTag("menu_reach_support"),
                    )
                    IosHairlineDivider(startIndent = 58.dp)
                    IosGroupedRow(
                        title = "Build Version",
                        leadingIcon = Icons.Filled.Tag,
                        leadingBadgeColor = Color(0xFF5856D6),
                        trailingValue = stringResource(R.string.app_version_number),
                        modifier = Modifier.testTag("menu_app_version"),
                    )
                }

                Text(
                    text = "${stringResource(R.string.founded_by_label)} • ${stringResource(R.string.app_created_date)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.secondaryInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = bottomContentPadding + 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ReadingLedgerCard(
    totalBooks: Int,
    totalPagesRead: Int,
    completedBooks: Int,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    val completionFraction = if (totalBooks > 0) {
        (completedBooks.toFloat() / totalBooks.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val completionPercent = (completionFraction * 100f).toInt()

    AppleCard(
        modifier = modifier.fillMaxWidth(),
        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(22.dp),
        elevated = true,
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
                Text(
                    text = "PERSONAL COLLECTION",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.1.sp,
                        fontWeight = if (c.isBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = if (c.isBrutalist) c.primaryInk else c.secondaryInk,
                )
                Surface(
                    shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50),
                    color = if (c.isBrutalist) BrutalistElectricYellow else c.inputFill,
                    border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                ) {
                    Text(
                        text = "$completionPercent% Read",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (c.isBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = c.primaryInk,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(54.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = (if (c.isBrutalist) 5.5.dp else 4.5.dp).toPx()
                        val cap = if (c.isBrutalist) StrokeCap.Butt else StrokeCap.Round
                        drawArc(
                            color = c.progressTrack,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = cap),
                        )
                        drawArc(
                            color = c.accent,
                            startAngle = -90f,
                            sweepAngle = 360f * completionFraction,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = cap),
                        )
                    }
                    Text(
                        text = "$completionPercent%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.primaryInk,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                LedgerStat(value = totalBooks.toString(), label = "Books", modifier = Modifier.weight(1f))
                VerticalDivider(
                    modifier = Modifier.height(30.dp),
                    thickness = if (c.isBrutalist) 1.5.dp else 0.6.dp,
                    color = c.separator,
                )
                LedgerStat(value = totalPagesRead.toString(), label = "Pages", modifier = Modifier.weight(1f))
                VerticalDivider(
                    modifier = Modifier.height(30.dp),
                    thickness = if (c.isBrutalist) 1.5.dp else 0.6.dp,
                    color = c.separator,
                )
                LedgerStat(value = completedBooks.toString(), label = "Finished", modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LedgerStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = c.primaryInk,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = c.secondaryInk,
        )
    }
}

@Composable
private fun BookShelfCard(
    book: BookEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    val theme = CoverTheme.entries.firstOrNull { it.name == book.coverTheme } ?: CoverTheme.CLASSICAL
    val coverRes = when (theme) {
        CoverTheme.CLASSICAL -> R.drawable.img_book_classical_1796202861704
        CoverTheme.ARCHITECTURE -> R.drawable.img_book_architecture_1796202862015
        CoverTheme.ASTRONOMY -> R.drawable.img_book_astronomy_1796202863094
        CoverTheme.PARCHMENT -> R.drawable.img_book_classical_1796202861704
    }
    val status = BookStatus.fromRaw(book.status)

    val customBitmap by produceState<ImageBitmap?>(
        initialValue = CoverImageStorage.getCached(book.coverImageUri),
        key1 = book.coverImageUri,
    ) {
        value = CoverImageStorage.loadCoverBitmap(book.coverImageUri)
    }

    val coverShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(9.dp)

    AppleCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("book_card_${book.id}"),
        shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(58.dp)
                    .height(86.dp)
                    .then(
                        if (c.isBrutalist) {
                            Modifier
                        } else {
                            Modifier.shadow(
                                elevation = 4.dp,
                                shape = coverShape,
                                ambientColor = c.ambientGlow,
                            )
                        }
                    )
                    .clip(coverShape)
                    .border(if (c.isBrutalist) 2.dp else 0.75.dp, c.glassBorder, coverShape),
            ) {
                if (customBitmap != null) {
                    Image(
                        bitmap = customBitmap!!,
                        contentDescription = "Cover of ${book.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Image(
                        painter = painterResource(id = coverRes),
                        contentDescription = "Cover of ${book.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = c.primaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(7.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${book.shelfTag} • p. ${book.currentPage}/${book.totalPages}",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (status == BookStatus.FINISHED) "Finished" else "${book.progressPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (c.isLight) c.accent else c.primaryInk,
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                val barShape = if (c.isBrutalist) RoundedCornerShape(2.dp) else RoundedCornerShape(50)
                LinearProgressIndicator(
                    progress = { book.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (c.isBrutalist) 7.dp else 4.dp)
                        .clip(barShape)
                        .then(if (c.isBrutalist) Modifier.border(1.dp, BrutalistBlack, barShape) else Modifier),
                    color = c.accent,
                    trackColor = c.progressTrack,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open ${book.title}",
                tint = if (c.isBrutalist) c.primaryInk else c.tertiaryInk,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun EmptyShelfState(
    onAddBook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = c.tertiaryInk,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "No matching books",
            style = MaterialTheme.typography.headlineSmall,
            color = c.primaryInk,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Add a book to track your page-by-page reading progress.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.secondaryInk,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(18.dp))
        IosPrimaryButton(
            onClick = onAddBook,
            modifier = Modifier.widthIn(min = 180.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Add Book", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun BookEditorSheet(
    existingBook: BookEntity?,
    onCleanupUnusedCover: (String?) -> Unit,
    onDismiss: () -> Unit,
    onSave: (BookEntity) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val c = LocalFolioColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember(existingBook) { mutableStateOf(existingBook?.title ?: "") }
    var author by remember(existingBook) { mutableStateOf(existingBook?.author ?: "") }
    var shelfTag by remember(existingBook) { mutableStateOf(existingBook?.shelfTag ?: "Classics") }
    var totalPagesText by remember(existingBook) {
        mutableStateOf((existingBook?.totalPages ?: 320).toString())
    }
    var currentPageText by remember(existingBook) {
        mutableStateOf((existingBook?.currentPage ?: 0).toString())
    }
    var sliderPage by remember(existingBook) {
        mutableFloatStateOf((existingBook?.currentPage ?: 0).toFloat())
    }
    var status by remember(existingBook) {
        mutableStateOf(
            existingBook?.let { BookStatus.fromRaw(it.status) } ?: BookStatus.READING
        )
    }
    var coverTheme by remember(existingBook) {
        mutableStateOf(
            CoverTheme.entries.firstOrNull { it.name == existingBook?.coverTheme }
                ?: CoverTheme.CLASSICAL
        )
    }
    var customCoverPath by remember(existingBook) { mutableStateOf(existingBook?.coverImageUri ?: "") }
    var newlyImportedPath by remember(existingBook) { mutableStateOf<String?>(null) }
    var didPersistOrDelete by remember(existingBook) { mutableStateOf(false) }
    var isImportingCover by remember { mutableStateOf(false) }
    var notes by remember(existingBook) { mutableStateOf(existingBook?.notes ?: "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(existingBook) {
        onDispose {
            if (!didPersistOrDelete && newlyImportedPath != null && newlyImportedPath != existingBook?.coverImageUri) {
                onCleanupUnusedCover(newlyImportedPath)
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isImportingCover = true
                val importedPath = CoverImageStorage.importGalleryCover(context, uri)
                if (importedPath != null) {
                    val prevTemp = newlyImportedPath
                    if (prevTemp != null && prevTemp != existingBook?.coverImageUri) {
                        onCleanupUnusedCover(prevTemp)
                    }
                    newlyImportedPath = importedPath
                    customCoverPath = importedPath
                } else {
                    validationError = "Could not load the selected cover photo."
                }
                isImportingCover = false
            }
        }
    }

    val totalPages = (totalPagesText.toIntOrNull() ?: 1).coerceAtLeast(1)
    val currentPage = (currentPageText.toIntOrNull() ?: 0).coerceIn(0, totalPages)

    val customPreviewBitmap by produceState<ImageBitmap?>(
        initialValue = CoverImageStorage.getCached(customCoverPath),
        key1 = customCoverPath,
    ) {
        value = CoverImageStorage.loadCoverBitmap(customCoverPath)
    }
    val fallbackCoverRes = when (coverTheme) {
        CoverTheme.CLASSICAL -> R.drawable.img_book_classical_1796202861704
        CoverTheme.ARCHITECTURE -> R.drawable.img_book_architecture_1796202862015
        CoverTheme.ASTRONOMY -> R.drawable.img_book_astronomy_1796202863094
        CoverTheme.PARCHMENT -> R.drawable.img_book_classical_1796202861704
    }

    fun submitSave() {
        val cleanTitle = title.trim()
        val cleanAuthor = author.trim().ifBlank { "Unknown Author" }
        val parsedTotal = totalPagesText.toIntOrNull() ?: 0
        val parsedCurrent = (currentPageText.toIntOrNull() ?: 0).coerceIn(0, parsedTotal.coerceAtLeast(1))
        if (cleanTitle.isBlank()) {
            validationError = "Please enter a book title."
            return
        }
        if (parsedTotal <= 0) {
            validationError = "Total pages must be greater than 0."
            return
        }
        didPersistOrDelete = true
        onSave(
            BookEntity(
                id = existingBook?.id ?: 0L,
                title = cleanTitle,
                author = cleanAuthor,
                totalPages = parsedTotal,
                currentPage = parsedCurrent,
                status = status.name,
                shelfTag = shelfTag.trim().ifBlank { "Archive" },
                notes = notes.trim(),
                coverTheme = coverTheme.name,
                coverImageUri = customCoverPath,
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // iOS Sheet Navigation Row
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
        ) {
            TextButton(
                onClick = {
                    if (newlyImportedPath != null && newlyImportedPath != existingBook?.coverImageUri) {
                        onCleanupUnusedCover(newlyImportedPath)
                    }
                    onDismiss()
                },
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                Text("Cancel", color = c.accent, style = MaterialTheme.typography.bodyLarge)
            }
            Text(
                text = if (existingBook == null) "New Book" else "Book Details",
                style = MaterialTheme.typography.titleLarge,
                color = c.primaryInk,
                modifier = Modifier.align(Alignment.Center),
            )
            TextButton(
                onClick = ::submitSave,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Text(
                    text = "Done",
                    color = c.accent,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }

        if (existingBook != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val heroCoverShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .width(116.dp)
                        .height(168.dp)
                        .clip(heroCoverShape)
                        .then(if (c.isBrutalist) Modifier.border(2.dp, BrutalistBlack, heroCoverShape) else Modifier),
                ) {
                    if (customPreviewBitmap != null) {
                        Image(
                            bitmap = customPreviewBitmap!!,
                            contentDescription = "Cover of $title",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Image(
                            painter = painterResource(id = fallbackCoverRes),
                            contentDescription = "Cover of $title",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = title.ifBlank { existingBook.title },
                    style = MaterialTheme.typography.headlineMedium,
                    color = c.primaryInk,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = author.ifBlank { existingBook.author },
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryInk,
                    textAlign = TextAlign.Center,
                )
            }
        }

        IosSection(header = "Details") {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IosTextField(
                    value = title,
                    onValueChange = { title = it; validationError = null },
                    label = "Book Title",
                    placeholder = "Enter title",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("book_title_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IosTextField(
                        value = author,
                        onValueChange = { author = it; validationError = null },
                        label = "Author",
                        placeholder = "Author",
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("book_author_input"),
                    )
                    IosTextField(
                        value = shelfTag,
                        onValueChange = { shelfTag = it },
                        label = "Shelf",
                        placeholder = "Classics",
                        singleLine = true,
                        modifier = Modifier.weight(0.8f),
                    )
                }
            }
        }

        IosSection(header = "Reading Progress") {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Page Progress",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.primaryInk,
                    )
                    val pct = ((currentPage.toFloat() / totalPages.toFloat()) * 100f).toInt().coerceIn(0, 100)
                    Text(
                        text = "$currentPage / $totalPages ($pct%)",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.accent,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Slider(
                    value = sliderPage.coerceIn(0f, totalPages.toFloat()),
                    onValueChange = { v ->
                        sliderPage = v
                        currentPageText = v.toInt().toString()
                    },
                    valueRange = 0f..totalPages.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = if (c.isBrutalist) BrutalistElectricYellow else Color.White,
                        activeTrackColor = c.accent,
                        inactiveTrackColor = c.progressTrack,
                    ),
                    modifier = Modifier.testTag("book_progress_slider"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(-10, -1, 1, 10).forEach { delta ->
                        IosTintedButton(
                            onClick = {
                                val next = (currentPage + delta).coerceIn(0, totalPages)
                                currentPageText = next.toString()
                                sliderPage = next.toFloat()
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp),
                        ) {
                            Text(
                                text = if (delta > 0) "+$delta" else "$delta",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IosTextField(
                        value = currentPageText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }
                            currentPageText = digits
                            sliderPage = (digits.toIntOrNull() ?: 0).coerceIn(0, totalPages).toFloat()
                        },
                        label = "Current Page",
                        placeholder = "0",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("current_page_input"),
                    )
                    IosTextField(
                        value = totalPagesText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }
                            totalPagesText = digits
                        },
                        label = "Total Pages",
                        placeholder = "320",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("total_pages_input"),
                    )
                }
            }
        }

        IosSection(header = "Status & Cover") {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppleSegmentedControl(
                    options = BookStatus.entries.map { it to it.label },
                    selected = status,
                    onSelect = { option ->
                        status = option
                        if (option == BookStatus.FINISHED) {
                            currentPageText = totalPages.toString()
                            sliderPage = totalPages.toFloat()
                        }
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val thumbShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(68.dp)
                            .clip(thumbShape)
                            .then(if (c.isBrutalist) Modifier.border(1.5.dp, BrutalistBlack, thumbShape) else Modifier),
                    ) {
                        if (customPreviewBitmap != null) {
                            Image(
                                bitmap = customPreviewBitmap!!,
                                contentDescription = "Selected custom book cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Image(
                                painter = painterResource(id = fallbackCoverRes),
                                contentDescription = "Preset book cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        IosTintedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isImportingCover,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("upload_gallery_cover_button"),
                        ) {
                            if (isImportingCover) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = c.accent,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (customCoverPath.isBlank()) "Upload Cover Photo" else "Change Cover Photo",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        if (customCoverPath.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    if (newlyImportedPath != null && newlyImportedPath != existingBook?.coverImageUri) {
                                        onCleanupUnusedCover(newlyImportedPath)
                                    }
                                    newlyImportedPath = null
                                    customCoverPath = ""
                                },
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text("Use Preset Instead", color = c.negative)
                            }
                        }
                    }
                }

                val themeChipShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
                val themeChipSelectedBg = if (c.isBrutalist) BrutalistElectricYellow else c.accent
                val themeChipSelectedInk = when {
                    c.isBrutalist -> BrutalistBlack
                    c.isLight -> Color.White
                    else -> Color(0xFF041C0A)
                }
                val themeChipBorderW = if (c.isBrutalist) 1.5.dp else 1.dp

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CoverTheme.entries) { option ->
                        FilterChip(
                            selected = coverTheme == option && customCoverPath.isBlank(),
                            shape = themeChipShape,
                            onClick = {
                                coverTheme = option
                                if (newlyImportedPath != null && newlyImportedPath != existingBook?.coverImageUri) {
                                    onCleanupUnusedCover(newlyImportedPath)
                                }
                                newlyImportedPath = null
                                customCoverPath = ""
                            },
                            label = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (c.isBrutalist) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = themeChipSelectedBg,
                                selectedLabelColor = themeChipSelectedInk,
                                containerColor = if (c.isBrutalist) BrutalistCardSurface else c.inputFill,
                                labelColor = if (c.isBrutalist) c.primaryInk else c.secondaryInk,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = coverTheme == option && customCoverPath.isBlank(),
                                borderColor = c.glassBorder,
                                selectedBorderColor = if (c.isBrutalist) BrutalistBlack else c.accent,
                                borderWidth = themeChipBorderW,
                                selectedBorderWidth = themeChipBorderW,
                            ),
                        )
                    }
                }
            }
        }

        IosSection(header = "Notes") {
            IosTextField(
                value = notes,
                onValueChange = { notes = it },
                placeholder = "Add reading reflections or bookmarks…",
                minLines = 2,
                maxLines = 4,
                singleLine = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
            )
        }

        if (validationError != null) {
            Text(
                text = validationError!!,
                color = c.negative,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        IosPrimaryButton(
            onClick = ::submitSave,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_book_button"),
        ) {
            Text(
                text = if (existingBook == null) "Add to Shelf" else "Save Changes",
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (existingBook != null) {
            AppleCard(shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clickable {
                            didPersistOrDelete = true
                            if (newlyImportedPath != null && newlyImportedPath != existingBook.coverImageUri) {
                                onCleanupUnusedCover(newlyImportedPath)
                            }
                            onDelete(existingBook.id)
                        }
                        .testTag("delete_book_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Remove book",
                        tint = c.negative,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Remove Book",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = c.negative,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun SearchRoomPasswordDialog(
    roomCode: String,
    isSignedIn: Boolean,
    isBusy: Boolean,
    error: String?,
    onAuthSuccess: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmPassword: (String) -> Unit,
) {
    val c = LocalFolioColors.current
    var password by remember(roomCode) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    IosAlertDialog(
        onDismissRequest = onDismiss,
        title = "Join Room $roomCode",
        message = if (isSignedIn) {
            "Enter the room encryption password."
        } else {
            "Sign in with Google to verify room $roomCode."
        },
        confirmLabel = when {
            !isSignedIn -> "Cancel"
            isBusy -> "Joining…"
            else -> "Join"
        },
        confirmEnabled = if (isSignedIn) !isBusy && password.isNotBlank() else !isBusy,
        confirmTestTag = "search_room_join_confirm_button",
        dismissLabel = if (isSignedIn) "Cancel" else null,
        onDismissButtonClick = { if (!isBusy) onDismiss() },
        onConfirm = {
            if (isSignedIn) onConfirmPassword(password) else onDismiss()
        },
    ) {
        if (!isSignedIn) {
            if (authError != null) {
                Text(
                    text = authError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            GoogleSignInButton(
                onAuthSuccess = {
                    authError = null
                    onAuthSuccess()
                },
                onAuthError = { authError = it },
            )
        } else {
            IosTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = "Room password",
                singleLine = true,
                visualTransformation = if (showPassword) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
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
                    .testTag("search_room_password_input"),
            )
            val displayError = error ?: authError
            if (displayError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = displayError,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
