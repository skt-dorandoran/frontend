package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.TtsMicMixer
import org.duckdns.dorandoran.callaiassistant.webrtc.TtsPcmRing
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** webrtc-patch/tests/tts_mic_mixer_test.cc와 같은 조건을 확인한다. */
class TtsMicMixerTest {
    private class Rig(val rate: Int = 48000, val channels: Int = 1) {
        val ring = TtsPcmRing()
        val mixer = TtsMicMixer(ring)
        val frames = rate / 100
        val samples = frames * channels

        fun push(pcm: ShortArray) = assertEquals(pcm.size, ring.push(pcm))

        fun run(mic: ShortArray, muted: Boolean): ShortArray = mic.copyOf().also {
            mixer.process(it, it.size / channels, channels, rate, muted)
        }
    }

    /** 처음 네이티브 믹서의 계산. TTS가 나오는 동안의 결과를 비교한다. */
    private class LegacyMixer {
        private var envelope = 0f
        private var previousInput = 0f
        private var previousOutput = 0f

        fun process(mic: ShortArray, tts: ShortArray, rate: Int) {
            val step = 1f / (rate / 200)
            val dt = 1f / rate
            val rc = 1f / (2f * 3.14159265f * 70f)
            val alpha = rc / (rc + dt)
            for (i in tts.indices) {
                envelope = minOf(envelope + step, 1f)
                val input = mic[i] * (1f - (1f - 0.28f) * envelope) + tts[i] * 0.92f * envelope
                var mixed = alpha * (previousOutput + input - previousInput)
                previousInput = input
                previousOutput = mixed
                if (mixed > 27000f) mixed = 27000f + (mixed - 27000f) * 0.2f
                if (mixed < -27000f) mixed = -27000f + (mixed + 27000f) * 0.2f
                mic[i] = mixed.coerceIn(-32768f, 32767f).toInt().toShort()
            }
        }
    }

    private val formats = listOf(8000, 16000, 44100, 48000, 96000).flatMap { listOf(it to 1, it to 2) }

    private fun noise(count: Int, amplitude: Int, seed: Int): ShortArray {
        val random = Random(seed)
        return ShortArray(count) { random.nextInt(-amplitude, amplitude + 1).toShort() }
    }

    private fun constant(count: Int, value: Int) = ShortArray(count) { value.toShort() }

    private fun sine(count: Int, amplitude: Int, hz: Int, start: Int = 0) =
        ShortArray(count) { (amplitude * sin(2 * PI * hz * (start + it) / 48000)).toInt().toShort() }

    private fun ShortArray.isSilent() = all { it.toInt() == 0 }

    private fun ShortArray.peak() = maxOf { abs(it.toInt()) }

    @Test
    fun `TTS가 없고 음소거가 아니면 마이크 소리를 그대로 보낸다`() {
        for ((rate, channels) in formats) {
            val rig = Rig(rate, channels)
            repeat(20) {
                val mic = noise(rig.samples, 32767, it)
                assertArrayEquals(mic, rig.run(mic, false))
            }
        }
    }

    @Test
    fun `음소거 중에는 마이크 없이 TTS만 보낸다`() {
        for ((rate, channels) in formats) {
            val a = Rig(rate, channels)
            val b = Rig(rate, channels)
            repeat(20) { assertTrue(a.run(noise(a.samples, 32767, it), true).isSilent()) }
            b.run(ShortArray(b.samples), true)
            var heard = false
            for (i in 0 until 60) {
                if (i < 30) {
                    val count = if (i % 7 == 3) a.frames / 2 * channels else a.samples
                    val tts = noise(count, 20000, 100 + i)
                    a.push(tts)
                    b.push(tts)
                }
                // 마이크 입력이 무엇이든 결과가 같아야 한다.
                val out = a.run(noise(a.samples, 32767, 200 + i), true)
                assertArrayEquals(b.run(ShortArray(b.samples), true), out)
                heard = heard || !out.isSilent()
                if (i >= 45) assertTrue(out.isSilent())
            }
            assertTrue(heard)
        }
    }

