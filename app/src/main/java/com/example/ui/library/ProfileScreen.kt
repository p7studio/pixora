package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.GoogleSignInButton
import com.example.auth.signOut
import com.example.ui.theme.AppleCard
import com.example.ui.theme.BrutalistBlack
import com.example.ui.theme.IosGroupedRow
import com.example.ui.theme.IosHairlineDivider
import com.example.ui.theme.IosIconBadge
import com.example.ui.theme.IosLargeNavHeader
import com.example.ui.theme.IosPrimaryButton
import com.example.ui.theme.IosSection
import com.example.ui.theme.IosTextField
import com.example.ui.theme.LocalFolioColors
import com.google.firebase.auth.FirebaseUser

@Composable
fun ProfileScreen(
    currentUser: FirebaseUser?,
    profileState: ProfileLoadState,
    usernameInput: String,
    availability: UsernameAvailability,
    isSaving: Boolean,
    saveError: String?,
    saveSuccessMessage: String?,
    onNavigateBack: (() -> Unit)?,
    onAuthSuccess: () -> Unit,
    onUsernameInputChanged: (String) -> Unit,
    onClaimUsername: () -> Unit,
    onPrefillUsername: (String?) -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 24.dp,
) {
    val c = LocalFolioColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var authError by remember { mutableStateOf<String?>(null) }

    val loadedProfile = (profileState as? ProfileLoadState.Loaded)?.profile
    LaunchedEffect(loadedProfile?.username) {
        onPrefillUsername(loadedProfile?.username)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState()),
        ) {
            IosLargeNavHeader(
                title = stringResource(R.string.profile_title),
                backLabel = if (onNavigateBack != null) "Settings" else null,
                onBackClick = onNavigateBack,
                backTestTag = "profile_back_button",
            )

            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (currentUser == null) {
                    AppleCard(shape = RoundedCornerShape(22.dp), elevated = true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IosIconBadge(
                                icon = Icons.Filled.Person,
                                backgroundColor = c.accent,
                                size = 56.dp,
                                iconSize = 28.dp,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Sign In to Pixora",
                                style = MaterialTheme.typography.headlineMedium,
                                color = c.primaryInk,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Sign in with Google to claim and keep your unique @username.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.secondaryInk,
                                textAlign = TextAlign.Center,
                            )
                            if (authError != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = authError!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.negative,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                            GoogleSignInButton(
                                onAuthSuccess = {
                                    authError = null
                                    onAuthSuccess()
                                },
                                onAuthError = { authError = it },
                            )
                        }
                    }
                } else {
                    // iOS Account Header Grouped Section
                    IosSection {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val avatarShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else CircleShape
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(avatarShape)
                                    .background(c.accentWash)
                                    .then(
                                        if (c.isBrutalist) {
                                            Modifier.border(2.dp, BrutalistBlack, avatarShape)
                                        } else {
                                            Modifier
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = (loadedProfile?.username?.firstOrNull()
                                        ?: currentUser.displayName?.firstOrNull()
                                        ?: 'F').uppercaseChar().toString(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = if (c.isBrutalist) BrutalistBlack else c.accent,
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "Pixora Reader",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = c.primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = currentUser.email.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        IosHairlineDivider(startIndent = 16.dp)

                        val claimedUsername = loadedProfile?.username
                        IosGroupedRow(
                            title = "Username",
                            trailing = {
                                val badgeShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
                                Surface(
                                    shape = badgeShape,
                                    color = if (!claimedUsername.isNullOrBlank()) c.accentWash else c.secondaryFill,
                                    border = if (c.isBrutalist) BorderStroke(1.5.dp, BrutalistBlack) else null,
                                    modifier = Modifier.testTag("profile_username_badge"),
                                ) {
                                    Text(
                                        text = if (!claimedUsername.isNullOrBlank()) "@$claimedUsername" else "Not Claimed",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when {
                                            c.isBrutalist -> BrutalistBlack
                                            !claimedUsername.isNullOrBlank() -> c.accent
                                            else -> c.secondaryInk
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            },
                        )
                    }

                    when (profileState) {
                        ProfileLoadState.Loading -> {
                            IosSection {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = c.secondaryInk,
                                        strokeWidth = 2.dp,
                                    )
                                    Text(
                                        text = "Loading profile…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = c.secondaryInk,
                                    )
                                }
                            }
                        }

                        is ProfileLoadState.Error -> {
                            IosSection {
                                Text(
                                    text = profileState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.negative,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }

                        else -> {
                            UsernameClaimCard(
                                hasExistingUsername = !loadedProfile?.username.isNullOrBlank(),
                                usernameInput = usernameInput,
                                availability = availability,
                                isSaving = isSaving,
                                saveError = saveError,
                                saveSuccessMessage = saveSuccessMessage,
                                onUsernameInputChanged = onUsernameInputChanged,
                                onClaimUsername = onClaimUsername,
                            )
                        }
                    }

                    // Native iOS destructive Sign Out cell
                    AppleCard(shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable {
                                    signOut(credentialManager, scope) {
                                        onAuthSuccess()
                                    }
                                }
                                .testTag("profile_sign_out_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                tint = c.negative,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sign Out",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                color = c.negative,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(bottomContentPadding))
            }
        }
    }
}

@Composable
fun UsernameClaimCard(
    hasExistingUsername: Boolean,
    usernameInput: String,
    availability: UsernameAvailability,
    isSaving: Boolean,
    saveError: String?,
    saveSuccessMessage: String?,
    onUsernameInputChanged: (String) -> Unit,
    onClaimUsername: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    IosSection(
        modifier = modifier,
        header = if (hasExistingUsername) "Change Unique Username" else "Pick Your Unique Username",
        footer = "Your handle is exclusively yours — no other reader can take it once claimed.",
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            IosTextField(
                value = usernameInput,
                onValueChange = onUsernameInputChanged,
                placeholder = "reader_six",
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.AlternateEmail,
                        contentDescription = null,
                        tint = c.accent,
                        modifier = Modifier.size(20.dp),
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                ),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("username_input"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            when (availability) {
                UsernameAvailability.Idle -> {
                    Text(
                        text = "3–20 characters: lowercase letters, numbers, or underscores.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryInk,
                    )
                }
                UsernameAvailability.Checking -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = c.secondaryInk,
                            strokeWidth = 1.8.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Checking availability…",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.secondaryInk,
                        )
                    }
                }
                is UsernameAvailability.Available -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = c.positive,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "@${availability.normalized} is available",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.positive,
                        )
                    }
                }
                is UsernameAvailability.Taken -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = c.negative,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "@${availability.normalized} is already taken",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.negative,
                        )
                    }
                }
                is UsernameAvailability.Invalid -> {
                    Text(
                        text = availability.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.negative,
                    )
                }
                is UsernameAvailability.Error -> {
                    Text(
                        text = availability.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.negative,
                    )
                }
            }

            if (saveError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = saveError,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.negative,
                )
            }

            if (saveSuccessMessage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = saveSuccessMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.positive,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val canSubmit = !isSaving &&
                usernameInput.length >= 3 &&
                availability !is UsernameAvailability.Taken &&
                availability !is UsernameAvailability.Invalid &&
                availability !is UsernameAvailability.Checking

            IosPrimaryButton(
                onClick = onClaimUsername,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("claim_username_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = if (c.isLight) Color.White else Color(0xFF041C0A),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving…", style = MaterialTheme.typography.titleSmall)
                } else {
                    Text(
                        text = if (hasExistingUsername) "Update Username" else "Claim Username",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}
