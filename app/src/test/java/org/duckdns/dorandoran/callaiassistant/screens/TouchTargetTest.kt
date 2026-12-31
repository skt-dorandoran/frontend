package org.duckdns.dorandoran.callaiassistant.screens

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performTouchInput
import org.duckdns.dorandoran.callaiassistant.CallIntroPromptActivity
import org.duckdns.dorandoran.callaiassistant.CallPermissionsActivity
import org.duckdns.dorandoran.callaiassistant.MyPhoneNumberActivity
import org.duckdns.dorandoran.callaiassistant.OneClickReplyActivity
import org.duckdns.dorandoran.callaiassistant.SettingsActivity
import org.duckdns.dorandoran.callaiassistant.VoiceCloneSettingsActivity
import org.duckdns.dorandoran.callaiassistant.ui.screens.DialerScreen
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 작은 버튼의 중심에서 20dp 떨어진 곳을 눌러 48dp 터치 영역이 있는지 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ScreenTestApp::class, qualifiers = "w320dp-h640dp-xxhdpi")
class TouchTargetTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private fun tapOutside(description: String) {
        // 화면을 줄여 그려도 실제 48dp를 지키는지 보려고 기기의 밀도로 잰다.
        val distance = 20 * ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density
        rule.onNode(hasContentDescription(description)).performTouchInput {
            click(center + Offset(0f, distance))
        }
        rule.waitForIdle()
    }

    @Test
    fun smallButtonsReactAround() {
        val results = mutableListOf<String>()
        listOf(
            SettingsActivity::class.java, VoiceCloneSettingsActivity::class.java, CallPermissionsActivity::class.java,
            CallIntroPromptActivity::class.java, MyPhoneNumberActivity::class.java, OneClickReplyActivity::class.java
        ).forEach { type ->
            val controller = Robolectric.buildActivity(type).setup()
            rule.waitForIdle()
            tapOutside("뒤로가기")
            results += "${type.simpleName},back,${controller.get().isFinishing}"
            controller.pause().stop().destroy()
        }
        var opened = false
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        host.get().setContent { CallaiassistantTheme { DialerScreen(onOpenSettings = { opened = true }) } }
        rule.waitForIdle()
        tapOutside("설정")
        results += "Dialer,settings,$opened"
        File("build/outputs/screens").mkdirs()
        File("build/outputs/screens/touch.csv").writeText(results.joinToString("\n"))
        assertTrue("48dp 안을 눌러도 반응하지 않는다: $results", results.all { it.endsWith("true") })
    }
}
