package com.duckbuk.app.network

import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.RoomPeer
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
import org.webrtc.IceCandidate
import kotlin.math.min

enum class RoomWsState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

sealed interface RoomSignalEvent {
    data class RoomState(
        val ownerId: String,
        val activeScreenSharers: Set<String>,
        val peers: List<RoomPeer>
    ) : RoomSignalEvent

    data class PeerJoined(val peer: RoomPeer) : RoomSignalEvent
    data class PeerLeft(val deviceId: String) : RoomSignalEvent
    data class PeerProfileUpdated(
        val deviceId: String,
        val username: String?,
        val displayName: String?,
        val avatarUrl: String?
    ) : RoomSignalEvent

    data class MediaState(
        val deviceId: String,
        val muted: Boolean,
        val screen: Boolean
    ) : RoomSignalEvent

    data class Offer(val senderId: String, val sdp: String) : RoomSignalEvent
    data class Answer(val senderId: String, val sdp: String) : RoomSignalEvent
    data class Ice(val senderId: String, val candidate: IceCandidate) : RoomSignalEvent
    data class ScreenShareRejected(val reason: String) : RoomSignalEvent
    data object RoomClosedByOwner : RoomSignalEvent
    data object PrivateCallEnded : RoomSignalEvent
    data class UserNotRegistered(val reason: String) : RoomSignalEvent
}

