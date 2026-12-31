package org.duckdns.dorandoran.callaiassistant.screens

import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.ui.screens.HomeScreen
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.activity.compose.setContent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performTextInput
import org.duckdns.dorandoran.callaiassistant.AccessCodeActivity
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
        val controller = Robolectric.buildActivity(AccessCodeActivity::class.java).setup()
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
        val controller = Robolectric.buildActivity(AccessCodeActivity::class.java).setup()
        rule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, controller.get().requestedOrientation)
        RuntimeEnvironment.setQualifiers("sw673dp-w673dp-h841dp-port-420dpi")
        controller.configurationChange()
        rule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.get().requestedOrientation)
        controller.pause().stop().destroy()
    }

    @Test
    fun inputSurvivesFolding() {
        val controller = Robolectric.buildActivity(AccessCodeActivity::class.java).setup()
        val activity = controller.get()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("0000")
        listOf("w673dp-h841dp-port-420dpi", "w841dp-h673dp-land-420dpi", "w412dp-h915dp-port-420dpi", "w320dp-h711dp-port-xxhdpi").forEach { size ->
            RuntimeEnvironment.setQualifiers(size)
            controller.configurationChange()
            rule.waitForIdle()
            assertSame(activity, controller.get())
            rule.onNode(hasSetTextAction()).assertTextContains("0000")
        }
        controller.pause().stop().destroy()
    }
}
