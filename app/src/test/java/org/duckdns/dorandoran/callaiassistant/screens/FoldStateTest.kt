package org.duckdns.dorandoran.callaiassistant.screens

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

    @Test
    fun inputSurvivesFolding() {
        val controller = Robolectric.buildActivity(AccessCodeActivity::class.java).setup()
        val activity = controller.get()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("0000")
        listOf("w673dp-h841dp-port-420dpi", "w412dp-h915dp-port-420dpi", "w320dp-h711dp-port-xxhdpi").forEach { size ->
            RuntimeEnvironment.setQualifiers(size)
            controller.configurationChange()
            rule.waitForIdle()
            assertSame(activity, controller.get())
            rule.onNode(hasSetTextAction()).assertTextContains("0000")
        }
        controller.pause().stop().destroy()
    }
}
