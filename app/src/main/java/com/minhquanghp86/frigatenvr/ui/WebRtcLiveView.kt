package com.minhquanghp86.frigatenvr.ui

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RTCStatsCollectorCallback
import org.webrtc.RendererCommon
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoTrack

@Volatile
private var webrtcInitialized = false
private val webrtcInitLock = Any()

private fun ensureWebRtcInitialized(context: Context) {
    if (webrtcInitialized) return
    synchronized(webrtcInitLock) {
        if (webrtcInitialized) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .createInitializationOptions(),
        )
        webrtcInitialized = true
    }
}

/**
 * Live bằng WebRTC (WHEP) qua proxy có xác thực của Frigate:
 * POST /api/go2rtc/webrtc?src=<stream> (Content-Type: application/sdp, Bearer JWT).
 *
 * @param fit true = hiện đủ khung (viền đen), false = lấp đầy (cắt bớt).
 * @param muted tắt tiếng (WebRTC có audio).
 * @param showStats hiện chip fps / độ phân giải / bitrate.
 */
@Composable
fun WebRtcLiveView(
    endpoint: String,
    modifier: Modifier = Modifier,
    fit: Boolean = true,
    muted: Boolean = false,
    showStats: Boolean = false,
    onFirstFrame: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = rememberRepo()
    val client = remember { repo.okhttp() }

    var status by remember(endpoint) { mutableStateOf("Đang kết nối…") }
    var showOverlay by remember(endpoint) { mutableStateOf(true) }
    var videoAspect by remember(endpoint) { mutableStateOf<Float?>(null) }
    var statsText by remember(endpoint) { mutableStateOf("") }
    var firstFrameSeen by remember(endpoint) { mutableStateOf(false) }
    // go2rtc trả m=audio "inactive" khi nguồn không có Opus -> báo cho người dùng.
    var audioActive by remember(endpoint) { mutableStateOf(true) }

    val eglBase = remember { EglBase.create() }
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
            setEnableHardwareScaler(false)
            setMirror(false)
        }
    }
    val factory = remember {
        ensureWebRtcInitialized(context)
        PeerConnectionFactory.builder()
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, false, false))
            .createPeerConnectionFactory()
    }
    val pcHolder = remember { arrayOfNulls<PeerConnection>(1) }
    val sink = remember {
        object : VideoSink {
            override fun onFrame(frame: VideoFrame) {
                if (videoAspect == null) {
                    // rotatedWidth/Height đã tính cả rotation của frame.
                    val w = frame.rotatedWidth.toFloat()
                    val h = frame.rotatedHeight.toFloat()
                    if (w > 0 && h > 0) videoAspect = w / h
                }
                renderer.onFrame(frame)
                if (!firstFrameSeen) {
                    firstFrameSeen = true
                    onFirstFrame()
                }
            }
        }
    }

    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val speakerBefore = remember { audioManager?.isSpeakerphoneOn ?: false }
    fun routeAudioToSpeaker() {
        // WebRTC mặc định dùng MODE_IN_COMMUNICATION -> trên điện thoại dễ ra loa tai.
        runCatching { audioManager?.isSpeakerphoneOn = true }
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { audioManager?.isSpeakerphoneOn = speakerBefore } }
    }

    DisposableEffect(endpoint) {
        onDispose {
            runCatching { pcHolder[0]?.close() }
            runCatching { pcHolder[0]?.dispose() }
            runCatching { factory.dispose() }
            runCatching { renderer.release() }
            runCatching { eglBase.release() }
        }
    }

    LaunchedEffect(fit) {
        renderer.setScalingType(
            if (fit) RendererCommon.ScalingType.SCALE_ASPECT_FIT
            else RendererCommon.ScalingType.SCALE_ASPECT_FILL,
        )
    }

    LaunchedEffect(muted) {
        pcHolder[0]?.setAudioPlayout(!muted)
        if (!muted) routeAudioToSpeaker()
    }

    LaunchedEffect(endpoint, showStats) {
        if (!showStats) return@LaunchedEffect
        var prevBytes = 0.0
        var prevTs = 0L
        val main = Handler(Looper.getMainLooper())
        while (true) {
            pcHolder[0]?.getStats(object : RTCStatsCollectorCallback {
                override fun onStatsDelivered(report: org.webrtc.RTCStatsReport) {
                    var fps = 0.0
                    var res = ""
                    var bytes = 0.0
                    for (s in report.statsMap.values) {
                        if (s.type != "inbound-rtp") continue
                        if ((s.members["kind"] as? String) != "video") continue
                        fps = (s.members["framesPerSecond"] as? Number)?.toDouble() ?: fps
                        val w = (s.members["frameWidth"] as? Number)?.toInt()
                        val h = (s.members["frameHeight"] as? Number)?.toInt()
                        if (w != null && h != null && w > 0 && h > 0) res = "${w}x$h"
                        bytes = (s.members["bytesReceived"] as? Number)?.toDouble() ?: bytes
                    }
                    val now = System.currentTimeMillis()
                    val kbps = if (prevTs > 0 && now > prevTs && bytes >= prevBytes) {
                        (bytes - prevBytes) * 8 / (now - prevTs)
                    } else {
                        0.0
                    }
                    prevBytes = bytes
                    prevTs = now
                    val text = buildString {
                        append("%.1f fps".format(fps))
                        if (res.isNotEmpty()) append(" · $res")
                        if (kbps > 0) append(" · %.0f kbps".format(kbps))
                    }
                    main.post { statsText = text }
                }
            })
            delay(1_000)
        }
    }

    LaunchedEffect(endpoint) {
        try {
            val iceGathered = CompletableDeferred<Unit>()
            val observer = object : PeerConnection.Observer {
                override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
                    if (state == PeerConnection.IceGatheringState.COMPLETE) {
                        iceGathered.complete(Unit)
                    }
                }

                override fun onIceCandidate(candidate: IceCandidate?) = Unit
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
                override fun onAddStream(stream: MediaStream?) {
                    stream?.videoTracks?.firstOrNull()?.addSink(sink)
                }

                override fun onRemoveStream(stream: MediaStream?) = Unit
                override fun onDataChannel(channel: DataChannel?) = Unit
                override fun onRenegotiationNeeded() = Unit
                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    (receiver?.track() as? VideoTrack)?.addSink(sink)
                }

                override fun onTrack(transceiver: RtpTransceiver?) {
                    (transceiver?.receiver?.track() as? VideoTrack)?.addSink(sink)
                }

                override fun onConnectionChange(state: PeerConnection.PeerConnectionState?) {
                    when (state) {
                        PeerConnection.PeerConnectionState.CONNECTED -> {
                            showOverlay = false
                            status = "WebRTC đã kết nối"
                            val activePc = pcHolder[0]
                            audioActive = activePc?.transceivers?.any { tc ->
                                tc.receiver.track()?.kind() == "audio" &&
                                    tc.currentDirection !=
                                    RtpTransceiver.RtpTransceiverDirection.INACTIVE
                            } == true
                            if (!muted) routeAudioToSpeaker()
                        }

                        PeerConnection.PeerConnectionState.FAILED,
                        PeerConnection.PeerConnectionState.CLOSED,
                        -> {
                            showOverlay = true
                            status = "WebRTC mất kết nối"
                        }

                        else -> Unit
                    }
                }
            }

            val config = PeerConnection.RTCConfiguration(emptyList<PeerConnection.IceServer>())
                .apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
            val pc = factory.createPeerConnection(config, observer)
                ?: throw IllegalStateException("Không tạo được PeerConnection")
            pcHolder[0] = pc
            pc.setAudioPlayout(!muted)
            pc.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY),
            )
            pc.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY),
            )

            val offer = pc.createOfferAwait()
            pc.setLocalDescriptionAwait(offer)
            // go2rtc dùng non-trickle: chờ gom ICE rồi mới gửi offer (tối đa 3s).
            withTimeoutOrNull(700) { iceGathered.await() }

            val answer = withContext(Dispatchers.IO) { postOffer(client, endpoint, offer.description) }
            pc.setRemoteDescriptionAwait(SessionDescription(SessionDescription.Type.ANSWER, answer))
            // Nguồn AAC/PCMA không được go2rtc chuyển Opus -> audio "inactive".
            val audioIdx = answer.indexOf("m=audio")
            audioActive = audioIdx >= 0 &&
                answer.substring(audioIdx).lineSequence().none { it.trim() == "a=inactive" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            showOverlay = true
            status = e.message ?: "Lỗi WebRTC"
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        val aspect = videoAspect
        AndroidView(
            factory = { renderer },
            modifier = when {
                !fit -> Modifier.fillMaxSize()
                aspect != null -> Modifier
                    .align(Alignment.Center)
                    .aspectRatio(aspect)

                else -> Modifier.fillMaxSize()
            },
        )

        if (!muted && !audioActive && !showOverlay) {
            Text(
                "Nguồn không có âm thanh (WebRTC cần Opus)",
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color(0xAA111111), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        if (showStats && statsText.isNotEmpty()) {
            Text(
                statsText,
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color(0xAA111111), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }

        if (showOverlay) {
            val isError = status.contains("Lỗi") || status.contains("mất kết nối")
            if (isError) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        status,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                // Chip nhỏ ở đáy: không che ảnh poster, không tạo cảm giác "đang quay".
                Text(
                    status,
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .background(Color(0x99000000), RoundedCornerShape(99.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- helpers WHEP

private fun postOffer(client: OkHttpClient, endpoint: String, sdp: String): String {
    val request = Request.Builder()
        .url(endpoint)
        .post(sdp.toRequestBody("application/sdp".toMediaType()))
        .build()
    client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw IllegalStateException("WebRTC HTTP ${response.code}: ${body.take(200)}")
        }
        if (body.isBlank()) throw IllegalStateException("WebRTC: server trả SDP rỗng")
        return body
    }
}

private suspend fun PeerConnection.createOfferAwait(): SessionDescription =
    suspendCancellableCoroutine { cont ->
        createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("createOffer rỗng"))
                } else if (cont.isActive) {
                    cont.resume(sdp)
                }
            }

            override fun onCreateFailure(error: String?) {
                if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "createOffer lỗi"))
            }

            override fun onSetSuccess() = Unit
            override fun onSetFailure(error: String?) = Unit
        }, MediaConstraints())
    }

private suspend fun PeerConnection.setLocalDescriptionAwait(sdp: SessionDescription) =
    suspendCancellableCoroutine { cont ->
        setLocalDescription(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) = Unit
            override fun onCreateFailure(error: String?) = Unit
            override fun onSetSuccess() {
                if (cont.isActive) cont.resume(Unit)
            }

            override fun onSetFailure(error: String?) {
                if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "setLocalDescription lỗi"))
            }
        }, sdp)
    }

private suspend fun PeerConnection.setRemoteDescriptionAwait(sdp: SessionDescription) =
    suspendCancellableCoroutine { cont ->
        setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) = Unit
            override fun onCreateFailure(error: String?) = Unit
            override fun onSetSuccess() {
                if (cont.isActive) cont.resume(Unit)
            }

            override fun onSetFailure(error: String?) {
                if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "setRemoteDescription lỗi"))
            }
        }, sdp)
    }
