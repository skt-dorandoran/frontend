package org.duckdns.dorandoran.callaiassistant

import android.media.AudioManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.voiceclone.OnDeviceVoice
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceAudio
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneStore
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneTts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** 앱에 이미 든 공개 예제 음성으로 등록, 합성, 삭제를 차례로 확인한다. 모델을 넣지 않은 빌드에서는 넘어가는지만 본다. */
@RunWith(AndroidJUnit4::class)
class OnDeviceVoiceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val folder = "speech"
    private val work = File(context.cacheDir, "voice_training_test").apply { mkdirs() }

    @After
    fun tearDown() {
        OnDeviceVoice.release()
        VoiceCloneStore.delete(context)
        SettingsStore.setVoiceCloneEnabled(context, false)
        work.deleteRecursively()
    }

    private fun recordings() = listOf("0.wav", "1.wav", "2.wav").map { name ->
        File(work, name).also { file -> testAssets.open("$folder/$name").use { it.copyTo(file.outputStream()) } }
    }

    @Test
    fun withoutModelFallsBack() = runBlocking {
        assumeFalse(OnDeviceVoice.isSupported)
        SettingsStore.setVoiceCloneEnabled(context, true)
        VoiceCloneStore.save(context, FloatArray(256))
        assertNull(OnDeviceVoice.extractTone(context, recordings()))
        assertEquals("안녕하세요.", VoiceCloneTts.speak(context, "안녕하세요.", audioManager))
    }

    @Test
    fun enrollSpeakAndDelete() = runBlocking {
        assumeTrue(OnDeviceVoice.isSupported)
        SettingsStore.setVoiceCloneEnabled(context, true)
        assertFalse(VoiceCloneTts.isReady(context))

        val tone = OnDeviceVoice.extractTone(context, recordings())
        assertEquals(256, tone?.size)
        VoiceCloneStore.save(context, tone!!)

        // 에뮬레이터는 느리므로 넉넉히 기다린다. 걸린 시간은 로그로 본다.
        for (text in listOf("네, 지금 전화 받을 수 있어요.", "예약을 내일 오후 3시로 바꿔 주세요. 늦으면 다시 연락드릴게요.")) {
            val pieces = ArrayList<FloatArray>()
            assertNull(text, OnDeviceVoice.speak(context, text, VoiceCloneStore.load(context)!!, startLimitMs = 120_000) { pieces.add(it) })
            val audio = VoiceAudio.concat(pieces)
            val seconds = audio.size.toDouble() / OnDeviceVoice.SAMPLE_RATE
            assertTrue("$text: $seconds", seconds in text.length * 0.07..text.length * 0.4)
            assertTrue(text, audio.all { it.isFinite() } && audio.maxOf { abs(it) } in 0.05f..1.5f)
        }

        // 뒤 문장까지 생각해 늦게 시작해도 앞 문장이 빠지지 않는다.
        val short = ArrayList<FloatArray>()
        val both = ArrayList<FloatArray>()
        assertNull(OnDeviceVoice.speak(context, "잠시만 기다려 주세요.", tone, startLimitMs = 120_000) { short.add(it) })
        assertNull(OnDeviceVoice.speak(context, "잠시만 기다려 주세요. 잠시만 기다려 주세요.", tone, startLimitMs = 120_000) { both.add(it) })
        assertTrue(both.sumOf { it.size } > short.sumOf { it.size } * 3 / 2)

        // 첫 소리가 늦으면 시작하지 않고 글을 돌려준다. 한 번 느렸다고 그 통화에서 계속 쉬지는 않는다.
        val text = "잠시만 기다려 주세요."
        assertEquals(text, OnDeviceVoice.speak(context, text, tone, startLimitMs = 50) { error("played") })
        assertNull(OnDeviceVoice.speak(context, text, tone, startLimitMs = 120_000) { true })

        // 연달아 느리면 잠시 쉬고, 통화가 끝나면 풀린다.
        repeat(2) { assertEquals(text, OnDeviceVoice.speak(context, text, tone, startLimitMs = 50) { error("played") }) }
        assertEquals(text, OnDeviceVoice.speak(context, text, tone, startLimitMs = 120_000) { error("played") })
        OnDeviceVoice.release()

        // 재생이 멈추면 나머지를 만들지 않는다.
        var played = 0
        assertNull(OnDeviceVoice.speak(context, "네. 알겠습니다. 고맙습니다.", tone, startLimitMs = 120_000) { played++; false })
        assertEquals(1, played)

        assertTrue(VoiceCloneStore.delete(context))
        assertFalse(VoiceCloneTts.isReady(context))
        assertEquals("안녕하세요.", VoiceCloneTts.speak(context, "안녕하세요.", audioManager))
    }

    @Test
    fun silentRecordingIsRejected() = runBlocking {
        assumeTrue(OnDeviceVoice.isSupported)
        val silence = File(work, "silence.wav")
        testAssets.open("$folder/0.wav").use { input ->
            val bytes = input.readBytes()
            bytes.fill(0, 44)
            silence.writeBytes(bytes)
        }
        assertNull(OnDeviceVoice.extractTone(context, listOf(silence)))
    }
}