    @Test
    fun `음소거와 해제는 10ms 동안 부드럽게 바뀐다`() {
        for ((rate, channels) in formats) {
            val rig = Rig(rate, channels)
            val mic = constant(rig.samples, 20000)
            val maxStep = 20000 / rig.frames + 2
            rig.run(mic, false)
            val out = rig.run(mic, true) + rig.run(mic, true)
            val last = out.indexOfLast { it.toInt() != 0 } / channels
            assertTrue(last in rig.frames * 9 / 10..rig.frames + 1)
            for (f in 1 until out.size / channels) {
                assertTrue(out[(f - 1) * channels] - out[f * channels] in 0..maxStep)
            }
            assertTrue(rig.run(mic, true).isSilent())
            assertTrue(abs(rig.run(mic, false)[0].toInt()) <= maxStep)
            rig.run(mic, false)
            assertArrayEquals(mic, rig.run(mic, false))
        }
    }

    @Test
    fun `TTS가 나오는 중 음소거하면 TTS만 남는다`() {
        val a = Rig()
        val b = Rig()
        for (i in 0 until 40) {
            val tts = noise(a.samples, 15000, i)
            a.push(tts)
            b.push(tts)
            val out = a.run(noise(a.samples, 20000, 500 + i), i >= 10)
            val ttsOnly = b.run(ShortArray(b.samples), true)
            if (i >= 25) assertArrayEquals(ttsOnly, out)
        }
    }

    @Test
    fun `TTS가 나오는 동안 마이크를 줄이고 끝나면 되돌린다`() {
        val rig = Rig()
        fun micAt(i: Int) = sine(480, 10000, 1000, i * 480)
        var ducked = 0
        for (i in 0 until 20) {
            rig.push(ShortArray(480))
            ducked = rig.run(micAt(i), false).peak()
        }
        assertTrue("$ducked", ducked in 2700..2850)
        for (i in 20 until 31) rig.run(micAt(i), false)
        assertArrayEquals(micAt(31), rig.run(micAt(31), false))
    }

    @Test
    fun `큰 마이크 소리와 TTS가 겹쳐도 넘치지 않는다`() {
        val rig = Rig()
        var peak = 0
        for (i in 0 until 50) {
            val loud = sine(480, 32767, 1000, i * 480)
            rig.push(loud)
            val out = rig.run(loud, false)
            // 넘쳐서 부호가 뒤집히면 이웃 샘플 사이가 크게 벌어진다.
            for (k in 1 until out.size) assertTrue(abs(out[k] - out[k - 1]) < 8000)
            peak = maxOf(peak, out.peak())
        }
        assertTrue("$peak", peak in 27001..32000)
    }

    @Test
    fun `TTS 구간의 결과는 기존 네이티브 믹서와 같다`() {
        for (rate in listOf(8000, 16000, 44100, 48000, 96000)) {
            val rig = Rig(rate)
            val legacy = LegacyMixer()
            for (i in 0 until 100) {
                val mic = noise(rig.samples, 32767, i)
                val tts = if (i < 5) ShortArray(0) else noise(rig.samples, 32767, 1000 + i)
                val expected = mic.copyOf()
                legacy.process(expected, tts, rate)
                rig.push(tts)
                assertArrayEquals(expected, rig.run(mic, false))
            }
        }
    }

    @Test
    fun `TTS가 프레임 중간에 끝나도 소리가 튀지 않는다`() {
        val rig = Rig()
        var out = ShortArray(0)
        for (i in 0 until 30) {
            rig.push(ShortArray(if (i < 10) 480 else if (i == 10) 137 else 0))
            out += rig.run(sine(480, 20000, 200, i * 480), false)
        }
        for (k in 1 until out.size) assertTrue(abs(out[k] - out[k - 1]) < 600)
    }

    @Test
    fun `스테레오의 각 채널은 모노 결과와 같다`() {
        val stereo = Rig(channels = 2)
        val left = Rig()
        val right = Rig()
        fun interleave(l: ShortArray, r: ShortArray) =
            ShortArray(l.size * 2) { if (it % 2 == 0) l[it / 2] else r[it / 2] }
        for (i in 0 until 60) {
            val micL = noise(480, 30000, i)
            val micR = noise(480, 3000, 100 + i)
            val count = if (i == 30) 101 else if (i < 30) 480 else 0
            val ttsL = noise(count, 25000, 200 + i)
            val ttsR = noise(count, 500, 300 + i)
            stereo.push(interleave(ttsL, ttsR))
            left.push(ttsL)
            right.push(ttsR)
            val muted = i in 15 until 40
            assertArrayEquals(
                interleave(left.run(micL, muted), right.run(micR, muted)),
                stereo.run(interleave(micL, micR), muted)
            )
        }
    }

