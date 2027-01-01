package org.duckdns.dorandoran.callaiassistant

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.duckdns.dorandoran.callaiassistant.stt.LiveCaptions
import org.duckdns.dorandoran.callaiassistant.stt.RealtimeSttPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 앱에 든 자막 모델로 두 사람의 말을 함께 받아쓴다. */
@RunWith(AndroidJUnit4::class)
class LiveCaptionsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private class Recorder : LiveCaptions.Listener {
        val finals = CopyOnWriteArrayList<String>()
        val states = CopyOnWriteArrayList<LiveCaptions.State>()
        val interim = CountDownLatch(1)
        val final = CountDownLatch(1)
        val silence = CountDownLatch(1)

        override fun onInterim(payload: RealtimeSttPayload) = interim.countDown()
        override fun onFinal(payload: RealtimeSttPayload) {
            finals += payload.text
            final.countDown()
        }
        override fun onSilence(durationSec: Double) = silence.countDown()
        override fun onStateChanged(state: LiveCaptions.State) {
            states += state
        }
    }

    private fun speech(name: String): FloatArray {
        val wav = instrumentation.context.assets.open("speech/$name").use { it.readBytes() }
        val pcm = ByteBuffer.wrap(wav, 44, wav.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(pcm.remaining()) { pcm.get(it) / 32768f }
    }

    @Test
    fun twoSpeakersShareOneModel() {
        // 통화를 두 번 하는 것처럼 내렸다가 다시 올린다.
        repeat(2) {
            val mine = Recorder()
            val theirs = Recorder()
            val streams = listOf(
                LiveCaptions.start(instrumentation.targetContext, LiveCaptions.Speaker.LOCAL, mine) to speech("1.wav") + FloatArray(32_000),
                LiveCaptions.start(instrumentation.targetContext, LiveCaptions.Speaker.REMOTE, theirs) to speech("3.wav") + FloatArray(32_000)
            )
            val frame = LiveCaptions.SAMPLE_RATE / 100
            for (at in 0 until streams.maxOf { it.second.size } step frame) {
                for ((stream, pcm) in streams) {
                    if (at < pcm.size) stream.push(pcm.copyOfRange(at, minOf(at + frame, pcm.size)))
                }
                Thread.sleep(10)
            }
            for (recorder in listOf(mine, theirs)) {
                assertTrue(recorder.interim.await(60, TimeUnit.SECONDS))
                assertTrue(recorder.final.await(60, TimeUnit.SECONDS))
                assertTrue(recorder.silence.await(60, TimeUnit.SECONDS))
            }
            streams.forEach { it.first.stop() }
            assertTrue("${mine.finals}", mine.finals.joinToString(" ").contains("피라미드"))
            assertTrue("${theirs.finals}", theirs.finals.joinToString(" ").contains("자동차"))
            assertEquals(emptyList<LiveCaptions.State>(), mine.states + theirs.states)
        }
    }
}
