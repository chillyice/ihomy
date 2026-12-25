package top.ihomy.app.nativeclient.features.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val TAG = "IhomyCallRtc"

/**
 * Android 原生通话媒体引擎(org.webrtc,与 Web useWebRTC.js / stores/call.js 同协议):
 * - 信令仍走 WS call-signal,SDP/ICE 负载形状与浏览器 RTCSessionDescription / RTCIceCandidate 一致;
 * - 本地采集:JavaAudioDeviceModule + Camera2 采集器,视频不可用时降级纯音频;
 * - 每路成员一个 PeerConnection(mesh),远端视频轨通过 [remoteVideoTrack] 交给 Compose 渲染。
 */
class NativeChatRtcMediaEngine(context: Context) : ChatCallMediaEngine {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    override val supported: Boolean = true

    @Volatile
    private var controller: ChatController? = null

    @Volatile
    override var downgraded: Boolean = false
        private set

    @Volatile
    override var lastErrorCode: String = ""
        private set

    /** 本地/远端视频轨变化计数,Compose 读取它以重挂渲染器 */
    var videoVersion by mutableStateOf(0)
        private set

    @Volatile
    private var iceServers: JsonElement? = null

    @Volatile
    private var factory: PeerConnectionFactory? = null

    @Volatile
    private var eglBase: EglBase? = null

    private var audioModule: JavaAudioDeviceModule? = null

    @Volatile
    private var localAudioSource: AudioSource? = null

    @Volatile
    private var localAudioTrack: AudioTrack? = null

    @Volatile
    private var localVideoSource: VideoSource? = null

    @Volatile
    private var localVideoTrackRef: VideoTrack? = null

    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoCapturer: VideoCapturer? = null
    private var cameraFacing: String = "user"

    private val peers = LinkedHashMap<Long, PeerState>()

    private inner class PeerState(
        val id: Long,
        val pc: PeerConnection,
        @Volatile var sendSignal: (String, JsonElement?, JsonElement?) -> Unit,
    ) {
        @Volatile
        var remoteVideoTrack: VideoTrack? = null

        @Volatile
        var remoteDescriptionSet: Boolean = false

        @Volatile
        var failedNotified: Boolean = false

        val pendingCandidates = ArrayList<IceCandidate>()
    }

    override fun attachController(controller: ChatController) {
        this.controller = controller
    }

    override fun setIceServers(iceServers: JsonElement?) {
        this.iceServers = iceServers
    }

    val eglContext: EglBase.Context?
        get() = eglBase?.eglBaseContext

    fun localVideoTrack(): VideoTrack? = localVideoTrackRef

    fun remoteVideoTrack(peerId: Long): VideoTrack? = synchronized(lock) {
        peers[peerId]?.remoteVideoTrack
    }

    // ---------- 本地媒体采集 ----------

    override suspend fun acquire(media: String): Boolean = withContext(Dispatchers.Main.immediate) {
        stopInternal()
        downgraded = false
        lastErrorCode = ""

        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            lastErrorCode = "denied"
            return@withContext false
        }
        val wantVideo = media == "VIDEO"
        try {
            ensureFactory()
        } catch (e: Throwable) {
            Log.w(TAG, "init PeerConnectionFactory failed", e)
            lastErrorCode = "generic"
            return@withContext false
        }
        try {
            val f = factory ?: throw IllegalStateException("factory unavailable")
            val source = f.createAudioSource(MediaConstraints())
            val track = f.createAudioTrack("audio0", source)
            localAudioSource = source
            localAudioTrack = track
        } catch (e: Throwable) {
            Log.w(TAG, "create audio track failed", e)
            lastErrorCode = "notfound"
            stopInternal()
            return@withContext false
        }

