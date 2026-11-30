package com.duckbuk.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.duckbuk.app.service.DuckBukNotificationHelper
import com.duckbuk.app.ui.components.DuckBottomPopup
import com.duckbuk.app.ui.screens.LobbyScreen
import com.duckbuk.app.ui.screens.OnboardingScreen
import com.duckbuk.app.ui.screens.SettingsScreen
import com.duckbuk.app.ui.screens.SplashScreen
import com.duckbuk.app.ui.screens.VoiceRoomScreen
import com.duckbuk.app.ui.theme.DuckBg
import com.duckbuk.app.ui.theme.DuckBukTheme
import com.duckbuk.app.ui.viewmodel.AppNavEvent
import com.duckbuk.app.ui.viewmodel.AppViewModel
import com.duckbuk.app.ui.viewmodel.StartupState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

private object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val LOBBY = "lobby"
    const val VOICE_ROOM = "voice_room"
    const val SETTINGS = "settings"
}

class MainActivity : ComponentActivity() {

    private val openNotificationsIntentFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableHighRefreshRate()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        handleNotificationIntent(intent)

        setContent {
            DuckBukTheme {
                DuckBukApp(openNotificationsIntentFlow = openNotificationsIntentFlow)
            }
        }
    }

    private fun enableHighRefreshRate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val bestMode = activeDisplay.supportedModes.maxByOrNull { it.refreshRate } ?: return
            val params = window.attributes
            if (params.preferredDisplayModeId != bestMode.modeId) {
                params.preferredDisplayModeId = bestMode.modeId
                window.attributes = params
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(DuckBukNotificationHelper.EXTRA_OPEN_NOTIFICATIONS, false) == true) {
            intent.removeExtra(DuckBukNotificationHelper.EXTRA_OPEN_NOTIFICATIONS)
            openNotificationsIntentFlow.tryEmit(Unit)
        }
    }
}

