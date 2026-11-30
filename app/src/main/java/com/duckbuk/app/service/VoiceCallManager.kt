package com.duckbuk.app.service

import android.content.Context
import android.content.Intent
import com.duckbuk.app.data.ActiveVideoStream
import com.duckbuk.app.data.LocalVideoMode
import com.duckbuk.app.data.RoomPeer
import com.duckbuk.app.data.ScreenShareQuality
import com.duckbuk.app.data.UserProfile
import com.duckbuk.app.network.RoomSignalEvent
import com.duckbuk.app.network.RoomWebSocketClient
import com.duckbuk.app.network.RoomWsState
import com.duckbuk.app.webrtc.AudioRoutingController
import com.duckbuk.app.webrtc.WebRtcManager
import com.duckbuk.app.webrtc.WebRtcSignalingCallbacks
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.VideoTrack

data class VoiceRoomState(
    val isInRoom: Boolean = false,
    val roomId: String = "",
    val roomName: String = "",
    val isPrivateCall: Boolean = false,
    val privatePeerName: String = "",
    val privatePeerAvatar: String? = null,
    val ownerId: String = "",
    val myDeviceId: String = "",
    val wsState: RoomWsState = RoomWsState.DISCONNECTED,
    val peers: List<RoomPeer> = emptyList(),
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = true,
    val localVideoMode: LocalVideoMode = LocalVideoMode.NONE,
    val localVideoTrack: VideoTrack? = null,
    val remoteVideoTracks: Map<String, VideoTrack> = emptyMap(),
    val activeSharerIds: Set<String> = emptySet()
) {
    val isOwner: Boolean
        get() = ownerId.isNotBlank() && ownerId == myDeviceId

    val isLocalScreenSharing: Boolean
        get() = localVideoMode == LocalVideoMode.SCREEN

    val isLocalCameraSharing: Boolean
        get() = localVideoMode == LocalVideoMode.CAMERA

    val isLocalStreaming: Boolean
        get() = localVideoMode != LocalVideoMode.NONE

    fun videoTrackForPeer(peerId: String): VideoTrack? {
        return if (peerId == myDeviceId) localVideoTrack else remoteVideoTracks[peerId]
    }

    fun isPeerStreaming(peerId: String): Boolean {
        return if (peerId == myDeviceId) {
            isLocalStreaming
        } else {
            activeSharerIds.contains(peerId) || remoteVideoTracks.containsKey(peerId)
        }
    }

    val activeVideoStreams: List<ActiveVideoStream>
        get() {
            val streams = mutableListOf<ActiveVideoStream>()
            val peerById = peers.associateBy { it.deviceId }

            if (isLocalStreaming) {
                val me = peerById[myDeviceId]
                streams.add(
                    ActiveVideoStream(
                        peerId = myDeviceId,
                        username = me?.username ?: "You",
                        displayName = me?.effectiveDisplayName ?: "You",
                        avatarUrl = me?.avatarUrl,
                        videoTrack = localVideoTrack,
                        isLocal = true,
                        isCamera = isLocalCameraSharing
                    )
                )
            }

            val remoteIds = (activeSharerIds + remoteVideoTracks.keys).filter { it != myDeviceId }
            remoteIds.forEach { peerId ->
                val peer = peerById[peerId]
                val track = remoteVideoTracks[peerId]
                if (peer != null || track != null) {
                    streams.add(
                        ActiveVideoStream(
                            peerId = peerId,
                            username = peer?.username ?: "Player",
                            displayName = peer?.effectiveDisplayName ?: "Player",
                            avatarUrl = peer?.avatarUrl,
                            videoTrack = track,
                            isLocal = false,
                            isCamera = false
                        )
                    )
                }
            }
            return streams
        }
}

sealed interface VoiceRoomOneShotEvent {
    data class ToastMessage(val message: String) : VoiceRoomOneShotEvent
    data object RoomClosedByOwner : VoiceRoomOneShotEvent
    data class PrivateCallEnded(val roomId: String) : VoiceRoomOneShotEvent
    data class PrivateCallExpired(val roomId: String) : VoiceRoomOneShotEvent
    data class PrivateCallNoAnswer(val roomId: String) : VoiceRoomOneShotEvent
    data class UserNotRegistered(val reason: String) : VoiceRoomOneShotEvent
    data object LeftRoom : VoiceRoomOneShotEvent
}

