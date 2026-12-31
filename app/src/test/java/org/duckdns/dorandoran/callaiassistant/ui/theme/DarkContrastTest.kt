package org.duckdns.dorandoran.callaiassistant.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** 다크 모드 색이 WCAG AA(본문 4.5:1, 큰 글자와 아이콘 3:1)를 지키는지 확인한다. */
class DarkContrastTest {
    private val c = DarkAppColors

    private fun ratio(front: Color, back: Color): Float {
        val a = front.compositeOver(back).luminance()
        val b = back.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }

    private fun check(minimum: Float, front: Map<String, Color>, back: Map<String, Color>) {
        val failed = front.flatMap { (f, fc) -> back.map { (b, bc) -> "$f / $b" to ratio(fc, bc) } }
            .filter { it.second < minimum }
        assertTrue("대비가 $minimum 보다 낮다: $failed", failed.isEmpty())
    }

    @Test
    fun `본문 글자`() = check(
        4.5f,
        mapOf(
            "strong" to c.textStrong, "title" to c.textTitle, "item" to c.textItem, "section" to c.textSection,
            "bubble" to c.textBubble, "reply" to c.textReply, "guide" to c.textGuide, "control" to c.textControl,
            "muted" to c.textMuted, "incoming" to c.textIncoming, "callInfo" to c.textCallInfo,
            "suggestion" to c.textSuggestion, "option" to c.textOption, "consent" to c.textConsent,
            "description" to c.textDescription, "hint" to c.textHint, "placeholder" to c.textPlaceholder,
            "error" to c.textError, "failure" to c.textFailure, "match" to c.textMatch, "brand" to c.textBrand,
            "link" to c.textLink
        ),
        mapOf(
            "background" to c.background, "callBackground" to c.callBackground, "panel" to c.panel, "box" to c.box,
            "phoneField" to c.phoneField, "consentBox" to c.consentBox, "tabTrack" to c.tabTrack
        )
    )

    @Test
    fun `자막과 말풍선은 7대 1 이상`() = check(
        7f,
        mapOf("strong" to c.textStrong, "bubble" to c.textBubble),
        mapOf("callBackground" to c.callBackground, "mine" to c.bubbleMine, "remote" to c.bubbleRemote)
    )

    @Test
    fun `안내와 선택된 탭`() {
        check(4.5f, mapOf("notice" to c.textNotice), mapOf("notice" to c.notice))
        check(4.5f, mapOf("title" to c.textTitle), mapOf("tabSelected" to c.tabSelected))
        check(4.5f, mapOf("muted" to c.textMuted), mapOf("mine" to c.bubbleMine, "modeHint" to c.modeHint))
    }

    @Test
    fun `채운 버튼 위의 흰 글자`() = check(
        4.5f,
        mapOf("white" to Color.White),
        mapOf(
            "call" to c.accentCall, "onboarding" to c.accentOnboarding, "settings" to c.accentSettings,
            "permission" to c.accentPermission, "save" to c.accentSave, "training" to c.accentTraining,
            "correctionStart" to c.correctionStart, "correctionMiddle" to c.correctionMiddle,
            "correctionEnd" to c.correctionEnd, "trainingStart" to c.trainingStart, "trainingEnd" to c.trainingEnd
        )
    )

    @Test
    fun `큰 글자와 아이콘`() {
        check(
            3f,
            mapOf("white" to Color.White),
            mapOf("accept" to c.accept, "brandStart" to c.brandStart, "brandEnd" to c.brandEnd)
        )
        check(
            3f,
            mapOf("callIcon" to c.accentCallIcon, "typing" to c.accentTyping, "control" to c.iconControl),
            mapOf("panel" to c.panel)
        )
    }
}
