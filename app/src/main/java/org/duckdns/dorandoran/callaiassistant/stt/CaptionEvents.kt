package org.duckdns.dorandoran.callaiassistant.stt

import org.json.JSONArray
import org.json.JSONObject

/** 한 사람의 인식 결과를 자막 조각으로 바꾼다. */
internal class CaptionEvents {
    // 같은 문장이라도 다시 인식하면 시작 시각이 조금씩 바뀐다. 화면은 시작 시각으로 같은 문장인지 가리므로 처음 값을 쓴다.
    private var sentenceStart: Double? = null

    /** [onInterim]은 아직 바뀔 수 있는 글, [onFinal]은 확정된 문장이다. 빈 글은 넘기지 않는다. */
    fun dispatch(json: String, onInterim: (RealtimeSttPayload) -> Unit, onFinal: (RealtimeSttPayload) -> Unit) {
        val events = JSONArray(json)
        for (i in 0 until events.length()) {
            val event = events.getJSONObject(i)
            when (event.getString("type")) {
                "commit" -> payload(event.words("words"), speechFinal = true)?.let {
                    onFinal(it)
                    sentenceStart = null
                }
                "partial" -> payload(event.words("open") + event.words("tail"), speechFinal = false)?.let(onInterim)
            }
        }
    }

    private fun JSONObject.words(name: String): List<JSONObject> =
        optJSONArray(name)?.let { array -> List(array.length()) { array.getJSONObject(it) } }.orEmpty()

    private fun payload(words: List<JSONObject>, speechFinal: Boolean): RealtimeSttPayload? {
        val text = buildString {
            for (word in words) {
                if (isNotEmpty() && !word.optBoolean("join")) append(' ')
                append(word.getString("text"))
            }
        }
            // 말을 잠시 멈추면 이어질 말이 있다는 뜻으로 "..."가 붙는다. 자막에는 들은 말만 보인다.
            .removeSuffix("...").trim()
        if (text.none { it.isLetterOrDigit() }) return null
        val start = sentenceStart ?: words.first().getDouble("start").also { sentenceStart = it }
        return RealtimeSttPayload(text, start, speechFinal, words.last().getDouble("end"))
    }
}
