package com.duckbuk.app.ui.components

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.duckbuk.app.R
import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.PresenceStatus
import com.duckbuk.app.data.UsernameCheckState
import com.duckbuk.app.ui.theme.DuckAccent
import com.duckbuk.app.ui.theme.DuckBg
import com.duckbuk.app.ui.theme.DuckBorder
import com.duckbuk.app.ui.theme.DuckCardHighlight
import com.duckbuk.app.ui.theme.DuckError
import com.duckbuk.app.ui.theme.DuckPrimary
import com.duckbuk.app.ui.theme.DuckSuccess
import com.duckbuk.app.ui.theme.DuckSurface
import com.duckbuk.app.ui.theme.DuckTextMuted
import com.duckbuk.app.ui.theme.DuckTextPrimary
import com.duckbuk.app.ui.theme.DuckTextSecondary
import com.duckbuk.app.ui.theme.DuckWarning
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun BouncyPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = DuckPrimary,
    contentColor: Color = DuckTextPrimary,
    borderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "bouncy_pill_scale"
    )

    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.42f),
            disabledContentColor = contentColor.copy(alpha = 0.55f)
        ),
        border = borderColor?.let { BorderStroke(1.5.dp, it) },
        contentPadding = contentPadding,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minHeight = 48.dp),
        content = content
    )
}

@Composable
fun BouncyCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
    iconSize: Dp = 22.dp,
    containerColor: Color = DuckCardHighlight,
    contentColor: Color = DuckTextPrimary,
    borderColor: Color = DuckBorder,
    borderWidth: Dp = 1.dp,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "bouncy_circle_scale"
    )

    val resolvedBg = if (enabled) containerColor else containerColor.copy(alpha = 0.45f)

    Surface(
        shape = CircleShape,
        color = resolvedBg,
        border = if (borderWidth > 0.dp) BorderStroke(borderWidth, borderColor) else null,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(size)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = true),
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun BouncyCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = DuckSurface,
    borderColor: Color = DuckBorder,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "bouncy_card_scale"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = true),
                onClick = onClick
            )
    ) {
        content()
    }
}

/**
 * Hardware-accelerated circular avatar with async Coil decoding & zero main-thread JPEG stall.
 */
@Composable
fun UserAvatar(
    username: String,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    localPreviewUri: Uri? = null,
    size: Dp = 48.dp,
    isSpeaking: Boolean = false,
    isOwner: Boolean = false,
    borderColor: Color = DuckBorder,
    avatarRefreshKey: Long = 0L
) {
    val context = LocalContext.current
    val imageModel: Any = remember(localPreviewUri, avatarUrl, avatarRefreshKey) {
        if (localPreviewUri != null) {
            localPreviewUri
        } else {
            val base = AppConfig.resolveAvatarUrl(avatarUrl)
            if (base != null && avatarRefreshKey > 0L) {
                val sep = if (base.contains("?")) "&" else "?"
                "${base}${sep}t=$avatarRefreshKey"
            } else {
                base ?: R.drawable.img_default_avatar_1795835782577
            }
        }
    }

    val imageRequest = remember(context, imageModel) {
        ImageRequest.Builder(context)
            .data(imageModel)
            .size(192)
            .allowHardware(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .placeholder(R.drawable.img_default_avatar_1795835782577)
            .error(R.drawable.img_default_avatar_1795835782577)
            .crossfade(false)
            .build()
    }

    val ringScale by animateFloatAsState(
        targetValue = if (isSpeaking) 1.06f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "speaking_ring_scale"
    )
    val activeBorder = if (isSpeaking) DuckSuccess else borderColor

    Box(
        modifier = modifier.size(size + 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = ringScale
                    scaleY = ringScale
                }
                .size(size + if (isSpeaking) 5.dp else 0.dp)
                .clip(CircleShape)
                .background(if (isSpeaking) DuckSuccess.copy(alpha = 0.24f) else Color.Transparent)
                .border(
                    width = if (isSpeaking) 2.5.dp else 1.5.dp,
                    color = activeBorder,
                    shape = CircleShape
                )
                .padding(if (isSpeaking) 2.dp else 0.dp),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = "$username avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(DuckCardHighlight)
            )
        }

        if (isOwner) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(DuckBg)
                    .border(1.5.dp, DuckAccent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = "Host",
                    tint = DuckAccent,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/**
 * Clean floating bottom pill popup (replaces cluttered inline banners & harsh toasts).
 */
@Composable
fun DuckBottomPopup(
    message: String,
    modifier: Modifier = Modifier
) {
    val isError = remember(message) {
        val m = message.lowercase()
        m.contains("not exist") || m.contains("failed") || m.contains("error") ||
            m.contains("denied") || m.contains("couldn't") || m.contains("could not") ||
            m.contains("closed") || m.contains("invalid")
    }
    val accent = if (isError) DuckError else DuckAccent

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = DuckCardHighlight.copy(alpha = 0.96f),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 10.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = if (isError) Icons.Rounded.WarningAmber else Icons.Rounded.Info,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = DuckTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PresencePill(
    status: PresenceStatus,
    modifier: Modifier = Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = when (status) {
            PresenceStatus.ONLINE -> DuckSuccess
            PresenceStatus.RECONNECTING -> DuckWarning
            PresenceStatus.OFFLINE -> DuckTextMuted
        },
        label = "presence_dot_color"
    )
    val label = when (status) {
        PresenceStatus.ONLINE -> "Online"
        PresenceStatus.RECONNECTING -> "Syncing"
        PresenceStatus.OFFLINE -> "Offline"
    }

    val pulseTransition = rememberInfiniteTransition(label = "presence_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (status == PresenceStatus.OFFLINE) dotColor
                    else dotColor.copy(alpha = pulseAlpha)
                )
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = DuckTextSecondary
        )
    }
}