class VoiceCallManager(
    private val appContext: Context,
    private val roomWs: RoomWebSocketClient,
    private val webRtcManager: WebRtcManager,
    private val audioRoutingController: AudioRoutingController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val eglBaseContext: EglBase.Context
        get() = webRtcManager.eglBaseContext

    private val _state = MutableStateFlow(VoiceRoomState())
    val state: StateFlow<VoiceRoomState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<VoiceRoomOneShotEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<VoiceRoomOneShotEvent> = _events.asSharedFlow()

    @Volatile
    private var pendingProjectionIntent: Intent? = null

    @Volatile
    private var pendingJoinParams: PendingJoinParams? = null

    @Volatile
    private var hadRemotePeerInCurrentRoom: Boolean = false

    @Volatile
    private var isPrivateCaller: Boolean = false

    private var privateRingTimeoutJob: Job? = null

    private data class PendingJoinParams(
        val apiPrefix: String,
        val roomId: String,
        val selfProfile: UserProfile
    )

    init {
        observeRoomSignaling()
        observeWebRtcStreams()
    }

    fun joinRoom(
        apiPrefix: String,
        roomId: String,
        roomName: String,
        selfProfile: UserProfile,
        ownerIdHint: String = "",
        isPrivateCall: Boolean = false,
        privatePeerName: String = "",
        privatePeerAvatar: String? = null
    ) {
        if (_state.value.isInRoom && _state.value.roomId == roomId) return
        if (_state.value.isInRoom) {
            leaveRoomInternal(emitLeftEvent = false)
        }

        val selfPeer = RoomPeer(
            deviceId = selfProfile.deviceId,
            username = selfProfile.username,
            displayName = selfProfile.effectiveDisplayName,
            avatarUrl = selfProfile.avatarUrl,
            muted = false,
            screen = false
        )

        _state.value = VoiceRoomState(
            isInRoom = true,
            roomId = roomId,
            roomName = roomName.ifBlank { if (isPrivateCall) "Private Call" else "Room $roomId" },
            isPrivateCall = isPrivateCall,
            privatePeerName = privatePeerName,
            privatePeerAvatar = privatePeerAvatar,
            ownerId = ownerIdHint,
            myDeviceId = selfProfile.deviceId,
            wsState = RoomWsState.CONNECTING,
            peers = listOf(selfPeer),
            isMuted = false,
            isSpeakerOn = true,
            localVideoMode = LocalVideoMode.NONE
        )

        hadRemotePeerInCurrentRoom = false
        isPrivateCaller = isPrivateCall && (ownerIdHint.isBlank() || ownerIdHint == selfProfile.deviceId)
        privateRingTimeoutJob?.cancel()
        if (isPrivateCall && isPrivateCaller) {
            privateRingTimeoutJob = scope.launch {
                delay(45_000L)
                val s = _state.value
                val hasRemote = s.peers.any { it.deviceId != s.myDeviceId }
                if (s.isInRoom && s.isPrivateCall && !hasRemote) {
                    val timedOutRoomId = s.roomId
                    roomWs.sendEndPrivateCall(timedOutRoomId)
                    leaveRoomInternal(emitLeftEvent = false)
                    _events.tryEmit(VoiceRoomOneShotEvent.PrivateCallNoAnswer(timedOutRoomId))
                }
            }
        }
        pendingJoinParams = PendingJoinParams(apiPrefix, roomId, selfProfile)
        VoiceCallService.start(appContext, _state.value.roomName, isMuted = false)
    }

    fun updatePeerProfileLive(
        deviceId: String,
        username: String?,
        displayName: String?,
        avatarUrl: String?
    ) {
        _state.update { s ->
            if (!s.isInRoom) return@update s
            s.copy(
                peers = s.peers.map { p ->
                    if (p.deviceId == deviceId) {
                        p.copy(
                            username = username ?: p.username,
                            displayName = displayName ?: p.displayName,
                            avatarUrl = avatarUrl ?: p.avatarUrl
                        )
                    } else p
                }
            )
        }
    }

    fun onVoiceForegroundServiceReady() {
        scope.launch {
            val params = pendingJoinParams ?: return@launch
            pendingJoinParams = null
            if (!_state.value.isInRoom || _state.value.roomId != params.roomId) return@launch

            audioRoutingController.startVoiceCallAudio(speakerOnByDefault = true)
            webRtcManager.startSession(
                deviceId = params.selfProfile.deviceId,
                muted = _state.value.isMuted,
                signalingCallbacks = object : WebRtcSignalingCallbacks {
                    override fun onLocalOffer(targetPeerId: String, sdp: String) {
                        roomWs.sendOffer(targetPeerId, sdp)
                    }

                    override fun onLocalAnswer(targetPeerId: String, sdp: String) {
                        roomWs.sendAnswer(targetPeerId, sdp)
                    }

                    override fun onLocalIceCandidate(targetPeerId: String, candidate: IceCandidate) {
                        roomWs.sendIce(targetPeerId, candidate)
                    }

                    override fun onLocalVideoStoppedBySystem() {
                        scope.launch {
                            if (_state.value.isLocalStreaming) {
                                stopLocalVideo()
                            }
                        }
                    }
                }
            )
            roomWs.connect(params.apiPrefix, params.roomId, params.selfProfile.deviceId)
        }
    }

    fun toggleMute() {
        val current = _state.value
        if (!current.isInRoom) return
        val newMuted = !current.isMuted
        webRtcManager.setMuted(newMuted)
        roomWs.sendMediaState(muted = newMuted, screen = current.isLocalStreaming)
        VoiceCallService.update(appContext, current.roomName, newMuted)
        _state.update { s ->
            s.copy(
                isMuted = newMuted,
                peers = s.peers.map { peer ->
                    if (peer.deviceId == s.myDeviceId) {
                        peer.copy(muted = newMuted, isSpeaking = if (newMuted) false else peer.isSpeaking)
                    } else {
                        peer
                    }
                }
            )
        }
    }

    fun toggleSpeaker() {
        val current = _state.value
        if (!current.isInRoom) return
        val newSpeaker = !current.isSpeakerOn
        audioRoutingController.setSpeakerEnabled(newSpeaker)
        _state.update { it.copy(isSpeakerOn = newSpeaker) }
    }

    fun startScreenShareWithProjection(projectionData: Intent) {
        val current = _state.value
        if (!current.isInRoom) return
        pendingProjectionIntent = projectionData
        ScreenShareService.start(appContext, current.roomName)
    }

    fun onScreenShareServiceStarted() {
        scope.launch {
            val projectionData = pendingProjectionIntent
            pendingProjectionIntent = null
            val current = _state.value
            if (!current.isInRoom || projectionData == null) {
                ScreenShareService.stop(appContext)
                return@launch
            }
            // Locked silently at smooth 480p @ 24fps
            val started = webRtcManager.startScreenShare(projectionData, ScreenShareQuality.SD_480P)
            if (started) {
                roomWs.sendMediaState(muted = current.isMuted, screen = true)
                _state.update { s ->
                    s.copy(
                        localVideoMode = LocalVideoMode.SCREEN,
                        activeSharerIds = s.activeSharerIds + s.myDeviceId,
                        peers = s.peers.map { peer ->
                            if (peer.deviceId == s.myDeviceId) peer.copy(screen = true) else peer
                        }
                    )
                }
            } else {
                ScreenShareService.stop(appContext)
                _events.tryEmit(VoiceRoomOneShotEvent.ToastMessage("Could not start screen sharing"))
            }
        }
    }

    fun toggleCameraShare() {
        val current = _state.value
        if (!current.isInRoom) return
        if (current.isLocalCameraSharing) {
            stopLocalVideo()
            return
        }
        ScreenShareService.stop(appContext)
        // Locked silently at smooth 480p @ 24fps
        val started = webRtcManager.startCameraShare(
            useFrontCamera = true,
            quality = ScreenShareQuality.SD_480P
        )
        if (started) {
            roomWs.sendMediaState(muted = current.isMuted, screen = true)
            _state.update { s ->
                s.copy(
                    localVideoMode = LocalVideoMode.CAMERA,
                    activeSharerIds = s.activeSharerIds + s.myDeviceId,
                    peers = s.peers.map { peer ->
                        if (peer.deviceId == s.myDeviceId) peer.copy(screen = true) else peer
                    }
                )
            }
        } else {
            _events.tryEmit(VoiceRoomOneShotEvent.ToastMessage("Could not start camera"))
        }
    }

    fun switchCamera() {
        if (_state.value.isLocalCameraSharing) {
            webRtcManager.switchCamera()
        }
    }

    fun stopLocalVideo() {
        val current = _state.value
        pendingProjectionIntent = null
        webRtcManager.stopLocalVideo()
        ScreenShareService.stop(appContext)
        if (current.isInRoom && current.isLocalStreaming) {
            roomWs.sendMediaState(muted = current.isMuted, screen = false)
        }
        _state.update { s ->
            s.copy(
                localVideoMode = LocalVideoMode.NONE,
                activeSharerIds = s.activeSharerIds - s.myDeviceId,
                peers = s.peers.map { peer ->
                    if (peer.deviceId == s.myDeviceId) peer.copy(screen = false) else peer
                }
            )
        }
    }

    fun leaveRoom() {
        val current = _state.value
        if (current.isInRoom && current.isPrivateCall && current.roomId.isNotBlank()) {
            // Signal the other person immediately so the entire private call session ends
            roomWs.sendEndPrivateCall(current.roomId)
        }
        leaveRoomInternal(emitLeftEvent = true)
    }

    private fun leaveRoomInternal(emitLeftEvent: Boolean) {
        privateRingTimeoutJob?.cancel()
        privateRingTimeoutJob = null
        hadRemotePeerInCurrentRoom = false
        isPrivateCaller = false
        pendingJoinParams = null
        pendingProjectionIntent = null
        roomWs.disconnect()
        webRtcManager.endSession()
        audioRoutingController.stopVoiceCallAudio()
        ScreenShareService.stop(appContext)
        VoiceCallService.stop(appContext)
        _state.value = VoiceRoomState()
        if (emitLeftEvent) {
            _events.tryEmit(VoiceRoomOneShotEvent.LeftRoom)
        }
    }

    private fun observeRoomSignaling() {
        scope.launch {
            roomWs.wsState.collect { wsState ->
                _state.update { s ->
                    if (s.isInRoom) s.copy(wsState = wsState) else s
                }
            }
        }

        scope.launch {
            roomWs.events.collect { event ->
                val current = _state.value
                if (!current.isInRoom && event !is RoomSignalEvent.UserNotRegistered) return@collect

                when (event) {
                    is RoomSignalEvent.RoomState -> {
                        val mergedPeers = buildMergedPeers(current, event.peers)
                        val hasRemotePeer = mergedPeers.any { it.deviceId != current.myDeviceId }
                        val resolvedOwner = event.ownerId.ifBlank { current.ownerId }
                        val callerNow = current.isPrivateCall && (resolvedOwner == current.myDeviceId)

                        // If callee joins a private call and caller already left (0 remote peers),
                        // never stay stuck in an empty "Ringing..." room — expire immediately!
                        if (current.isPrivateCall && !callerNow && !hasRemotePeer) {
                            val expiredRoomId = current.roomId
                            leaveRoomInternal(emitLeftEvent = false)
                            _events.tryEmit(VoiceRoomOneShotEvent.PrivateCallExpired(expiredRoomId))
                            return@collect
                        }

                        if (hasRemotePeer) {
                            hadRemotePeerInCurrentRoom = true
                            privateRingTimeoutJob?.cancel()
                            privateRingTimeoutJob = null
                        }
                        val sharers = buildSet {
                            addAll(event.activeScreenSharers)
                            if (current.isLocalStreaming) add(current.myDeviceId)
                        }
                        _state.update { s ->
                            s.copy(
                                ownerId = resolvedOwner,
                                activeSharerIds = sharers,
                                peers = mergedPeers
                            )
                        }
                        event.peers.forEach { peer ->
                            if (peer.deviceId != current.myDeviceId) {
                                webRtcManager.createOfferForPeer(peer.deviceId)
                            }
                        }
                        roomWs.sendMediaState(
                            muted = current.isMuted,
                            screen = current.isLocalStreaming
                        )
                    }

                    is RoomSignalEvent.PeerJoined -> {
                        if (event.peer.deviceId != current.myDeviceId) {
                            hadRemotePeerInCurrentRoom = true
                            privateRingTimeoutJob?.cancel()
                            privateRingTimeoutJob = null
                        }
                        _state.update { s ->
                            val exists = s.peers.any { it.deviceId == event.peer.deviceId }
                            val updatedPeers = if (exists) {
                                s.peers.map {
                                    if (it.deviceId == event.peer.deviceId) event.peer else it
                                }
                            } else {
                                s.peers + event.peer
                            }
                            s.copy(
                                peers = updatedPeers,
                                activeSharerIds = if (event.peer.screen) {
                                    s.activeSharerIds + event.peer.deviceId
                                } else {
                                    s.activeSharerIds
                                }
                            )
                        }
                    }

                    is RoomSignalEvent.PeerLeft -> {
                        webRtcManager.removePeer(event.deviceId)
                        val remainingPeers = current.peers.filterNot { it.deviceId == event.deviceId }
                        val remainingRemoteCount = remainingPeers.count { it.deviceId != current.myDeviceId }

                        // In a private call, if the other participant hangs up so no remote peers remain,
                        // terminate the entire private call session immediately!
                        if (current.isPrivateCall && hadRemotePeerInCurrentRoom && remainingRemoteCount == 0) {
                            val endedRoomId = current.roomId
                            leaveRoomInternal(emitLeftEvent = false)
                            _events.tryEmit(VoiceRoomOneShotEvent.PrivateCallEnded(endedRoomId))
                        } else {
                            _state.update { s ->
                                s.copy(
                                    peers = s.peers.filterNot { it.deviceId == event.deviceId },
                                    activeSharerIds = s.activeSharerIds - event.deviceId
                                )
                            }
                        }
                    }

                    is RoomSignalEvent.PeerProfileUpdated -> {
                        updatePeerProfileLive(
                            deviceId = event.deviceId,
                            username = event.username,
                            displayName = event.displayName,
                            avatarUrl = event.avatarUrl
                        )
                    }

                    is RoomSignalEvent.MediaState -> {
                        if (!event.screen) {
                            webRtcManager.clearRemoteVideoForPeer(event.deviceId)
                        }
                        _state.update { s ->
                            val updatedSharers = if (event.screen) {
                                s.activeSharerIds + event.deviceId
                            } else {
                                s.activeSharerIds - event.deviceId
                            }
                            s.copy(
                                activeSharerIds = updatedSharers,
                                peers = s.peers.map { peer ->
                                    if (peer.deviceId == event.deviceId) {
                                        peer.copy(
                                            muted = event.muted,
                                            screen = event.screen,
                                            isSpeaking = if (event.muted) false else peer.isSpeaking
                                        )
                                    } else {
                                        peer
                                    }
                                }
                            )
                        }
                    }

                    is RoomSignalEvent.Offer -> {
                        webRtcManager.handleRemoteOffer(event.senderId, event.sdp)
                    }

                    is RoomSignalEvent.Answer -> {
                        webRtcManager.handleRemoteAnswer(event.senderId, event.sdp)
                    }

                    is RoomSignalEvent.Ice -> {
                        webRtcManager.handleRemoteIce(event.senderId, event.candidate)
                    }

                    is RoomSignalEvent.ScreenShareRejected -> {
                        stopLocalVideo()
                        _events.tryEmit(VoiceRoomOneShotEvent.ToastMessage(event.reason))
                    }

                    RoomSignalEvent.RoomClosedByOwner -> {
                        val wasPrivate = current.isPrivateCall
                        val closedRoomId = current.roomId
                        leaveRoomInternal(emitLeftEvent = false)
                        if (wasPrivate) {
                            _events.tryEmit(VoiceRoomOneShotEvent.PrivateCallEnded(closedRoomId))
                        } else {
                            _events.tryEmit(VoiceRoomOneShotEvent.RoomClosedByOwner)
                        }
                    }

                    RoomSignalEvent.PrivateCallEnded -> {
                        val closedRoomId = current.roomId
                        leaveRoomInternal(emitLeftEvent = false)
                        _events.tryEmit(VoiceRoomOneShotEvent.PrivateCallEnded(closedRoomId))
                    }

                    is RoomSignalEvent.UserNotRegistered -> {
                        leaveRoomInternal(emitLeftEvent = false)
                        _events.tryEmit(VoiceRoomOneShotEvent.UserNotRegistered(event.reason))
                    }
                }
            }
        }
    }

    private fun observeWebRtcStreams() {
        scope.launch {
            webRtcManager.localVideoTrackFlow.collect { track ->
                _state.update { it.copy(localVideoTrack = track) }
            }
        }
        scope.launch {
            webRtcManager.remoteVideoTracks.collect { trackMap ->
                _state.update { s ->
                    s.copy(
                        remoteVideoTracks = trackMap,
                        activeSharerIds = s.activeSharerIds + trackMap.keys
                    )
                }
            }
        }
        scope.launch {
            webRtcManager.speakingPeerIds.collect { speakingSet ->
                _state.update { s ->
                    if (!s.isInRoom) s
                    else s.copy(
                        peers = s.peers.map { peer ->
                            val speakingNow = !peer.muted && speakingSet.contains(peer.deviceId)
                            if (peer.isSpeaking == speakingNow) peer else peer.copy(isSpeaking = speakingNow)
                        }
                    )
                }
            }
        }
    }

    private fun buildMergedPeers(current: VoiceRoomState, serverPeers: List<RoomPeer>): List<RoomPeer> {
        val byId = LinkedHashMap<String, RoomPeer>()
        val selfExisting = current.peers.firstOrNull { it.deviceId == current.myDeviceId }
        if (selfExisting != null) {
            byId[selfExisting.deviceId] = selfExisting.copy(
                muted = current.isMuted,
                screen = current.isLocalStreaming
            )
        }
        serverPeers.forEach { p ->
            if (p.deviceId == current.myDeviceId) {
                byId[p.deviceId] = p.copy(
                    displayName = p.displayName ?: selfExisting?.displayName,
                    muted = current.isMuted,
                    screen = current.isLocalStreaming
                )
            } else {
                byId[p.deviceId] = p
            }
        }
        return byId.values.toList()
    }
}
