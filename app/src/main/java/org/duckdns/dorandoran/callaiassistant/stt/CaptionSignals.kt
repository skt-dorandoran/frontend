package org.duckdns.dorandoran.callaiassistant.stt

/** 글이 [thresholdMs] 동안 나오지 않으면 한 번 알린다. 다시 글이 나오면 처음부터 센다. */
class SilenceDetector(private val thresholdMs: Long, startMs: Long) {
    private var lastTextMs = startMs
    private var reported = false

    fun onText(nowMs: Long) {
        lastTextMs = nowMs
        reported = false
    }

    /** 침묵을 알려야 하면 침묵 시간(초), 아니면 null. 1초마다 부른다. */
    fun check(nowMs: Long): Double? {
        val silentMs = nowMs - lastTextMs
        if (reported || silentMs < thresholdMs) return null
        reported = true
        return silentMs / 1000.0
    }
}

/**
 * 상대방이 되묻는 말("네?", "다시 말해주세요")을 세어 이해하지 못한 것으로 보이면 알린다.
 * 같은 말이 [DUPLICATE_SECONDS]초 안에 이어지면 한 번으로 세고, [RESET_SECONDS]초 동안 말이 없으면 처음부터 센다.
 */
class ComprehensionDetector {
    private var failures = 0
    private var lastKeyword: String? = null
    private var lastKeywordAt = 0L
    private var lastActivityAt: Long? = null

    /** 확정된 글마다 부른다. 이번 말로 [THRESHOLD]번이 되면 true. */
    fun onFinal(text: String, nowMs: Long): Boolean {
        val now = nowMs / 1000
        if (lastActivityAt?.let { now - it >= RESET_SECONDS } == true) clear()
        lastActivityAt = now
        val normalized = text.trim()
        val keyword = KEYWORDS.firstOrNull { it in normalized } ?: return false
        if (keyword == lastKeyword && now - lastKeywordAt <= DUPLICATE_SECONDS) return false
        failures++
        lastKeyword = keyword
        lastKeywordAt = now
        if (failures < THRESHOLD) return false
        clear()
        return true
    }

    private fun clear() {
        failures = 0
        lastKeyword = null
    }

    private companion object {
        const val THRESHOLD = 2
        const val DUPLICATE_SECONDS = 10L
        const val RESET_SECONDS = 120L

        val KEYWORDS = listOf(
            "네?", "예?", "어?", "응?", "엉?", "어어?", "네네?", "뭐?", "뭔데?", "뭐라고?", "뭐라구?", "뭐라는거야?", "뭐래?", "뭐라", "뭐예요?",
            "뭐라고요?", "뭐라구요?", "뭐라는 거예요?", "뭐라시는 거예요?", "뭡니까?", "뭐라는 겁니까?", "뭐라 하셨어요?", "뭐라셨어요?", "안 들려요", "잘 안 들려요",
            "안 들렸어요", "잘 안 들렸어요", "못 들었어요", "못 들었는데요", "잘 못 들었어요", "잘 못 들었는데요", "안 들리는데요", "잘 안 들리는데요", "소리가 안 들려요",
            "목소리가 안 들려요", "잘 안 들리네요", "소리가 작아요", "목소리가 작아요", "끊겨요", "끊기네요", "다시", "다시요?", "다시요", "한번만 다시", "다시 한번",
            "다시 말해주세요", "다시 말씀해주세요", "다시 얘기해주세요", "다시 말해줘요", "다시 말해 줄래요?", "다시 말씀해 주세요", "다시 한 번 말씀해주세요",
            "다시 한번 말해주세요", "한 번 더", "한번 더", "다시 한 번만", "다시 한번만", "한 번만 더", "한번만 더", "다시 한 번 말해줘요", "다시 한번 말해줘요",
            "다시 설명해주세요", "다시 얘기해 주세요", "무슨?", "무슨 말?", "무슨 말이야?", "무슨 말이에요?", "무슨 말씀?", "무슨 말씀이세요?", "무슨 말씀이신가요?",
            "무슨 말씀이십니까?", "무슨 얘기세요?", "무슨 얘기예요?", "무슨 뜻?", "무슨 뜻이에요?", "무슨 뜻이세요?", "무슨 뜻인가요?", "무슨 의미예요?", "무슨 의미세요?",
            "이해가", "이해 못했어요", "이해 못 했어요", "이해를 못했어요", "이해가 안 가요", "이해가 안 돼요", "이해가 안되요", "이해 안 돼요", "이해 못하겠어요",
            "이해를 못하겠어요", "잘 이해가 안 가요", "이해가 잘 안 가요", "이해가 잘 안되네요", "이해가 어려워요", "무슨 소리예요?", "무슨 소리세요?", "무슨 소리야?",
            "못 알아들었어요", "못 알아들었는데요", "잘 못 알아들었어요", "알아듣지 못했어요", "잘 못 알아들었는데요", "잘 모르겠어요", "잘 모르겠는데요", "잘 모르겠네요",
            "무슨 말인지", "무슨 말인지 모르겠어요", "무슨 말씀인지 모르겠어요", "그게 무슨", "그게 무슨 말이에요?", "그게 무슨 뜻이에요?", "그게 무슨 의미예요?",
            "그게 뭔 말이에요?", "천천히", "천천히 말해주세요", "천천히 말씀해주세요", "천천히 얘기해주세요", "좀 천천히", "좀 천천히 말해주세요", "크게", "크게 말해주세요",
            "크게 말씀해주세요", "좀 크게", "소리 좀 크게", "목소리 좀 크게"
        )
    }
}
