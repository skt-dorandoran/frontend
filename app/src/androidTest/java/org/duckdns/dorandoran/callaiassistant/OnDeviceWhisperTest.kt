package org.duckdns.dorandoran.callaiassistant

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.stt.OnDeviceWhisper
import org.duckdns.dorandoran.callaiassistant.stt.SpeechRecording
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 공개 예제 음성을 휴대폰 안 모델로 받아쓴다. 모델을 넣지 않은 빌드에서는 넘어가는지만 본다. */
@RunWith(AndroidJUnit4::class)
class OnDeviceWhisperTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
    private val folder = "speech"

    @After
    fun tearDown() = OnDeviceWhisper.release()

    private fun recording(name: String): SpeechRecording {
        val wav = testAssets.open("$folder/$name").use { it.readBytes() }
        val pcm = ByteBuffer.wrap(wav, 44, wav.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return SpeechRecording(ShortArray(pcm.remaining()).also { pcm.get(it) }, 16000)
    }

    private fun letters(text: String) = text.filter { it.isLetterOrDigit() }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1)
            next[0] = i + 1
            for (j in b.indices) {
                next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            }
            row = next
        }
        return row[b.length]
    }

    @Test
    fun withoutModelFallsBack() = runBlocking {
        assumeFalse(BuildConfig.ON_DEVICE_STT)
        OnDeviceWhisper.prepare(context)
        assertEquals(OnDeviceWhisper.Result.Unavailable, OnDeviceWhisper.transcribe(context, recording("0.wav")))
    }

    @Test
    fun transcribesSamplesAfterReload() = runBlocking {
        assumeTrue(BuildConfig.ON_DEVICE_STT)
        var errors = 0
        var total = 0
        val expected = testAssets.open("$folder/trans.txt").bufferedReader().readLines()
            .filter { it.isNotBlank() }.map { it.substringBefore(' ') to letters(it.substringAfter(' ')) }
        // 통화를 두 번 하는 것처럼 내렸다가 다시 올린다.
        repeat(2) {
            OnDeviceWhisper.prepare(context)
            for ((name, text) in expected) {
                // 에뮬레이터는 휴대폰보다 느릴 수 있어 정확도만 보고 시간은 로그로 남긴다.
                val result = OnDeviceWhisper.transcribe(context, recording(name), timeoutMs = 120_000)
                assertTrue("$name: $result", result is OnDeviceWhisper.Result.Text)
                errors += distance(text, letters((result as OnDeviceWhisper.Result.Text).text))
                total += text.length
            }
            OnDeviceWhisper.release()
        }
        Log.i("OnDeviceWhisperTest", "errors=$errors total=$total")
        assertTrue("errors=$errors total=$total", errors * 10 <= total)
    }

    @Test
    fun silenceIsNotTranscribed() = runBlocking {
        val silence = SpeechRecording(ShortArray(16000 * 3), 16000)
        assertEquals(OnDeviceWhisper.Result.Unavailable, OnDeviceWhisper.transcribe(context, silence))
    }
}
