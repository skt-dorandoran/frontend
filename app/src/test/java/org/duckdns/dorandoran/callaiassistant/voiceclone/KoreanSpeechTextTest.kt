package org.duckdns.dorandoran.callaiassistant.voiceclone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KoreanSpeechTextTest {
    private val reader = File("src/main/assets/voice-text").let { dir ->
        dir.resolve("ko_rules.txt").inputStream().use { rules ->
            dir.resolve("english_ko.tsv").inputStream().use { english -> KoreanSpeechText(rules, english) }
        }
    }

    private fun read(text: String) = reader.normalize(text).split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    /** 모델을 확인할 때 쓴 발음과 같은지 본다. */
    @Test
    fun phonemes_matchReference() {
        File("src/test/resources/korean-speech-text.tsv").readLines().forEach { line ->
            val (text, expected) = line.split('\t')
            assertEquals(text, expected, reader.phonemes(text).joinToString(""))
        }
    }

    @Test
    fun numbers_areReadByMeaning() {
        assertEquals("세시 삼십분에 만나요", read("3시 30분에 만나요"))
        assertEquals("십사시 오분 기차", read("14:05 기차"))
        assertEquals("세분이 오셨어요", read("3분이 오셨어요"))
        assertEquals("공일공 일이삼사 오육칠팔", read("010-1234-5678"))
        assertEquals("백이십오만원", read("1,250,000원"))
        assertEquals("버스 칠번", read("버스 7번"))
        assertEquals("세번 말했어", read("3번 말했어"))
        assertEquals("삼쩜오킬로미터", read("3.5km"))
        assertEquals("유월 십일", read("6월 10일"))
    }

    @Test
    fun english_isReadInHangul() {
        assertEquals("케이티엑스 타고 서울", read("KTX 타고 Seoul"))
        assertEquals("와이파이 오케이?", read("wifi OK?"))
    }

    @Test
    fun textWithoutLetters_isSkipped() {
        assertTrue(reader.phonemes("😀 ...").isEmpty())
        assertTrue(reader.phonemes("").isEmpty())
    }
}
