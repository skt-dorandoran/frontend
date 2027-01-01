package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.stt.AudioBacklog
import org.duckdns.dorandoran.callaiassistant.stt.CaptionEvents
import org.duckdns.dorandoran.callaiassistant.stt.ComprehensionDetector
import org.duckdns.dorandoran.callaiassistant.stt.RealtimeSttPayload
import org.duckdns.dorandoran.callaiassistant.stt.SilenceDetector
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.CallViewModel
import org.json.JSONArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionsTest {
    private fun dispatch(json: String): Pair<List<RealtimeSttPayload>, List<RealtimeSttPayload>> {
        val interim = mutableListOf<RealtimeSttPayload>()
        val final = mutableListOf<RealtimeSttPayload>()
        CaptionEvents().dispatch(json, interim::add, final::add)
        return interim to final
    }

    @Test
    fun partialAndCommit_becomeInterimAndFinal() {
        val (interim, final) = dispatch(
            """[{"type":"commit","words":[{"text":"뭐라고요?","start":1.5,"end":2.0}]},
                {"type":"eou","at":2.1,"p":0.9},
                {"type":"partial","open":[{"text":"내일","start":3.0,"end":3.2}],"tail":[{"text":"세","start":3.3,"end":3.4},{"text":"시에...","start":3.4,"end":3.5}]}]"""
        )
        assertEquals(listOf(RealtimeSttPayload("뭐라고요?", 1.5, speechFinal = true, end = 2.0)), final)
        assertEquals(listOf(RealtimeSttPayload("내일 세 시에", 3.0, end = 3.5)), interim)
    }

    @Test
    fun joinedWordsAndEmptyText() {
        val (interim, final) = dispatch(
            """[{"type":"commit","words":[{"text":"3","start":0,"end":1},{"text":"시","start":1,"end":2,"join":true}]},
                {"type":"partial","open":[],"tail":[]},
                {"type":"partial","open":[{"text":"...","start":0,"end":1}],"tail":[]}]"""
        )
        assertEquals("3시", final.single().text)
        assertTrue(interim.isEmpty())
    }

    @Test
    fun sentencesOfOneSpeaker_goToSeparateBubbles() {
        val viewModel = CallViewModel()
        val events = CaptionEvents()
        // 다시 인식하면서 시작 시각이 바뀌어도 같은 말풍선을 고친다.
        for (json in listOf(
            """[{"type":"partial","open":[],"tail":[{"text":"안녕","start":0.5,"end":0.8}]}]""",
            """[{"type":"partial","open":[],"tail":[{"text":"안녕하","start":0.3,"end":0.9}]}]""",
            """[{"type":"commit","words":[{"text":"안녕하세요.","start":0.4,"end":1.0}]}]""",
            """[{"type":"partial","open":[],"tail":[{"text":"내일","start":2.0,"end":2.3}]}]""",
            """[{"type":"commit","words":[{"text":"내일","start":2.1,"end":2.3},{"text":"갈게요.","start":2.3,"end":2.8}]}]"""
        )) {
            events.dispatch(
                json,
                { viewModel.updateRemoteSttMessage(it, isFinal = false) },
                { viewModel.updateRemoteSttMessage(it, isFinal = true) }
            )
        }
        assertEquals(listOf("안녕하세요.", "내일 갈게요."), viewModel.messages.value.map { it.text })
    }

    @Test
    fun speakingTogether_doesNotRepeatSentence() {
        val viewModel = CallViewModel()
        viewModel.updateMySttMessage(RealtimeSttPayload("저는", 1.0), isFinal = false)
        viewModel.updateRemoteSttMessage(RealtimeSttPayload("잠깐", 1.1), isFinal = false)
        viewModel.updateMySttMessage(RealtimeSttPayload("저는 괜찮아요", 1.0), isFinal = false)
        viewModel.updateRemoteSttMessage(RealtimeSttPayload("잠깐만요.", 1.1, speechFinal = true), isFinal = true)
        viewModel.updateMySttMessage(RealtimeSttPayload("저는 괜찮아요.", 1.0, speechFinal = true), isFinal = true)
        viewModel.updateMySttMessage(RealtimeSttPayload("가요.", 3.0, speechFinal = true), isFinal = true)
        assertEquals(listOf("저는 괜찮아요.", "잠깐만요.", "가요."), viewModel.messages.value.map { it.text })
    }

    /** 기대 값은 backend의 `services/crisis_service.py`를 같은 입력으로 실행해 얻었다. */
    @Test
    fun comprehension_matchesServerRules() {
        val cases = JSONArray(javaClass.getResource("/comprehension-cases.json")!!.readText())
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val detector = ComprehensionDetector()
            val steps = case.getJSONArray("steps")
            for (j in 0 until steps.length()) {
                val step = steps.getJSONObject(j)
                assertEquals(
                    "${case.getString("name")} $j ${step.getString("text")}",
                    step.getBoolean("alert"),
                    detector.onFinal(step.getString("text"), step.getLong("at") * 1000)
                )
            }
        }
    }

    @Test
    fun silence_isReportedOnceUntilNextText() {
        val silence = SilenceDetector(thresholdMs = 3_000, startMs = 0)
        assertNull(silence.check(2_999))
        assertEquals(3.0, silence.check(3_000)!!, 0.0)
        assertNull(silence.check(10_000))
        silence.onText(10_500)
        assertNull(silence.check(13_000))
        assertEquals(3.5, silence.check(14_000)!!, 0.0)
    }

    @Test
    fun backlog_keepsOrderAndDropsWhenTooLong() {
        val backlog = AudioBacklog(limit = 6)
        backlog.add(floatArrayOf(1f, 2f))
        backlog.add(floatArrayOf(3f, 4f))
        assertArrayEquals(floatArrayOf(1f, 2f), backlog.take(3), 0f)
        assertArrayEquals(floatArrayOf(3f, 4f), backlog.take(3), 0f)
        assertEquals(0, backlog.take(3).size)
        assertEquals(0, backlog.consumeDropped())

        repeat(4) { backlog.add(floatArrayOf(it.toFloat(), it.toFloat())) }
        assertEquals(6, backlog.consumeDropped())
        assertEquals(0, backlog.consumeDropped())
        assertArrayEquals(floatArrayOf(3f, 3f), backlog.take(10), 0f)
    }
}
