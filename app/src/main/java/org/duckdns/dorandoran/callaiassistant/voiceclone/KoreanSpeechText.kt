package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context
import java.io.InputStream
import java.text.Normalizer

/**
 * 화면의 글을 음성 모델이 읽을 자모로 바꾼다. 숫자, 단위, 영어를 한글로 읽고 표준 발음 규칙을 적용한다.
 * 규칙 파일은 g2pK에서, 영어 발음은 CMUdict에서 만들었다(assets/licenses/on-device-voice.txt).
 */
class KoreanSpeechText(rules: InputStream, english: InputStream) {
    private val idioms = ArrayList<Pair<String, String>>()
    private val table = ArrayList<Pair<Regex, String>>()
    private val englishWords = HashMap<String, String>()

    init {
        var inTable = false
        rules.bufferedReader().forEachLine { line ->
            when {
                line.startsWith("[") -> inTable = line == "[table]"
                line.isNotEmpty() -> {
                    val (from, to) = line.split('\t')
                    // 규칙 파일의 \1은 첫 번째 묶음을 뜻한다.
                    if (inTable) table += Regex(from) to to.replace(Regex("""\\(\d)"""), "\\$$1")
                    else idioms += from to to
                }
            }
        }
        english.bufferedReader().forEachLine { line ->
            val tab = line.indexOf('\t')
            englishWords[line.substring(0, tab)] = line.substring(tab + 1)
        }
    }

    /** 발음할 자모와 문장부호. 읽을 글자가 없으면 빈 목록. */
    fun phonemes(text: String): List<String> {
        val tokens = TOKEN.findAll(normalize(text)).map { it.value }.toList()
        if (tokens.none { it[0] >= '가' }) return emptyList()
        return tokens.flatMap { token ->
            when {
                token[0] >= '가' -> pronounce(token).map { it.toString() }
                token == "-" -> listOf(",")
                else -> listOf(token)
            }
        }
    }

    internal fun normalize(source: String): String {
        var t = Normalizer.normalize(source.replace("℃", "°C"), Normalizer.Form.NFC)
        t = t.replace(Regex("""https?://\S+"""), " 링크 ")
        t = t.replace(Regex("ㅇㅋ|ㅇㅇ|ㄴㄴ|ㄱㄱ|ㅇㅈ|ㄱㅅ|ㅈㅅ")) { CHAT_JAMO.getValue(it.value) }
        t = t.replace(Regex("[ㅋㅎㅠㅜ]+")) { m ->
            CHAT_JAMO.getValue(m.value.take(1)).repeat(minOf(m.value.length, 2))
        }
        t = t.replace(Regex("[ㄱ-ㅎ]+"), "")
        t = t.replace(Regex("(?i)mp3"), "엠피쓰리").replace(Regex("(?i)mp4"), "엠피포")
        t = readNumbers(t)
        t = t.replace(Regex("[A-Za-z]+(?:'[a-z]+)?")) { readEnglish(it.value) }
        SYMBOLS.forEach { (symbol, word) -> t = t.replace(symbol, word) }
        t = t.replace("。", ".").replace("、", ",").replace("…", "...")
        t = t.replace(Regex("""[;:·()\[\]{}"“”‘’]"""), " ")
        return t.replace(Regex("[^가-힣.,!?' -]"), " ")
    }

    private fun readEnglish(word: String): String {
        val lower = word.lowercase()
        ENGLISH_FIX[lower]?.let { return it }
        val acronym = word.length <= 4 && word.all { it.isUpperCase() } && word !in SHORT_WORDS
        if (word.length > 1 && !acronym) englishWords[lower]?.let { return it }
        return word.uppercase().mapNotNull { LETTERS[it] }.joinToString("")
    }

    private fun readNumbers(source: String): String {
        var t = source.replace(Regex("""(?<=\d),(?=\d{3})"""), "")
        t = t.replace(Regex("""(?<!\d)(\d{1,2}):(\d{2})(?!\d)""")) { m ->
            val (hour, minute) = m.destructured
            if (minute.toInt() == 0) "${hour.toInt()}시" else "${hour.toInt()}시 ${minute.toInt()}분"
        }
        t = t.replace(Regex("""(?<!\d)0\d{1,2}[- ]?\d{3,4}[- ]?\d{4}(?!\d)""")) { m ->
            m.value.split('-', ' ').joinToString(" ") { spell(it) }
        }
        t = t.replace(Regex("""(?<!\d)\d{2,4}(?:-\d{2,4})+(?!\d)""")) { m ->
            m.value.split('-').joinToString(" ") { spell(it) }
        }
        t = t.replace(Regex("""(?<![A-Za-z\d])6월"""), "유월").replace(Regex("""(?<![A-Za-z\d])10월"""), "시월")
        t = t.replace(Regex("""(\d)\s*(km|cm|mm|kg|mg|ml|m|g|l|%|°C)(?![A-Za-z])""")) { m ->
            m.groupValues[1] + UNITS.getValue(m.groupValues[2])
        }
        t = t.replace(Regex("""(\d+)\.(\d+)""")) { m ->
            val (whole, fraction) = m.destructured
            (whole.takeIf { it.length <= MAX_DIGITS }?.let { sino(it.toLong()) } ?: spell(whole)) +
                "쩜" + spell(fraction, "영")
        }
        val text = t
        return text.replace(NUMBER) { m ->
            val digits = m.groupValues[1]
            val unit = m.groupValues[2]
            if (digits.length > MAX_DIGITS || (digits.length > 1 && digits[0] == '0')) return@replace spell(digits) + unit
            val n = digits.toLong()
            val before = text.substring(0, m.range.first)
            val after = text.substring(m.range.last + 1)
            val native = when {
                unit.isEmpty() || n >= 100 -> false
                // 시각과 시간의 '분'은 한자어로, 사람을 세는 '분'은 고유어로 읽는다.
                unit == "분" -> Regex("^(이|은|을|께|의)").containsMatchIn(after)
                unit == "시" -> n <= 12
                unit == "번" -> !NUMBERED_BEFORE.containsMatchIn(before) && !NUMBERED_AFTER.containsMatchIn(after)
                else -> true
            }
            if (unit == "번째" && n == 1L) "첫번째" else (if (native) native(n) else sino(n)) + unit
        }
    }

