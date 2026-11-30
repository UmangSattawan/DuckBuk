package com.duckbuk.app.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.duckbuk.app.DuckBukApplication
import com.duckbuk.app.data.ApiResult
import com.duckbuk.app.data.FriendRequest
import com.duckbuk.app.data.FriendUser
import com.duckbuk.app.data.ImageUtils
import com.duckbuk.app.data.PresenceStatus
import com.duckbuk.app.data.RoomInvite
import com.duckbuk.app.data.SavedRoom
import com.duckbuk.app.data.SearchUser
import com.duckbuk.app.data.UserProfile
import com.duckbuk.app.data.UsernameCheckState
import com.duckbuk.app.data.UsernameSanitizer
import com.duckbuk.app.service.AppForegroundTracker
import com.duckbuk.app.service.DuckBukNotificationHelper
import com.duckbuk.app.service.NotificationSyncJobService
import com.duckbuk.app.service.VoiceCallService
import com.duckbuk.app.service.VoiceRoomOneShotEvent
import com.duckbuk.app.service.VoiceRoomState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.EglBase

sealed interface StartupState {
    data object Loading : StartupState
    data class UpdateRequired(val message: String) : StartupState
    data class ConnectionError(val message: String) : StartupState
    data object NeedsOnboarding : StartupState
    data object Ready : StartupState
}

sealed interface AppNavEvent {
    data object NavigateToOnboarding : AppNavEvent
    data object NavigateToLobby : AppNavEvent
    data class NavigateToRoom(val roomId: String) : AppNavEvent
    data object PopBackToLobby : AppNavEvent
    data class ShowMessage(val message: String) : AppNavEvent
}

