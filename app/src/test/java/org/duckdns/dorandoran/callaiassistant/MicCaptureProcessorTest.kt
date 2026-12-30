package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.MicCaptureProcessor
import org.duckdns.dorandoran.callaiassistant.webrtc.TtsMicMixer
import org.duckdns.dorandoran.callaiassistant.webrtc.TtsPcmRing
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MicCaptureProcessorTest {
    private val ring = TtsPcmRing()
    private var muted = false
    private val processor = MicCaptureProcessor(TtsMicMixer(ring)) { muted }
    // WebRTC와 같은 10ms 버퍼. 바이트 순서는 기본값(BIG_ENDIAN)으로 둔다.
    private val buffer = ByteBuffer.allocateDirect(960)

    private fun samples(bytes: ByteBuffer = buffer) = ShortArray(480).also {
        val copy = bytes.duplicate().order(ByteOrder.nativeOrder())
        copy.clear()
        copy.asShortBuffer().get(it)
    }

    private fun fill(value: Int) {
        val copy = buffer.duplicate().order(ByteOrder.nativeOrder())
        copy.clear()
        while (copy.hasRemaining()) copy.putShort(value.toShort())
    }

    private fun process(bytesRead: Int = 960, isPcm16: Boolean = true, keepRaw: Boolean = true) =
        processor.process(buffer, isPcm16, 1, 48000, bytesRead, keepRaw)

    @Test
    fun `음소거 중에도 원음은 STT로 주고 버퍼에는 TTS만 남긴다`() {
        muted = true
        fill(1000)
        process()
        assertTrue(samples().all { it.toInt() == 0 })
        assertTrue(samples(ByteBuffer.wrap(processor.takeRaw()!!)).all { it.toInt() == 1000 })
        assertNull(processor.takeRaw())

        ring.push(ShortArray(480) { if (it % 48 < 24) 8000 else -8000 })
        fill(1000)
        process()
        assertTrue(samples().any { it > 5000 })
        assertTrue(samples(ByteBuffer.wrap(processor.takeRaw()!!)).all { it.toInt() == 1000 })
    }

    @Test
    fun `버퍼의 위치와 한계에 상관없이 전체를 처리하고 그대로 둔다`() {
        muted = true
        fill(1000)
        buffer.position(960)
        process()
        assertTrue(samples().all { it.toInt() == 0 })
        assertEquals(960, buffer.position())
        assertEquals(ByteOrder.BIG_ENDIAN, buffer.order())
    }

    @Test
    fun `모르는 형식은 섞지 않고 음소거만 지킨다`() {
        fill(1000)
        val before = samples()
        process(isPcm16 = false)
        assertArrayEquals(before, samples())
        muted = true
        process(isPcm16 = false)
        assertTrue(samples().all { it.toInt() == 0 })
        assertNull(processor.takeRaw())
    }

    @Test
    fun `녹음 장치가 없으면 10ms 간격으로 돌면서 TTS를 보낸다`() {
        ring.push(ShortArray(480) { if (it % 48 < 24) 8000 else -8000 })
        fill(0)
        val start = System.nanoTime()
        process(bytesRead = 0)
        assertTrue(samples().any { it > 5000 })
        assertNull(processor.takeRaw())
        repeat(19) {
            fill(0)
            process(bytesRead = 0)
        }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertTrue("$elapsedMs", elapsedMs >= 190)
        // 녹음이 돌아오면 바로 원음을 다시 준다.
        fill(1000)
        process()
        assertNotNull(processor.takeRaw())
    }

    @Test
    fun `인터럽트된 스레드에서도 간격을 지킨다`() {
        Thread.currentThread().interrupt()
        val start = System.nanoTime()
        process(bytesRead = 0)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertTrue(Thread.interrupted())
        assertTrue("$elapsedMs", elapsedMs >= 9)
    }
}
