package com.duckbuk.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duckbuk.app.R
import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.UserProfile
import com.duckbuk.app.data.UsernameCheckState
import com.duckbuk.app.data.UsernameSanitizer
import com.duckbuk.app.ui.components.BouncyPillButton
import com.duckbuk.app.ui.components.MadeByFooter
import com.duckbuk.app.ui.components.UserAvatar
import com.duckbuk.app.ui.components.UsernameCheckFeedback
import com.duckbuk.app.ui.theme.DuckAccent
import com.duckbuk.app.ui.theme.DuckBg
import com.duckbuk.app.ui.theme.DuckBgElevated
import com.duckbuk.app.ui.theme.DuckBorder
import com.duckbuk.app.ui.theme.DuckCardHighlight
import com.duckbuk.app.ui.theme.DuckError
import com.duckbuk.app.ui.theme.DuckPrimary
import com.duckbuk.app.ui.theme.DuckSuccess
import com.duckbuk.app.ui.theme.DuckSurface
import com.duckbuk.app.ui.theme.DuckTextMuted
import com.duckbuk.app.ui.theme.DuckTextPrimary
import com.duckbuk.app.ui.theme.DuckTextSecondary

@Composable
fun SettingsScreen(
    user: UserProfile?,
    deviceId: String,
    avatarRefreshKey: Long,
    dynamicIslandEnabled: Boolean,
    usernameCheckState: UsernameCheckState,
    isSubmitting: Boolean,
    isDeletingAccount: Boolean,
    onNavigateBack: () -> Unit,
    onToggleDynamicIsland: (Boolean) -> Unit,
    onPickPhoto: (Uri) -> Unit,
    onRemovePhoto: () -> Unit,
    onUsernameDraftChanged: (String) -> Unit,
    onSaveProfileNames: (displayName: String, username: String?) -> Unit,
    onDeleteAccount: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var displayNameDraft by rememberSaveable(user?.effectiveDisplayName) {
        mutableStateOf(user?.effectiveDisplayName.orEmpty())
    }
    var usernameDraft by rememberSaveable(user?.username) {
        mutableStateOf(user?.username.orEmpty())
    }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    LaunchedEffect(user?.username, user?.displayName) {
        if (user != null) {
            if (usernameDraft.isBlank()) usernameDraft = user.username
            if (displayNameDraft.isBlank()) displayNameDraft = user.effectiveDisplayName
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickPhoto(uri)
        }
    }

    val cleanDisplay = displayNameDraft.trim()
    val isDisplayChanged = cleanDisplay.isNotEmpty() && cleanDisplay != user?.effectiveDisplayName.orEmpty()
    val isUsernameChanged = usernameDraft != user?.username.orEmpty()
    val usernameValidToSave = !isUsernameChanged ||
        (UsernameSanitizer.isValid(usernameDraft) && usernameCheckState is UsernameCheckState.Available)
    val canSave = !isSubmitting && !isDeletingAccount && (isDisplayChanged || isUsernameChanged) && usernameValidToSave

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(DuckBgElevated, DuckBg, DuckBg)
                )
            )
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = DuckTextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(id = R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = DuckTextPrimary
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SettingsSectionLabel("PROFILE")

                // Player Profile Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DuckSurface,
                    border = BorderStroke(1.dp, DuckBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        UserAvatar(
                            username = user?.effectiveDisplayName ?: "Duck",
                            avatarUrl = user?.avatarUrl,
                            size = 88.dp,
                            borderColor = DuckPrimary,
                            avatarRefreshKey = avatarRefreshKey
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BouncyPillButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isSubmitting && !isDeletingAccount,
                                containerColor = DuckPrimary,
                                contentColor = DuckTextPrimary,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("settings_change_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddAPhoto,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(id = R.string.change_photo))
                            }

                            if (!user?.avatarUrl.isNullOrBlank()) {
                                BouncyPillButton(
                                    onClick = onRemovePhoto,
                                    enabled = !isSubmitting && !isDeletingAccount,
                                    containerColor = DuckCardHighlight,
                                    contentColor = DuckError,
                                    borderColor = DuckError.copy(alpha = 0.45f),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("settings_remove_photo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Remove")
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Display Name (Top — freeform)
                        OutlinedTextField(
                            value = displayNameDraft,
                            onValueChange = { if (it.length <= 30) displayNameDraft = it },
                            enabled = !isSubmitting && !isDeletingAccount,
                            singleLine = true,
                            label = { Text("Display Name") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Badge,
                                    contentDescription = null,
                                    tint = DuckAccent
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DuckAccent,
                                unfocusedBorderColor = DuckBorder,
                                focusedContainerColor = DuckCardHighlight,
                                unfocusedContainerColor = DuckCardHighlight,
                                focusedTextColor = DuckTextPrimary,
                                unfocusedTextColor = DuckTextPrimary,
                                focusedLabelColor = DuckAccent,
                                unfocusedLabelColor = DuckTextSecondary,
                                unfocusedPlaceholderColor = DuckTextMuted
                            ),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_display_name_input")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Username (Bottom — Instagram style)
                        OutlinedTextField(
                            value = usernameDraft,
                            onValueChange = { input ->
                                val sanitized = UsernameSanitizer.sanitize(input)
                                if (sanitized != usernameDraft) {
                                    usernameDraft = sanitized
                                    onUsernameDraftChanged(sanitized)
                                }
                            },
                            enabled = !isSubmitting && !isDeletingAccount,
                            singleLine = true,
                            label = { Text("Username") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AlternateEmail,
                                    contentDescription = null,
                                    tint = DuckPrimary
                                )
                            },
                            supportingText = {
                                Text(
                                    text = "Lowercase letters, numbers, . or _ (no spaces)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DuckTextMuted
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DuckPrimary,
                                unfocusedBorderColor = DuckBorder,
                                focusedContainerColor = DuckCardHighlight,
                                unfocusedContainerColor = DuckCardHighlight,
                                focusedTextColor = DuckTextPrimary,
                                unfocusedTextColor = DuckTextPrimary,
                                focusedLabelColor = DuckPrimary,
                                unfocusedLabelColor = DuckTextSecondary,
                                unfocusedPlaceholderColor = DuckTextMuted
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_username_input")
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        ) {
                            UsernameCheckFeedback(state = usernameCheckState)
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        BouncyPillButton(
                            onClick = {
                                onSaveProfileNames(
                                    cleanDisplay,
                                    if (isUsernameChanged) usernameDraft else null
                                )
                            },
                            enabled = canSave,
                            containerColor = DuckAccent,
                            contentColor = DuckBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_save_username_button")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = DuckBg,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Saving…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Profile")
                            }
                        }
                    }
                }

                SettingsSectionLabel("LIVE STATUS")

                // Dynamic Island / Live Status Toggle Card (OFF by default)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DuckSurface,
                    border = BorderStroke(
                        1.dp,
                        if (dynamicIslandEnabled) DuckSuccess.copy(alpha = 0.45f) else DuckBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleDynamicIsland(!dynamicIslandEnabled) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (dynamicIslandEnabled) DuckSuccess.copy(alpha = 0.16f) else DuckCardHighlight,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = if (dynamicIslandEnabled) DuckSuccess else DuckTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dynamic Island / Live Status",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = DuckTextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (dynamicIslandEnabled) {
                                    "Live call pill enabled for Dynamic Island & status bar"
                                } else {
                                    "Off • Only quiet call notification runs in shade"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = DuckTextMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = dynamicIslandEnabled,
                            onCheckedChange = onToggleDynamicIsland,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DuckTextPrimary,
                                checkedTrackColor = DuckSuccess,
                                uncheckedThumbColor = DuckTextSecondary,
                                uncheckedTrackColor = DuckCardHighlight,
                                uncheckedBorderColor = DuckBorder
                            ),
                            modifier = Modifier.testTag("settings_dynamic_island_switch")
                        )
                    }
                }

                SettingsSectionLabel("DEVICE & INFO")

                // Device & App Info Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DuckSurface,
                    border = BorderStroke(1.dp, DuckBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Smartphone,
                                    contentDescription = null,
                                    tint = DuckPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(id = R.string.settings_device_id),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DuckTextPrimary
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = DuckCardHighlight,
                                border = BorderStroke(1.dp, DuckBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Device ID", deviceId))
                                        onCopyMessage("Device ID copied")
                                    }
                                    .testTag("settings_copy_device_id_chip")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = deviceId,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = DuckAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy device ID",
                                        tint = DuckTextSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = DuckAccent,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(id = R.string.settings_app_version),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DuckTextPrimary
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = DuckCardHighlight,
                                border = BorderStroke(1.dp, DuckBorder)
                            ) {
                                Text(
                                    text = "v${AppConfig.APP_VERSION}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DuckTextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                SettingsSectionLabel("ACCOUNT")

                // Permanent Delete Account
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DuckSurface,
                    border = BorderStroke(1.dp, DuckError.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BouncyPillButton(
                            onClick = { showDeleteAccountDialog = true },
                            enabled = !isDeletingAccount && !isSubmitting,
                            containerColor = DuckError,
                            contentColor = DuckTextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_delete_account_button")
                        ) {
                            if (isDeletingAccount) {
                                CircularProgressIndicator(
                                    color = DuckTextPrimary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Deleting…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteForever,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(id = R.string.settings_delete_account))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                MadeByFooter()
            }
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            containerColor = DuckSurface,
            titleContentColor = DuckTextPrimary,
            textContentColor = DuckTextSecondary,
            title = { Text(stringResource(id = R.string.settings_delete_account_title)) },
            text = { Text(stringResource(id = R.string.settings_delete_account_body)) },
            confirmButton = {
                BouncyPillButton(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    },
                    containerColor = DuckError,
                    contentColor = DuckTextPrimary,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text(stringResource(id = R.string.settings_delete_account))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text("Cancel", color = DuckTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(
            letterSpacing = 1.1.sp,
            fontWeight = FontWeight.SemiBold
        ),
        color = DuckTextMuted,
        modifier = Modifier.padding(start = 6.dp, top = 2.dp)
    )
}
