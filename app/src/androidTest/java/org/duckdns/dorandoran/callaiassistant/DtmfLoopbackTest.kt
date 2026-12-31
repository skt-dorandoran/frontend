package org.duckdns.dorandoran.callaiassistant

import android.Manifest
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.duckdns.dorandoran.callaiassistant.webrtc.CustomAudioDeviceModule
import org.duckdns.dorandoran.callaiassistant.webrtc.TtsMixerState
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import org.duckdns.dorandoran.callaiassistant.webrtc.withoutNarrowbandDtmf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.webrtc.AudioTrack
import org.webrtc.AudioTrackSink
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos

/** 앱의 음성 장치로 두 연결을 만들어, 누른 번호가 받은 쪽 음성(재생과 자막에 쓰는 소리)에 들어 있는지 확인한다. */
@RunWith(AndroidJUnit4::class)
class DtmfLoopbackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val connected = CountDownLatch(2)
    private val received = DtmfDetector()

    private lateinit var module: CustomAudioDeviceModule
    private lateinit var factory: PeerConnectionFactory
    private lateinit var caller: PeerConnection
    private lateinit var callee: PeerConnection
    private lateinit var sender: RtpSender

    @Before
    fun setUp() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions()
        )
        module = CustomAudioDeviceModule.builder(context).createAudioDeviceModule()
        factory = PeerConnectionFactory.builder().setAudioDeviceModule(module).createPeerConnectionFactory()
        val config = PeerConnection.RTCConfiguration(emptyList())
        caller = factory.createPeerConnection(config, Observer { callee.addIceCandidate(it) })!!
        callee = factory.createPeerConnection(config, Observer { caller.addIceCandidate(it) })!!
        val track = factory.createAudioTrack("audio0", factory.createAudioSource(MediaConstraints()))
        sender = caller.addTrack(track, listOf("stream0"))

        val offer = create { caller.createOffer(it, MediaConstraints()) }
        set { caller.setLocalDescription(it, offer) }
        set { callee.setRemoteDescription(it, asReceived(offer)) }
        val answer = create { callee.createAnswer(it, MediaConstraints()) }
        set { callee.setLocalDescription(it, answer) }
        set { caller.setRemoteDescription(it, asReceived(answer)) }
        assertTrue("연결되지 않음", connected.await(30, TimeUnit.SECONDS))
        SystemClock.sleep(1_000)
    }

    @After
    fun tearDown() {
        TtsMixerState.micMuted = false
        caller.dispose()
        callee.dispose()
        factory.dispose()
        module.release()
    }

    @Test
    fun pressedDigitsAreHeardByTheOtherSide() {
        send("1159#")
    }

    @Test
    fun pressedDigitsAreHeardWhileMicIsMuted() {
        TtsMixerState.micMuted = true
        send("0482*")
    }

    private fun send(digits: String) {
        val dtmf = sender.dtmf()!!
        assertTrue("DTMF를 보낼 수 없음", dtmf.canInsertDtmf())
        // 앱처럼 한 번호가 끝난 뒤 다음 번호를 보낸다.
        digits.forEach {
            Log.i("DtmfLoopbackTest", "insert $it at=${SystemClock.elapsedRealtime()}")
            assertTrue(dtmf.insertDtmf(it.toString(), WebRtcManager.DTMF_TONE_MS, WebRtcManager.DTMF_GAP_MS))
            SystemClock.sleep((WebRtcManager.DTMF_TONE_MS + WebRtcManager.DTMF_GAP_MS).toLong())
        }
        SystemClock.sleep(1_500)
        Log.i("DtmfLoopbackTest", "sent=$digits heard=${received.digits} ms=${received.lengths} frames=${received.frames}")
        if (digits != received.digits) {
            received.timeline.chunked(3000).forEach { Log.i("DtmfLoopbackTest", "timeline $it") }
        }
        assertTrue("받은 음성이 없음", received.frames > 0)
        assertEquals(digits, received.digits)
    }

    private inner class Observer(private val onCandidate: (IceCandidate) -> Unit) : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) = onCandidate(candidate)
        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
            (receiver.track() as? AudioTrack)?.addSink(received)
        }
        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            if (state == PeerConnection.PeerConnectionState.CONNECTED) connected.countDown()
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
        override fun onAddStream(stream: MediaStream?) = Unit
        override fun onRemoveStream(stream: MediaStream?) = Unit
        override fun onDataChannel(channel: DataChannel?) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    /** 앱이 상대방의 SDP를 받을 때와 같게 한다. */
    private fun asReceived(sdp: SessionDescription) = SessionDescription(sdp.type, withoutNarrowbandDtmf(sdp.description))

    private fun create(call: (SdpObserver) -> Unit): SessionDescription {
        val observer = WaitingObserver()
        call(observer)
        observer.await()
        return observer.description!!
    }

    private fun set(call: (SdpObserver) -> Unit) = WaitingObserver().also(call).await()

    private class WaitingObserver : SdpObserver {
        private val done = CountDownLatch(1)
        private var error: String? = null
        var description: SessionDescription? = null

        override fun onCreateSuccess(result: SessionDescription) {
            description = result
            done.countDown()
        }
        override fun onSetSuccess() = done.countDown()
        override fun onCreateFailure(message: String?) = fail(message)
        override fun onSetFailure(message: String?) = fail(message)

        private fun fail(message: String?) {
            error = message ?: "unknown"
            done.countDown()
        }

        fun await() {
            assertTrue("SDP 처리 시간 초과", done.await(10, TimeUnit.SECONDS))
            assertEquals(null, error)
        }
    }

    /**
     * 10ms마다 DTMF 두 주파수의 세기를 재서 번호를 기록한다. 전화 교환기의 수신 기준(ITU-T Q.24)처럼
     * 40ms 이상인 음만 번호로 보고, 10ms 이하로 끊긴 음은 하나로 본다.
     */
    private class DtmfDetector : AudioTrackSink {
        private val heard = StringBuilder()
        private var candidate: Char? = null
        private var repeats = 0
        private var broken = false
        private val durations = mutableListOf<Int>()
        private var lastDetail = ""

        @Volatile
        var frames = 0
            private set

        /** 기록한 번호마다 음이 이어진 시간(ms). */
        val lengths: String get() = synchronized(heard) { durations.joinToString(",") }
        val digits: String get() = synchronized(heard) { heard.toString() }

        /** 받은 소리를 10ms마다 "시각:세기(dB):번호:두 음의 비율"로 적은 기록. */
        private val log = StringBuilder()
        val timeline: String get() = synchronized(heard) { log.toString() }

        override fun onData(
            data: java.nio.ByteBuffer, bitsPerSample: Int, sampleRate: Int, channels: Int, count: Int, timestampMs: Long
        ) {
            val pcm = data.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val samples = FloatArray(count) { pcm.get(it * channels) / 32768f }
            frames++
            val digit = detect(samples, sampleRate)
            synchronized(heard) { log.append(SystemClock.elapsedRealtime()).append(':').append(lastDetail).append(' ') }
            when {
                digit != null && digit == candidate -> {
                    repeats++
                    broken = false
                }
                candidate != null && !broken -> broken = true
                else -> {
                    candidate = digit
                    repeats = 1
                    broken = false
                }
            }
            if (candidate == null || repeats < 4) return
            synchronized(heard) {
                if (repeats == 4 && !broken) {
                    heard.append(candidate)
                    durations += 40
                } else if (!broken) {
                    durations[durations.lastIndex] = repeats * 10
                }
            }
        }

        private fun detect(samples: FloatArray, rate: Int): Char? {
            val energy = samples.sumOf { (it * it).toDouble() } / samples.size
            lastDetail = "%.0f".format(10 * kotlin.math.log10(energy + 1e-10))
            if (energy < 1e-5) return null
            val low = LOW.map { power(samples, rate, it) }
            val high = HIGH.map { power(samples, rate, it) }
            val row = low.indices.maxBy { low[it] }
            val column = high.indices.maxBy { high[it] }
            lastDetail += ":${KEYS[row][column]}:%.2f".format((low[row] + high[column]) / energy)
            // 순수한 두 음이면 두 성분의 세기 합이 전체 에너지와 비슷하다.
            return KEYS[row][column].takeIf { low[row] + high[column] > energy * 0.6 }
        }

        private fun power(samples: FloatArray, rate: Int, frequency: Double): Double {
            val k = 2 * cos(2 * PI * frequency / rate)
            var s1 = 0.0
            var s2 = 0.0
            for (sample in samples) {
                val s0 = sample + k * s1 - s2
                s2 = s1
                s1 = s0
            }
            return 2 * (s1 * s1 + s2 * s2 - k * s1 * s2) / (samples.size.toDouble() * samples.size)
        }

        private companion object {
            val LOW = listOf(697.0, 770.0, 852.0, 941.0)
            val HIGH = listOf(1209.0, 1336.0, 1477.0)
            val KEYS = listOf("123", "456", "789", "*0#")
        }
    }
}