    @Test
    fun `초기화하면 이전 통화의 소리와 상태가 남지 않는다`() {
        val rig = Rig()
        rig.push(noise(rig.samples + 100, 20000, 1))
        rig.run(noise(rig.samples, 20000, 2), false)
        rig.ring.clear()
        rig.mixer.reset()
        assertTrue(rig.run(noise(rig.samples, 32767, 3), true).isSilent())
        rig.mixer.reset()
        val mic = noise(rig.samples, 32767, 4)
        assertArrayEquals(mic, rig.run(mic, false))
    }

    @Test
    fun `지원하지 않는 채널 수와 긴 입력도 음소거한다`() {
        val rig = Rig()
        val threeChannels = constant(30, 1000)
        rig.mixer.process(threeChannels, 10, 3, 48000, true)
        assertTrue(threeChannels.isSilent())
        val long = constant(1920, 1000)
        rig.mixer.reset()
        rig.mixer.process(long, 1920, 1, 0, true)
        assertTrue(long.isSilent())
        rig.mixer.process(ShortArray(0), 0, 0, 0, true)
    }

    @Test
    fun `큐는 순서를 지키고 가득 차면 뒷부분을 버린다`() {
        val ring = TtsPcmRing()
        val capacity = TtsPcmRing.CAPACITY
        val out = ShortArray(capacity + 10)
        assertEquals(0, ring.pop(out, 480, 1))
        var next = 0
        repeat(1000) {
            val data = ShortArray(959) { k -> (next + k).toShort() }
            assertEquals(959, ring.push(data))
            assertEquals(959, ring.available)
            assertEquals(959, ring.pop(out, 2000, 1))
            assertArrayEquals(data, out.copyOf(959))
            next += 959
        }
        val big = ShortArray(capacity + 10) { it.toShort() }
        assertEquals(capacity, ring.push(big))
        assertEquals(0, ring.push(big))
        assertEquals(capacity, ring.available)
        assertEquals(capacity, ring.pop(out, out.size, 1))
        assertArrayEquals(big.copyOf(capacity), out.copyOf(capacity))
        ring.push(big)
        ring.clear()
        assertEquals(0, ring.available)
        assertEquals(0, ring.pop(out, 480, 1))
        // 스테레오는 짝이 맞는 만큼만 꺼낸다.
        ring.push(big.copyOf(5))
        assertEquals(4, ring.pop(out, 480, 2))
        assertEquals(1, ring.available)
    }

    @Test
    fun `넣기와 꺼내기를 동시에 해도 순서와 개수가 유지된다`() {
        val ring = TtsPcmRing()
        val total = 2_000_000
        val writer = thread {
            var sent = 0
            while (sent < total) {
                sent += ring.push(ShortArray(minOf(777, total - sent)) { (sent + it).toShort() })
            }
        }
        val out = ShortArray(480)
        var received = 0
        while (received < total) {
            val count = ring.pop(out, out.size, 1)
            for (i in 0 until count) assertEquals((received++).toShort(), out[i])
        }
        writer.join()
    }

    @Test
    fun `꺼내는 중에 비우면 섞인 데이터를 돌려주지 않는다`() {
        val ring = TtsPcmRing()
        val done = java.util.concurrent.atomic.AtomicBoolean()
        // 값이 1씩 늘어나는 연속 데이터만 넣는다. 덮어쓴 데이터를 읽으면 연속이 깨진다.
        val writer = thread {
            var next = 0
            repeat(20_000) {
                next += ring.push(ShortArray(960) { k -> (next + k).toShort() })
                if (it % 3 == 0) ring.clear()
            }
            done.set(true)
        }
        val out = ShortArray(960)
        var broken = 0
        while (!done.get()) {
            val count = ring.pop(out, out.size, 1)
            for (i in 1 until count) if (out[i] != (out[i - 1] + 1).toShort()) broken++
        }
        writer.join()
        assertEquals(0, broken)
    }
}
