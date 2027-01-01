package org.duckdns.dorandoran.callaiassistant.voiceclone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class VoiceAudioTest {
    private fun tone(hz: Int, rate: Int, seconds: Double = 1.0) =
        FloatArray((rate * seconds).toInt()) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun rms(audio: FloatArray) = sqrt(audio.map { it * it }.average()).toFloat()

    @Test
    fun resample_keepsVoiceAndRemovesAliases() {
        for (rate in listOf(44100, 48000, 16000)) {
            val out = VoiceAudio.resample(tone(1000, rate), rate, 22050)
            assertEquals(22050, out.size)
            val expected = tone(1000, 22050)
            assertTrue("$rate", (1000 until 21000).all { abs(out[it] - expected[it]) < 0.01f })
        }
        assertTrue(rms(VoiceAudio.resample(tone(15000, 44100), 44100, 22050).copyOfRange(1000, 21000)) < 0.01f)
    }

    @Test
    fun trim_removesSilenceAroundVoice() {
        val audio = FloatArray(22050) + tone(200, 22050) + FloatArray(22050)
        assertTrue(VoiceAudio.trim(audio, 22050).size in 22050..27000)
        assertEquals(0, VoiceAudio.trim(FloatArray(22050), 22050).size)
        assertEquals(0, VoiceAudio.trim(FloatArray(0), 22050).size)
    }

    @Test
    fun writeWav_hasPcmHeader() {
        val file = File.createTempFile("voice", ".wav")
        try {
            VoiceAudio.writeWav(file, floatArrayOf(0f, 1f, -2f), 22050)
            val bytes = file.readBytes()
            assertEquals(50, bytes.size)
            assertEquals("RIFF", String(bytes, 0, 4))
            assertEquals("data", String(bytes, 36, 4))
        } finally {
            file.delete()
        }
    }

    @Test
    fun sentences_areSplitOnlyAtSentenceEnds() {
        assertEquals(listOf("3.5km 남았어요.", "곧 가요!"), OnDeviceVoice.splitSentences("3.5km 남았어요. 곧 가요!"))
        val long = "가나다 ".repeat(50)
        val parts = OnDeviceVoice.splitSentences(long)
        assertTrue(parts.all { it.length <= 60 })
        assertEquals(long.replace(" ", ""), parts.joinToString("").replace(" ", ""))
    }
}
