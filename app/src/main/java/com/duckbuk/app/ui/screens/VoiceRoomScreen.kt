package com.duckbuk.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.duckbuk.app.R
import com.duckbuk.app.data.ActiveVideoStream
import com.duckbuk.app.data.FriendUser
import com.duckbuk.app.data.RoomPeer
import com.duckbuk.app.data.SearchUser
import com.duckbuk.app.network.RoomWsState
import com.duckbuk.app.service.VoiceRoomState
import com.duckbuk.app.ui.components.BouncyCircleButton
import com.duckbuk.app.ui.components.BouncyPillButton
import com.duckbuk.app.ui.components.UserAvatar
import com.duckbuk.app.ui.components.WebRtcVideoView
import com.duckbuk.app.ui.theme.DuckAccent
import com.duckbuk.app.ui.theme.DuckBg
import com.duckbuk.app.ui.theme.DuckBorder
import com.duckbuk.app.ui.theme.DuckCardHighlight
import com.duckbuk.app.ui.theme.DuckError
import com.duckbuk.app.ui.theme.DuckPrimary
import com.duckbuk.app.ui.theme.DuckSuccess
import com.duckbuk.app.ui.theme.DuckSuccessGlow
import com.duckbuk.app.ui.theme.DuckSurface
import com.duckbuk.app.ui.theme.DuckTextMuted
import com.duckbuk.app.ui.theme.DuckTextPrimary
import com.duckbuk.app.ui.theme.DuckTextSecondary
import com.duckbuk.app.ui.theme.DuckWarning
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRoomScreen(
    roomState: VoiceRoomState,
    avatarRefreshKey: Long,
    friends: List<FriendUser>,
    eglBaseContext: EglBase.Context,
    searchQuery: String,
    searchResults: List<SearchUser>,
    isSearchingUsers: Boolean,
    roomSearchExecuted: Boolean,
    invitedUserIds: Set<String>,
    isClosingRoom: Boolean,
    onNavigateBack: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onStartScreenShare: (Intent) -> Unit,
    onToggleCameraShare: () -> Unit,
    onSwitchCamera: () -> Unit,
    onStopLocalVideo: () -> Unit,
    onSearchFriendsChanged: (String) -> Unit,
    onExecuteRoomSearch: () -> Unit,
    onInviteDevice: (deviceId: String, displayName: String) -> Unit,
    onLeaveRoom: () -> Unit,
    onCloseRoomAsOwner: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val currentView = LocalView.current
    var expandedStreamPeerId by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showInviteSheet by remember { mutableStateOf(false) }
    var showMoreOptionsSheet by remember { mutableStateOf(false) }
    var showCloseDialog by remember { mutableStateOf(false) }

    // Prevent the screen from ever turning off automatically while in a voice/video call
    DisposableEffect(currentView, context) {
        val activityWindow = (context as? Activity)?.window
        currentView.keepScreenOn = true
        activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            currentView.keepScreenOn = false
            activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val activeStreams = roomState.activeVideoStreams
    val expandedStream = remember(activeStreams, expandedStreamPeerId) {
        expandedStreamPeerId?.let { id -> activeStreams.firstOrNull { it.peerId == id } }
    }

    LaunchedEffect(activeStreams, expandedStreamPeerId) {
        if (expandedStreamPeerId != null && activeStreams.none { it.peerId == expandedStreamPeerId }) {
            expandedStreamPeerId = null
            isFullscreen = false
        }
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            onStartScreenShare(result.data!!)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleCameraShare()
        } else {
            onShowMessage("Camera permission is needed")
        }
    }

    fun requestCameraToggle() {
        if (roomState.isLocalCameraSharing) {
            onStopLocalVideo()
        } else if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            onToggleCameraShare()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestScreenShareToggle() {
        if (roomState.isLocalScreenSharing) {
            onStopLocalVideo()
        } else {
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    // Use the clean 1-on-1 Private Call layout (Screenshot 2) when it's a private call with <= 2 people
    val usePrivateOneOnOneLayout = roomState.isPrivateCall && roomState.peers.size <= 2

    if (usePrivateOneOnOneLayout) {
        PrivateOneOnOneCallView(
            roomState = roomState,
            avatarRefreshKey = avatarRefreshKey,
            eglBaseContext = eglBaseContext,
            onNavigateBack = onNavigateBack,
            onToggleCamera = { requestCameraToggle() },
            onSwitchCamera = onSwitchCamera,
            onToggleMute = onToggleMute,
            onEndCall = onLeaveRoom,
            onOpenAddPerson = { showInviteSheet = true },
            onOpenMoreOptions = { showMoreOptionsSheet = true }
        )
    } else {
        // Group Room (or 3-person Private Call): single card per participant, video plays right inside their own card!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DuckBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Clean Top Header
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
                            .size(46.dp)
                            .testTag("room_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Minimize",
                            tint = DuckTextPrimary
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (roomState.isPrivateCall) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Private call",
                                    tint = DuckSuccess,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = roomState.roomName.ifBlank { "Voice Room" },
                                style = MaterialTheme.typography.titleLarge,
                                color = DuckTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val (wsColor, wsLabel) = when (roomState.wsState) {
                                RoomWsState.CONNECTED -> DuckSuccess to "${roomState.peers.size} connected"
                                RoomWsState.CONNECTING -> DuckAccent to "Connecting…"
                                RoomWsState.RECONNECTING -> DuckWarning to "Reconnecting…"
                                RoomWsState.DISCONNECTED -> DuckTextMuted to "Disconnected"
                            }
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(wsColor)
                            )
                            Text(
                                text = wsLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = DuckTextSecondary
                            )
                        }
                    }

                    // Only show copyable Room ID for public rooms (never expose invite-only Private Call ID!)
                    if (!roomState.isPrivateCall) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = DuckSurface,
                            border = BorderStroke(1.dp, DuckBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Room ID", roomState.roomId))
                                    onShowMessage("Room ID copied")
                                }
                                .testTag("room_copy_id_chip")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Room ID",
                                    tint = DuckAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = roomState.roomId.take(8),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DuckTextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Expanded Top Stage (only appears when user taps a participant's live video card!)
                AnimatedVisibility(
                    visible = expandedStream != null && !isFullscreen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    expandedStream?.let { stream ->
                        ExpandedStreamStage(
                            stream = stream,
                            avatarRefreshKey = avatarRefreshKey,
                            eglBaseContext = eglBaseContext,
                            onCollapse = { expandedStreamPeerId = null },
                            onEnterFullscreen = { isFullscreen = true },
                            onSwitchCamera = onSwitchCamera,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Single Unified Grid: EVERY participant appears ONCE.
                // If they are sharing video/screen, their live video renders directly inside their own card!
                val visibleGridPeers = remember(roomState.peers, expandedStream?.peerId) {
                    if (expandedStream != null) {
                        roomState.peers.filterNot { it.deviceId == expandedStream.peerId }
                    } else {
                        roomState.peers
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 112.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = visibleGridPeers,
                        key = { it.deviceId }
                    ) { peer ->
                        val isSelf = peer.deviceId == roomState.myDeviceId
                        val isStreaming = roomState.isPeerStreaming(peer.deviceId)
                        val track = roomState.videoTrackForPeer(peer.deviceId)
                        val isLocalCam = isSelf && roomState.isLocalCameraSharing

                        UnifiedParticipantCard(
                            peer = peer,
                            avatarRefreshKey = avatarRefreshKey,
                            isSelf = isSelf,
                            isOwner = peer.deviceId == roomState.ownerId,
                            isStreaming = isStreaming,
                            videoTrack = track,
                            isLocalCamera = isLocalCam,
                            eglBaseContext = eglBaseContext,
                            onExpandVideo = {
                                if (isStreaming) expandedStreamPeerId = peer.deviceId
                            }
                        )
                    }
                }
            }

            // Clean Floating Bottom Control Pill
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = Color(0xEC12151E),
                border = BorderStroke(1.5.dp, DuckBorder),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BouncyCircleButton(
                        icon = if (roomState.isLocalCameraSharing) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = "Camera",
                        onClick = { requestCameraToggle() },
                        size = 46.dp,
                        containerColor = if (roomState.isLocalCameraSharing) DuckSuccess else DuckCardHighlight,
                        contentColor = DuckTextPrimary,
                        borderColor = if (roomState.isLocalCameraSharing) DuckSuccessGlow else DuckBorder,
                        modifier = Modifier.testTag("room_camera_button")
                    )

                    BouncyCircleButton(
                        icon = if (roomState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Mic",
                        onClick = onToggleMute,
                        size = 46.dp,
                        containerColor = if (roomState.isMuted) DuckError else DuckCardHighlight,
                        contentColor = DuckTextPrimary,
                        borderColor = if (roomState.isMuted) DuckError else DuckBorder,
                        modifier = Modifier.testTag("room_mute_button")
                    )

                    BouncyCircleButton(
                        icon = Icons.Rounded.CallEnd,
                        contentDescription = "Leave",
                        onClick = onLeaveRoom,
                        size = 54.dp,
                        iconSize = 24.dp,
                        containerColor = DuckError,
                        contentColor = DuckTextPrimary,
                        borderColor = DuckError,
                        modifier = Modifier.testTag("room_leave_button")
                    )

                    BouncyCircleButton(
                        icon = Icons.Rounded.PersonAdd,
                        contentDescription = "Invite",
                        onClick = { showInviteSheet = true },
                        size = 46.dp,
                        containerColor = DuckCardHighlight,
                        contentColor = DuckTextPrimary,
                        borderColor = DuckBorder,
                        modifier = Modifier.testTag("room_add_friend_button")
                    )

                    BouncyCircleButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "More options",
                        onClick = { showMoreOptionsSheet = true },
                        size = 46.dp,
                        containerColor = if (roomState.isLocalScreenSharing) DuckPrimary else DuckCardHighlight,
                        contentColor = DuckTextPrimary,
                        borderColor = if (roomState.isLocalScreenSharing) DuckAccent else DuckBorder,
                        modifier = Modifier.testTag("room_more_button")
                    )
                }
            }
        }
    }

    // TRUE Full-Screen Immersive Video Dialog (Zero black bars around camera notch & navigation bar!)
    if (isFullscreen && expandedStream != null) {
        ImmersiveFullscreenVideoDialog(
            stream = expandedStream,
            avatarRefreshKey = avatarRefreshKey,
            eglBaseContext = eglBaseContext,
            onSwitchCamera = onSwitchCamera,
            onDismiss = { isFullscreen = false }
        )
    }

    // Compact More Options Bottom Sheet (Speaker, Screen Share, Flip Camera, Owner Delete Room)
    if (showMoreOptionsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMoreOptionsSheet = false },
            sheetState = sheetState,
            containerColor = DuckSurface,
            contentColor = DuckTextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MoreOptionRow(
                    icon = if (roomState.isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.Hearing,
                    label = if (roomState.isSpeakerOn) "Speaker On (Switch to Earpiece)" else "Earpiece (Switch to Speaker)",
                    tint = if (roomState.isSpeakerOn) DuckAccent else DuckTextPrimary,
                    onClick = {
                        onToggleSpeaker()
                        showMoreOptionsSheet = false
                    },
                    testTag = "room_speaker_button"
                )

                MoreOptionRow(
                    icon = if (roomState.isLocalScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                    label = if (roomState.isLocalScreenSharing) "Stop Screen Share" else "Share Screen",
                    tint = if (roomState.isLocalScreenSharing) DuckError else DuckPrimary,
                    onClick = {
                        showMoreOptionsSheet = false
                        requestScreenShareToggle()
                    },
                    testTag = "room_screen_share_button"
                )

                if (roomState.isLocalCameraSharing) {
                    MoreOptionRow(
                        icon = Icons.Rounded.Cameraswitch,
                        label = "Flip Camera",
                        tint = DuckTextPrimary,
                        onClick = {
                            onSwitchCamera()
                            showMoreOptionsSheet = false
                        },
                        testTag = "room_flip_camera_button"
                    )
                }

                if (roomState.isOwner && !roomState.isPrivateCall) {
                    MoreOptionRow(
                        icon = Icons.Rounded.DeleteForever,
                        label = "Delete Room Permanently",
                        tint = DuckError,
                        onClick = {
                            showMoreOptionsSheet = false
                            showCloseDialog = true
                        },
                        testTag = "room_close_owner_button"
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    // Upgraded '+' Invite Sheet: Saved Friends on TOP, Exact Username Search BELOW!
    if (showInviteSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showInviteSheet = false },
            sheetState = sheetState,
            containerColor = DuckSurface,
            contentColor = DuckTextPrimary
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "invite_sheet_header") {
                    Text(
                        text = if (roomState.isPrivateCall) "Add to Private Call" else stringResource(id = R.string.room_add_friend),
                        style = MaterialTheme.typography.headlineSmall,
                        color = DuckTextPrimary
                    )
                }

                // TOP SECTION: Saved Friends (1-tap invite!)
                if (friends.isNotEmpty()) {
                    item(key = "invite_friends_label") {
                        Text(
                            text = "Friends",
                            style = MaterialTheme.typography.titleSmall,
                            color = DuckAccent,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    items(items = friends, key = { "friend_inv_${it.deviceId}" }) { friend ->
                        val alreadyInvited = invitedUserIds.contains(friend.deviceId)
                        val alreadyInRoom = roomState.peers.any { it.deviceId == friend.deviceId }
                        InvitePersonRow(
                            displayName = friend.effectiveDisplayName,
                            username = friend.username,
                            avatarUrl = friend.avatarUrl,
                            avatarRefreshKey = avatarRefreshKey,
                            isOnline = friend.isOnline,
                            alreadyInvited = alreadyInvited,
                            alreadyInRoom = alreadyInRoom,
                            onInvite = { onInviteDevice(friend.deviceId, friend.effectiveDisplayName) },
                            testTag = "invite_friend_${friend.deviceId}"
                        )
                    }
                }

                // BOTTOM SECTION: Exact Username Search
                item(key = "invite_search_label") {
                    Text(
                        text = "Search by Username",
                        style = MaterialTheme.typography.titleSmall,
                        color = DuckTextSecondary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                item(key = "invite_search_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchFriendsChanged,
                            singleLine = true,
                            placeholder = { Text("Exact @username") },
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DuckPrimary,
                                unfocusedBorderColor = DuckBorder,
                                focusedContainerColor = DuckCardHighlight,
                                unfocusedContainerColor = DuckCardHighlight,
                                focusedTextColor = DuckTextPrimary,
                                unfocusedTextColor = DuckTextPrimary,
                                unfocusedPlaceholderColor = DuckTextMuted
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onExecuteRoomSearch() }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("invite_search_input")
                        )

                        BouncyCircleButton(
                            icon = Icons.Rounded.Search,
                            contentDescription = "Search",
                            onClick = onExecuteRoomSearch,
                            enabled = !isSearchingUsers && searchQuery.trim().length >= 3,
                            size = 52.dp,
                            containerColor = DuckPrimary,
                            contentColor = DuckTextPrimary,
                            borderColor = DuckPrimary,
                            modifier = Modifier.testTag("invite_search_button")
                        )
                    }
                }

                if (isSearchingUsers) {
                    item(key = "invite_searching") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = DuckPrimary, modifier = Modifier.size(26.dp))
                        }
                    }
                } else if (searchResults.isNotEmpty()) {
                    items(items = searchResults, key = { "search_inv_${it.deviceId}" }) { target ->
                        val alreadyInvited = invitedUserIds.contains(target.deviceId)
                        val alreadyInRoom = roomState.peers.any { it.deviceId == target.deviceId }
                        InvitePersonRow(
                            displayName = target.effectiveDisplayName,
                            username = target.username,
                            avatarUrl = target.avatarUrl,
                            avatarRefreshKey = avatarRefreshKey,
                            isOnline = target.isOnline,
                            alreadyInvited = alreadyInvited,
                            alreadyInRoom = alreadyInRoom,
                            onInvite = { onInviteDevice(target.deviceId, target.effectiveDisplayName) },
                            testTag = "invite_user_${target.deviceId}"
                        )
                    }
                } else if (roomSearchExecuted && searchQuery.isNotBlank()) {
                    item(key = "invite_search_empty") {
                        Text(
                            text = "No exact player found for \"$searchQuery\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = DuckTextSecondary
                        )
                    }
                }

                item(key = "invite_bottom_pad") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    // Owner Delete Room Confirmation Dialog
    if (showCloseDialog) {
        AlertDialog(
            onDismissRequest = { showCloseDialog = false },
            containerColor = DuckSurface,
            titleContentColor = DuckTextPrimary,
            textContentColor = DuckTextSecondary,
            title = { Text(stringResource(id = R.string.room_close_confirm_title)) },
            text = { Text(stringResource(id = R.string.room_close_confirm_body)) },
            confirmButton = {
                BouncyPillButton(
                    onClick = {
                        showCloseDialog = false
                        onCloseRoomAsOwner()
                    },
                    containerColor = DuckError,
                    contentColor = DuckTextPrimary,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("confirm_close_room_button")
                ) {
                    Text(stringResource(id = R.string.room_close))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloseDialog = false }) {
                    Text("Cancel", color = DuckTextSecondary)
                }
            }
        )
    }
}

/**
 * Clean 1-on-1 Personal Call Screen matching the user's reference mockup:
 * - Full-screen edge-to-edge remote video (or centered avatar stage when video is off)
 * - Floating top-right Picture-in-Picture card for self video/avatar
 * - Sleek floating dark pill bar at bottom: [Camera] [Mic] [Red End Call] [Add Person] [More]
 */
@Composable
private fun PrivateOneOnOneCallView(
    roomState: VoiceRoomState,
    avatarRefreshKey: Long,
    eglBaseContext: EglBase.Context,
    onNavigateBack: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    onOpenAddPerson: () -> Unit,
    onOpenMoreOptions: () -> Unit
) {
    val selfPeer = remember(roomState.peers, roomState.myDeviceId) {
        roomState.peers.firstOrNull { it.deviceId == roomState.myDeviceId }
    }
    val remotePeer = remember(roomState.peers, roomState.myDeviceId) {
        roomState.peers.firstOrNull { it.deviceId != roomState.myDeviceId }
    }
    val remoteVideoTrack = remotePeer?.let { roomState.videoTrackForPeer(it.deviceId) }
    val remoteName = remotePeer?.effectiveDisplayName ?: roomState.privatePeerName.ifBlank { roomState.roomName }
    val remoteAvatar = remotePeer?.avatarUrl ?: roomState.privatePeerAvatar

    var showControls by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (remoteVideoTrack != null) showControls = !showControls
            }
    ) {
        // FULL-SCREEN EDGE-TO-EDGE REMOTE STAGE (fills behind camera notch & nav bar!)
        if (remoteVideoTrack != null) {
            WebRtcVideoView(
                videoTrack = remoteVideoTrack,
                eglBaseContext = eglBaseContext,
                scaleFill = true,
                mirror = false,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF132A24),
                                DuckBg,
                                Color(0xFF0A0C12)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    UserAvatar(
                        username = remoteName,
                        avatarUrl = remoteAvatar,
                        size = 124.dp,
                        isSpeaking = remotePeer?.isSpeaking == true,
                        borderColor = if (remotePeer?.isSpeaking == true) DuckSuccess else DuckPrimary,
                        avatarRefreshKey = avatarRefreshKey
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = remoteName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = DuckTextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val statusLabel = when {
                        remotePeer == null -> "Ringing…"
                        remotePeer.isSpeaking -> "Speaking"
                        remotePeer.muted -> "Muted"
                        else -> "Connected"
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (remotePeer?.isSpeaking == true) DuckSuccess else DuckTextSecondary
                    )
                }
            }
        }

        // Top-Left Minimize & Private Badge
        AnimatedVisibility(
            visible = showControls || remoteVideoTrack == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x9912151E)
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("room_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Minimize",
                            tint = DuckTextPrimary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0x9912151E)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = DuckSuccess,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = remoteName,
                            style = MaterialTheme.typography.labelMedium,
                            color = DuckTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Top-Right Floating Self Picture-in-Picture Card (matches Screenshot 2!)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0E1016),
            border = BorderStroke(
                width = if (selfPeer?.isSpeaking == true) 2.5.dp else 1.5.dp,
                color = if (selfPeer?.isSpeaking == true) DuckSuccess else Color.White.copy(alpha = 0.2f)
            ),
            shadowElevation = 10.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 14.dp)
                .width(108.dp)
                .height(162.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable {
                    if (roomState.isLocalCameraSharing) onSwitchCamera()
                }
                .testTag("private_call_self_pip")
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (roomState.localVideoTrack != null) {
                    WebRtcVideoView(
                        videoTrack = roomState.localVideoTrack,
                        eglBaseContext = eglBaseContext,
                        zOrderMediaOverlay = true,
                        mirror = roomState.isLocalCameraSharing,
                        scaleFill = true,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        UserAvatar(
                            username = selfPeer?.effectiveDisplayName ?: "You",
                            avatarUrl = selfPeer?.avatarUrl,
                            size = 54.dp,
                            isSpeaking = selfPeer?.isSpeaking == true,
                            borderColor = DuckPrimary,
                            avatarRefreshKey = avatarRefreshKey
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "You",
                            style = MaterialTheme.typography.labelSmall,
                            color = DuckTextSecondary
                        )
                    }
                }
            }
        }

        // Floating Dark Pill Dock at Bottom (exact 5-button layout of Screenshot 2!)
        AnimatedVisibility(
            visible = showControls || remoteVideoTrack == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xEB101218),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Camera
                    BouncyCircleButton(
                        icon = if (roomState.isLocalCameraSharing) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = "Camera",
                        onClick = onToggleCamera,
                        size = 48.dp,
                        containerColor = if (roomState.isLocalCameraSharing) DuckSuccess else Color(0xFF2B2E38),
                        contentColor = Color.White,
                        borderWidth = 0.dp,
                        modifier = Modifier.testTag("room_camera_button")
                    )

                    // 2. Mic
                    BouncyCircleButton(
                        icon = if (roomState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Mic",
                        onClick = onToggleMute,
                        size = 48.dp,
                        containerColor = if (roomState.isMuted) Color.White else Color(0xFF2B2E38),
                        contentColor = if (roomState.isMuted) Color.Black else Color.White,
                        borderWidth = 0.dp,
                        modifier = Modifier.testTag("room_mute_button")
                    )

                    // 3. Big Red End Call Center Button
                    BouncyCircleButton(
                        icon = Icons.Rounded.CallEnd,
                        contentDescription = "End Call",
                        onClick = onEndCall,
                        size = 60.dp,
                        iconSize = 26.dp,
                        containerColor = DuckError,
                        contentColor = Color.White,
                        borderWidth = 0.dp,
                        modifier = Modifier.testTag("room_leave_button")
                    )

                    // 4. Add 3rd Person (+)
                    BouncyCircleButton(
                        icon = Icons.Rounded.PersonAdd,
                        contentDescription = "Add person",
                        onClick = onOpenAddPerson,
                        size = 48.dp,
                        containerColor = Color(0xFF2B2E38),
                        contentColor = Color.White,
                        borderWidth = 0.dp,
                        modifier = Modifier.testTag("room_add_friend_button")
                    )

                    // 5. More (...)
                    BouncyCircleButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "More options",
                        onClick = onOpenMoreOptions,
                        size = 48.dp,
                        containerColor = if (roomState.isLocalScreenSharing) DuckPrimary else Color(0xFF2B2E38),
                        contentColor = Color.White,
                        borderWidth = 0.dp,
                        modifier = Modifier.testTag("room_more_button")
                    )
                }
            }
        }
    }
}