@Composable
fun UsernameCheckFeedback(
    state: UsernameCheckState,
    modifier: Modifier = Modifier
) {
    when (state) {
        UsernameCheckState.Idle -> Unit
        UsernameCheckState.Checking -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = modifier
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = DuckPrimary
                )
                Text(
                    text = "Checking…",
                    style = MaterialTheme.typography.bodySmall,
                    color = DuckTextSecondary
                )
            }
        }
        UsernameCheckState.Available -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = modifier
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Available",
                    tint = DuckSuccess,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Username available",
                    style = MaterialTheme.typography.bodySmall,
                    color = DuckSuccess
                )
            }
        }
        is UsernameCheckState.Unavailable -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = modifier
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = "Unavailable",
                    tint = DuckError,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = state.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = DuckError
                )
            }
        }
        is UsernameCheckState.ServerError -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = modifier
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = "Error",
                    tint = DuckWarning,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = state.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = DuckWarning
                )
            }
        }
    }
}

@Composable
fun MadeByFooter(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(id = R.string.made_by_credit),
        style = MaterialTheme.typography.labelSmall,
        color = DuckTextSecondary.copy(alpha = 0.4f),
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    )
}

@Composable
fun WebRtcVideoView(
    videoTrack: VideoTrack?,
    eglBaseContext: EglBase.Context,
    modifier: Modifier = Modifier,
    zOrderMediaOverlay: Boolean = false,
    mirror: Boolean = false,
    scaleFill: Boolean = false
) {
    val context = LocalContext.current
    val renderer = remember(context) {
        SurfaceViewRenderer(context).apply {
            init(eglBaseContext, null)
            setScalingType(
                if (scaleFill) RendererCommon.ScalingType.SCALE_ASPECT_FILL
                else RendererCommon.ScalingType.SCALE_ASPECT_FIT
            )
            setEnableHardwareScaler(true)
            setMirror(mirror)
            setZOrderMediaOverlay(zOrderMediaOverlay)
        }
    }

    DisposableEffect(renderer, videoTrack) {
        if (videoTrack != null) {
            runCatching { videoTrack.addSink(renderer) }
        }
        onDispose {
            if (videoTrack != null) {
                runCatching { videoTrack.removeSink(renderer) }
            }
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.release() }
        }
    }

    AndroidView(
        factory = { renderer },
        update = { view ->
            view.setZOrderMediaOverlay(zOrderMediaOverlay)
            view.setMirror(mirror)
            view.setScalingType(
                if (scaleFill) RendererCommon.ScalingType.SCALE_ASPECT_FILL
                else RendererCommon.ScalingType.SCALE_ASPECT_FIT
            )
        },
        modifier = modifier
    )
}
