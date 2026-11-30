package com.duckbuk.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duckbuk.app.R
import com.duckbuk.app.data.UsernameCheckState
import com.duckbuk.app.data.UsernameSanitizer
import com.duckbuk.app.ui.components.BouncyPillButton
import com.duckbuk.app.ui.components.MadeByFooter
import com.duckbuk.app.ui.components.UserAvatar
import com.duckbuk.app.ui.components.UsernameCheckFeedback
import com.duckbuk.app.ui.theme.DuckAccent
import com.duckbuk.app.ui.theme.DuckBg
import com.duckbuk.app.ui.theme.DuckBorder
import com.duckbuk.app.ui.theme.DuckCardHighlight
import com.duckbuk.app.ui.theme.DuckPrimary
import com.duckbuk.app.ui.theme.DuckSurface
import com.duckbuk.app.ui.theme.DuckTextMuted
import com.duckbuk.app.ui.theme.DuckTextPrimary
import com.duckbuk.app.ui.theme.DuckTextSecondary

@Composable
fun OnboardingScreen(
    usernameCheckState: UsernameCheckState,
    isSubmitting: Boolean,
    onUsernameChanged: (String) -> Unit,
    onSubmit: (displayName: String, username: String, photoUri: Uri?) -> Unit
) {
    var displayName by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var selectedPhotoUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri
        }
    }

    val cleanDisplay = displayName.trim()
    val canSubmit = !isSubmitting &&
        cleanDisplay.isNotEmpty() &&
        UsernameSanitizer.isValid(username) &&
        usernameCheckState is UsernameCheckState.Available

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(DuckPrimary.copy(alpha = 0.16f), DuckBg, DuckBg)
                )
            )
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(id = R.string.onboarding_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = DuckTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = DuckSurface,
                    border = BorderStroke(1.5.dp, DuckBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Outer Box is NOT clipped to CircleShape so the camera badge never gets cut off!
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(112.dp)
                                .clickable(enabled = !isSubmitting) {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                                .testTag("onboarding_avatar_picker")
                        ) {
                            UserAvatar(
                                username = displayName.ifBlank { username.ifBlank { "Duck" } },
                                avatarUrl = null,
                                localPreviewUri = selectedPhotoUri,
                                size = 98.dp,
                                borderColor = DuckPrimary
                            )
                            Surface(
                                shape = CircleShape,
                                color = DuckAccent,
                                border = BorderStroke(2.5.dp, DuckSurface),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(2.dp)
                                    .size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddAPhoto,
                                        contentDescription = "Pick photo",
                                        tint = DuckBg,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = DuckCardHighlight,
                                border = BorderStroke(1.dp, DuckBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = !isSubmitting) {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                    .testTag("onboarding_pick_photo_chip")
                            ) {
                                Text(
                                    text = if (selectedPhotoUri == null) "Add Photo" else "Change Photo",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DuckTextPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }

                            if (selectedPhotoUri != null) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = DuckCardHighlight,
                                    border = BorderStroke(1.dp, DuckBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(enabled = !isSubmitting) { selectedPhotoUri = null }
                                        .testTag("onboarding_clear_photo_chip")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear photo",
                                            tint = DuckTextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Clear",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DuckTextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(22.dp))

                        // 1. Display Name (Top — full freedom: spaces, caps, emojis)
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { if (it.length <= 30) displayName = it },
                            enabled = !isSubmitting,
                            singleLine = true,
                            label = { Text("Display Name") },
                            placeholder = { Text("e.g. Ender Duck") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Badge,
                                    contentDescription = null,
                                    tint = DuckAccent
                                )
                            },
                            shape = RoundedCornerShape(18.dp),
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
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_display_name_input")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // 2. Username (Bottom — Instagram style: lowercase, no spaces, a-z 0-9 . _)
                        OutlinedTextField(
                            value = username,
                            onValueChange = { input ->
                                val sanitized = UsernameSanitizer.sanitize(input)
                                if (sanitized != username) {
                                    username = sanitized
                                    onUsernameChanged(sanitized)
                                }
                            },
                            enabled = !isSubmitting,
                            singleLine = true,
                            label = { Text("Username") },
                            placeholder = { Text("ender_duck") },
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
                            shape = RoundedCornerShape(18.dp),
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
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (canSubmit) onSubmit(cleanDisplay, username, selectedPhotoUri)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_username_input")
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        ) {
                            UsernameCheckFeedback(state = usernameCheckState)
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        BouncyPillButton(
                            onClick = { onSubmit(cleanDisplay, username, selectedPhotoUri) },
                            enabled = canSubmit,
                            containerColor = DuckPrimary,
                            contentColor = DuckTextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_submit_button")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = DuckTextPrimary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Creating Profile…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(id = R.string.create_profile_cta))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            MadeByFooter()
        }
    }
}