/**
 * Single unified participant card for Group Rooms:
 * - Shows live video directly inside the user's card when they share camera or screen (no duplicate card!)
 * - Tapping a streaming card expands it to the top stage cleanly
 */
@Composable
private fun UnifiedParticipantCard(
    peer: RoomPeer,
    avatarRefreshKey: Long,
    isSelf: Boolean,
    isOwner: Boolean,
    isStreaming: Boolean,
    videoTrack: VideoTrack?,
    isLocalCamera: Boolean,
    eglBaseContext: EglBase.Context,
    onExpandVideo: () -> Unit
) {
    val activeSpeaking = peer.isSpeaking && !peer.muted
    val cardBorder = when {
        activeSpeaking -> DuckSuccess
        isStreaming -> DuckPrimary
        isSelf -> DuckPrimary.copy(alpha = 0.65f)
        else -> DuckBorder
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isStreaming) Color.Black else DuckSurface,
        border = BorderStroke(if (activeSpeaking) 2.5.dp else 1.5.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.86f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = isStreaming, onClick = onExpandVideo)
            .testTag("member_card_${peer.deviceId}")
    ) {
        if (isStreaming) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (videoTrack != null) {
                    WebRtcVideoView(
                        videoTrack = videoTrack,
                        eglBaseContext = eglBaseContext,
                        mirror = isLocalCamera,
                        scaleFill = true,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = DuckPrimary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Subtle bottom name + mic overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isSelf) "${peer.effectiveDisplayName} (You)" else peer.effectiveDisplayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    if (peer.muted) {
                        Icon(
                            imageVector = Icons.Rounded.MicOff,
                            contentDescription = "Muted",
                            tint = DuckError,
                            modifier = Modifier.size(15.dp)
                        )
                    } else if (activeSpeaking) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Speaking",
                            tint = DuckSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                if (peer.muted || activeSpeaking) {
                    Surface(
                        shape = CircleShape,
                        color = if (peer.muted) DuckError else DuckSuccess,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (peer.muted) Icons.Rounded.MicOff else Icons.Rounded.GraphicEq,
                                contentDescription = if (peer.muted) "Muted" else "Speaking",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    UserAvatar(
                        username = peer.effectiveDisplayName,
                        avatarUrl = peer.avatarUrl,
                        size = 66.dp,
                        isSpeaking = activeSpeaking,
                        isOwner = isOwner,
                        borderColor = if (isSelf) DuckPrimary else DuckBorder,
                        avatarRefreshKey = avatarRefreshKey
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isSelf) "${peer.effectiveDisplayName} (You)" else peer.effectiveDisplayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = DuckTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Expanded top stage inside Group Room (clean — no HD/quality labels or clutter!)
 */
@Composable
private fun ExpandedStreamStage(
    stream: ActiveVideoStream,
    avatarRefreshKey: Long,
    eglBaseContext: EglBase.Context,
    onCollapse: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Black,
        border = BorderStroke(1.5.dp, DuckPrimary),
        modifier = modifier
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onEnterFullscreen)
            .testTag("screen_share_stage_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .background(Color.Black)
        ) {
            if (stream.videoTrack != null) {
                WebRtcVideoView(
                    videoTrack = stream.videoTrack,
                    eglBaseContext = eglBaseContext,
                    mirror = stream.isLocal && stream.isCamera,
                    scaleFill = true,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(
                    color = DuckAccent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                        )
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0x9912151E)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        UserAvatar(
                            username = stream.effectiveDisplayName,
                            avatarUrl = stream.avatarUrl,
                            size = 24.dp,
                            borderColor = DuckPrimary,
                            avatarRefreshKey = avatarRefreshKey
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stream.effectiveDisplayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (stream.isLocal && stream.isCamera) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0x9912151E)
                        ) {
                            IconButton(
                                onClick = onSwitchCamera,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cameraswitch,
                                    contentDescription = "Flip camera",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0x9912151E)
                    ) {
                        IconButton(
                            onClick = onEnterFullscreen,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("stage_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = "Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0x9912151E)
                    ) {
                        IconButton(
                            onClick = onCollapse,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("stage_collapse_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloseFullscreen,
                                contentDescription = "Collapse",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * True Immersive Full-Screen Video Dialog:
 * - Extends behind camera notch (LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
 * - Hides status & navigation bars completely (zero black bars top/bottom!)
 * - Clean tap-to-toggle minimal Exit button (no cluttered controls)
 */
@Composable
private fun ImmersiveFullscreenVideoDialog(
    stream: ActiveVideoStream,
    avatarRefreshKey: Long,
    eglBaseContext: EglBase.Context,
    onSwitchCamera: () -> Unit,
    onDismiss: () -> Unit
) {
    var showOverlay by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            view.keepScreenOn = true
            if (window != null) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.setDecorFitsSystemWindows(window, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val params = window.attributes
                    params.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = params
                }
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val controller = WindowInsetsControllerCompat(window, window.decorView)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                view.keepScreenOn = false
                val w = (view.parent as? DialogWindowProvider)?.window
                if (w != null) {
                    w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    WindowInsetsControllerCompat(w, w.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showOverlay = !showOverlay }
        ) {
            WebRtcVideoView(
                videoTrack = stream.videoTrack,
                eglBaseContext = eglBaseContext,
                zOrderMediaOverlay = true,
                mirror = stream.isLocal && stream.isCamera,
                scaleFill = true,
                modifier = Modifier.fillMaxSize()
            )

            AnimatedVisibility(
                visible = showOverlay,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0x9912151E)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            UserAvatar(
                                username = stream.effectiveDisplayName,
                                avatarUrl = stream.avatarUrl,
                                size = 26.dp,
                                borderColor = DuckPrimary,
                                avatarRefreshKey = avatarRefreshKey
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stream.effectiveDisplayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (stream.isLocal && stream.isCamera) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0x9912151E)
                            ) {
                                IconButton(
                                    onClick = onSwitchCamera,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cameraswitch,
                                        contentDescription = "Flip camera",
                                        tint = Color.White
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color(0x9912151E)
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(46.dp)
                                    .testTag("fullscreen_exit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FullscreenExit,
                                    contentDescription = "Exit fullscreen",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InvitePersonRow(
    displayName: String,
    username: String,
    avatarUrl: String?,
    avatarRefreshKey: Long,
    isOnline: Boolean,
    alreadyInvited: Boolean,
    alreadyInRoom: Boolean,
    onInvite: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DuckCardHighlight,
        border = BorderStroke(1.dp, DuckBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                UserAvatar(
                    username = displayName,
                    avatarUrl = avatarUrl,
                    size = 40.dp,
                    avatarRefreshKey = avatarRefreshKey
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(1.dp)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(DuckCardHighlight)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(if (isOnline) DuckSuccess else DuckTextMuted)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = DuckTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "@$username",
                    style = MaterialTheme.typography.labelSmall,
                    color = DuckTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BouncyPillButton(
                onClick = onInvite,
                enabled = !alreadyInvited && !alreadyInRoom,
                containerColor = if (alreadyInvited || alreadyInRoom) DuckSurface else DuckPrimary,
                contentColor = DuckTextPrimary,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.testTag(testTag)
            ) {
                when {
                    alreadyInvited -> {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sent")
                    }
                    alreadyInRoom -> Text("Joined")
                    else -> Text("Invite")
                }
            }
        }
    }
}

@Composable
private fun MoreOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DuckCardHighlight,
        border = BorderStroke(1.dp, DuckBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = tint
            )
        }
    }
}