data class AppUiState(
    val startupState: StartupState = StartupState.Loading,
    val deviceId: String = "",
    val user: UserProfile? = null,
    val avatarRefreshKey: Long = 0L,
    val savedRooms: List<SavedRoom> = emptyList(),
    val friends: List<FriendUser> = emptyList(),
    val incomingFriendRequests: List<FriendRequest> = emptyList(),
    val outgoingFriendRequestIds: Set<String> = emptySet(),
    val invites: List<RoomInvite> = emptyList(),
    val presenceStatus: PresenceStatus = PresenceStatus.OFFLINE,
    val usernameCheck: UsernameCheckState = UsernameCheckState.Idle,
    val isRefreshing: Boolean = false,
    val isSubmittingProfile: Boolean = false,
    val isDeletingAccount: Boolean = false,
    val isCreatingRoom: Boolean = false,
    val isJoiningRoom: Boolean = false,
    val isStartingPrivateCall: Boolean = false,
    val isClosingRoom: Boolean = false,
    val deletingRoomIds: Set<String> = emptySet(),
    val showBatteryBanner: Boolean = false,
    val dynamicIslandEnabled: Boolean = false,
    // Notification sheet exact friend search
    val notifSearchQuery: String = "",
    val notifSearchResults: List<SearchUser> = emptyList(),
    val isSearchingNotifUsers: Boolean = false,
    val notifSearchExecuted: Boolean = false,
    val sendingFriendRequestIds: Set<String> = emptySet(),
    val respondingFriendRequestIds: Set<String> = emptySet(),
    // Room invite sheet exact search
    val searchQuery: String = "",
    val searchResults: List<SearchUser> = emptyList(),
    val isSearchingUsers: Boolean = false,
    val roomSearchExecuted: Boolean = false,
    val invitedUserIds: Set<String> = emptySet(),
    val respondingInviteIds: Set<String> = emptySet()
) {
    val totalNotificationsCount: Int
        get() = invites.size + incomingFriendRequests.size
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as DuckBukApplication).container
    private val repository = container.repository
    private val presenceWs = container.presenceWs
    val voiceCallManager = container.voiceCallManager

    val eglBaseContext: EglBase.Context
        get() = voiceCallManager.eglBaseContext

    val voiceRoomState: StateFlow<VoiceRoomState> = voiceCallManager.state

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val _navEvents = MutableSharedFlow<AppNavEvent>(extraBufferCapacity = 16)
    val navEvents: SharedFlow<AppNavEvent> = _navEvents.asSharedFlow()

    private val _openNotificationsEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val openNotificationsEvents: SharedFlow<Unit> = _openNotificationsEvents.asSharedFlow()

    private var pendingOpenNotificationsAfterReady = false

    private var usernameCheckJob: Job? = null
    private var realtimeSyncJob: Job? = null
    private var backgroundDisconnectJob: Job? = null
    private var lastAccountVerifyMs: Long = 0L

    init {
        loadUserPreferences()
        observePresence()
        observeWipeAndCallEvents()
        startBootstrapAndAutoLogin()
    }

    private fun loadUserPreferences() {
        viewModelScope.launch {
            val island = repository.preferences.isDynamicIslandEnabled()
            VoiceCallService.isDynamicIslandEnabledCached = island
            _uiState.update { it.copy(dynamicIslandEnabled = island) }
        }
    }

    fun setDynamicIslandEnabled(enabled: Boolean) {
        VoiceCallService.isDynamicIslandEnabledCached = enabled
        _uiState.update { it.copy(dynamicIslandEnabled = enabled) }
        viewModelScope.launch {
            repository.preferences.setDynamicIslandEnabled(enabled)
        }
        val activeCall = voiceRoomState.value
        if (activeCall.isInRoom) {
            VoiceCallService.update(
                context = getApplication(),
                roomName = activeCall.roomName,
                isMuted = activeCall.isMuted,
                dynamicIsland = enabled
            )
        }
    }

    fun startBootstrapAndAutoLogin() {
        viewModelScope.launch {
            _uiState.update { it.copy(startupState = StartupState.Loading) }

            val deviceId = repository.preferences.getOrCreateDeviceId()
            _uiState.update { it.copy(deviceId = deviceId) }

            when (val boot = repository.bootstrap()) {
                is ApiResult.Error -> {
                    _uiState.update {
                        it.copy(startupState = StartupState.ConnectionError(boot.message))
                    }
                    return@launch
                }
                is ApiResult.Success -> {
                    if (!boot.data.valid) {
                        val msg = boot.data.message.orEmpty()
                            .ifBlank { "A newer version of DuckBuk is required." }
                        _uiState.update {
                            it.copy(startupState = StartupState.UpdateRequired(msg))
                        }
                        return@launch
                    }
                }
            }

            when (val login = repository.autoLogin(deviceId)) {
                is ApiResult.Error -> {
                    if (login.isUserNotFound) {
                        handleSessionWiped("Create your profile to continue")
                    } else {
                        _uiState.update {
                            it.copy(startupState = StartupState.ConnectionError(login.message))
                        }
                    }
                }
                is ApiResult.Success -> {
                    lastAccountVerifyMs = System.currentTimeMillis()
                    val data = login.data
                    if (data.registered && data.user != null) {
                        val mergedRooms = mergeServerAndJoinedRooms(data.user.deviceId, data.savedRooms)
                        _uiState.update {
                            it.copy(
                                startupState = StartupState.Ready,
                                user = data.user,
                                savedRooms = mergedRooms
                            )
                        }
                        refreshBatteryBannerState()
                        connectRealtimeAndLoadAll(data.user.deviceId)
                        _navEvents.tryEmit(AppNavEvent.NavigateToLobby)
                        if (pendingOpenNotificationsAfterReady) {
                            pendingOpenNotificationsAfterReady = false
                            _openNotificationsEvents.tryEmit(Unit)
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                startupState = StartupState.NeedsOnboarding,
                                user = null,
                                savedRooms = emptyList(),
                                friends = emptyList(),
                                incomingFriendRequests = emptyList(),
                                invites = emptyList()
                            )
                        }
                        _navEvents.tryEmit(AppNavEvent.NavigateToOnboarding)
                    }
                }
            }
        }
    }

    fun triggerOpenNotificationsFromIntent() {
        if (_uiState.value.startupState == StartupState.Ready) {
            refreshAllData(manual = false)
            _openNotificationsEvents.tryEmit(Unit)
        } else {
            pendingOpenNotificationsAfterReady = true
        }
    }

    fun onAppResumed() {
        AppForegroundTracker.isAppInForeground = true
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = null
        NotificationSyncJobService.cancel(getApplication())

        val state = _uiState.value
        if (state.startupState != StartupState.Ready || state.deviceId.isBlank()) return

        // Reconnect presence WebSocket ONLY while app is in foreground so friends see true Online status
        viewModelScope.launch {
            val prefix = repository.loadSavedApiPrefix()
            if (prefix.isNotBlank()) {
                presenceWs.connect(prefix, state.deviceId)
            }
        }
        startForegroundRealtimeSync()
        val now = System.currentTimeMillis()
        if (now - lastAccountVerifyMs >= 6_000L) {
            lastAccountVerifyMs = now
            refreshAllData(manual = false)
        }
    }

    fun onAppPaused() {
        AppForegroundTracker.isAppInForeground = false
        realtimeSyncJob?.cancel()
        realtimeSyncJob = null

        val state = _uiState.value
        if (state.startupState != StartupState.Ready) return

        // Disconnect presence shortly after leaving app (unless actively in a voice call)
        // so server immediately marks user OFFLINE — no fake 24/7 online status, no running service!
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = viewModelScope.launch {
            delay(2_500L)
            if (!AppForegroundTracker.isAppInForeground && !voiceRoomState.value.isInRoom) {
                presenceWs.disconnect()
                NotificationSyncJobService.schedule(getApplication())
            }
        }
    }

    /**
     * Lightweight foreground real-time sync loop (every 20s) + instant WebSocket pushes
     * so profile photo changes, friend requests, and online states stay fresh across screens.
     */
    private fun startForegroundRealtimeSync() {
        if (realtimeSyncJob?.isActive == true) return
        realtimeSyncJob = viewModelScope.launch {
            while (isActive) {
                delay(20_000L)
                val state = _uiState.value
                if (state.startupState == StartupState.Ready && state.deviceId.isNotBlank()) {
                    refreshAllData(manual = false)
                }
            }
        }
    }

    /**
     * Pull-to-refresh or background sync: refreshes user profile, saved rooms, friends,
     * incoming friend requests, and invites. On manual swipe, clears Coil cache so updated
     * profile photos render immediately.
     */
    fun refreshAllData(manual: Boolean = false) {
        val deviceId = _uiState.value.deviceId
        if (deviceId.isBlank()) return

        viewModelScope.launch {
            if (manual) {
                _uiState.update { it.copy(isRefreshing = true) }
                bustAvatarImageCaches()
            }

            // 1. Account & rooms check
            when (val res = repository.autoLogin(deviceId)) {
                is ApiResult.Success -> {
                    if (res.data.registered && res.data.user != null) {
                        val prevAvatar = _uiState.value.user?.avatarUrl
                        val newAvatar = res.data.user.avatarUrl
                        val shouldBumpKey = manual || prevAvatar != newAvatar
                        val mergedRooms = mergeServerAndJoinedRooms(res.data.user.deviceId, res.data.savedRooms)
                        _uiState.update { s ->
                            if (!shouldBumpKey && s.user == res.data.user && s.savedRooms == mergedRooms) {
                                s
                            } else {
                                s.copy(
                                    user = res.data.user,
                                    savedRooms = mergedRooms,
                                    avatarRefreshKey = if (shouldBumpKey) System.currentTimeMillis() else s.avatarRefreshKey
                                )
                            }
                        }
                    } else if (!res.data.registered) {
                        if (manual) _uiState.update { it.copy(isRefreshing = false) }
                        handleSessionWiped("Account was removed on the server")
                        return@launch
                    }
                }
                is ApiResult.Error -> Unit
            }

            // 2. Friends + Friend Requests
            when (val friendsRes = repository.listFriends(deviceId)) {
                is ApiResult.Success -> {
                    val outgoingSet = friendsRes.data.outgoingRequests.toSet()
                    _uiState.update { s ->
                        val avatarChanged = friendsRes.data.friends.any { newF ->
                            val oldF = s.friends.firstOrNull { it.deviceId == newF.deviceId }
                            oldF != null && oldF.avatarUrl != newF.avatarUrl
                        }
                        if (!avatarChanged &&
                            s.friends == friendsRes.data.friends &&
                            s.incomingFriendRequests == friendsRes.data.incomingRequests &&
                            s.outgoingFriendRequestIds == outgoingSet
                        ) {
                            s
                        } else {
                            s.copy(
                                friends = friendsRes.data.friends,
                                incomingFriendRequests = friendsRes.data.incomingRequests,
                                outgoingFriendRequestIds = outgoingSet,
                                avatarRefreshKey = if (avatarChanged) System.currentTimeMillis() else s.avatarRefreshKey
                            )
                        }
                    }
                }
                is ApiResult.Error -> Unit
            }

            // 3. Invites
            when (val invRes = repository.listInvites(deviceId)) {
                is ApiResult.Success -> {
                    invRes.data.forEach { DuckBukNotificationHelper.markInviteSeen(it.inviteId) }
                    _uiState.update { s ->
                        if (s.invites == invRes.data) s else s.copy(invites = invRes.data)
                    }
                }
                is ApiResult.Error -> Unit
            }

            if (manual) {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private suspend fun mergeServerAndJoinedRooms(
        myDeviceId: String,
        serverRooms: List<SavedRoom>
    ): List<SavedRoom> = withContext(Dispatchers.Default) {
        val dismissedIds = repository.preferences.getDismissedRoomIds()
        val staleDismissedOnServer = serverRooms
            .filter { dismissedIds.contains(it.roomId) }
            .map { it.roomId }
        if (staleDismissedOnServer.isNotEmpty() && myDeviceId.isNotBlank()) {
            viewModelScope.launch {
                staleDismissedOnServer.forEach { staleId ->
                    runCatching { repository.removeSavedRoom(myDeviceId, staleId) }
                }
            }
        }
        val localJoined = repository.preferences.getJoinedRooms()
            .filterNot { dismissedIds.contains(it.roomId) }
        val localById = localJoined.associateBy { it.roomId }
        val activeServer = serverRooms
            .filterNot { it.isPrivate }
            .filterNot { dismissedIds.contains(it.roomId) }
        val serverIds = activeServer.map { it.roomId }.toSet()

        val merged = mutableListOf<SavedRoom>()
        activeServer.forEach { sr ->
            val local = localById[sr.roomId]
            val resolvedOwner = sr.ownerId?.takeIf { it.isNotBlank() } ?: local?.ownerId
            val resolvedClosed = sr.isClosed || (local?.isClosed == true)
            val entry = sr.copy(ownerId = resolvedOwner, isClosed = resolvedClosed)
            merged.add(entry)
            if (resolvedOwner != null && resolvedOwner != myDeviceId) {
                repository.preferences.upsertJoinedRoom(entry)
            }
        }

        // Any joined room (created by someone else) that disappeared from active server rooms
        // was deleted by its host -> keep it visible with live "Closed" badge until user removes it!
        localJoined.forEach { local ->
            if (!serverIds.contains(local.roomId) && !local.isOwnedBy(myDeviceId)) {
                val closedRoom = local.copy(isClosed = true)
                if (!local.isClosed) {
                    repository.preferences.markJoinedRoomClosed(local.roomId)
                }
                merged.add(closedRoom)
            }
        }

        merged
    }

    private suspend fun markRoomClosedLive(roomId: String) {
        if (roomId.isBlank()) return
        val myId = _uiState.value.user?.deviceId.orEmpty()
        repository.preferences.markJoinedRoomClosed(roomId)
        _uiState.update { state ->
            val updated = state.savedRooms.mapNotNull { room ->
                if (room.roomId == roomId) {
                    if (room.isOwnedBy(myId)) {
                        // Owned room was deleted -> remove from my list
                        null
                    } else {
                        // Joined room deleted by host -> mark Closed live so friend sees Closed + Delete button
                        room.copy(isClosed = true)
                    }
                } else {
                    room
                }
            }
            state.copy(savedRooms = updated)
        }
    }

    private fun bustAvatarImageCaches() {
        runCatching {
            val loader = getApplication<Application>().imageLoader
            loader.memoryCache?.clear()
        }
        _uiState.update { it.copy(avatarRefreshKey = System.currentTimeMillis()) }
    }

    fun refreshBatteryBannerState() {
        // No persistent background foreground service — no battery exemption banner needed
        _uiState.update { if (it.showBatteryBanner) it.copy(showBatteryBanner = false) else it }
    }

    fun dismissBatteryBanner() {
        viewModelScope.launch {
            repository.preferences.dismissBatteryBanner()
            _uiState.update { it.copy(showBatteryBanner = false) }
        }
    }

    private fun isBatteryOptimizationIgnored(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val ctx = getApplication<Application>()
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun resetUsernameCheck() {
        usernameCheckJob?.cancel()
        _uiState.update { it.copy(usernameCheck = UsernameCheckState.Idle) }
    }

    fun onUsernameDraftChanged(rawInput: String, currentSavedUsername: String? = null) {
        usernameCheckJob?.cancel()
        val clean = UsernameSanitizer.sanitize(rawInput)

        if (clean.isEmpty()) {
            _uiState.update { it.copy(usernameCheck = UsernameCheckState.Idle) }
            return
        }
        if (currentSavedUsername != null && clean == currentSavedUsername) {
            _uiState.update { it.copy(usernameCheck = UsernameCheckState.Idle) }
            return
        }
        if (!UsernameSanitizer.isValid(clean)) {
            _uiState.update {
                it.copy(usernameCheck = UsernameCheckState.Unavailable("Use 3-24 lowercase letters, numbers, . or _"))
            }
            return
        }

        _uiState.update { it.copy(usernameCheck = UsernameCheckState.Checking) }
        usernameCheckJob = viewModelScope.launch {
            delay(280L)
            val result = repository.checkUsername(clean)
            _uiState.update { it.copy(usernameCheck = result) }
        }
    }

    fun registerUser(displayName: String, username: String, photoUri: Uri?) {
        val cleanDisplay = displayName.trim()
        val cleanUsername = UsernameSanitizer.sanitize(username)
        if (cleanDisplay.isEmpty()) {
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Please enter a Display Name"))
            return
        }
        if (!UsernameSanitizer.isValid(cleanUsername)) {
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Invalid username format"))
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingProfile = true) }
            val deviceId = _uiState.value.deviceId.ifBlank {
                repository.preferences.getOrCreateDeviceId()
            }
            val photoBytes = photoUri?.let {
                ImageUtils.processAvatarUri(getApplication(), it)
            }

            when (val res = repository.register(deviceId, cleanUsername, cleanDisplay, photoBytes)) {
                is ApiResult.Success -> {
                    val user = res.data.user ?: UserProfile(deviceId, cleanUsername, cleanDisplay, null)
                    _uiState.update {
                        it.copy(
                            isSubmittingProfile = false,
                            startupState = StartupState.Ready,
                            user = user,
                            usernameCheck = UsernameCheckState.Idle,
                            avatarRefreshKey = System.currentTimeMillis()
                        )
                    }
                    refreshBatteryBannerState()
                    connectRealtimeAndLoadAll(user.deviceId)
                    _navEvents.tryEmit(AppNavEvent.NavigateToLobby)
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isSubmittingProfile = false) }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                }
            }
        }
    }

    fun deleteAccount() {
        val deviceId = _uiState.value.deviceId
        if (deviceId.isBlank() || _uiState.value.isDeletingAccount) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingAccount = true) }
            when (val res = repository.deleteAccount(deviceId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isDeletingAccount = false) }
                    handleSessionWiped("Account permanently deleted")
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isDeletingAccount = false) }
                    if (res.isUserNotFound) {
                        handleSessionWiped("Account deleted")
                    } else {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun updateProfilePhoto(photoUri: Uri) {
        val deviceId = _uiState.value.deviceId
        if (deviceId.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingProfile = true) }
            val photoBytes = ImageUtils.processAvatarUri(getApplication(), photoUri)
            if (photoBytes == null) {
                _uiState.update { it.copy(isSubmittingProfile = false) }
                _navEvents.tryEmit(AppNavEvent.ShowMessage("Could not read selected image"))
                return@launch
            }
            when (val res = repository.updateProfile(deviceId = deviceId, photoBytes = photoBytes)) {
                is ApiResult.Success -> {
                    bustAvatarImageCaches()
                    res.data.user?.let { updated ->
                        _uiState.update { it.copy(user = updated) }
                        voiceCallManager.updatePeerProfileLive(
                            deviceId = updated.deviceId,
                            username = updated.username,
                            displayName = updated.effectiveDisplayName,
                            avatarUrl = updated.avatarUrl
                        )
                    }
                    _uiState.update { it.copy(isSubmittingProfile = false) }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Profile photo updated"))
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isSubmittingProfile = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun removeProfilePhoto() {
        val deviceId = _uiState.value.deviceId
        if (deviceId.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingProfile = true) }
            when (val res = repository.removePhoto(deviceId)) {
                is ApiResult.Success -> {
                    bustAvatarImageCaches()
                    val updated = res.data.user ?: _uiState.value.user?.copy(avatarUrl = null)
                    _uiState.update { it.copy(user = updated, isSubmittingProfile = false) }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Photo removed"))
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isSubmittingProfile = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun saveProfileNames(displayName: String, newUsername: String?) {
        val deviceId = _uiState.value.deviceId
        val cleanDisplay = displayName.trim()
        val cleanUsername = newUsername?.let { UsernameSanitizer.sanitize(it) }
        if (deviceId.isBlank() || cleanDisplay.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingProfile = true) }
            when (val res = repository.updateProfile(
                deviceId = deviceId,
                username = cleanUsername,
                displayName = cleanDisplay
            )) {
                is ApiResult.Success -> {
                    val updated = res.data.user ?: _uiState.value.user?.copy(
                        username = cleanUsername ?: _uiState.value.user?.username.orEmpty(),
                        displayName = cleanDisplay
                    )
                    _uiState.update {
                        it.copy(
                            user = updated,
                            isSubmittingProfile = false,
                            usernameCheck = UsernameCheckState.Idle
                        )
                    }
                    if (updated != null) {
                        voiceCallManager.updatePeerProfileLive(
                            deviceId = updated.deviceId,
                            username = updated.username,
                            displayName = updated.effectiveDisplayName,
                            avatarUrl = updated.avatarUrl
                        )
                    }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Profile saved"))
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isSubmittingProfile = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    // ---- Notifications Sheet: Exact Player Search + Friend Requests ----

    fun onNotifSearchQueryChanged(query: String) {
        _uiState.update {
            it.copy(
                notifSearchQuery = query,
                notifSearchExecuted = if (query.isBlank()) false else it.notifSearchExecuted,
                notifSearchResults = if (query.isBlank()) emptyList() else it.notifSearchResults
            )
        }
    }

    fun executeNotifUserSearch() {
        val trimmed = _uiState.value.notifSearchQuery.trim().removePrefix("@")
        if (trimmed.length < 3) {
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Enter at least 3 characters of exact username"))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingNotifUsers = true, notifSearchExecuted = true) }
            when (val res = repository.searchUsersExact(trimmed)) {
                is ApiResult.Success -> {
                    val myId = _uiState.value.user?.deviceId
                    _uiState.update {
                        it.copy(
                            isSearchingNotifUsers = false,
                            notifSearchResults = res.data.filterNot { u -> u.deviceId == myId }
                        )
                    }
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isSearchingNotifUsers = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun sendFriendRequest(target: SearchUser) {
        val myId = _uiState.value.user?.deviceId ?: return
        if (_uiState.value.sendingFriendRequestIds.contains(target.deviceId)) return

        viewModelScope.launch {
            _uiState.update { it.copy(sendingFriendRequestIds = it.sendingFriendRequestIds + target.deviceId) }
            when (val res = repository.sendFriendRequest(myId, target.deviceId)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            sendingFriendRequestIds = it.sendingFriendRequestIds - target.deviceId,
                            outgoingFriendRequestIds = it.outgoingFriendRequestIds + target.deviceId
                        )
                    }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Friend request sent to @${target.username}"))
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(sendingFriendRequestIds = it.sendingFriendRequestIds - target.deviceId) }
                    if (!res.isUserNotFound) {
                        val msg = if (res.httpCode == 404) {
                            "Update backend with /friends/request endpoint"
                        } else res.message
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(msg))
                    }
                }
            }
        }
    }

    fun respondFriendRequest(request: FriendRequest, accept: Boolean) {
        val myId = _uiState.value.user?.deviceId ?: return
        if (_uiState.value.respondingFriendRequestIds.contains(request.requestId)) return

        viewModelScope.launch {
            _uiState.update { it.copy(respondingFriendRequestIds = it.respondingFriendRequestIds + request.requestId) }
            val action = if (accept) "accept" else "decline"
            when (val res = repository.respondFriendRequest(myId, request.requestId, action)) {
                is ApiResult.Success -> {
                    _uiState.update { s ->
                        val updatedRequests = s.incomingFriendRequests.filterNot { it.requestId == request.requestId }
                        val updatedFriends = if (accept) {
                            val newFriend = FriendUser(
                                deviceId = request.fromId,
                                username = request.fromUsername,
                                displayName = request.fromDisplayName,
                                avatarUrl = request.fromAvatarUrl,
                                isOnline = true
                            )
                            listOf(newFriend) + s.friends.filterNot { it.deviceId == request.fromId }
                        } else {
                            s.friends
                        }
                        s.copy(
                            incomingFriendRequests = updatedRequests,
                            friends = updatedFriends,
                            respondingFriendRequestIds = s.respondingFriendRequestIds - request.requestId
                        )
                    }
                    if (accept) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("${request.effectiveFromDisplayName} added to Friends"))
                    }
                    refreshFriendsSilently()
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(respondingFriendRequestIds = it.respondingFriendRequestIds - request.requestId) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun removeFriend(friend: FriendUser) {
        val myId = _uiState.value.user?.deviceId ?: return
        viewModelScope.launch {
            when (val res = repository.removeFriend(myId, friend.deviceId)) {
                is ApiResult.Success -> {
                    _uiState.update { s ->
                        s.copy(friends = s.friends.filterNot { it.deviceId == friend.deviceId })
                    }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Removed ${friend.effectiveDisplayName}"))
                }
                is ApiResult.Error -> {
                    if (!res.isUserNotFound) _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                }
            }
        }
    }

    /**
     * Direct 1-on-1 Personal Call with a Friend:
     * Creates an invite-only private call room, immediately rings/invites the friend
     * with invite_type = "private_call", and opens the Private Call UI.
     */
    fun startPrivateCallWithFriend(friend: FriendUser) {
        val user = _uiState.value.user ?: return
        if (_uiState.value.isStartingPrivateCall) return

        viewModelScope.launch {
            _uiState.update { it.copy(isStartingPrivateCall = true) }
            val callLabel = "Private Call • ${user.effectiveDisplayName}"
            when (val created = repository.createRoom(user.deviceId, callLabel, isPrivate = true)) {
                is ApiResult.Success -> {
                    val room = created.data
                    repository.sendInvite(
                        fromId = user.deviceId,
                        toId = friend.deviceId,
                        roomId = room.roomId,
                        inviteType = "private_call"
                    )
                    _uiState.update { it.copy(isStartingPrivateCall = false) }
                    openVoiceRoomDirect(
                        roomId = room.roomId,
                        roomName = friend.effectiveDisplayName,
                        ownerIdHint = room.ownerId.ifBlank { user.deviceId },
                        isPrivateCall = true,
                        privatePeerName = friend.effectiveDisplayName,
                        privatePeerAvatar = friend.avatarUrl
                    )
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isStartingPrivateCall = false) }
                    if (!created.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(created.message))
                    }
                }
            }
        }
    }

    // ---- Rooms ----

    fun createAndJoinRoom(roomName: String) {
        val user = _uiState.value.user ?: return
        val cleanedName = roomName.trim()
        if (cleanedName.isEmpty()) {
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Enter a room name first"))
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingRoom = true) }
            when (val res = repository.createRoom(user.deviceId, cleanedName, isPrivate = false)) {
                is ApiResult.Success -> {
                    val created = res.data
                    val owner = created.ownerId.ifBlank { user.deviceId }
                    val newSaved = SavedRoom(
                        roomId = created.roomId,
                        roomName = created.roomName,
                        ownerId = owner,
                        isPrivate = false,
                        isClosed = false
                    )
                    _uiState.update { state ->
                        val deduped = listOf(newSaved) + state.savedRooms.filterNot { it.roomId == created.roomId }
                        state.copy(isCreatingRoom = false, savedRooms = deduped)
                    }
                    openVoiceRoomDirect(
                        roomId = created.roomId,
                        roomName = created.roomName,
                        ownerIdHint = owner,
                        isPrivateCall = false
                    )
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isCreatingRoom = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun verifyAndJoinRoom(
        roomId: String,
        fallbackName: String = "",
        isPrivateCall: Boolean = false,
        privatePeerName: String = "",
        privatePeerAvatar: String? = null
    ) {
        val cleanRoomId = roomId.trim()
        if (cleanRoomId.isBlank()) {
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Enter a Room ID"))
            return
        }
        if (_uiState.value.isJoiningRoom) return

        viewModelScope.launch {
            _uiState.update { it.copy(isJoiningRoom = true) }
            when (val check = repository.checkRoom(cleanRoomId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isJoiningRoom = false) }
                    val myId = _uiState.value.user?.deviceId.orEmpty()
                    val resolvedPrivate = isPrivateCall || (check.data.isPrivate == true)
                    val ownerHint = check.data.ownerId.orEmpty()

                    // Prevent callee from ever joining an empty/expired private call room!
                    val isPrivateCallExpired = resolvedPrivate &&
                        ownerHint != myId &&
                        (check.data.isActive == false || (check.data.activeCount != null && check.data.activeCount <= 0))
                    if (isPrivateCallExpired) {
                        _uiState.update { s ->
                            s.copy(
                                invites = s.invites.map { inv ->
                                    if (inv.roomId == cleanRoomId) inv.copy(isExpired = true) else inv
                                }
                            )
                        }
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("Call expired • Caller already left"))
                        return@launch
                    }

                    val resolvedName = if (resolvedPrivate && privatePeerName.isNotBlank()) {
                        privatePeerName
                    } else {
                        check.data.roomName?.ifBlank { null }
                            ?: fallbackName.ifBlank { null }
                            ?: _uiState.value.savedRooms.firstOrNull { it.roomId == cleanRoomId }?.roomName
                            ?: "Room $cleanRoomId"
                    }

                    // Track non-owned public rooms locally so Lobby shows "Joined Room" + live Closed state
                    if (!resolvedPrivate && ownerHint.isNotBlank() && ownerHint != myId) {
                        repository.preferences.removeDismissedRoomId(cleanRoomId)
                        val joinedEntry = SavedRoom(
                            roomId = cleanRoomId,
                            roomName = resolvedName,
                            ownerId = ownerHint,
                            isPrivate = false,
                            isClosed = false
                        )
                        repository.preferences.upsertJoinedRoom(joinedEntry)
                        _uiState.update { s ->
                            val deduped = listOf(joinedEntry) + s.savedRooms.filterNot { it.roomId == cleanRoomId }
                            s.copy(savedRooms = deduped)
                        }
                    }

                    openVoiceRoomDirect(
                        roomId = cleanRoomId,
                        roomName = resolvedName,
                        ownerIdHint = ownerHint,
                        isPrivateCall = resolvedPrivate,
                        privatePeerName = privatePeerName,
                        privatePeerAvatar = privatePeerAvatar
                    )
                }
                is ApiResult.Error -> {
                    val myId = _uiState.value.user?.deviceId.orEmpty()
                    if (check.httpCode == 404 || check.message.contains("not found", true) || check.message.contains("closed", true)) {
                        val existing = _uiState.value.savedRooms.firstOrNull { it.roomId == cleanRoomId }
                        if (existing != null && !existing.isOwnedBy(myId)) {
                            markRoomClosedLive(cleanRoomId)
                        } else if (check.httpCode == 404) {
                            _uiState.update { state ->
                                state.copy(savedRooms = state.savedRooms.filterNot { it.roomId == cleanRoomId })
                            }
                        }
                    }
                    _uiState.update { it.copy(isJoiningRoom = false) }
                    if (!check.isUserNotFound) {
                        val msg = if (isPrivateCall) {
                            "Call expired • Caller already left"
                        } else if (check.httpCode == 404 || check.message.contains("not found", true)) {
                            "Room was closed by host"
                        } else {
                            check.message
                        }
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(msg))
                    }
                }
            }
        }
    }

    private fun openVoiceRoomDirect(
        roomId: String,
        roomName: String,
        ownerIdHint: String = "",
        isPrivateCall: Boolean = false,
        privatePeerName: String = "",
        privatePeerAvatar: String? = null
    ) {
        val user = _uiState.value.user ?: return
        viewModelScope.launch {
            val prefix = repository.loadSavedApiPrefix()
            _uiState.update {
                it.copy(
                    invitedUserIds = emptySet(),
                    searchQuery = "",
                    searchResults = emptyList(),
                    roomSearchExecuted = false
                )
            }
            voiceCallManager.joinRoom(
                apiPrefix = prefix,
                roomId = roomId,
                roomName = roomName,
                selfProfile = user,
                ownerIdHint = ownerIdHint,
                isPrivateCall = isPrivateCall,
                privatePeerName = privatePeerName,
                privatePeerAvatar = privatePeerAvatar
            )
            _navEvents.tryEmit(AppNavEvent.NavigateToRoom(roomId))
        }
    }

    fun deleteRoomFromLobby(room: SavedRoom) {
        val user = _uiState.value.user ?: return
        if (_uiState.value.deletingRoomIds.contains(room.roomId)) return

        // If this is a joined room that is now Closed (not created by me), remove locally AND
        // persist dismissal on server via /rooms/remove-saved so even uninstall + reinstall never brings it back!
        if (!room.isOwnedBy(user.deviceId)) {
            if (!room.isClosed) return
            viewModelScope.launch {
                _uiState.update { it.copy(deletingRoomIds = it.deletingRoomIds + room.roomId) }
                repository.preferences.addDismissedRoomId(room.roomId)
                repository.preferences.removeJoinedRoom(room.roomId)
                runCatching { repository.removeSavedRoom(user.deviceId, room.roomId) }
                _uiState.update { state ->
                    state.copy(
                        deletingRoomIds = state.deletingRoomIds - room.roomId,
                        savedRooms = state.savedRooms.filterNot { it.roomId == room.roomId }
                    )
                }
                _navEvents.tryEmit(AppNavEvent.ShowMessage("Removed \"${room.roomName}\""))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(deletingRoomIds = it.deletingRoomIds + room.roomId) }
            when (val res = repository.deleteRoom(room.roomId, user.deviceId)) {
                is ApiResult.Success -> {
                    if (voiceRoomState.value.isInRoom && voiceRoomState.value.roomId == room.roomId) {
                        voiceCallManager.leaveRoom()
                    }
                    repository.preferences.addDismissedRoomId(room.roomId)
                    repository.preferences.removeJoinedRoom(room.roomId)
                    runCatching { repository.removeSavedRoom(user.deviceId, room.roomId) }
                    _uiState.update { state ->
                        state.copy(
                            deletingRoomIds = state.deletingRoomIds - room.roomId,
                            savedRooms = state.savedRooms.filterNot { it.roomId == room.roomId }
                        )
                    }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Deleted \"${room.roomName}\""))
                }
                is ApiResult.Error -> {
                    val shouldPurge = (res.httpCode == 404 || res.httpCode == 403) && !res.isUserNotFound
                    if (shouldPurge) {
                        repository.preferences.addDismissedRoomId(room.roomId)
                        repository.preferences.removeJoinedRoom(room.roomId)
                        runCatching { repository.removeSavedRoom(user.deviceId, room.roomId) }
                    }
                    _uiState.update { state ->
                        val cleaned = if (shouldPurge) {
                            state.savedRooms.filterNot { it.roomId == room.roomId }
                        } else {
                            state.savedRooms
                        }
                        state.copy(
                            deletingRoomIds = state.deletingRoomIds - room.roomId,
                            savedRooms = cleaned
                        )
                    }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(if (shouldPurge) "Removed \"${room.roomName}\"" else res.message))
                    }
                }
            }
        }
    }

    fun leaveCurrentRoom() {
        val roomState = voiceRoomState.value
        val myId = _uiState.value.user?.deviceId
        val wasPrivate = roomState.isPrivateCall
        val roomIdToCleanup = roomState.roomId

        voiceCallManager.leaveRoom()
        // In a private call, whenever EITHER participant cuts the call, terminate the entire session!
        if (wasPrivate && roomIdToCleanup.isNotBlank() && !myId.isNullOrBlank()) {
            viewModelScope.launch { repository.deleteRoom(roomIdToCleanup, myId) }
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Private call ended"))
        }
        refreshAllData(manual = false)
        _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
    }

    fun closeCurrentRoomAsOwner() {
        val user = _uiState.value.user ?: return
        val currentRoom = voiceRoomState.value
        if (!currentRoom.isInRoom || !currentRoom.isOwner) return

        viewModelScope.launch {
            _uiState.update { it.copy(isClosingRoom = true) }
            val roomIdToClose = currentRoom.roomId
            when (val res = repository.deleteRoom(roomIdToClose, user.deviceId)) {
                is ApiResult.Success -> {
                    voiceCallManager.leaveRoom()
                    _uiState.update { state ->
                        state.copy(
                            isClosingRoom = false,
                            savedRooms = state.savedRooms.filterNot { it.roomId == roomIdToClose }
                        )
                    }
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Room deleted"))
                    _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isClosingRoom = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun refreshNotificationsSheet() {
        refreshAllData(manual = false)
    }

    private fun refreshFriendsSilently() {
        val deviceId = _uiState.value.user?.deviceId ?: return
        viewModelScope.launch {
            when (val res = repository.listFriends(deviceId)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            friends = res.data.friends,
                            incomingFriendRequests = res.data.incomingRequests,
                            outgoingFriendRequestIds = res.data.outgoingRequests.toSet()
                        )
                    }
                }
                is ApiResult.Error -> Unit
            }
        }
    }

    fun respondToInvite(invite: RoomInvite, accept: Boolean) {
        val deviceId = _uiState.value.user?.deviceId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(respondingInviteIds = it.respondingInviteIds + invite.inviteId) }

            // If user taps Join on a Private Call invite, verify FIRST that the call is still live!
            if (accept && invite.isPrivateCall) {
                if (invite.isExpired) {
                    _uiState.update { s ->
                        s.copy(
                            respondingInviteIds = s.respondingInviteIds - invite.inviteId,
                            invites = s.invites.filterNot { it.inviteId == invite.inviteId }
                        )
                    }
                    repository.respondInvite(deviceId, invite.inviteId, "decline")
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("Call expired • Use Call Back instead"))
                    return@launch
                }
                when (val check = repository.checkRoom(invite.roomId)) {
                    is ApiResult.Error -> {
                        repository.respondInvite(deviceId, invite.inviteId, "decline")
                        _uiState.update { s ->
                            s.copy(
                                respondingInviteIds = s.respondingInviteIds - invite.inviteId,
                                invites = s.invites.map {
                                    if (it.inviteId == invite.inviteId) it.copy(isExpired = true) else it
                                }
                            )
                        }
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("Call expired • Caller already left"))
                        return@launch
                    }
                    is ApiResult.Success -> {
                        val emptyCall = check.data.isActive == false ||
                            (check.data.activeCount != null && check.data.activeCount <= 0)
                        if (emptyCall) {
                            repository.respondInvite(deviceId, invite.inviteId, "decline")
                            _uiState.update { s ->
                                s.copy(
                                    respondingInviteIds = s.respondingInviteIds - invite.inviteId,
                                    invites = s.invites.map {
                                        if (it.inviteId == invite.inviteId) it.copy(isExpired = true) else it
                                    }
                                )
                            }
                            _navEvents.tryEmit(AppNavEvent.ShowMessage("Call expired • Caller already left"))
                            return@launch
                        }
                    }
                }
            }

            val action = if (accept) "accept" else "decline"
            when (val res = repository.respondInvite(deviceId, invite.inviteId, action)) {
                is ApiResult.Success -> {
                    val isPrivate = invite.isPrivateCall || (res.data.isPrivate == true)
                    _uiState.update { state ->
                        val updatedInvites = state.invites.filterNot { it.inviteId == invite.inviteId }
                        val updatedRooms = if (accept && !isPrivate) {
                            val rId = res.data.roomId ?: invite.roomId
                            val rName = res.data.roomName ?: invite.roomName
                            val entry = SavedRoom(
                                roomId = rId,
                                roomName = rName,
                                ownerId = invite.fromId.ifBlank { null },
                                isPrivate = false,
                                isClosed = false
                            )
                            listOf(entry) + state.savedRooms.filterNot { it.roomId == rId }
                        } else {
                            state.savedRooms
                        }
                        state.copy(
                            invites = updatedInvites,
                            savedRooms = updatedRooms,
                            respondingInviteIds = state.respondingInviteIds - invite.inviteId
                        )
                    }
                    if (accept) {
                        val rId = res.data.roomId ?: invite.roomId
                        val rName = res.data.roomName ?: invite.roomName
                        verifyAndJoinRoom(
                            roomId = rId,
                            fallbackName = rName,
                            isPrivateCall = isPrivate,
                            privatePeerName = if (isPrivate) invite.effectiveFromDisplayName else "",
                            privatePeerAvatar = if (isPrivate) invite.fromAvatarUrl else null
                        )
                    }
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(respondingInviteIds = it.respondingInviteIds - invite.inviteId) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun callBackFromExpiredInvite(invite: RoomInvite) {
        val deviceId = _uiState.value.user?.deviceId ?: return
        _uiState.update { s ->
            s.copy(invites = s.invites.filterNot { it.inviteId == invite.inviteId })
        }
        viewModelScope.launch {
            repository.respondInvite(deviceId, invite.inviteId, "decline")
        }
        startPrivateCallWithFriend(
            FriendUser(
                deviceId = invite.fromId,
                username = invite.fromUsername,
                displayName = invite.fromDisplayName,
                avatarUrl = invite.fromAvatarUrl,
                isOnline = true
            )
        )
    }

    // ---- Room / Private Call '+' Invite Sheet (Friends first + Exact Search) ----

    fun onSearchFriendsQueryChanged(query: String) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                roomSearchExecuted = if (query.isBlank()) false else it.roomSearchExecuted,
                searchResults = if (query.isBlank()) emptyList() else it.searchResults
            )
        }
    }

    fun executeRoomUserSearch() {
        val trimmed = _uiState.value.searchQuery.trim().removePrefix("@")
        if (trimmed.length < 3) {
            _navEvents.tryEmit(AppNavEvent.ShowMessage("Enter exact username (3+ chars)"))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingUsers = true, roomSearchExecuted = true) }
            when (val res = repository.searchUsersExact(trimmed)) {
                is ApiResult.Success -> {
                    val myId = _uiState.value.user?.deviceId
                    _uiState.update {
                        it.copy(
                            isSearchingUsers = false,
                            searchResults = res.data.filterNot { u -> u.deviceId == myId }
                        )
                    }
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isSearchingUsers = false) }
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun inviteDeviceToCurrentRoom(targetDeviceId: String, targetDisplayName: String) {
        val myId = _uiState.value.user?.deviceId ?: return
        val currentRoom = voiceRoomState.value
        if (currentRoom.roomId.isBlank()) return

        val inviteType = if (currentRoom.isPrivateCall) "private_call" else "room"
        viewModelScope.launch {
            when (val res = repository.sendInvite(myId, targetDeviceId, currentRoom.roomId, inviteType)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(invitedUserIds = it.invitedUserIds + targetDeviceId) }
                    val label = if (currentRoom.isPrivateCall) "Private call invite" else "Room invite"
                    _navEvents.tryEmit(AppNavEvent.ShowMessage("$label sent to $targetDisplayName"))
                }
                is ApiResult.Error -> {
                    if (!res.isUserNotFound) {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(res.message))
                    }
                }
            }
        }
    }

    fun toggleMute() = voiceCallManager.toggleMute()
    fun toggleSpeaker() = voiceCallManager.toggleSpeaker()
    fun startScreenShare(projectionData: Intent) = voiceCallManager.startScreenShareWithProjection(projectionData)
    fun toggleCameraShare() = voiceCallManager.toggleCameraShare()
    fun switchCamera() = voiceCallManager.switchCamera()
    fun stopLocalVideo() = voiceCallManager.stopLocalVideo()

    private fun connectRealtimeAndLoadAll(deviceId: String) {
        viewModelScope.launch {
            val prefix = repository.loadSavedApiPrefix()
            NotificationSyncJobService.cancel(getApplication())
            com.duckbuk.app.service.DuckBukFirebaseMessagingService.fetchAndSyncToken(
                getApplication(),
                deviceId
            )
            presenceWs.connect(prefix, deviceId)
            refreshAllData(manual = false)
            startForegroundRealtimeSync()
        }
    }

    private fun observePresence() {
        viewModelScope.launch {
            presenceWs.status.collect { status ->
                _uiState.update { it.copy(presenceStatus = status) }
            }
        }
        viewModelScope.launch {
            presenceWs.incomingInvites.collect { invite ->
                _uiState.update { state ->
                    val deduped = listOf(invite) + state.invites.filterNot { it.inviteId == invite.inviteId }
                    state.copy(invites = deduped)
                }
                if (AppForegroundTracker.isAppInForeground) {
                    DuckBukNotificationHelper.markInviteSeen(invite.inviteId)
                    val kind = if (invite.isPrivateCall) "Private Call" else invite.roomName
                    _navEvents.tryEmit(
                        AppNavEvent.ShowMessage("${invite.effectiveFromDisplayName} invited you • $kind")
                    )
                }
            }
        }
        viewModelScope.launch {
            presenceWs.incomingFriendRequests.collect { req ->
                _uiState.update { state ->
                    val deduped = listOf(req) + state.incomingFriendRequests.filterNot { it.requestId == req.requestId }
                    state.copy(incomingFriendRequests = deduped)
                }
                if (AppForegroundTracker.isAppInForeground) {
                    DuckBukNotificationHelper.markFriendRequestSeen(req.requestId)
                    _navEvents.tryEmit(
                        AppNavEvent.ShowMessage("${req.effectiveFromDisplayName} sent a friend request")
                    )
                }
            }
        }
        viewModelScope.launch {
            presenceWs.friendsChanged.collect {
                refreshFriendsSilently()
            }
        }
        viewModelScope.launch {
            presenceWs.roomClosedEvents.collect { closedRoomId ->
                markRoomClosedLive(closedRoomId)
                // If there was a pending private call invite for that closed room, mark it expired live!
                _uiState.update { s ->
                    s.copy(
                        invites = s.invites.map { inv ->
                            if (inv.roomId == closedRoomId && inv.isPrivateCall) inv.copy(isExpired = true) else inv
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            presenceWs.inviteCancelledEvents.collect { (inviteId, roomId) ->
                _uiState.update { s ->
                    s.copy(
                        invites = s.invites.map { inv ->
                            val matches = (inviteId.isNotBlank() && inv.inviteId == inviteId) ||
                                (roomId.isNotBlank() && inv.roomId == roomId)
                            if (matches) inv.copy(isExpired = true) else inv
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            presenceWs.profileUpdates.collect { upd ->
                bustAvatarImageCaches()
                _uiState.update { s ->
                    val updatedSelf = if (s.user?.deviceId == upd.deviceId) {
                        s.user.copy(
                            username = upd.username ?: s.user.username,
                            displayName = upd.displayName ?: s.user.displayName,
                            avatarUrl = upd.avatarUrl ?: s.user.avatarUrl
                        )
                    } else s.user

                    val updatedFriends = s.friends.map { f ->
                        if (f.deviceId == upd.deviceId) {
                            f.copy(
                                username = upd.username ?: f.username,
                                displayName = upd.displayName ?: f.displayName,
                                avatarUrl = upd.avatarUrl ?: f.avatarUrl
                            )
                        } else f
                    }

                    s.copy(user = updatedSelf, friends = updatedFriends)
                }
                voiceCallManager.updatePeerProfileLive(
                    deviceId = upd.deviceId,
                    username = upd.username,
                    displayName = upd.displayName,
                    avatarUrl = upd.avatarUrl
                )
            }
        }
        viewModelScope.launch {
            presenceWs.presenceUpdates.collect { p ->
                _uiState.update { s ->
                    s.copy(
                        friends = s.friends.map { f ->
                            if (f.deviceId == p.deviceId) f.copy(isOnline = p.isOnline) else f
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            presenceWs.userNotRegistered.collect {
                handleSessionWiped("Session reset on server")
            }
        }
    }

    private fun observeWipeAndCallEvents() {
        viewModelScope.launch {
            repository.userWipedEvents.collect {
                handleSessionWiped("Session reset on server")
            }
        }
        viewModelScope.launch {
            voiceCallManager.events.collect { event ->
                when (event) {
                    is VoiceRoomOneShotEvent.ToastMessage -> {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage(event.message))
                    }
                    VoiceRoomOneShotEvent.RoomClosedByOwner -> {
                        val closedRoomId = voiceRoomState.value.roomId
                        if (closedRoomId.isNotBlank()) {
                            markRoomClosedLive(closedRoomId)
                        }
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("Room closed by host"))
                        refreshAllData(manual = false)
                        _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
                    }
                    is VoiceRoomOneShotEvent.PrivateCallEnded -> {
                        val myId = _uiState.value.user?.deviceId
                        if (event.roomId.isNotBlank() && !myId.isNullOrBlank()) {
                            viewModelScope.launch { repository.deleteRoom(event.roomId, myId) }
                        }
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("Private call ended"))
                        refreshAllData(manual = false)
                        _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
                    }
                    is VoiceRoomOneShotEvent.PrivateCallExpired -> {
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("Call expired • Caller already left"))
                        refreshAllData(manual = false)
                        _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
                    }
                    is VoiceRoomOneShotEvent.PrivateCallNoAnswer -> {
                        val myId = _uiState.value.user?.deviceId
                        if (event.roomId.isNotBlank() && !myId.isNullOrBlank()) {
                            viewModelScope.launch { repository.deleteRoom(event.roomId, myId) }
                        }
                        _navEvents.tryEmit(AppNavEvent.ShowMessage("No answer • Call ended"))
                        refreshAllData(manual = false)
                        _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
                    }
                    is VoiceRoomOneShotEvent.UserNotRegistered -> {
                        handleSessionWiped("Session reset on server")
                    }
                    VoiceRoomOneShotEvent.LeftRoom -> {
                        if (!AppForegroundTracker.isAppInForeground) {
                            presenceWs.disconnect()
                            NotificationSyncJobService.schedule(getApplication())
                        } else {
                            refreshAllData(manual = false)
                        }
                        _navEvents.tryEmit(AppNavEvent.PopBackToLobby)
                    }
                }
            }
        }
    }

    private suspend fun handleSessionWiped(notice: String) {
        if (_uiState.value.startupState == StartupState.NeedsOnboarding) return
        realtimeSyncJob?.cancel()
        realtimeSyncJob = null
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = null
        NotificationSyncJobService.cancel(getApplication())
        voiceCallManager.leaveRoom()
        presenceWs.disconnect()
        repository.preferences.clearUserProfile()
        _uiState.update {
            it.copy(
                startupState = StartupState.NeedsOnboarding,
                user = null,
                savedRooms = emptyList(),
                friends = emptyList(),
                incomingFriendRequests = emptyList(),
                outgoingFriendRequestIds = emptySet(),
                invites = emptyList(),
                presenceStatus = PresenceStatus.OFFLINE,
                usernameCheck = UsernameCheckState.Idle,
                isSubmittingProfile = false,
                isDeletingAccount = false,
                isCreatingRoom = false,
                isJoiningRoom = false,
                isStartingPrivateCall = false,
                isClosingRoom = false
            )
        }
        _navEvents.tryEmit(AppNavEvent.ShowMessage(notice))
        _navEvents.tryEmit(AppNavEvent.NavigateToOnboarding)
    }
}