    internal fun pronounce(word: String): String {
        val spoken = idioms.fold(word) { text, (from, to) -> text.replace(from, to) }
        return table.fold(splitJamo(spoken)) { jamo, (from, to) -> from.replace(jamo, to) }
    }

    companion object {
        private const val MAX_DIGITS = 16
        private const val DIGITS = "영일이삼사오육칠팔구"
        private val ONES = ",한,두,세,네,다섯,여섯,일곱,여덟,아홉".split(',')
        private val TENS = ",열,스물,서른,마흔,쉰,예순,일흔,여든,아흔".split(',')
        private const val NATIVE_UNITS =
            "군데|시간|사람|마리|켤레|그루|송이|가지|번째|발짝|모금|움큼|달|명|분|개|살|시|권|대|잔|병|장|벌|채|척|통|줄|곳|번|배|판|쌍|짝"
        private val NUMBER = Regex("""(\d+)($NATIVE_UNITS)?""")
        private val NUMBERED_BEFORE = Regex("""(버스|출구|채널|번호|문제|창구|국도)\s*$""")
        private val NUMBERED_AFTER = Regex("""^\s*(버스|출구|창구|게이트|홈|국도|선)""")
        private val TOKEN = Regex("[가-힣]+|[.,!?'-]")
        private val UNITS = mapOf(
            "km" to "킬로미터", "cm" to "센티미터", "mm" to "밀리미터", "kg" to "킬로그램", "mg" to "밀리그램",
            "ml" to "밀리리터", "m" to "미터", "g" to "그램", "l" to "리터", "%" to "퍼센트", "°C" to "도"
        )
        private val LETTERS = ('A'..'Z').zip(
            ("에이 비 씨 디 이 에프 지 에이치 아이 제이 케이 엘 엠 엔 오 피 큐 알 에스 티 유 브이 더블유 엑스 와이 제트").split(' ')
        ).toMap()
        private val SHORT_WORDS = setOf("UP", "DOWN", "IDOL")
        private val ENGLISH_FIX = mapOf(
            "wifi" to "와이파이", "seoul" to "서울", "message" to "메시지", "korea" to "코리아", "busan" to "부산",
            "kakao" to "카카오", "kakaotalk" to "카카오톡", "email" to "이메일", "sms" to "에스엠에스", "app" to "앱",
            "apple" to "애플", "video" to "비디오", "hello" to "헬로", "thank" to "땡큐", "samsung" to "삼성",
            "naver" to "네이버", "youtube" to "유튜브", "google" to "구글", "menu" to "메뉴", "home" to "홈",
            "office" to "오피스", "center" to "센터", "bye" to "바이", "sorry" to "쏘리", "ok" to "오케이", "okay" to "오케이"
        )
        private val SYMBOLS = listOf(
            "&" to " 앤드 ", "+" to " 플러스 ", "=" to " 는 ", "@" to " 골뱅이 ", "#" to " 샵 ",
            "₩" to " 원 ", "$" to " 달러 ", "~" to " ", "/" to " "
        )
        private val CHAT_JAMO = mapOf(
            "ㅋ" to "크", "ㅎ" to "흐", "ㅠ" to "", "ㅜ" to "", "ㅇㅋ" to "오케이", "ㅇㅇ" to "응", "ㄴㄴ" to "노노",
            "ㄱㄱ" to "고고", "ㅇㅈ" to "인정", "ㄱㅅ" to "감사", "ㅈㅅ" to "죄송"
        )

        fun load(context: Context): KoreanSpeechText =
            context.assets.open("voice-text/ko_rules.txt").use { rules ->
                context.assets.open("voice-text/english_ko.tsv").use { english -> KoreanSpeechText(rules, english) }
            }

        private fun spell(digits: String, zero: String = "공") =
            digits.map { if (it == '0') zero else DIGITS[it - '0'].toString() }.joinToString("")

        private fun native(n: Long): String = when (n) {
            in 1..99 -> if (n == 20L) "스무" else TENS[(n / 10).toInt()] + ONES[(n % 10).toInt()]
            else -> sino(n)
        }

        private fun sino(number: Long): String {
            if (number == 0L) return "영"
            var n = number
            val groups = ArrayList<String>()
            for (big in listOf("", "만", "억", "조")) {
                val part = (n % 10000).toInt()
                n /= 10000
                if (part > 0) {
                    val digits = listOf(1000 to "천", 100 to "백", 10 to "십", 1 to "").joinToString("") { (unit, name) ->
                        val d = part / unit % 10
                        if (d == 0) "" else (if (d == 1 && unit > 1) "" else DIGITS[d].toString()) + name
                    }
                    groups += (if (big == "만" && digits == "일" && n == 0L) "" else digits) + big
                }
                if (n == 0L) break
            }
            return groups.reversed().joinToString("")
        }

        private fun splitJamo(text: String) = buildString {
            for (ch in text) {
                val index = ch - '가'
                if (index !in 0 until 11172) {
                    append(ch)
                    continue
                }
                append('\u1100' + index / 588).append('\u1161' + index % 588 / 28)
                if (index % 28 > 0) append('\u11A7' + index % 28)
            }
        }
    }
}