@Composable
private fun DuckBukApp(
    openNotificationsIntentFlow: MutableSharedFlow<Unit>,
    viewModel: AppViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceRoomState by viewModel.voiceRoomState.collectAsStateWithLifecycle()

    // Forward notification taps into ViewModel so Lobby opens the Notifications sheet directly
    LaunchedEffect(openNotificationsIntentFlow) {
        openNotificationsIntentFlow.collect {
            viewModel.triggerOpenNotificationsFromIntent()
        }
    }

    // Activity-level screen keep-awake safety whenever an active call/room is live
    DisposableEffect(voiceRoomState.isInRoom) {
        val window = (context as? Activity)?.window
        if (voiceRoomState.isInRoom) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Request POST_NOTIFICATIONS automatically once logged in on Android 13+ so Telegram-style alerts work immediately
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* granted or declined gracefully */ }

    var requestedNotifOnce by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.startupState) {
        if (uiState.startupState == StartupState.Ready &&
            !requestedNotifOnce &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            requestedNotifOnce = true
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onAppResumed()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.onAppPaused()
    }

    var pendingAudioAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val voicePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            pendingAudioAction?.invoke()
        } else {
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar("Microphone permission is needed")
            }
        }
        pendingAudioAction = null
    }

    fun runWithVoicePermissions(action: () -> Unit) {
        val required = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (required.isEmpty()) {
            action()
        } else {
            pendingAudioAction = action
            voicePermissionsLauncher.launch(required.toTypedArray())
        }
    }

    fun safeOpenSettings() {
        if (navController.currentDestination?.route == Routes.SETTINGS) return
        viewModel.resetUsernameCheck()
        navController.navigate(Routes.SETTINGS) {
            launchSingleTop = true
        }
    }

    fun safePopBack() {
        if (navController.previousBackStackEntry != null) {
            navController.popBackStack()
        } else if (navController.currentDestination?.route != Routes.LOBBY) {
            navController.navigate(Routes.LOBBY) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            when (event) {
                AppNavEvent.NavigateToOnboarding -> {
                    if (navController.currentDestination?.route != Routes.ONBOARDING) {
                        navController.navigate(Routes.ONBOARDING) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
                AppNavEvent.NavigateToLobby -> {
                    if (navController.currentDestination?.route != Routes.LOBBY) {
                        navController.navigate(Routes.LOBBY) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
                is AppNavEvent.NavigateToRoom -> {
                    if (navController.currentDestination?.route != Routes.VOICE_ROOM) {
                        navController.navigate(Routes.VOICE_ROOM) {
                            launchSingleTop = true
                        }
                    }
                }
                AppNavEvent.PopBackToLobby -> {
                    if (navController.currentDestination?.route == Routes.VOICE_ROOM) {
                        if (!navController.popBackStack(Routes.LOBBY, inclusive = false)) {
                            navController.navigate(Routes.LOBBY) {
                                popUpTo(0) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }
                }
                is AppNavEvent.ShowMessage -> {
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(event.message)
                    }
                }
            }
        }
    }

    val slideSpecInt = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = 230,
        easing = FastOutSlowInEasing
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DuckBg)
    ) {
        NavHost(
            navController = navController,
            startDestination = Routes.SPLASH,
            // Crisp GPU-composited directional transitions (no full-screen scale overdraw)
            enterTransition = {
                slideInHorizontally(animationSpec = slideSpecInt) { fullWidth -> (fullWidth * 0.25f).toInt() } +
                    fadeIn(animationSpec = tween(180))
            },
            exitTransition = {
                slideOutHorizontally(animationSpec = slideSpecInt) { fullWidth -> -(fullWidth * 0.14f).toInt() } +
                    fadeOut(animationSpec = tween(160))
            },
            popEnterTransition = {
                slideInHorizontally(animationSpec = slideSpecInt) { fullWidth -> -(fullWidth * 0.14f).toInt() } +
                    fadeIn(animationSpec = tween(180))
            },
            popExitTransition = {
                slideOutHorizontally(animationSpec = slideSpecInt) { fullWidth -> (fullWidth * 0.25f).toInt() } +
                    fadeOut(animationSpec = tween(160))
            },
            modifier = Modifier
                .fillMaxSize()
                .background(DuckBg)
        ) {
            composable(
                route = Routes.SPLASH,
                enterTransition = { fadeIn(tween(150)) },
                exitTransition = { fadeOut(tween(220)) + scaleOut(targetScale = 0.94f, animationSpec = tween(220)) }
            ) {
                SplashScreen(
                    startupState = uiState.startupState,
                    onRetry = { viewModel.startBootstrapAndAutoLogin() }
                )
            }

            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    usernameCheckState = uiState.usernameCheck,
                    isSubmitting = uiState.isSubmittingProfile,
                    onUsernameChanged = { draft -> viewModel.onUsernameDraftChanged(draft) },
                    onSubmit = { displayName, username, uri ->
                        viewModel.registerUser(displayName, username, uri)
                    }
                )
            }

            composable(Routes.LOBBY) {
                LobbyScreen(
                    user = uiState.user,
                    avatarRefreshKey = uiState.avatarRefreshKey,
                    presenceStatus = uiState.presenceStatus,
                    savedRooms = uiState.savedRooms,
                    friends = uiState.friends,
                    incomingFriendRequests = uiState.incomingFriendRequests,
                    outgoingFriendRequestIds = uiState.outgoingFriendRequestIds,
                    invites = uiState.invites,
                    notifSearchQuery = uiState.notifSearchQuery,
                    notifSearchResults = uiState.notifSearchResults,
                    isSearchingNotifUsers = uiState.isSearchingNotifUsers,
                    notifSearchExecuted = uiState.notifSearchExecuted,
                    sendingFriendRequestIds = uiState.sendingFriendRequestIds,
                    respondingFriendRequestIds = uiState.respondingFriendRequestIds,
                    respondingInviteIds = uiState.respondingInviteIds,
                    deletingRoomIds = uiState.deletingRoomIds,
                    isRefreshing = uiState.isRefreshing,
                    isCreatingRoom = uiState.isCreatingRoom,
                    isJoiningRoom = uiState.isJoiningRoom,
                    isStartingPrivateCall = uiState.isStartingPrivateCall,
                    showBatteryBanner = uiState.showBatteryBanner,
                    activeVoiceRoom = voiceRoomState,
                    openNotificationsEvents = viewModel.openNotificationsEvents,
                    onRefreshAll = { viewModel.refreshAllData(manual = true) },
                    onCreateRoom = { roomName ->
                        runWithVoicePermissions { viewModel.createAndJoinRoom(roomName) }
                    },
                    onJoinRoomById = { roomId ->
                        runWithVoicePermissions { viewModel.verifyAndJoinRoom(roomId) }
                    },
                    onJoinSavedRoom = { saved ->
                        runWithVoicePermissions { viewModel.verifyAndJoinRoom(saved.roomId, saved.roomName) }
                    },
                    onDeleteSavedRoom = { saved ->
                        viewModel.deleteRoomFromLobby(saved)
                    },
                    onCallFriend = { friend ->
                        runWithVoicePermissions { viewModel.startPrivateCallWithFriend(friend) }
                    },
                    onReturnToActiveRoom = {
                        if (navController.currentDestination?.route != Routes.VOICE_ROOM) {
                            navController.navigate(Routes.VOICE_ROOM) { launchSingleTop = true }
                        }
                    },
                    onOpenSettings = { safeOpenSettings() },
                    onDismissBatteryBanner = { viewModel.dismissBatteryBanner() },
                    onRefreshNotifications = { viewModel.refreshNotificationsSheet() },
                    onNotifSearchQueryChanged = { q -> viewModel.onNotifSearchQueryChanged(q) },
                    onExecuteNotifSearch = { viewModel.executeNotifUserSearch() },
                    onSendFriendRequest = { target -> viewModel.sendFriendRequest(target) },
                    onRespondFriendRequest = { req, accept -> viewModel.respondFriendRequest(req, accept) },
                    onRespondInvite = { invite, accept ->
                        if (accept) {
                            runWithVoicePermissions { viewModel.respondToInvite(invite, true) }
                        } else {
                            viewModel.respondToInvite(invite, false)
                        }
                    },
                    onCallBackExpiredInvite = { invite ->
                        runWithVoicePermissions { viewModel.callBackFromExpiredInvite(invite) }
                    }
                )
            }

            composable(Routes.VOICE_ROOM) {
                VoiceRoomScreen(
                    roomState = voiceRoomState,
                    avatarRefreshKey = uiState.avatarRefreshKey,
                    friends = uiState.friends,
                    eglBaseContext = viewModel.eglBaseContext,
                    searchQuery = uiState.searchQuery,
                    searchResults = uiState.searchResults,
                    isSearchingUsers = uiState.isSearchingUsers,
                    roomSearchExecuted = uiState.roomSearchExecuted,
                    invitedUserIds = uiState.invitedUserIds,
                    isClosingRoom = uiState.isClosingRoom,
                    onNavigateBack = { safePopBack() },
                    onToggleMute = { viewModel.toggleMute() },
                    onToggleSpeaker = { viewModel.toggleSpeaker() },
                    onStartScreenShare = { intent -> viewModel.startScreenShare(intent) },
                    onToggleCameraShare = { viewModel.toggleCameraShare() },
                    onSwitchCamera = { viewModel.switchCamera() },
                    onStopLocalVideo = { viewModel.stopLocalVideo() },
                    onSearchFriendsChanged = { query -> viewModel.onSearchFriendsQueryChanged(query) },
                    onExecuteRoomSearch = { viewModel.executeRoomUserSearch() },
                    onInviteDevice = { deviceId, displayName ->
                        viewModel.inviteDeviceToCurrentRoom(deviceId, displayName)
                    },
                    onLeaveRoom = { viewModel.leaveCurrentRoom() },
                    onCloseRoomAsOwner = { viewModel.closeCurrentRoomAsOwner() },
                    onShowMessage = { msg ->
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    user = uiState.user,
                    deviceId = uiState.deviceId,
                    avatarRefreshKey = uiState.avatarRefreshKey,
                    dynamicIslandEnabled = uiState.dynamicIslandEnabled,
                    usernameCheckState = uiState.usernameCheck,
                    isSubmitting = uiState.isSubmittingProfile,
                    isDeletingAccount = uiState.isDeletingAccount,
                    onNavigateBack = {
                        viewModel.resetUsernameCheck()
                        safePopBack()
                    },
                    onToggleDynamicIsland = { enabled -> viewModel.setDynamicIslandEnabled(enabled) },
                    onPickPhoto = { uri -> viewModel.updateProfilePhoto(uri) },
                    onRemovePhoto = { viewModel.removeProfilePhoto() },
                    onUsernameDraftChanged = { draft ->
                        viewModel.onUsernameDraftChanged(draft, uiState.user?.username)
                    },
                    onSaveProfileNames = { displayName, newUsername ->
                        viewModel.saveProfileNames(displayName, newUsername)
                    },
                    onDeleteAccount = { viewModel.deleteAccount() },
                    onCopyMessage = { msg ->
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                )
            }
        }

        // Sleek floating bottom pill popup
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 84.dp)
        ) { data ->
            DuckBottomPopup(message = data.visuals.message)
        }
    }
}