        if (wantVideo) {
            val started = if (hasPermission(Manifest.permission.CAMERA)) {
                runCatching { startVideoCapture() }.getOrElse { e ->
                    Log.w(TAG, "start video capture failed", e)
                    false
                }
            } else {
                false
            }
            if (!started) {
                cleanupVideoCapture()
                downgraded = true
            }
        }
        bumpVideo()
        true
    }

    private fun ensureFactory() {
        if (factory != null && eglBase != null) return
        synchronized(initLock) {
            if (!factoryInitialized) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(appContext)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions(),
                )
                factoryInitialized = true
            }
        }
        val egl = EglBase.create()
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported())
            .setUseHardwareNoiseSuppressor(JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported())
            .createAudioDeviceModule()
        val encoder = DefaultVideoEncoderFactory(egl.eglBaseContext, true, true)
        val decoder = DefaultVideoDecoderFactory(egl.eglBaseContext)
        val f = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(encoder)
            .setVideoDecoderFactory(decoder)
            .setAudioDeviceModule(adm)
            .createPeerConnectionFactory()
        eglBase = egl
        audioModule = adm
        factory = f
    }

    private fun startVideoCapture(): Boolean {
        val f = factory ?: return false
        val egl = eglBase ?: return false
        val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(appContext)) {
            Camera2Enumerator(appContext)
        } else {
            Camera1Enumerator(true)
        }
        val names = enumerator.deviceNames.toList()
        if (names.isEmpty()) return false
        val front = names.firstOrNull { enumerator.isFrontFacing(it) }
        val back = names.firstOrNull { enumerator.isBackFacing(it) }
        val chosen = front ?: back ?: names.first()
        val capturer = enumerator.createCapturer(chosen, null) ?: return false
        val helper = SurfaceTextureHelper.create("CaptureThread", egl.eglBaseContext)
        val source = f.createVideoSource(false)
        val track = f.createVideoTrack("video0", source)
        try {
            capturer.initialize(helper, appContext, source.capturerObserver)
            capturer.startCapture(1280, 720, 30)
        } catch (e: Throwable) {
            runCatching { helper.dispose() }
            runCatching { track.dispose() }
            runCatching { source.dispose() }
            runCatching { capturer.dispose() }
            throw e
        }
        surfaceTextureHelper = helper
        videoCapturer = capturer
        localVideoSource = source
        localVideoTrackRef = track
        cameraFacing = if (enumerator.isFrontFacing(chosen)) "user" else "environment"
        return true
    }

    private fun cleanupVideoCapture() {
        val capturer = synchronized(lock) {
            val c = videoCapturer
            videoCapturer = null
            c
        }
        if (capturer != null) {
            runCatching { capturer.stopCapture() }
            runCatching { capturer.dispose() }
        }
        val helper = synchronized(lock) {
            val h = surfaceTextureHelper
            surfaceTextureHelper = null
            h
        }
        runCatching { helper?.dispose() }
        localVideoTrackRef = null
        localVideoSource?.let { runCatching { it.dispose() } }
        localVideoSource = null
    }

    override fun setMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    override fun setCameraOff(off: Boolean) {
        localVideoTrackRef?.setEnabled(!off)
    }

    override suspend fun switchCamera(): Boolean {
        val capturer = videoCapturer as? CameraVideoCapturer ?: return false
        if (localVideoTrackRef == null) return false
        val ok = withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                try {
                    capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                        override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                            if (cont.isActive) {
                                cameraFacing = if (isFrontCamera) "user" else "environment"
                                cont.resume(true)
                            }
                        }

                        override fun onCameraSwitchError(errorDescription: String?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    })
                } catch (e: Throwable) {
                    if (cont.isActive) cont.resume(false)
                }
            }
        } ?: false
        return ok
    }

    // ---------- PeerConnection / 信令 ----------

    override fun ensurePeer(
        peerId: Long,
        initiator: Boolean,
        sendSignal: (event: String, sdp: JsonElement?, candidate: JsonElement?) -> Unit,
    ) {
        val existing = synchronized(lock) { peers[peerId] }
        if (existing != null) {
            existing.sendSignal = sendSignal
            return
        }
        val f = factory ?: return
        val config = PeerConnection.RTCConfiguration(parseIceServers(iceServers)).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                if (state == PeerConnection.IceConnectionState.FAILED) notifyPeerFailed(peerId)
            }

            override fun onStandardizedIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                when (newState) {
                    PeerConnection.PeerConnectionState.CONNECTED -> onMain { controller?.markCallActive() }
                    PeerConnection.PeerConnectionState.FAILED -> notifyPeerFailed(peerId)
                    else -> Unit
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                val c = candidate ?: return
                val state = synchronized(lock) { peers[peerId] } ?: return
                val payload = buildJsonObject {
                    put("candidate", c.sdp)
                    put("sdpMid", c.sdpMid ?: "0")
                    put("sdpMLineIndex", c.sdpMLineIndex)
                }
                val sender = state.sendSignal
                onMain { sender("ice", null, payload) }
            }

            override fun onIceCandidateError(event: org.webrtc.IceCandidateErrorEvent?) = Unit
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onSelectedCandidatePairChanged(event: org.webrtc.CandidatePairChangeEvent?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: org.webrtc.DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    val state = synchronized(lock) { peers[peerId] } ?: return
                    state.remoteVideoTrack = track
                    bumpVideo()
                }
                // Web 侧 ontrack 第一次回调即把 connecting 推进到 active
                onMain { controller?.markCallActive() }
            }

            override fun onTrack(transceiver: org.webrtc.RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    val state = synchronized(lock) { peers[peerId] } ?: return
                    state.remoteVideoTrack = track
                    bumpVideo()
                }
                onMain { controller?.markCallActive() }
            }

            override fun onRemoveTrack(receiver: RtpReceiver?) = Unit
        }
        val pc = f.createPeerConnection(config, observer) ?: return
        val state = PeerState(peerId, pc, sendSignal)
        synchronized(lock) { peers[peerId] = state }

        val streamId = "ihomy-call"
        localAudioTrack?.let { runCatching { pc.addTrack(it, listOf(streamId)) } }
        localVideoTrackRef?.let { runCatching { pc.addTrack(it, listOf(streamId)) } }

        if (initiator) createAndSendOffer(state)
    }

    override fun handlePeerSignal(
        peerId: Long,
        event: String,
        sdp: JsonElement?,
        candidate: JsonElement?,
    ) {
        val state = synchronized(lock) { peers[peerId] } ?: return
        when (event) {
            "offer" -> handleRemoteSdp(state, sdp, isOffer = true)
            "answer" -> handleRemoteSdp(state, sdp, isOffer = false)
            "ice" -> {
                val cand = parseIceCandidate(candidate) ?: return
                val queued = synchronized(lock) {
                    if (!state.remoteDescriptionSet) {
                        state.pendingCandidates.add(cand)
                        true
                    } else {
                        false
                    }
                }
                if (!queued) runCatching { state.pc.addIceCandidate(cand) }
            }
        }
    }

    private fun createAndSendOffer(state: PeerState) {
        val observer = object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                val offer = desc ?: return
                state.pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        emitSdp(state, offer)
                    }

                    override fun onSetFailure(error: String?) {
                        Log.w(TAG, "setLocalDescription(offer) failed: ${error.orEmpty()}")
                    }
                }, offer)
            }

            override fun onCreateFailure(error: String?) {
                Log.w(TAG, "createOffer failed: ${error.orEmpty()}")
            }
        }
        state.pc.createOffer(observer, MediaConstraints())
    }

    private fun handleRemoteSdp(state: PeerState, element: JsonElement?, isOffer: Boolean) {
        val parsed = parseSdp(element) ?: return
        val type = if (parsed.first == "offer") {
            SessionDescription.Type.OFFER
        } else {
            SessionDescription.Type.ANSWER
        }
        val remote = SessionDescription(type, parsed.second)
        state.pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                val pending = synchronized(lock) {
                    state.remoteDescriptionSet = true
                    val list = state.pendingCandidates.toList()
                    state.pendingCandidates.clear()
                    list
                }
                pending.forEach { cand -> runCatching { state.pc.addIceCandidate(cand) } }
                if (isOffer) createAndSendAnswer(state)
            }

            override fun onSetFailure(error: String?) {
                Log.w(TAG, "setRemoteDescription(${parsed.first}) failed: ${error.orEmpty()}")
            }
        }, remote)
    }

    private fun createAndSendAnswer(state: PeerState) {
        val observer = object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                val answer = desc ?: return
                state.pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        emitSdp(state, answer)
                    }

                    override fun onSetFailure(error: String?) {
                        Log.w(TAG, "setLocalDescription(answer) failed: ${error.orEmpty()}")
                    }
                }, answer)
            }

            override fun onCreateFailure(error: String?) {
                Log.w(TAG, "createAnswer failed: ${error.orEmpty()}")
            }
        }
        state.pc.createAnswer(observer, MediaConstraints())
    }

    private fun emitSdp(state: PeerState, desc: SessionDescription) {
        val payload = buildJsonObject {
            put("type", desc.type.canonicalForm())
            put("sdp", desc.description)
        }
        val event = if (desc.type == SessionDescription.Type.OFFER) "offer" else "answer"
        val sender = state.sendSignal
        onMain { sender(event, payload, null) }
    }

    private fun notifyPeerFailed(peerId: Long) {
        val state = synchronized(lock) { peers[peerId] } ?: return
        if (state.failedNotified) return
        state.failedNotified = true
        onMain { controller?.markCallPeerFailed(peerId) }
    }

    override fun closePeer(peerId: Long) {
        val state = synchronized(lock) { peers.remove(peerId) } ?: return
        state.remoteVideoTrack = null
        runCatching { state.pc.close() }
        runCatching { state.pc.dispose() }
        bumpVideo()
    }

    override fun setMediaLayout(layout: String, pinnedId: Long?) = Unit

    // ---------- 清理 ----------

    override fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        val states = synchronized(lock) {
            val list = peers.values.toList()
            peers.clear()
            list
        }
        states.forEach { state ->
            state.remoteVideoTrack = null
            runCatching { state.pc.close() }
            runCatching { state.pc.dispose() }
        }
        val capturer = synchronized(lock) {
            val c = videoCapturer
            videoCapturer = null
            c
        }
        if (capturer != null) {
            runCatching { capturer.stopCapture() }
            runCatching { capturer.dispose() }
        }
        val helper = synchronized(lock) {
            val h = surfaceTextureHelper
            surfaceTextureHelper = null
            h
        }
        runCatching { helper?.dispose() }
        localVideoTrackRef?.let { runCatching { it.setEnabled(false) } }
        localVideoTrackRef?.let { runCatching { it.dispose() } }
        localVideoTrackRef = null
        localVideoSource?.let { runCatching { it.dispose() } }
        localVideoSource = null
        localAudioTrack?.let { runCatching { it.setEnabled(false) } }
        localAudioTrack?.let { runCatching { it.dispose() } }
        localAudioTrack = null
        localAudioSource?.let { runCatching { it.dispose() } }
        localAudioSource = null
        bumpVideo()
    }

    fun dispose() {
        stopInternal()
        val f = factory
        factory = null
        runCatching { f?.dispose() }
        val adm = audioModule
        audioModule = null
        runCatching { adm?.release() }
        val egl = eglBase
        eglBase = null
        runCatching { egl?.release() }
    }

    // ---------- 工具 ----------

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun bumpVideo() {
        onMain { videoVersion += 1 }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }

    companion object {
        private val initLock = Any()

        @Volatile
        private var factoryInitialized = false
    }
}