class RoomWebSocketClient(
    private val okHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _wsState = MutableStateFlow(RoomWsState.DISCONNECTED)
    val wsState: StateFlow<RoomWsState> = _wsState.asStateFlow()

    private val _events = MutableSharedFlow<RoomSignalEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RoomSignalEvent> = _events.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null

    @Volatile
    private var shouldStayConnected = false

    @Volatile
    private var currentPrefix = ""

    @Volatile
    private var currentRoomId = ""

    @Volatile
    private var currentDeviceId = ""

    private var reconnectAttempt = 0

    fun connect(apiPrefix: String, roomId: String, deviceId: String) {
        disconnect()
        currentPrefix = apiPrefix
        currentRoomId = roomId
        currentDeviceId = deviceId
        shouldStayConnected = true
        reconnectAttempt = 0
        openSocket()
    }

    fun disconnect() {
        shouldStayConnected = false
        reconnectJob?.cancel()
        reconnectJob = null
        pingJob?.cancel()
        pingJob = null
        webSocket?.close(1000, "Leaving room")
        webSocket = null
        _wsState.value = RoomWsState.DISCONNECTED
    }

    fun sendOffer(targetDeviceId: String, sdp: String) {
        sendJson(
            JSONObject().apply {
                put("type", "offer")
                put("target", targetDeviceId)
                put("sdp", sdp)
            }
        )
    }

    fun sendAnswer(targetDeviceId: String, sdp: String) {
        sendJson(
            JSONObject().apply {
                put("type", "answer")
                put("target", targetDeviceId)
                put("sdp", sdp)
            }
        )
    }

    fun sendIce(targetDeviceId: String, candidate: IceCandidate) {
        val candidateJson = JSONObject().apply {
            put("candidate", candidate.sdp)
            put("sdpMid", candidate.sdpMid ?: "")
            put("sdpMLineIndex", candidate.sdpMLineIndex)
        }
        sendJson(
            JSONObject().apply {
                put("type", "ice")
                put("target", targetDeviceId)
                put("candidate", candidateJson)
            }
        )
    }

    fun sendMediaState(muted: Boolean, screen: Boolean) {
        sendJson(
            JSONObject().apply {
                put("type", "media_state")
                put("muted", muted)
                put("screen", screen)
            }
        )
    }

    fun sendEndPrivateCall(roomId: String) {
        sendJson(
            JSONObject().apply {
                put("type", "end_private_call")
                put("room_id", roomId)
            }
        )
    }

    private fun sendJson(json: JSONObject) {
        webSocket?.send(json.toString())
    }

    private fun openSocket() {
        if (!shouldStayConnected || currentRoomId.isBlank() || currentDeviceId.isBlank()) return
        _wsState.value = if (reconnectAttempt == 0) RoomWsState.CONNECTING else RoomWsState.RECONNECTING

        val url = AppConfig.buildWsUrl(currentPrefix, "/ws/room/$currentRoomId/$currentDeviceId")
        val request = Request.Builder().url(url).build()

        val ws = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (this@RoomWebSocketClient.webSocket != webSocket) return
                    reconnectAttempt = 0
                    _wsState.value = RoomWsState.CONNECTED
                    startHeartbeat(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (this@RoomWebSocketClient.webSocket != webSocket) return
                    val trimmed = text.trim()
                    if (trimmed.equals("pong", ignoreCase = true)) return
                    if (trimmed.contains("User not registered", ignoreCase = true)) {
                        handleFatalClose(RoomSignalEvent.UserNotRegistered(trimmed))
                        return
                    }
                    parseMessage(trimmed)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (this@RoomWebSocketClient.webSocket != webSocket) return
                    pingJob?.cancel()
                    this@RoomWebSocketClient.webSocket = null
                    when {
                        reason.contains("User not registered", ignoreCase = true) ||
                            reason.contains("User not found", ignoreCase = true) -> {
                            handleFatalClose(RoomSignalEvent.UserNotRegistered(reason))
                        }
                        reason.contains("call_ended", ignoreCase = true) ||
                            reason.contains("private_call_ended", ignoreCase = true) -> {
                            handleFatalClose(RoomSignalEvent.PrivateCallEnded)
                        }
                        reason.contains("room_closed", ignoreCase = true) ||
                            reason.contains("closed by owner", ignoreCase = true) -> {
                            handleFatalClose(RoomSignalEvent.RoomClosedByOwner)
                        }
                        else -> scheduleReconnect()
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (this@RoomWebSocketClient.webSocket != webSocket) return
                    pingJob?.cancel()
                    this@RoomWebSocketClient.webSocket = null
                    val detail = response?.message.orEmpty() + " " + t.message.orEmpty()
                    if (detail.contains("User not registered", ignoreCase = true) ||
                        response?.code == 404
                    ) {
                        handleFatalClose(RoomSignalEvent.UserNotRegistered("User not registered"))
                        return
                    }
                    scheduleReconnect()
                }
            }
        )
        webSocket = ws
    }

    private fun parseMessage(raw: String) {
        runCatching {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "pong" -> Unit
                "room_state" -> {
                    val ownerId = json.optString("owner_id")
                    val sharers = mutableSetOf<String>()
                    json.optString("active_screen_sharer").takeIf { it.isNotBlank() }?.let { sharers.add(it) }
                    json.optJSONArray("active_screen_sharers")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            arr.optString(i).takeIf { it.isNotBlank() }?.let { sharers.add(it) }
                        }
                    }
                    val peersArray = json.optJSONArray("peers")
                    val peers = buildList {
                        if (peersArray != null) {
                            for (i in 0 until peersArray.length()) {
                                val p = peersArray.optJSONObject(i) ?: continue
                                val id = p.optString("device_id")
                                if (id.isNotBlank()) {
                                    val screen = p.optBoolean("screen", false)
                                    if (screen) sharers.add(id)
                                    add(
                                        RoomPeer(
                                            deviceId = id,
                                            username = p.optString("username").ifBlank { "Player" },
                                            displayName = p.optString("display_name").ifBlank { null },
                                            avatarUrl = p.optString("avatar_url").ifBlank { null },
                                            muted = p.optBoolean("muted", false),
                                            screen = screen
                                        )
                                    )
                                }
                            }
                        }
                    }
                    _events.tryEmit(RoomSignalEvent.RoomState(ownerId, sharers, peers))
                }
                "peer_joined" -> {
                    val id = json.optString("device_id")
                    if (id.isNotBlank()) {
                        _events.tryEmit(
                            RoomSignalEvent.PeerJoined(
                                RoomPeer(
                                    deviceId = id,
                                    username = json.optString("username").ifBlank { "Player" },
                                    displayName = json.optString("display_name").ifBlank { null },
                                    avatarUrl = json.optString("avatar_url").ifBlank { null },
                                    muted = json.optBoolean("muted", false),
                                    screen = json.optBoolean("screen", false)
                                )
                            )
                        )
                    }
                }
                "peer_left" -> {
                    val id = json.optString("device_id").ifBlank { json.optString("sender") }
                    if (id.isNotBlank()) {
                        _events.tryEmit(RoomSignalEvent.PeerLeft(id))
                    }
                }
                "profile_updated", "peer_updated" -> {
                    val id = json.optString("device_id").ifBlank { json.optString("sender") }
                    if (id.isNotBlank()) {
                        _events.tryEmit(
                            RoomSignalEvent.PeerProfileUpdated(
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
                "media_state" -> {
                    val id = json.optString("device_id").ifBlank { json.optString("sender") }
                    if (id.isNotBlank()) {
                        _events.tryEmit(
                            RoomSignalEvent.MediaState(
                                deviceId = id,
                                muted = json.optBoolean("muted", false),
                                screen = json.optBoolean("screen", false)
                            )
                        )
                    }
                }
                "offer" -> {
                    val sender = json.optString("sender")
                    val sdp = extractSdp(json)
                    if (sender.isNotBlank() && sdp.isNotBlank()) {
                        _events.tryEmit(RoomSignalEvent.Offer(sender, sdp))
                    }
                }
                "answer" -> {
                    val sender = json.optString("sender")
                    val sdp = extractSdp(json)
                    if (sender.isNotBlank() && sdp.isNotBlank()) {
                        _events.tryEmit(RoomSignalEvent.Answer(sender, sdp))
                    }
                }
                "ice" -> {
                    val sender = json.optString("sender")
                    val candidate = extractIceCandidate(json)
                    if (sender.isNotBlank() && candidate != null) {
                        _events.tryEmit(RoomSignalEvent.Ice(sender, candidate))
                    }
                }
                "screen_share_rejected" -> {
                    val reason = json.optString("reason")
                        .ifBlank { "Could not start screen share" }
                    _events.tryEmit(RoomSignalEvent.ScreenShareRejected(reason))
                }
                "room_closed_by_owner", "room_closed" -> {
                    handleFatalClose(RoomSignalEvent.RoomClosedByOwner)
                }
                "call_ended", "private_call_ended", "end_private_call" -> {
                    handleFatalClose(RoomSignalEvent.PrivateCallEnded)
                }
                "error" -> {
                    val msg = json.optString("message").ifBlank { json.optString("detail") }
                    if (msg.contains("User not registered", ignoreCase = true) ||
                        msg.contains("User not found", ignoreCase = true)
                    ) {
                        handleFatalClose(RoomSignalEvent.UserNotRegistered(msg))
                    }
                }
            }
        }
    }

    private fun extractSdp(json: JSONObject): String {
        val raw = json.opt("sdp") ?: return ""
        return when (raw) {
            is String -> raw
            is JSONObject -> raw.optString("sdp")
            else -> raw.toString()
        }
    }

    private fun extractIceCandidate(json: JSONObject): IceCandidate? {
        val raw = json.opt("candidate") ?: return null
        val candObj = when (raw) {
            is JSONObject -> raw
            is String -> runCatching { JSONObject(raw) }.getOrNull()
            else -> null
        } ?: return null

        val sdp = candObj.optString("candidate")
        if (sdp.isBlank()) return null
        val sdpMid = candObj.optString("sdpMid").ifBlank { "0" }
        val sdpMLineIndex = candObj.optInt("sdpMLineIndex", 0)
        return IceCandidate(sdpMid, sdpMLineIndex, sdp)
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

    private fun handleFatalClose(event: RoomSignalEvent) {
        shouldStayConnected = false
        pingJob?.cancel()
        reconnectJob?.cancel()
        webSocket?.close(1000, "Closed")
        webSocket = null
        _wsState.value = RoomWsState.DISCONNECTED
        _events.tryEmit(event)
    }

    private fun scheduleReconnect() {
        if (!shouldStayConnected) {
            _wsState.value = RoomWsState.DISCONNECTED
            return
        }
        _wsState.value = RoomWsState.RECONNECTING
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffSec = min(16L, 1L shl min(reconnectAttempt, 4))
            reconnectAttempt++
            delay(backoffSec * 1000L)
            if (shouldStayConnected) {
                openSocket()
            }
        }
    }
}
