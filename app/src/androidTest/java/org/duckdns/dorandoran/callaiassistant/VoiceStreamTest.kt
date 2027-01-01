package org.duckdns.dorandoran.callaiassistant

import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.tts.SherpaOnnxTtsManager
import org.duckdns.dorandoran.callaiassistant.webrtc.CustomAudioDeviceModule
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.sin

/** 나눠 만든 소리를 끝까지 이어서 재생하는지, 통화가 끝나면 바로 멈추는지 확인한다. */
@RunWith(AndroidJUnit4::class)
class VoiceStreamTest {
    private val audioManager = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(AudioManager::class.java)
    private val rate = 22050

    private fun piece(ms: Int) = FloatArray(rate * ms / 1000) { (0.1 * sin(2 * PI * 440 * it / rate)).toFloat() }

    @After
    fun tearDown() {
        SherpaOnnxTtsManager.shutdown()
        CustomAudioDeviceModule.clearTtsQueue()
    }

    @Test
    fun returnsAfterEveryPieceIsPlayed() = runBlocking {
        val pieces = Channel<FloatArray>(Channel.UNLIMITED)
        val started = SystemClock.elapsedRealtime()
        val playing = async { SherpaOnnxTtsManager.playStream(piece(500), pieces, rate, audioManager) }
        delay(200)
        pieces.trySend(piece(1000))
        // 다음 문장이 늦어 재생할 소리가 잠시 떨어져도 이어진다.
        delay(2000)
        pieces.trySend(piece(700))
        pieces.close()
        playing.await()
        val ms = SystemClock.elapsedRealtime() - started
        assertTrue("$ms", ms in 2_600..5_000)
    }

    @Test
    fun stopsWhenCallEnds() = runBlocking {
        val pieces = Channel<FloatArray>(Channel.UNLIMITED)
        repeat(20) { pieces.trySend(piece(1000)) }
        val started = SystemClock.elapsedRealtime()
        val playing = async { SherpaOnnxTtsManager.playStream(piece(500), pieces, rate, audioManager) }
        delay(1000)
        SherpaOnnxTtsManager.shutdown()
        playing.await()
        val ms = SystemClock.elapsedRealtime() - started
        assertTrue("$ms", ms < 4_000)
    }
}
