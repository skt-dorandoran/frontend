package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.stt.OnDeviceWhisper
import org.duckdns.dorandoran.callaiassistant.stt.SpeechCapture
import org.duckdns.dorandoran.callaiassistant.stt.SpeechRecording
import org.duckdns.dorandoran.callaiassistant.stt.SpeechSegments
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class SpeechCaptureTest {
    private val rate = 1000

    private fun bytes(vararg samples: Int): ByteArray =
        ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            .also { out -> samples.forEach { out.putShort(it.toShort()) } }.array()

    /** (초, 크기)로 만든 소리. 크기 0은 무음이다. */
    private fun sound(vararg parts: Pair<Double, Int>): SpeechRecording = SpeechRecording(
        parts.flatMap { (seconds, level) ->
            List((seconds * 16000).toInt()) { (level * sin(2 * PI * 200 * it / 16000)).toInt().toShort() }
        }.toShortArray(),
        16000
    )

    @Test
    fun `시작한 뒤의 소리만 순서대로 모은다`() {
        val capture = SpeechCapture()
        capture.append(bytes(9, 9), rate, 1)
        capture.start()
        val expected = ArrayList<Short>()
        repeat(7) { block ->
            val part = IntArray(480) { block * 480 + it }
            capture.append(bytes(*part), rate, 1)
            part.forEach { expected.add(it.toShort()) }
        }
        val recording = capture.finish()!!
        assertArrayEquals(expected.toShortArray(), recording.samples)
        assertEquals(rate, recording.sampleRate)
        assertEquals(3360L, recording.durationMs)
    }

    @Test
    fun `스테레오는 모노로 합친다`() {
        val capture = SpeechCapture()
        capture.start()
        capture.append(bytes(100, 300, -20, -40), rate, 2)
        assertArrayEquals(shortArrayOf(200, -30), capture.finish()!!.samples)
    }

    @Test
    fun `끝내거나 취소하면 남은 소리가 없다`() {
        val capture = SpeechCapture()
        capture.start()
        capture.append(bytes(1, 2), rate, 1)
        capture.finish()
        assertNull(capture.finish())
        capture.start()
        capture.append(bytes(1, 2), rate, 1)
        capture.cancel()
        capture.append(bytes(3), rate, 1)
        assertNull(capture.finish())
    }

    @Test
    fun `최대 길이를 넘기면 일부만 쓰지 않고 전체를 버린다`() {
        val capture = SpeechCapture(maxSeconds = 2)
        capture.start()
        repeat(2) { capture.append(ByteArray(rate * 2), rate, 1) }
        capture.append(bytes(1), rate, 1)
        capture.append(bytes(2), rate, 1)
        assertNull(capture.finish())
        capture.start()
        capture.append(bytes(5), rate, 1)
        assertArrayEquals(shortArrayOf(5), capture.finish()!!.samples)
    }

    @Test
    fun `도중에 샘플레이트가 바뀌면 쓰지 않는다`() {
        val capture = SpeechCapture()
        capture.start()
        capture.append(bytes(1), 48000, 1)
        capture.append(bytes(1), 16000, 1)
        assertNull(capture.finish())
    }

    @Test
    fun `WAV 머리말과 내용이 맞다`() {
        val wav = ByteBuffer.wrap(SpeechRecording(shortArrayOf(1, -2), 48000).toWav()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(48, wav.capacity())
        assertEquals("RIFF", String(wav.array(), 0, 4))
        assertEquals(40, wav.getInt(4))
        assertEquals("WAVEfmt ", String(wav.array(), 8, 8))
        assertEquals(48000, wav.getInt(24))
        assertEquals(96000, wav.getInt(28))
        assertEquals(4, wav.getInt(40))
        assertEquals(-2, wav.getShort(46).toInt())
    }

    @Test
    fun `앞뒤 무음을 여유를 두고 뺀다`() {
        val range = SpeechSegments.split(sound(5.0 to 0, 3.0 to 8000, 4.0 to 0), 28).single()
        assertEquals(4.7, range.first / 16000.0, 0.03)
        assertEquals(8.3, range.last / 16000.0, 0.03)
    }

    @Test
    fun `무음뿐이면 구간이 없다`() {
        assertTrue(SpeechSegments.split(sound(3.0 to 0), 28).isEmpty())
        assertTrue(SpeechSegments.split(sound(3.0 to 20), 28).isEmpty())
        assertTrue(SpeechSegments.split(SpeechRecording(ShortArray(0), 16000), 28).isEmpty())
    }

    @Test
    fun `긴 말은 쉬는 곳에서 나누고 빠지는 부분이 없다`() {
        val ranges = SpeechSegments.split(sound(24.0 to 8000, 0.6 to 0, 30.0 to 8000), 28)
        assertTrue(ranges.size >= 2)
        assertEquals(24.3, ranges[0].last / 16000.0, 0.25)
        assertTrue(ranges.all { it.last - it.first < 28 * 16000 })
        ranges.zipWithNext { a, b -> assertEquals(a.last + 1, b.first) }
        assertEquals(0, ranges.first().first)
        assertTrue(ranges.last().last >= 54.5 * 16000)
    }

    @Test
    fun `쉬는 곳이 없어도 최대 길이를 넘지 않는다`() {
        val ranges = SpeechSegments.split(sound(60.0 to 8000), 28)
        assertTrue(ranges.all { it.last - it.first < 28 * 16000 })
        assertEquals(60.0, ranges.sumOf { it.last - it.first + 1 } / 16000.0, 0.03)
    }

    @Test
    fun `토큰의 바이트를 한글로 되돌린다`() {
        val text = " 척 하려고 애쓰는"
        val mapped = text.toByteArray().map { (0x100 + (it.toInt() and 0xFF)).toChar() }.joinToString("")
        assertEquals(text, OnDeviceWhisper.decodeByteTokens(mapped))
        assertEquals("가", OnDeviceWhisper.decodeByteTokens(mappedOf("가") + mappedOf("나").take(2)))
    }

    private fun mappedOf(text: String) =
        text.toByteArray().map { (0x100 + (it.toInt() and 0xFF)).toChar() }.joinToString("")

    @Test
    fun `되풀이한 출력만 걸러 낸다`() {
        assertFalse(OnDeviceWhisper.isRunaway("안녕하세요 예약하려고 전화했어요", 1_500))
        assertTrue(OnDeviceWhisper.isRunaway("감사합니다 ".repeat(20), 3_000))
    }

    @Test
    fun `기다리는 시간은 길이에 따라 늘고 상한이 있다`() {
        assertEquals(12_000L, OnDeviceWhisper.timeoutMs(8_000))
        assertEquals(20_000L, OnDeviceWhisper.timeoutMs(60_000))
    }
}
