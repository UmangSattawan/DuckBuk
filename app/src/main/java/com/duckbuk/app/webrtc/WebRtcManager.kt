package com.duckbuk.app.webrtc

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.util.DisplayMetrics
import android.view.WindowManager
import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.LocalVideoMode
import com.duckbuk.app.data.ScreenShareQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

interface WebRtcSignalingCallbacks {
    fun onLocalOffer(targetPeerId: String, sdp: String)
    fun onLocalAnswer(targetPeerId: String, sdp: String)
    fun onLocalIceCandidate(targetPeerId: String, candidate: IceCandidate)
    fun onLocalVideoStoppedBySystem()
}

class WebRtcManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val eglBase: EglBase by lazy {
        runCatching { EglBase.create() }
            .getOrElse { EglBase.create(null, EglBase.CONFIG_PLAIN) }
    }
    val eglBaseContext: EglBase.Context
        get() = eglBase.eglBaseContext

    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private var activeVideoCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val pendingRemoteIce = ConcurrentHashMap<String, MutableList<IceCandidate>>()
    private val videoSenders = ConcurrentHashMap<String, RtpSender>()
    private val lastPeerAudioEnergy = ConcurrentHashMap<String, Double>()

    @Volatile
    private var myDeviceId: String = ""

    @Volatile
    private var callbacks: WebRtcSignalingCallbacks? = null

    @Volatile
    private var isMuted: Boolean = false

    @Volatile
    private var localVideoMode: LocalVideoMode = LocalVideoMode.NONE

    @Volatile
    private var currentQuality: ScreenShareQuality = ScreenShareQuality.SD_480P

    @Volatile
    private var lastLocalSpeechTimestampMs: Long = 0L

    private var statsJob: Job? = null

    private val _localVideoTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrackFlow: StateFlow<VideoTrack?> = _localVideoTrackFlow.asStateFlow()

    // Supports UNLIMITED simultaneous remote screen/camera streams keyed by peerId!
    private val _remoteVideoTracks = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = _remoteVideoTracks.asStateFlow()

    private val _speakingPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val speakingPeerIds: StateFlow<Set<String>> = _speakingPeerIds.asStateFlow()

    private val iceServers: List<PeerConnection.IceServer> by lazy {
        AppConfig.STUN_SERVERS.map { url ->
            PeerConnection.IceServer.builder(url).createIceServer()
        }
    }

    @Synchronized
    private fun ensureFactoryInitialized() {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        // Tap WebRTC's own microphone PCM stream to detect local speaking amplitude with ZERO AudioRecord conflict
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .setSamplesReadyCallback { audioSamples ->
                if (!isMuted) {
                    val rms = computePcm16Rms(audioSamples.data)
                    if (rms > 650.0) {
                        lastLocalSpeechTimestampMs = System.currentTimeMillis()
                    }
                }
            }
            .createAudioDeviceModule()
        audioDeviceModule = adm

        val encoderFactory = DefaultVideoEncoderFactory(
            eglBaseContext,
            /* enableIntelVp8Encoder = */ true,
            /* enableH264HighProfile = */ false
        )
        val decoderFactory = DefaultVideoDecoderFactory(eglBaseContext)

        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
    }

    @Synchronized
    fun startSession(
        deviceId: String,
        muted: Boolean,
        signalingCallbacks: WebRtcSignalingCallbacks
    ) {
        ensureFactoryInitialized()
        myDeviceId = deviceId
        isMuted = muted
        callbacks = signalingCallbacks
        lastPeerAudioEnergy.clear()

        val pcf = factory ?: return
        if (localAudioTrack == null) {
            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
            }
            localAudioSource = pcf.createAudioSource(audioConstraints)
            localAudioTrack = pcf.createAudioTrack("duckbuk_audio_$deviceId", localAudioSource)
                .apply { setEnabled(!muted) }
        } else {
            localAudioTrack?.setEnabled(!muted)
        }

        startAudioStatsLoop()
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        localAudioTrack?.setEnabled(!muted)
        if (muted) {
            lastLocalSpeechTimestampMs = 0L
            _speakingPeerIds.value = _speakingPeerIds.value - myDeviceId
        }
    }

    fun createOfferForPeer(peerId: String) {
        if (peerId.isBlank() || peerId == myDeviceId) return
        val pc = ensurePeerConnection(peerId) ?: return
        createAndSendOffer(peerId, pc)
    }

    fun handleRemoteOffer(peerId: String, rawSdp: String) {
        if (peerId.isBlank() || peerId == myDeviceId) return
        val pc = ensurePeerConnection(peerId) ?: return
        val cappedSdp = SdpUtils.capOpusBitrate(rawSdp, 24_000)
        val offerDesc = SessionDescription(SessionDescription.Type.OFFER, cappedSdp)

        val applyOfferAndAnswer: () -> Unit = {
            pc.setRemoteDescription(
                SimpleSdpObserver(
                    onSetSuccessAction = {
                        drainPendingIce(peerId, pc)
                        pc.createAnswer(
                            SimpleSdpObserver(
                                onCreateSuccessAction = { answer ->
                                    val cappedAnswer = SessionDescription(
                                        answer.type,
                                        SdpUtils.capOpusBitrate(answer.description, 24_000)
                                    )
                                    pc.setLocalDescription(
                                        SimpleSdpObserver(
                                            onSetSuccessAction = {
                                                callbacks?.onLocalAnswer(peerId, cappedAnswer.description)
                                            }
                                        ),
                                        cappedAnswer
                                    )
                                }
                            ),
                            buildMediaConstraints()
                        )
                    }
                ),
                offerDesc
            )
        }

        val currentState = pc.signalingState()
        if (currentState == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
            if (myDeviceId > peerId) {
                return
            }
            pc.setLocalDescription(
                SimpleSdpObserver(
                    onSetSuccessAction = { applyOfferAndAnswer() }
                ),
                SessionDescription(SessionDescription.Type.ROLLBACK, "")
            )
        } else {
            applyOfferAndAnswer()
        }
    }

    fun handleRemoteAnswer(peerId: String, rawSdp: String) {
        val pc = peerConnections[peerId] ?: return
        if (pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) return
        val cappedSdp = SdpUtils.capOpusBitrate(rawSdp, 24_000)
        val answerDesc = SessionDescription(SessionDescription.Type.ANSWER, cappedSdp)
        pc.setRemoteDescription(
            SimpleSdpObserver(
                onSetSuccessAction = { drainPendingIce(peerId, pc) }
            ),
            answerDesc
        )
    }

    fun handleRemoteIce(peerId: String, candidate: IceCandidate) {
        val pc = peerConnections[peerId]
        if (pc == null || pc.remoteDescription == null) {
            pendingRemoteIce.getOrPut(peerId) { mutableListOf() }.add(candidate)
        } else {
            runCatching { pc.addIceCandidate(candidate) }
        }
    }

    @Synchronized
    fun startScreenShare(
        mediaProjectionIntent: Intent,
        quality: ScreenShareQuality = ScreenShareQuality.SD_480P
    ): Boolean {
        ensureFactoryInitialized()
        val pcf = factory ?: return false
        stopLocalVideoInternal(renegotiate = false)

        return runCatching {
            currentQuality = quality
            localVideoMode = LocalVideoMode.SCREEN
            val (width, height) = computeScreenDimensions(quality)

            val capturer = ScreenCapturerAndroid(
                mediaProjectionIntent,
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        scope.launch {
                            stopLocalVideo()
                            callbacks?.onLocalVideoStoppedBySystem()
                        }
                    }
                }
            )
            val helper = SurfaceTextureHelper.create("DuckBukScreenThread", eglBaseContext)
            val source = pcf.createVideoSource(true)
            capturer.initialize(helper, appContext, source.capturerObserver)
            capturer.startCapture(width, height, quality.fps)
            source.adaptOutputFormat(width, height, quality.fps)

            val track = pcf.createVideoTrack("duckbuk_video_${myDeviceId}_${System.currentTimeMillis()}", source)
            track.setEnabled(true)

            activeVideoCapturer = capturer
            surfaceTextureHelper = helper
            localVideoSource = source
            localVideoTrack = track
            _localVideoTrackFlow.value = track

            attachVideoTrackAndRenegotiate(track, quality)
            true
        }.getOrElse {
            stopLocalVideoInternal(renegotiate = false)
            false
        }
    }

    @Synchronized
    fun startCameraShare(
        useFrontCamera: Boolean = true,
        quality: ScreenShareQuality = ScreenShareQuality.SD_480P
    ): Boolean {
        ensureFactoryInitialized()
        val pcf = factory ?: return false
        stopLocalVideoInternal(renegotiate = false)

        return runCatching {
            val enumerator = Camera2Enumerator(appContext)
            val deviceNames = enumerator.deviceNames
            val chosenName = deviceNames.firstOrNull {
                if (useFrontCamera) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
            } ?: deviceNames.firstOrNull() ?: return false

            val capturer = enumerator.createCapturer(chosenName, null) ?: return false

            currentQuality = quality
            localVideoMode = LocalVideoMode.CAMERA
            val (width, height) = 480 to 640

            val helper = SurfaceTextureHelper.create("DuckBukCameraThread", eglBaseContext)
            val source = pcf.createVideoSource(false)
            capturer.initialize(helper, appContext, source.capturerObserver)
            capturer.startCapture(width, height, quality.fps)
            source.adaptOutputFormat(width, height, quality.fps)

            val track = pcf.createVideoTrack("duckbuk_cam_${myDeviceId}_${System.currentTimeMillis()}", source)
            track.setEnabled(true)

            activeVideoCapturer = capturer
            surfaceTextureHelper = helper
            localVideoSource = source
            localVideoTrack = track
            _localVideoTrackFlow.value = track

            attachVideoTrackAndRenegotiate(track, quality)
            true
        }.getOrElse {
            stopLocalVideoInternal(renegotiate = false)
            false
        }
    }

    @Synchronized
    fun switchCamera() {
        val cam = activeVideoCapturer as? CameraVideoCapturer ?: return
        runCatching { cam.switchCamera(null) }
    }

    @Synchronized
    fun updateVideoQuality(quality: ScreenShareQuality) {
        currentQuality = quality
        val capturer = activeVideoCapturer ?: return
        val source = localVideoSource ?: return
        val (width, height) = if (localVideoMode == LocalVideoMode.CAMERA) {
            480 to 640
        } else {
            computeScreenDimensions(quality)
        }
        runCatching {
            capturer.changeCaptureFormat(width, height, quality.fps)
            source.adaptOutputFormat(width, height, quality.fps)
            videoSenders.values.forEach { sender ->
                applyVideoBitrateCap(sender, quality)
            }
        }
    }

    @Synchronized
    fun stopLocalVideo() {
        stopLocalVideoInternal(renegotiate = true)
    }

    private fun attachVideoTrackAndRenegotiate(track: VideoTrack, quality: ScreenShareQuality) {
        val streamId = "duckbuk_stream_$myDeviceId"
        peerConnections.forEach { (peerId, pc) ->
            val existingSender = videoSenders[peerId]
            if (existingSender != null) {
                runCatching { existingSender.setTrack(track, false) }
                applyVideoBitrateCap(existingSender, quality)
            } else {
                val sender = runCatching { pc.addTrack(track, listOf(streamId)) }.getOrNull()
                if (sender != null) {
                    videoSenders[peerId] = sender
                    applyVideoBitrateCap(sender, quality)
                }
            }
            createAndSendOffer(peerId, pc)
        }
    }

    private fun stopLocalVideoInternal(renegotiate: Boolean) {
        localVideoMode = LocalVideoMode.NONE
        _localVideoTrackFlow.value = null

        val peersToRenegotiate = mutableListOf<Pair<String, PeerConnection>>()
        videoSenders.forEach { (peerId, sender) ->
            val pc = peerConnections[peerId]
            if (pc != null) {
                runCatching { pc.removeTrack(sender) }
                if (renegotiate) {
                    peersToRenegotiate.add(peerId to pc)
                }
            }
        }
        videoSenders.clear()

        runCatching { activeVideoCapturer?.stopCapture() }
        runCatching { activeVideoCapturer?.dispose() }
        activeVideoCapturer = null

        runCatching { localVideoTrack?.setEnabled(false) }
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null

        runCatching { localVideoSource?.dispose() }
        localVideoSource = null

        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null

        peersToRenegotiate.forEach { (peerId, pc) ->
            createAndSendOffer(peerId, pc)
        }
    }

    fun clearRemoteVideoForPeer(peerId: String) {
        _remoteVideoTracks.update { current ->
            if (current.containsKey(peerId)) current - peerId else current
        }
    }

    @Synchronized
    fun removePeer(peerId: String) {
        videoSenders.remove(peerId)
        pendingRemoteIce.remove(peerId)
        lastPeerAudioEnergy.remove(peerId)
        clearRemoteVideoForPeer(peerId)
        _speakingPeerIds.value = _speakingPeerIds.value - peerId
        peerConnections.remove(peerId)?.let { pc ->
            runCatching { pc.close() }
            runCatching { pc.dispose() }
        }
    }

    @Synchronized
    fun endSession() {
        statsJob?.cancel()
        statsJob = null

        stopLocalVideoInternal(renegotiate = false)
        _remoteVideoTracks.value = emptyMap()
        _speakingPeerIds.value = emptySet()
        lastPeerAudioEnergy.clear()
        lastLocalSpeechTimestampMs = 0L

        val allPeers = peerConnections.keys.toList()
        allPeers.forEach { peerId ->
            peerConnections.remove(peerId)?.let { pc ->
                runCatching { pc.close() }
                runCatching { pc.dispose() }
            }
        }
        peerConnections.clear()
        videoSenders.clear()
        pendingRemoteIce.clear()

        runCatching { localAudioTrack?.setEnabled(false) }
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null

        runCatching { localAudioSource?.dispose() }
        localAudioSource = null

        callbacks = null
    }

    @Synchronized
    private fun ensurePeerConnection(peerId: String): PeerConnection? {
        peerConnections[peerId]?.let { existing ->
            val state = runCatching { existing.connectionState() }.getOrNull()
            val iceState = runCatching { existing.iceConnectionState() }.getOrNull()
            if (state != PeerConnection.PeerConnectionState.CLOSED &&
                state != PeerConnection.PeerConnectionState.FAILED &&
                iceState != PeerConnection.IceConnectionState.CLOSED
            ) {
                return existing
            }
            removePeer(peerId)
        }
        val pcf = factory ?: return null

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        }

        val pc = pcf.createPeerConnection(
            rtcConfig,
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    callbacks?.onLocalIceCandidate(peerId, candidate)
                }

                override fun onTrack(transceiver: RtpTransceiver?) {
                    val track = transceiver?.receiver?.track() ?: return
                    if (track is VideoTrack) {
                        track.setEnabled(true)
                        _remoteVideoTracks.update { it + (peerId to track) }
                    } else if (track is AudioTrack) {
                        track.setEnabled(true)
                    }
                }

                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    val track = receiver?.track() ?: return
                    if (track is VideoTrack) {
                        track.setEnabled(true)
                        _remoteVideoTracks.update { it + (peerId to track) }
                    } else if (track is AudioTrack) {
                        track.setEnabled(true)
                    }
                }

                override fun onRemoveTrack(receiver: RtpReceiver?) {
                    if (receiver?.track() is VideoTrack) {
                        clearRemoteVideoForPeer(peerId)
                    }
                }

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                    if (state == PeerConnection.IceConnectionState.FAILED) {
                        runCatching { peerConnections[peerId]?.restartIce() }
                    }
                }

                override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
                override fun onAddStream(stream: MediaStream?) = Unit
                override fun onRemoveStream(stream: MediaStream?) = Unit
                override fun onDataChannel(channel: DataChannel?) = Unit
                override fun onRenegotiationNeeded() = Unit
            }
        ) ?: return null

        val streamId = "duckbuk_stream_$myDeviceId"
        localAudioTrack?.let { audioTrack ->
            runCatching { pc.addTrack(audioTrack, listOf(streamId)) }
        }
        localVideoTrack?.let { videoTrack ->
            val sender = runCatching { pc.addTrack(videoTrack, listOf(streamId)) }.getOrNull()
            if (sender != null) {
                videoSenders[peerId] = sender
                applyVideoBitrateCap(sender, currentQuality)
            }
        }

        peerConnections[peerId] = pc
        return pc
    }

    private fun createAndSendOffer(peerId: String, pc: PeerConnection) {
        pc.createOffer(
            SimpleSdpObserver(
                onCreateSuccessAction = { offer ->
                    val cappedOffer = SessionDescription(
                        offer.type,
                        SdpUtils.capOpusBitrate(offer.description, 24_000)
                    )
                    pc.setLocalDescription(
                        SimpleSdpObserver(
                            onSetSuccessAction = {
                                callbacks?.onLocalOffer(peerId, cappedOffer.description)
                            }
                        ),
                        cappedOffer
                    )
                }
            ),
            buildMediaConstraints()
        )
    }

    private fun drainPendingIce(peerId: String, pc: PeerConnection) {
        val queued = pendingRemoteIce.remove(peerId) ?: return
        queued.forEach { candidate ->
            runCatching { pc.addIceCandidate(candidate) }
        }
    }

    private fun buildMediaConstraints(): MediaConstraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
    }

    private fun applyVideoBitrateCap(sender: RtpSender, quality: ScreenShareQuality) {
        runCatching {
            val params = sender.parameters
            val maxBps = 700_000
            params.encodings.forEach { encoding ->
                encoding.maxBitrateBps = maxBps
                encoding.maxFramerate = quality.fps
            }
            sender.parameters = params
        }
    }

    private fun computeScreenDimensions(quality: ScreenShareQuality): Pair<Int, Int> {
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)
        val rawW = if (dm.widthPixels > 0) dm.widthPixels else 720
        val rawH = if (dm.heightPixels > 0) dm.heightPixels else 1280

        val shortRaw = min(rawW, rawH).toFloat()
        val longRaw = max(rawW, rawH).toFloat()
        val aspect = (longRaw / shortRaw).coerceIn(1.0f, 2.3f)

        val targetShort = makeEven(quality.shortSide)
        val targetLong = makeEven((targetShort * aspect).roundToInt())

        return if (rawW <= rawH) targetShort to targetLong else targetLong to targetShort
    }

    private fun makeEven(value: Int): Int {
        val clamped = max(160, value)
        return if (clamped % 2 == 0) clamped else clamped - 1
    }

    private fun computePcm16Rms(bytes: ByteArray): Double {
        if (bytes.size < 2) return 0.0
        var sumSquares = 0.0
        var count = 0
        var i = 0
        while (i + 1 < bytes.size) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toDouble()
            sumSquares += sample * sample
            count++
            i += 2
        }
        return if (count > 0) sqrt(sumSquares / count) else 0.0
    }

    /**
     * Polls WebRTC getStats() (audioLevel + totalAudioEnergy delta) AND local PCM amplitude
     * every 200ms to drive Discord-style glowing green speaking rings smoothly.
     */
    private fun startAudioStatsLoop() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                delay(200L)
                val now = System.currentTimeMillis()
                val localSpeakingFromMic = !isMuted && myDeviceId.isNotBlank() && (now - lastLocalSpeechTimestampMs) < 420L

                val currentPeers = peerConnections.entries.toList()
                if (currentPeers.isEmpty()) {
                    _speakingPeerIds.value = if (localSpeakingFromMic) setOf(myDeviceId) else emptySet()
                    continue
                }

                val speaking = ConcurrentHashMap.newKeySet<String>()
                if (localSpeakingFromMic) speaking.add(myDeviceId)

                var completed = 0
                val total = currentPeers.size

                currentPeers.forEach { (peerId, pc) ->
                    runCatching {
                        pc.getStats { report ->
                            var remoteSpeaking = false
                            var localSpeaking = false
                            for (stat in report.statsMap.values) {
                                val type = stat.type
                                val kind = (stat.members["kind"] ?: stat.members["mediaType"])?.toString()
                                val audioLevel = (stat.members["audioLevel"] as? Number)?.toDouble() ?: 0.0
                                val totalEnergy = (stat.members["totalAudioEnergy"] as? Number)?.toDouble()

                                if (type == "inbound-rtp" && kind == "audio") {
                                    if (audioLevel > 0.012) {
                                        remoteSpeaking = true
                                    } else if (totalEnergy != null) {
                                        val prev = lastPeerAudioEnergy.put(peerId, totalEnergy)
                                        if (prev != null && (totalEnergy - prev) > 0.0004) {
                                            remoteSpeaking = true
                                        }
                                    }
                                } else if (type == "media-source" && kind == "audio" && audioLevel > 0.012) {
                                    localSpeaking = true
                                }
                            }
                            if (remoteSpeaking) speaking.add(peerId)
                            if (localSpeaking && !isMuted && myDeviceId.isNotBlank()) {
                                speaking.add(myDeviceId)
                            }
                            synchronized(speaking) {
                                completed++
                                if (completed >= total) {
                                    _speakingPeerIds.value = speaking.toSet()
                                }
                            }
                        }
                    }.onFailure {
                        synchronized(speaking) {
                            completed++
                            if (completed >= total) {
                                _speakingPeerIds.value = speaking.toSet()
                            }
                        }
                    }
                }
            }
        }
    }

    private class SimpleSdpObserver(
        private val onCreateSuccessAction: ((SessionDescription) -> Unit)? = null,
        private val onSetSuccessAction: (() -> Unit)? = null
    ) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {
            if (desc != null) onCreateSuccessAction?.invoke(desc)
        }

        override fun onSetSuccess() {
            onSetSuccessAction?.invoke()
        }

        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }
}
