package com.duckbuk.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duckbuk.app.R
import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.ui.components.BouncyPillButton
import com.duckbuk.app.ui.components.MadeByFooter
import com.duckbuk.app.ui.theme.DuckAccent
import com.duckbuk.app.ui.theme.DuckBg
import com.duckbuk.app.ui.theme.DuckBorder
import com.duckbuk.app.ui.theme.DuckError
import com.duckbuk.app.ui.theme.DuckPrimary
import com.duckbuk.app.ui.theme.DuckSurface
import com.duckbuk.app.ui.theme.DuckTextPrimary
import com.duckbuk.app.ui.theme.DuckTextSecondary
import com.duckbuk.app.ui.viewmodel.StartupState

@Composable
fun SplashScreen(
    startupState: StartupState,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(DuckPrimary.copy(alpha = 0.2f), DuckBg),
                    radius = 950f
                )
            )
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .statusBarsPadding()
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Steady, crisp circular mascot (no up/down wobble)
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .border(3.dp, DuckPrimary.copy(alpha = 0.75f), CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_duckbuk_mascot_1795787211715),
                    contentDescription = "DuckBuk Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = DuckTextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            when (startupState) {
                is StartupState.Loading, StartupState.Ready, StartupState.NeedsOnboarding -> {
                    Text(
                        text = stringResource(id = R.string.splash_connecting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DuckTextSecondary
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    CircularProgressIndicator(
                        color = DuckAccent,
                        trackColor = DuckSurface,
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(32.dp)
                    )
                }

                is StartupState.UpdateRequired -> {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = DuckSurface,
                        border = BorderStroke(2.dp, DuckAccent.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = "Update required",
                                tint = DuckAccent,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(id = R.string.update_required_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = DuckTextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = startupState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DuckTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "v${AppConfig.APP_VERSION}",
                                style = MaterialTheme.typography.labelSmall,
                                color = DuckAccent
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            BouncyPillButton(
                                onClick = onRetry,
                                containerColor = DuckAccent,
                                contentColor = DuckBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(text = stringResource(id = R.string.update_required_retry))
                            }
                        }
                    }
                }

                is StartupState.ConnectionError -> {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = DuckSurface,
                        border = BorderStroke(2.dp, DuckBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiOff,
                                contentDescription = "Connection error",
                                tint = DuckError,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(id = R.string.connection_error_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = DuckTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = startupState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = DuckTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            BouncyPillButton(
                                onClick = onRetry,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("connection_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(text = stringResource(id = R.string.connection_error_retry))
                            }
                        }
                    }
                }
            }
        }

        MadeByFooter(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        )
    }
}
