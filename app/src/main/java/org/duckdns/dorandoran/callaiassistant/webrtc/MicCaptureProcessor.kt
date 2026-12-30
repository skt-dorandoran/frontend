package org.duckdns.dorandoran.callaiassistant.webrtc

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.util.concurrent.locks.LockSupport

/**
 * WebRTC로 넘어가기 전의 녹음 버퍼를 처리한다. 원음 복사, 마이크 음소거, TTS 믹싱 순서.
 * [reset]을 뺀 모든 함수는 녹음 스레드에서만 호출한다.
 */
class MicCaptureProcessor(
    private val mixer: TtsMicMixer,
    private val isMicMuted: () -> Boolean
) {
    // 녹음 중에는 같은 버퍼가 계속 오므로 버퍼가 바뀔 때만 새로 만든다.
    private var source: ByteBuffer? = null
    private lateinit var bytes: ByteBuffer
    private lateinit var shorts: ShortBuffer
    private var pcm = ShortArray(0)
    private var raw = ByteArray(0)
    private var rawReady = false

    private var nextFrameNs = 0L
    private var pacing = false

    fun reset() = mixer.reset()

    /** [buffer]를 제자리에서 고친다. [keepRaw]면 섞기 전 소리를 [takeRaw]로 꺼낼 수 있다. */
    fun process(
        buffer: ByteBuffer,
        isPcm16: Boolean,
        channels: Int,
        sampleRate: Int,
        bytesRead: Int,
        keepRaw: Boolean
    ) {
        if (buffer !== source) attach(buffer)
        rawReady = false
        val hasMicInput = bytesRead > 0
        if (hasMicInput) {
            pacing = false
        } else {
            // 녹음 장치 없이 도는 경우 read가 막아 주지 않으므로 여기서 프레임 간격을 맞춘다.
            waitForNextFrame(channels, sampleRate)
        }
        val micMuted = isMicMuted()
        if (!isPcm16 || channels <= 0) {
            if (micMuted) for (i in 0 until bytes.capacity()) bytes.put(i, 0)
            return
        }
        if (keepRaw && hasMicInput) {
            bytes.clear()
            bytes.get(raw)
            rawReady = true
        }
        shorts.clear()
        shorts.get(pcm)
        mixer.process(pcm, pcm.size / channels, channels, sampleRate, micMuted)
        shorts.clear()
        shorts.put(pcm)
    }

    /** 방금 처리한 버퍼의 원음. 배열은 다음 [process]에서 다시 쓰므로 보관하지 않는다. */
    fun takeRaw(): ByteArray? {
        if (!rawReady) return null
        rawReady = false
        return raw
    }

    private fun attach(buffer: ByteBuffer) {
        source = buffer
        bytes = buffer.duplicate().order(ByteOrder.nativeOrder())
        bytes.clear()
        shorts = bytes.asShortBuffer()
        pcm = ShortArray(shorts.capacity())
        raw = ByteArray(bytes.capacity())
    }

    private fun waitForNextFrame(channels: Int, sampleRate: Int) {
        if (channels <= 0 || sampleRate <= 0) return
        val frameNs = pcm.size / channels * 1_000_000_000L / sampleRate
        val now = System.nanoTime()
        // 처음이거나 많이 밀렸으면 따라잡지 않고 지금부터 다시 센다.
        if (!pacing || now - nextFrameNs > frameNs) nextFrameNs = now
        pacing = true
        nextFrameNs += frameNs
        while (true) {
            val remaining = nextFrameNs - System.nanoTime()
            if (remaining <= 0) return
            LockSupport.parkNanos(remaining)
        }
    }
}
