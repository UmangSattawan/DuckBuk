package com.duckbuk.app.network

import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.FriendRequest
import com.duckbuk.app.data.PresenceStatus
import com.duckbuk.app.data.RoomInvite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import kotlin.math.min

data class LiveProfileUpdate(
    val deviceId: String,
    val username: String?,
    val displayName: String?,
    val avatarUrl: String?
)

data class LivePresenceUpdate(
    val deviceId: String,
    val isOnline: Boolean
)

class PresenceWebSocketClient(
    private val okHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(PresenceStatus.OFFLINE)
    val status: StateFlow<PresenceStatus> = _status.asStateFlow()

    private val _incomingInvites = MutableSharedFlow<RoomInvite>(extraBufferCapacity = 16)
    val incomingInvites: SharedFlow<RoomInvite> = _incomingInvites.asSharedFlow()

    private val _incomingFriendRequests = MutableSharedFlow<FriendRequest>(extraBufferCapacity = 16)
    val incomingFriendRequests: SharedFlow<FriendRequest> = _incomingFriendRequests.asSharedFlow()

    private val _friendsChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val friendsChanged: SharedFlow<Unit> = _friendsChanged.asSharedFlow()

    private val _profileUpdates = MutableSharedFlow<LiveProfileUpdate>(extraBufferCapacity = 16)
    val profileUpdates: SharedFlow<LiveProfileUpdate> = _profileUpdates.asSharedFlow()

    private val _presenceUpdates = MutableSharedFlow<LivePresenceUpdate>(extraBufferCapacity = 32)
    val presenceUpdates: SharedFlow<LivePresenceUpdate> = _presenceUpdates.asSharedFlow()

    private val _roomClosedEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val roomClosedEvents: SharedFlow<String> = _roomClosedEvents.asSharedFlow()

    private val _inviteCancelledEvents = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 16)
    val inviteCancelledEvents: SharedFlow<Pair<String, String>> = _inviteCancelledEvents.asSharedFlow()

    private val _userNotRegistered = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val userNotRegistered: SharedFlow<String> = _userNotRegistered.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null

    @Volatile
    private var shouldStayConnected = false

    @Volatile
    private var currentPrefix = ""

    @Volatile
    private var currentDeviceId = ""

    private var reconnectAttempt = 0

    fun connect(apiPrefix: String, deviceId: String) {
        if (deviceId.isBlank()) return
        if (shouldStayConnected && currentDeviceId == deviceId && currentPrefix == apiPrefix && webSocket != null) {
            return
        }
        disconnectInternal(resetFlags = false)
        currentPrefix = apiPrefix
        currentDeviceId = deviceId
        shouldStayConnected = true
        reconnectAttempt = 0
        openSocket()
    }

    fun disconnect() {
        disconnectInternal(resetFlags = true)
    }

    private fun disconnectInternal(resetFlags: Boolean) {
        if (resetFlags) {
            shouldStayConnected = false
            currentDeviceId = ""
        }
        reconnectJob?.cancel()
        reconnectJob = null
        pingJob?.cancel()
        pingJob = null
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        if (resetFlags) {
            _status.value = PresenceStatus.OFFLINE
        }
    }

    private fun openSocket() {
        if (!shouldStayConnected || currentDeviceId.isBlank()) return
        _status.value = PresenceStatus.RECONNECTING

        val url = AppConfig.buildWsUrl(currentPrefix, "/ws/presence/$currentDeviceId")
        val request = Request.Builder().url(url).build()

        val ws = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (this@PresenceWebSocketClient.webSocket != webSocket) return
                    reconnectAttempt = 0
                    _status.value = PresenceStatus.ONLINE
                    startHeartbeat(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (this@PresenceWebSocketClient.webSocket != webSocket) return
                    val trimmed = text.trim()
                    if (trimmed.equals("pong", ignoreCase = true)) return
                    if (trimmed.contains("User not registered", ignoreCase = true)) {
                        handleUserNotRegistered(trimmed)
                        return
                    }
                    runCatching {
                        val json = JSONObject(trimmed)
                        when (json.optString("type")) {
                            "pong" -> Unit
                            "new_invite", "private_call_invite" -> {
                                val typeVal = json.optString("invite_type").ifBlank {
                                    if (json.optString("type") == "private_call_invite") "private_call" else "room"
                                }
                                val invite = RoomInvite(
                                    inviteId = json.optString("invite_id"),
                                    fromId = json.optString("from_id"),
                                    fromUsername = json.optString("from_username"),
                                    fromDisplayName = json.optString("from_display_name").ifBlank { null },
                                    fromAvatarUrl = json.optString("from_avatar_url").ifBlank { null },
                                    roomId = json.optString("room_id"),
                                    roomName = json.optString("room_name"),
                                    inviteType = typeVal
                                )
                                _incomingInvites.tryEmit(invite)
                            }
                            "friend_request" -> {
                                val req = FriendRequest(
                                    requestId = json.optString("request_id"),
                                    fromId = json.optString("from_id"),
                                    fromUsername = json.optString("from_username"),
                                    fromDisplayName = json.optString("from_display_name").ifBlank { null },
                                    fromAvatarUrl = json.optString("from_avatar_url").ifBlank { null }
                                )
                                _incomingFriendRequests.tryEmit(req)
                            }
                            "friend_accepted", "friends_updated", "friend_removed" -> {
                                _friendsChanged.tryEmit(Unit)
                            }
                            "profile_updated" -> {
                                val id = json.optString("device_id")
                                if (id.isNotBlank()) {
                                    _profileUpdates.tryEmit(
                                        LiveProfileUpdate(
                                            deviceId = id,
                                            username = json.optString("username").ifBlank { null },
                                            displayName = json.optString("display_name").ifBlank { null },
                                            avatarUrl = if (json.has("avatar_url") && !json.isNull("avatar_url")) {
                                                json.optString("avatar_url").ifBlank { null }
                                            } else null
                                        )
                                    )
                                }
                            }
                            "presence_update", "friend_presence" -> {
                                val id = json.optString("device_id")
                                if (id.isNotBlank()) {
                                    _presenceUpdates.tryEmit(
                                        LivePresenceUpdate(
                                            deviceId = id,
                                            isOnline = json.optBoolean("is_online", false)
                                        )
                                    )
                                }
                            }
                            "room_deleted", "room_closed", "room_closed_by_owner" -> {
                                val rId = json.optString("room_id")
                                if (rId.isNotBlank()) {
                                    _roomClosedEvents.tryEmit(rId)
                                }
                            }
                            "invite_cancelled", "call_cancelled", "call_expired", "private_call_ended" -> {
                                val invId = json.optString("invite_id")
                                val rId = json.optString("room_id")
                                if (invId.isNotBlank() || rId.isNotBlank()) {
                                    _inviteCancelledEvents.tryEmit(invId to rId)
                                }
                            }
                            "error" -> {
                                val msg = json.optString("message").ifBlank { json.optString("detail") }
                                if (msg.contains("User not registered", ignoreCase = true) ||
                                    msg.contains("User not found", ignoreCase = true)
                                ) {
                                    handleUserNotRegistered(msg)
                                }
                            }
                        }
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (this@PresenceWebSocketClient.webSocket != webSocket) return
                    pingJob?.cancel()
                    this@PresenceWebSocketClient.webSocket = null
                    if (reason.contains("User not registered", ignoreCase = true) ||
                        reason.contains("User not found", ignoreCase = true)
                    ) {
                        handleUserNotRegistered(reason)
                        return
                    }
                    scheduleReconnect()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (this@PresenceWebSocketClient.webSocket != webSocket) return
                    pingJob?.cancel()
                    this@PresenceWebSocketClient.webSocket = null
                    val bodyReason = response?.message.orEmpty() + " " + (t.message.orEmpty())
                    if (bodyReason.contains("User not registered", ignoreCase = true) ||
                        response?.code == 404
                    ) {
                        handleUserNotRegistered("User not registered")
                        return
                    }
                    scheduleReconnect()
                }
            }
        )
        webSocket = ws
    }

    private fun startHeartbeat(socket: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && shouldStayConnected && webSocket == socket) {
                delay(10_000L)
                if (!socket.send("ping")) break
            }
        }
    }

    private fun handleUserNotRegistered(reason: String) {
        shouldStayConnected = false
        pingJob?.cancel()
        reconnectJob?.cancel()
        webSocket?.close(1000, "User not registered")
        webSocket = null
        _status.value = PresenceStatus.OFFLINE
        _userNotRegistered.tryEmit(reason)
    }

    private fun scheduleReconnect() {
        if (!shouldStayConnected) {
            _status.value = PresenceStatus.OFFLINE
            return
        }
        _status.value = PresenceStatus.RECONNECTING
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffSec = min(20L, 1L shl min(reconnectAttempt, 4))
            reconnectAttempt++
            delay(backoffSec * 1000L)
            if (shouldStayConnected) {
                openSocket()
            }
        }
    }
}