private fun parseSdp(element: JsonElement?): Pair<String, String>? {
    if (element == null) return null
    if (element is JsonPrimitive) {
        return "offer" to (element.contentOrNull ?: return null)
    }
    val obj = element as? JsonObject ?: return null
    val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
    val raw = (obj["sdp"] as? JsonPrimitive)?.contentOrNull
    if (type.isNullOrBlank() || raw.isNullOrBlank()) return null
    return type to raw
}

private fun parseIceCandidate(element: JsonElement?): IceCandidate? {
    val obj = element as? JsonObject ?: return null
    val raw = (obj["candidate"] as? JsonPrimitive)?.contentOrNull ?: return null
    if (raw.isBlank()) return null
    val mid = (obj["sdpMid"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val index = (obj["sdpMLineIndex"] as? JsonPrimitive)?.intOrNull ?: 0
    return IceCandidate(mid, index, raw)
}

private fun parseIceServers(element: JsonElement?): List<PeerConnection.IceServer> {
    val array = when (element) {
        is JsonArray -> element
        is JsonObject -> element["iceServers"] as? JsonArray
        else -> null
    } ?: return emptyList()
    val out = ArrayList<PeerConnection.IceServer>()
    array.forEach { row ->
        val obj = row as? JsonObject ?: return@forEach
        val urls = when (val u = obj["urls"] ?: obj["url"]) {
            is JsonArray -> u.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(u.contentOrNull)
            else -> emptyList()
        }.filter { it.isNotBlank() }
        if (urls.isEmpty()) return@forEach
        val username = (obj["username"] as? JsonPrimitive)?.contentOrNull
        val credential = (obj["credential"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["password"] as? JsonPrimitive)?.contentOrNull
        urls.forEach { url ->
            val builder = PeerConnection.IceServer.builder(url)
            if (!username.isNullOrEmpty()) builder.setUsername(username)
            if (!credential.isNullOrEmpty()) builder.setPassword(credential)
            out.add(builder.createIceServer())
        }
    }
    return out
}
