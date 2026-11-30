package com.duckbuk.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duckbuk.app.R
import com.duckbuk.app.data.FriendRequest
import com.duckbuk.app.data.FriendUser
import com.duckbuk.app.data.PresenceStatus
import com.duckbuk.app.data.RoomInvite
import com.duckbuk.app.data.SavedRoom
import com.duckbuk.app.data.SearchUser
import com.duckbuk.app.data.UserProfile
import com.duckbuk.app.service.VoiceRoomState
import com.duckbuk.app.ui.components.BouncyCard
import com.duckbuk.app.ui.components.BouncyCircleButton
import com.duckbuk.app.ui.components.BouncyPillButton
import com.duckbuk.app.ui.components.MadeByFooter
import com.duckbuk.app.ui.components.UserAvatar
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
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LobbyScreen(
    user: UserProfile?,
    avatarRefreshKey: Long,
    presenceStatus: PresenceStatus,
    savedRooms: List<SavedRoom>,
    friends: List<FriendUser>,
    incomingFriendRequests: List<FriendRequest>,
    outgoingFriendRequestIds: Set<String>,
    invites: List<RoomInvite>,
    notifSearchQuery: String,
    notifSearchResults: List<SearchUser>,
    isSearchingNotifUsers: Boolean,
    notifSearchExecuted: Boolean,
    sendingFriendRequestIds: Set<String>,
    respondingFriendRequestIds: Set<String>,
    respondingInviteIds: Set<String>,
    deletingRoomIds: Set<String>,
    isRefreshing: Boolean,
    isCreatingRoom: Boolean,
    isJoiningRoom: Boolean,
    isStartingPrivateCall: Boolean,
    showBatteryBanner: Boolean,
    activeVoiceRoom: VoiceRoomState,
    openNotificationsEvents: SharedFlow<Unit>,
    onRefreshAll: () -> Unit,
    onCreateRoom: (String) -> Unit,
    onJoinRoomById: (String) -> Unit,
    onJoinSavedRoom: (SavedRoom) -> Unit,
    onDeleteSavedRoom: (SavedRoom) -> Unit,
    onCallFriend: (FriendUser) -> Unit,
    onReturnToActiveRoom: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissBatteryBanner: () -> Unit,
    onRefreshNotifications: () -> Unit,
    onNotifSearchQueryChanged: (String) -> Unit,
    onExecuteNotifSearch: () -> Unit,
    onSendFriendRequest: (SearchUser) -> Unit,
    onRespondFriendRequest: (FriendRequest, Boolean) -> Unit,
    onRespondInvite: (RoomInvite, Boolean) -> Unit,
    onCallBackExpiredInvite: (RoomInvite) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 }) // 0 = Rooms, 1 = Friends
    var roomActionTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Create, 1 = Join by ID
    var roomNameInput by rememberSaveable { mutableStateOf("") }
    var joinRoomIdInput by rememberSaveable { mutableStateOf("") }
    var showNotificationsSheet by remember { mutableStateOf(false) }
    var roomPendingDelete by remember { mutableStateOf<SavedRoom?>(null) }

    val myDeviceId = user?.deviceId.orEmpty()
    val canCreateRoom = !isCreatingRoom && roomNameInput.trim().isNotEmpty()
    val totalNotifCount = invites.size + incomingFriendRequests.size
    val onlineFriendsCount = remember(friends) { friends.count { it.isOnline } }

    val presenceDotColor = when (presenceStatus) {
        PresenceStatus.ONLINE -> DuckSuccess
        PresenceStatus.RECONNECTING -> DuckAccent
        PresenceStatus.OFFLINE -> DuckTextMuted
    }

    // Open Notifications & Invites sheet automatically when user taps a system push notification
    LaunchedEffect(openNotificationsEvents) {
        openNotificationsEvents.collect {
            onRefreshNotifications()
            showNotificationsSheet = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(DuckBgElevated, DuckBg, DuckBg)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // Crisp Minimal Top Header Bar (zero ugly live banner clutter)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(end = 8.dp)
                        .testTag("lobby_profile_header")
                ) {
                    Box {
                        UserAvatar(
                            username = user?.effectiveDisplayName ?: "Duck",
                            avatarUrl = user?.avatarUrl,
                            size = 44.dp,
                            borderColor = DuckBorder,
                            avatarRefreshKey = avatarRefreshKey
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(DuckBgElevated)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(presenceDotColor)
                        )
                    }
                    Spacer(modifier = Modifier.width(11.dp))
                    Column {
                        Text(
                            text = user?.effectiveDisplayName ?: "Player",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = DuckTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!user?.username.isNullOrBlank()) {
                            Text(
                                text = "@${user?.username}",
                                style = MaterialTheme.typography.labelSmall,
                                color = DuckTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Compact non-intrusive Live return pill only when minimized in an active call
                    if (activeVoiceRoom.isInRoom) {
                        Surface(
                            onClick = onReturnToActiveRoom,
                            shape = RoundedCornerShape(999.dp),
                            color = DuckSuccess.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, DuckSuccess.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("lobby_return_to_call_card")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Return to live call",
                                    tint = DuckSuccess,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Live",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = DuckSuccess
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = DuckSurface,
                        border = BorderStroke(1.dp, DuckBorder)
                    ) {
                        IconButton(
                            onClick = {
                                onRefreshNotifications()
                                showNotificationsSheet = true
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("lobby_invites_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (totalNotifCount > 0) {
                                        Badge(
                                            containerColor = DuckError,
                                            contentColor = DuckTextPrimary
                                        ) {
                                            Text(
                                                text = if (totalNotifCount > 9) "9+" else totalNotifCount.toString(),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Notifications,
                                    contentDescription = "Notifications & Find Friends",
                                    tint = if (totalNotifCount > 0) DuckAccent else DuckTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = DuckSurface,
                        border = BorderStroke(1.dp, DuckBorder)
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("lobby_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = DuckTextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Zero-recomposition GPU-accelerated HorizontalPager (offset read strictly in Draw phase)
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                val pageModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                        val absOffset = pageOffset.absoluteValue.coerceIn(0f, 1f)
                        val scale = 1f - (0.04f * absOffset)
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - (0.25f * absOffset)
                    }

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefreshAll,
                    modifier = pageModifier
                ) {
                    if (page == 0) {
                        // ==================== ROOMS TAB ====================
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 112.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (showBatteryBanner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                item(key = "battery_banner") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = DuckSurface,
                                        border = BorderStroke(1.dp, DuckAccent.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.BatteryChargingFull,
                                                contentDescription = null,
                                                tint = DuckAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = stringResource(id = R.string.lobby_battery_title),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = DuckTextPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            BouncyPillButton(
                                                onClick = {
                                                    runCatching {
                                                        val intent = Intent(
                                                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                        context.startActivity(intent)
                                                    }
                                                },
                                                containerColor = DuckAccent,
                                                contentColor = DuckBg,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.testTag("lobby_battery_enable_button")
                                            ) {
                                                Text(stringResource(id = R.string.lobby_battery_cta))
                                            }
                                            IconButton(
                                                onClick = onDismissBatteryBanner,
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .testTag("lobby_battery_dismiss_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Dismiss",
                                                    tint = DuckTextMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Unified Sleek Quick Room Action Card (Create Room | Join by ID)
                            item(key = "quick_room_action_card") {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = DuckSurface,
                                    border = BorderStroke(1.dp, DuckBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        // Segmented Mode Switcher
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = DuckBg,
                                            border = BorderStroke(1.dp, DuckBorder.copy(alpha = 0.6f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                QuickActionSegment(
                                                    label = "Create Room",
                                                    selected = roomActionTab == 0,
                                                    onClick = { roomActionTab = 0 },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("lobby_mode_create_tab")
                                                )
                                                QuickActionSegment(
                                                    label = "Join by ID",
                                                    selected = roomActionTab == 1,
                                                    onClick = { roomActionTab = 1 },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("lobby_mode_join_tab")
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(12.dp))

                                        AnimatedContent(
                                            targetState = roomActionTab,
                                            transitionSpec = {
                                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                            },
                                            label = "room_action_content"
                                        ) { tab ->
                                            if (tab == 0) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    OutlinedTextField(
                                                        value = roomNameInput,
                                                        onValueChange = { if (it.length <= 36) roomNameInput = it },
                                                        singleLine = true,
                                                        enabled = !isCreatingRoom,
                                                        placeholder = {
                                                            Text(
                                                                text = stringResource(id = R.string.lobby_room_name_hint),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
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
                                                            unfocusedPlaceholderColor = DuckTextMuted
                                                        ),
                                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                                        keyboardActions = KeyboardActions(
                                                            onDone = {
                                                                if (canCreateRoom) {
                                                                    onCreateRoom(roomNameInput.trim())
                                                                    roomNameInput = ""
                                                                }
                                                            }
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("lobby_create_room_input")
                                                    )

                                                    BouncyPillButton(
                                                        onClick = {
                                                            if (canCreateRoom) {
                                                                onCreateRoom(roomNameInput.trim())
                                                                roomNameInput = ""
                                                            }
                                                        },
                                                        enabled = canCreateRoom,
                                                        containerColor = DuckPrimary,
                                                        contentColor = DuckTextPrimary,
                                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                                        modifier = Modifier.testTag("lobby_create_room_button")
                                                    ) {
                                                        if (isCreatingRoom) {
                                                            CircularProgressIndicator(
                                                                color = DuckTextPrimary,
                                                                strokeWidth = 2.dp,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        } else {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Add,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text("Create")
                                                        }
                                                    }
                                                }
                                            } else {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    OutlinedTextField(
                                                        value = joinRoomIdInput,
                                                        onValueChange = { joinRoomIdInput = it },
                                                        singleLine = true,
                                                        enabled = !isJoiningRoom,
                                                        placeholder = {
                                                            Text(
                                                                text = stringResource(id = R.string.lobby_room_id_hint),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Key,
                                                                contentDescription = null,
                                                                tint = DuckAccent,
                                                                modifier = Modifier.size(18.dp)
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
                                                            unfocusedPlaceholderColor = DuckTextMuted
                                                        ),
                                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                                        keyboardActions = KeyboardActions(
                                                            onGo = {
                                                                if (joinRoomIdInput.isNotBlank() && !isJoiningRoom) {
                                                                    onJoinRoomById(joinRoomIdInput.trim())
                                                                    joinRoomIdInput = ""
                                                                }
                                                            }
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("lobby_join_room_input")
                                                    )

                                                    BouncyPillButton(
                                                        onClick = {
                                                            onJoinRoomById(joinRoomIdInput.trim())
                                                            joinRoomIdInput = ""
                                                        },
                                                        enabled = joinRoomIdInput.isNotBlank() && !isJoiningRoom,
                                                        containerColor = DuckAccent,
                                                        contentColor = DuckBg,
                                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                                                        modifier = Modifier.testTag("lobby_join_room_button")
                                                    ) {
                                                        if (isJoiningRoom) {
                                                            CircularProgressIndicator(
                                                                color = DuckBg,
                                                                strokeWidth = 2.dp,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        } else {
                                                            Text("Join")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "saved_rooms_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.lobby_saved_rooms).uppercase(),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            letterSpacing = 1.1.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = DuckTextMuted
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = DuckSurface,
                                        border = BorderStroke(1.dp, DuckBorder)
                                    ) {
                                        Text(
                                            text = "${savedRooms.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DuckTextSecondary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            if (savedRooms.isEmpty()) {
                                item(key = "empty_rooms") {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = DuckSurface.copy(alpha = 0.6f),
                                        border = BorderStroke(1.dp, DuckBorder.copy(alpha = 0.7f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 28.dp, horizontal = 20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = DuckCardHighlight,
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Headphones,
                                                        contentDescription = null,
                                                        tint = DuckTextMuted,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "No rooms yet",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = DuckTextSecondary
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "Create one above or join with a Room ID",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = DuckTextMuted
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(items = savedRooms, key = { it.roomId }) { room ->
                                    val isDeleting = deletingRoomIds.contains(room.roomId)
                                    val isOwned = room.isOwnedBy(myDeviceId)
                                    val isClosed = room.isClosed

                                    BouncyCard(
                                        onClick = {
                                            if (!isClosed && !isJoiningRoom && !isDeleting) {
                                                onJoinSavedRoom(room)
                                            }
                                        },
                                        containerColor = if (isClosed) DuckSurface.copy(alpha = 0.55f) else DuckSurface,
                                        borderColor = if (isClosed) DuckError.copy(alpha = 0.35f) else DuckBorder,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("saved_room_${room.roomId}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 13.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(13.dp),
                                                color = when {
                                                    isClosed -> DuckError.copy(alpha = 0.14f)
                                                    isOwned -> DuckPrimary.copy(alpha = 0.14f)
                                                    else -> DuckSuccess.copy(alpha = 0.14f)
                                                },
                                                modifier = Modifier.size(42.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Headphones,
                                                        contentDescription = null,
                                                        tint = if (isClosed) DuckError else if (isOwned) DuckPrimary else DuckSuccess,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = room.roomName.ifBlank { "Voice Room" },
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            textDecoration = if (isClosed) TextDecoration.LineThrough else TextDecoration.None
                                                        ),
                                                        color = if (isClosed) DuckTextMuted else DuckTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )

                                                    when {
                                                        isClosed -> {
                                                            Surface(
                                                                shape = RoundedCornerShape(999.dp),
                                                                color = DuckError.copy(alpha = 0.18f)
                                                            ) {
                                                                Text(
                                                                    text = "Closed",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                                    color = DuckError,
                                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                        !isOwned -> {
                                                            Surface(
                                                                shape = RoundedCornerShape(999.dp),
                                                                color = DuckSuccess.copy(alpha = 0.15f)
                                                            ) {
                                                                Text(
                                                                    text = "Joined Room",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                                    color = DuckSuccess,
                                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = if (isClosed) "Closed by host • Tap trash to delete" else room.roomId,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = DuckTextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            if (isOwned || isClosed) {
                                                IconButton(
                                                    onClick = {
                                                        if (isClosed && !isOwned) {
                                                            // Instantly and permanently delete closed joined room
                                                            onDeleteSavedRoom(room)
                                                        } else {
                                                            roomPendingDelete = room
                                                        }
                                                    },
                                                    enabled = !isDeleting,
                                                    modifier = Modifier
                                                        .size(42.dp)
                                                        .testTag("delete_saved_room_${room.roomId}")
                                                ) {
                                                    if (isDeleting) {
                                                        CircularProgressIndicator(
                                                            color = DuckError,
                                                            strokeWidth = 2.dp,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = if (isClosed) "Remove ${room.roomName}" else "Delete ${room.roomName}",
                                                            tint = DuckError.copy(alpha = 0.85f),
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            if (!isClosed) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = (if (isOwned) DuckPrimary else DuckSuccess).copy(alpha = 0.16f),
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                            contentDescription = "Join ${room.roomName}",
                                                            tint = if (isOwned) DuckPrimary else DuckSuccess,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "rooms_footer") {
                                Spacer(modifier = Modifier.height(6.dp))
                                MadeByFooter()
                            }
                        }
                    } else {
                        // ==================== FRIENDS TAB ====================
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 112.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "friends_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp, start = 4.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "Friends",
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = DuckTextPrimary
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(if (onlineFriendsCount > 0) DuckSuccess else DuckTextMuted)
                                            )
                                            Text(
                                                text = "$onlineFriendsCount online • ${friends.size} total",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DuckTextMuted
                                            )
                                        }
                                    }
                                    BouncyPillButton(
                                        onClick = {
                                            onRefreshNotifications()
                                            showNotificationsSheet = true
                                        },
                                        containerColor = DuckSurface,
                                        contentColor = DuckAccent,
                                        borderColor = DuckBorder,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("friends_add_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PersonAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add")
                                    }
                                }
                            }

                            if (friends.isEmpty()) {
                                item(key = "empty_friends") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = DuckSurface.copy(alpha = 0.65f),
                                        border = BorderStroke(1.dp, DuckBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(28.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = DuckCardHighlight,
                                                modifier = Modifier.size(54.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.People,
                                                        contentDescription = null,
                                                        tint = DuckPrimary,
                                                        modifier = Modifier.size(26.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(12.dp))
                                            Text(
                                                text = "No friends yet",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = DuckTextPrimary
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Search by exact @username to start private calls",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = DuckTextMuted
                                            )
                                            Spacer(modifier = Modifier.height(16.dp))
                                            BouncyPillButton(
                                                onClick = {
                                                    onRefreshNotifications()
                                                    showNotificationsSheet = true
                                                },
                                                containerColor = DuckPrimary,
                                                contentColor = DuckTextPrimary,
                                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Search,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Find Friends")
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(items = friends, key = { it.deviceId }) { friend ->
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = DuckSurface,
                                        border = BorderStroke(1.dp, DuckBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("friend_card_${friend.deviceId}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box {
                                                UserAvatar(
                                                    username = friend.effectiveDisplayName,
                                                    avatarUrl = friend.avatarUrl,
                                                    size = 44.dp,
                                                    borderColor = if (friend.isOnline) DuckSuccess else DuckBorder,
                                                    avatarRefreshKey = avatarRefreshKey
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .size(13.dp)
                                                        .clip(CircleShape)
                                                        .background(DuckSurface)
                                                        .padding(2.dp)
                                                        .clip(CircleShape)
                                                        .background(if (friend.isOnline) DuckSuccess else DuckTextMuted)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = friend.effectiveDisplayName,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = DuckTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "@${friend.username}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = DuckTextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            BouncyCircleButton(
                                                icon = Icons.Rounded.Call,
                                                contentDescription = "Call ${friend.effectiveDisplayName}",
                                                onClick = { onCallFriend(friend) },
                                                enabled = !isStartingPrivateCall,
                                                size = 44.dp,
                                                iconSize = 20.dp,
                                                containerColor = DuckSuccess,
                                                contentColor = DuckTextPrimary,
                                                borderColor = DuckSuccess,
                                                modifier = Modifier.testTag("call_friend_${friend.deviceId}")
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "friends_footer") {
                                Spacer(modifier = Modifier.height(6.dp))
                                MadeByFooter()
                            }
                        }
                    }
                }
            }
        }

        // Sleek Sliding-Pill Bottom Navigation Bar (offset read strictly inside Layout phase = 0 recompositions!)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = DuckSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, DuckBorder),
            shadowElevation = 10.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .height(54.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
            ) {
                val tabWidthPx = constraints.maxWidth / 2f
                val tabWidthDp = maxWidth / 2

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = DuckPrimary,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .offset {
                            val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                            IntOffset((progress * tabWidthPx).roundToInt(), 0)
                        }
                        .width(tabWidthDp)
                        .fillMaxHeight()
                ) {}

                Row(modifier = Modifier.fillMaxSize()) {
                    LobbySlidingNavItem(
                        label = "Rooms",
                        icon = Icons.Rounded.Headphones,
                        selected = pagerState.currentPage == 0,
                        badgeCount = 0,
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = 0,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("nav_rooms_tab")
                    )
                    LobbySlidingNavItem(
                        label = "Friends",
                        icon = Icons.Rounded.People,
                        selected = pagerState.currentPage == 1,
                        badgeCount = friends.size,
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = 1,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("nav_friends_tab")
                    )
                }
            }
        }
    }

    // Confirm Direct Delete Owned Room Dialog
    roomPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { roomPendingDelete = null },
            containerColor = DuckSurface,
            titleContentColor = DuckTextPrimary,
            textContentColor = DuckTextSecondary,
            title = { Text(stringResource(id = R.string.lobby_delete_room_title)) },
            text = { Text("Delete \"${target.roomName}\" for everyone?") },
            confirmButton = {
                BouncyPillButton(
                    onClick = {
                        roomPendingDelete = null
                        onDeleteSavedRoom(target)
                    },
                    containerColor = DuckError,
                    contentColor = DuckTextPrimary,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("confirm_delete_saved_room_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { roomPendingDelete = null }) {
                    Text("Cancel", color = DuckTextSecondary)
                }
            }
        )
    }

    // Notifications + Exact User Search + Friend Requests + Invites Sheet
    if (showNotificationsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNotificationsSheet = false },
            sheetState = sheetState,
            containerColor = DuckSurface,
            contentColor = DuckTextPrimary
        ) {
            val friendIds = remember(friends) { friends.map { it.deviceId }.toSet() }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "notif_title") {
                    Text(
                        text = "Notifications & Friends",
                        style = MaterialTheme.typography.headlineSmall,
                        color = DuckTextPrimary
                    )
                }

                // Exact Username Search Bar + Search Button
                item(key = "notif_search_bar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = notifSearchQuery,
                            onValueChange = onNotifSearchQueryChanged,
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
                            keyboardActions = KeyboardActions(onSearch = { onExecuteNotifSearch() }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("notif_search_input")
                        )

                        BouncyCircleButton(
                            icon = Icons.Rounded.Search,
                            contentDescription = "Search player",
                            onClick = onExecuteNotifSearch,
                            enabled = !isSearchingNotifUsers && notifSearchQuery.trim().length >= 3,
                            size = 52.dp,
                            containerColor = DuckPrimary,
                            contentColor = DuckTextPrimary,
                            borderColor = DuckPrimary,
                            modifier = Modifier.testTag("notif_search_button")
                        )
                    }
                }

                if (isSearchingNotifUsers) {
                    item(key = "notif_searching") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = DuckPrimary, modifier = Modifier.size(26.dp))
                        }
                    }
                } else if (notifSearchResults.isNotEmpty()) {
                    items(items = notifSearchResults, key = { "search_${it.deviceId}" }) { target ->
                        val isAlreadyFriend = friendIds.contains(target.deviceId)
                        val isPending = outgoingFriendRequestIds.contains(target.deviceId)
                        val isSending = sendingFriendRequestIds.contains(target.deviceId)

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
                                UserAvatar(
                                    username = target.effectiveDisplayName,
                                    avatarUrl = target.avatarUrl,
                                    size = 42.dp,
                                    borderColor = if (target.isOnline) DuckSuccess else DuckBorder,
                                    avatarRefreshKey = avatarRefreshKey
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = target.effectiveDisplayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = DuckTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "@${target.username}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DuckTextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                BouncyPillButton(
                                    onClick = { onSendFriendRequest(target) },
                                    enabled = !isAlreadyFriend && !isPending && !isSending,
                                    containerColor = when {
                                        isAlreadyFriend -> DuckSuccess.copy(alpha = 0.2f)
                                        isPending -> DuckSurface
                                        else -> DuckPrimary
                                    },
                                    contentColor = if (isAlreadyFriend) DuckSuccess else DuckTextPrimary,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("add_friend_${target.deviceId}")
                                ) {
                                    if (isSending) {
                                        CircularProgressIndicator(
                                            color = DuckTextPrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    } else if (isAlreadyFriend) {
                                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Friends")
                                    } else if (isPending) {
                                        Text("Sent")
                                    } else {
                                        Icon(Icons.Rounded.PersonAdd, null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add")
                                    }
                                }
                            }
                        }
                    }
                } else if (notifSearchExecuted && notifSearchQuery.trim().length >= 3) {
                    item(key = "notif_search_empty") {
                        Text(
                            text = "No player found with \"${notifSearchQuery.trim()}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = DuckTextMuted,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }

                // Incoming Friend Requests
                if (incomingFriendRequests.isNotEmpty()) {
                    item(key = "friend_requests_header") {
                        Text(
                            text = "Friend Requests (${incomingFriendRequests.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = DuckAccent,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(items = incomingFriendRequests, key = { "freq_${it.requestId}" }) { req ->
                        val isBusy = respondingFriendRequestIds.contains(req.requestId)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = DuckCardHighlight,
                            border = BorderStroke(1.dp, DuckPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatar(
                                        username = req.effectiveFromDisplayName,
                                        avatarUrl = req.fromAvatarUrl,
                                        size = 42.dp,
                                        borderColor = DuckAccent,
                                        avatarRefreshKey = avatarRefreshKey
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = req.effectiveFromDisplayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = DuckTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "@${req.fromUsername} • Friend request",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DuckTextSecondary
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BouncyPillButton(
                                        onClick = { onRespondFriendRequest(req, true) },
                                        enabled = !isBusy,
                                        containerColor = DuckSuccess,
                                        contentColor = DuckTextPrimary,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("accept_freq_${req.requestId}")
                                    ) {
                                        Text("Accept")
                                    }
                                    BouncyPillButton(
                                        onClick = { onRespondFriendRequest(req, false) },
                                        enabled = !isBusy,
                                        containerColor = DuckSurface,
                                        contentColor = DuckTextSecondary,
                                        borderColor = DuckBorder,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("decline_freq_${req.requestId}")
                                    ) {
                                        Text("Decline")
                                    }
                                }
                            }
                        }
                    }
                }

                // Incoming Private Call & Room Invites
                if (invites.isNotEmpty()) {
                    item(key = "invites_header") {
                        Text(
                            text = "Calls & Room Invites (${invites.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = DuckTextPrimary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(items = invites, key = { "inv_${it.inviteId}" }) { invite ->
                        val isBusy = respondingInviteIds.contains(invite.inviteId)
                        val isPrivate = invite.isPrivateCall
                        val isExpired = invite.isExpired
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = DuckCardHighlight,
                            border = BorderStroke(
                                1.5.dp,
                                when {
                                    isExpired -> DuckError.copy(alpha = 0.55f)
                                    isPrivate -> DuckSuccess.copy(alpha = 0.6f)
                                    else -> DuckBorder
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatar(
                                        username = invite.effectiveFromDisplayName,
                                        avatarUrl = invite.fromAvatarUrl,
                                        size = 42.dp,
                                        borderColor = when {
                                            isExpired -> DuckError
                                            isPrivate -> DuckSuccess
                                            else -> DuckPrimary
                                        },
                                        avatarRefreshKey = avatarRefreshKey
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = invite.effectiveFromDisplayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = DuckTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = when {
                                                    isExpired -> DuckError.copy(alpha = 0.22f)
                                                    isPrivate -> DuckSuccess.copy(alpha = 0.2f)
                                                    else -> DuckPrimary.copy(alpha = 0.2f)
                                                }
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                ) {
                                                    if (isPrivate && !isExpired) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Lock,
                                                            contentDescription = null,
                                                            tint = DuckSuccess,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                    }
                                                    Text(
                                                        text = when {
                                                            isExpired -> "Expired"
                                                            isPrivate -> "Private Call"
                                                            else -> "Room"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = when {
                                                            isExpired -> DuckError
                                                            isPrivate -> DuckSuccess
                                                            else -> DuckPrimary
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = when {
                                                isExpired -> "Missed call • Caller left"
                                                isPrivate -> "Direct private call"
                                                else -> invite.roomName
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DuckTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (isExpired && isPrivate) {
                                        BouncyPillButton(
                                            onClick = {
                                                showNotificationsSheet = false
                                                onCallBackExpiredInvite(invite)
                                            },
                                            enabled = !isStartingPrivateCall,
                                            containerColor = DuckPrimary,
                                            contentColor = DuckTextPrimary,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("callback_invite_${invite.inviteId}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Call,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Call Back")
                                        }
                                    } else {
                                        BouncyPillButton(
                                            onClick = {
                                                showNotificationsSheet = false
                                                onRespondInvite(invite, true)
                                            },
                                            enabled = !isBusy && !isExpired,
                                            containerColor = DuckSuccess,
                                            contentColor = DuckTextPrimary,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("accept_invite_${invite.inviteId}")
                                        ) {
                                            Text(if (isPrivate) "Join Call" else "Join Room")
                                        }
                                    }
                                    BouncyPillButton(
                                        onClick = { onRespondInvite(invite, false) },
                                        enabled = !isBusy,
                                        containerColor = DuckSurface,
                                        contentColor = DuckTextSecondary,
                                        borderColor = DuckBorder,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("decline_invite_${invite.inviteId}")
                                    ) {
                                        Text(if (isExpired) "Dismiss" else "Decline")
                                    }
                                }
                            }
                        }
                    }
                }

                if (incomingFriendRequests.isEmpty() && invites.isEmpty() && notifSearchResults.isEmpty() && !isSearchingNotifUsers) {
                    item(key = "notif_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No notifications yet",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DuckTextMuted
                            )
                        }
                    }
                }

                item(key = "notif_bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun QuickActionSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) DuckCardHighlight else Color.Transparent,
        label = "segment_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) DuckTextPrimary else DuckTextMuted,
        label = "segment_text"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = if (selected) BorderStroke(1.dp, DuckBorder) else null,
        modifier = modifier.height(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LobbySlidingNavItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) DuckTextPrimary else DuckTextSecondary,
        label = "nav_item_color"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = contentColor
        )
        if (badgeCount > 0 && !selected) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = CircleShape,
                color = DuckCardHighlight
            ) {
                Text(
                    text = badgeCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = DuckAccent,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}
