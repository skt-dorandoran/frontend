package org.duckdns.dorandoran.callaiassistant.screens

import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.graphics.Insets
import androidx.compose.ui.test.assertIsFocused
import android.view.ViewGroup
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.ui.screens.HomeScreen
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.activity.compose.setContent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performTextInput
import org.duckdns.dorandoran.callaiassistant.MyPhoneNumberActivity
import org.duckdns.dorandoran.callaiassistant.OneClickReplyActivity
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 접고 펴거나 표시 크기를 바꿔 배율이 달라져도 입력하던 글이 남는지 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ScreenTestApp::class, qualifiers = "w360dp-h780dp-port-xxhdpi")
class FoldStateTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    /** 번호를 누르던 중에 펼치고, 돌리고, 다시 접는다. */
    @Test
    fun dialedNumberSurvivesFoldingAndRotation() {
        val controller = Robolectric.buildActivity(MyPhoneNumberActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { CallaiassistantTheme { HomeScreen(selectedTab = 0, onSelectTab = {}) } }
        rule.waitForIdle()
        listOf("0", "1", "0").forEach { rule.onNodeWithText(it).performClick() }
        listOf("w673dp-h841dp-port-420dpi", "w841dp-h673dp-land-420dpi", "w360dp-h780dp-port-xxhdpi").forEach { size ->
            RuntimeEnvironment.setQualifiers(size)
            controller.configurationChange()
            rule.waitForIdle()
            assertSame(activity, controller.get())
            rule.onNodeWithText("010").assertExists()
        }
        controller.pause().stop().destroy()
    }

    /** 세로 고정은 태블릿과 펼친 폴드에서만 풀린다. */
    @Test
    fun onlyLargeScreensRotate() {
        val controller = Robolectric.buildActivity(MyPhoneNumberActivity::class.java).setup()
        rule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, controller.get().requestedOrientation)
        RuntimeEnvironment.setQualifiers("sw673dp-w673dp-h841dp-port-420dpi")
        controller.configurationChange()
        rule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.get().requestedOrientation)
        controller.pause().stop().destroy()
    }

    /** 가로 태블릿에서 키보드가 열려 배치가 바뀌어도 쓰던 글과 입력 초점이 남는다. */
    @Test
    @Config(
        qualifiers = "w960dp-h600dp-land-xhdpi",
        shadows = [ShadowWebRtcManager::class, ShadowTtsManager::class],
        instrumentedPackages = [
            "org.duckdns.dorandoran.callaiassistant.webrtc",
            "org.duckdns.dorandoran.callaiassistant.tts"
        ]
    )
    fun typedTextSurvivesOpeningKeyboard() {
        val case = screenCases.first { it.name == "typing" }
        val controller = Robolectric.buildActivity(case.activity).setup()
        val activity = controller.get()
        case.prepare(activity)
        case.show(activity)
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("0000")
        listOf(520, 0).forEach { keyboard ->
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard)).build()
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            for (i in 0 until content.childCount) ViewCompat.dispatchApplyWindowInsets(content.getChildAt(i), insets)
            rule.waitForIdle()
            rule.onNode(hasSetTextAction()).assertTextContains("0000").assertIsFocused()
        }
        controller.pause().stop().destroy()
    }

    @Test
    fun inputSurvivesFolding() {
        val controller = Robolectric.buildActivity(OneClickReplyActivity::class.java).setup()
        val activity = controller.get()
        rule.waitForIdle()
        val field = hasSetTextAction() and hasText("1번 멘트")
        rule.onNode(field).performTextInput("0000")
        listOf("w673dp-h841dp-port-420dpi", "w841dp-h673dp-land-420dpi", "w412dp-h915dp-port-420dpi", "w320dp-h711dp-port-xxhdpi").forEach { size ->
            RuntimeEnvironment.setQualifiers(size)
            controller.configurationChange()
            rule.waitForIdle()
            assertSame(activity, controller.get())
            rule.onNode(field).assertTextContains("0000", substring = true)
        }
        controller.pause().stop().destroy()
    }
}
