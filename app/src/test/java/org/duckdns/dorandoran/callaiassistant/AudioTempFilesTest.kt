package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.util.AudioTempFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudioTempFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `남은 음성 파일만 지우고 다른 캐시는 그대로 둔다`() {
        val cache = temp.root
        listOf(
            "voice_step1.m4a", "voice_step3.m4a", "voice_merged.m4a",
            "voice_clone_tts_123.wav", "ai_correction_probe_123.wav"
        ).forEach { File(cache, it).writeText("audio") }
        File(AudioTempFiles.createTrainingDir(cache), "voice_step1.m4a").writeText("audio")
        File(cache, "other.bin").writeText("keep")

        AudioTempFiles.clearStale(cache)

        assertEquals(listOf("other.bin"), cache.list()?.toList())
    }

    @Test
    fun `학습할 때마다 새 폴더를 쓴다`() {
        val first = AudioTempFiles.createTrainingDir(temp.root)
        val second = AudioTempFiles.createTrainingDir(temp.root)

        assertTrue(first.isDirectory)
        assertTrue(second.isDirectory)
        assertNotEquals(first, second)
    }

    @Test
    fun `캐시 폴더가 없어도 실패하지 않는다`() {
        AudioTempFiles.clearStale(File(temp.root, "missing"))
    }
}
