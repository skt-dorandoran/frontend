package org.duckdns.dorandoran.callaiassistant

import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.stt.LiveCaptions
import org.duckdns.dorandoran.callaiassistant.stt.OnDeviceWhisper
import org.duckdns.dorandoran.callaiassistant.stt.RealtimeSttPayload
import org.duckdns.dorandoran.callaiassistant.stt.SpeechRecording
import org.duckdns.dorandoran.callaiassistant.voiceclone.OnDeviceVoice
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/** 한 통화에서 자막, AI 보정 받아쓰기, 음성 클론이 겹칠 때. 걸린 시간과 메모리는 기기마다 달라 로그로만 본다. */
@RunWith(AndroidJUnit4::class)
class CallLoadTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets

    private class Counter : LiveCaptions.Listener {
        val sentences = AtomicInteger()
        override fun onInterim(payload: RealtimeSttPayload) = Unit
        override fun onFinal(payload: RealtimeSttPayload) { sentences.incrementAndGet() }
        override fun onSilence(durationSec: Double) = Unit
        override fun onStateChanged(state: LiveCaptions.State) { Log.i(TAG, "captions: $state") }
    }

    @After
    fun tearDown() {
        OnDeviceVoice.release()
        OnDeviceWhisper.release()
    }

    private fun bytes(name: String) = testAssets.open("speech/$name").use { it.readBytes() }

    private fun samples(name: String): ShortArray {
        val wav = bytes(name)
        val pcm = ByteBuffer.wrap(wav, 44, wav.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(pcm.remaining()).also { pcm.get(it) }
    }

    @Test
    fun captionsContinueDuringCorrectionAndVoice() = runBlocking {
        assumeTrue(BuildConfig.ON_DEVICE_STT && OnDeviceVoice.isSupported)
        val files = listOf("0.wav", "1.wav", "2.wav").map { name ->
            File(context.cacheDir, "load_$name").also { it.writeBytes(bytes(name)) }
        }
        val tone = OnDeviceVoice.extractTone(context, files)
        files.forEach { it.delete() }

        val mine = Counter()
        val theirs = Counter()
        val streams = listOf(
            LiveCaptions.start(context, LiveCaptions.Speaker.LOCAL, mine) to listOf("3.wav", "1.wav"),
            LiveCaptions.start(context, LiveCaptions.Speaker.REMOTE, theirs) to listOf("0.wav", "2.wav")
        )
        val frame = LiveCaptions.SAMPLE_RATE / 100
        val talking = streams.map { (stream, names) ->
            launch(Dispatchers.Default) {
                val pcm = names.map { name -> samples(name).let { s -> FloatArray(s.size + 16_000) { if (it < s.size) s[it] / 32768f else 0f } } }
                val started = System.nanoTime()
                var sent = 0L
                while (isActive) {
                    for (speech in pcm) for (at in 0 until speech.size - frame step frame) {
                        stream.push(speech.copyOfRange(at, at + frame))
                        sent += 10
                        delay(sent - (System.nanoTime() - started) / 1_000_000)
                    }
                }
            }
        }
        var peakMb = 0L
        val watching = launch(Dispatchers.Default) {
            while (isActive) {
                peakMb = maxOf(peakMb, Debug.getPss() shr 10)
                delay(500)
            }
        }

        delay(15_000)
        Log.i(TAG, "captions only: peakMb=$peakMb")
        OnDeviceWhisper.prepare(context)
        repeat(2) {
            val started = System.nanoTime()
            val heard = async { OnDeviceWhisper.transcribe(context, SpeechRecording(samples("2.wav"), 16000), timeoutMs = 120_000) }
            val left = OnDeviceVoice.speak(context, "예약을 내일 오후 3시로 바꿔 주세요.", tone!!, startLimitMs = 120_000) { true }
            val result = heard.await()
            Log.i(TAG, "together: ms=${(System.nanoTime() - started) / 1_000_000} peakMb=$peakMb")
            assertNull(left)
            assertTrue("$result", result is OnDeviceWhisper.Result.Text)
        }
        delay(15_000)
        talking.forEach { it.cancel() }
        watching.cancel()
        streams.forEach { it.first.stop() }
        assertTrue("${mine.sentences} ${theirs.sentences}", mine.sentences.get() > 0 && theirs.sentences.get() > 0)
    }

    private companion object {
        const val TAG = "CallLoadTest"
    }
}
