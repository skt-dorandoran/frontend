package org.duckdns.dorandoran.callaiassistant

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager.IncomingCallInfo
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 잠금 화면 위에는 수신과 통화 화면만 보이고 키패드, 통화 기록, 연락처는 보이지 않아야 한다. */
@RunWith(AndroidJUnit4::class)
class LockScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as CallApp
    private val signaling get() = app.callSignalingManager
    private val call = IncomingCallInfo("test-call-${SystemClock.elapsedRealtime()}", "test-room", "0200000000")

    @Before
    fun setUp() {
        listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        ).forEach { instrumentation.uiAutomation.grantRuntimePermission(app.packageName, it) }
        File(app.noBackupFilesDir, "onboarding_initialized_v1").writeText("1")
        app.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit()
            .putBoolean("has_requested_permissions", true)
            .putBoolean("onboarding_completed", true)
            // 배터리 설정 요청 화면이 앱을 가리지 않게 한다.
            .putLong("battery_unrestricted_prompt_at", System.currentTimeMillis() + 3_600_000L)
            .commit()
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("메인 화면이 열리지 않음", waitFor { isResumed(MainActivity::class.java) })
        shell("locksettings set-pin $PIN")
    }

    @After
    fun tearDown() {
        onMain { signaling.rejectCall(call.callId) }
        shell("input keyevent KEYCODE_WAKEUP")
        shell("locksettings clear --old $PIN")
        shell("wm dismiss-keyguard")
        onMain { resumedActivities().forEach { it.finish() } }
    }

    @Test
    fun dialerIsHiddenOnLockScreen() {
        lockAndWake()

        assertFalse("잠금 화면 위에 메인 화면이 보임", waitFor(5_000) { isResumed(MainActivity::class.java) })
    }

    @Test
    fun incomingCallInMainStaysOnLockScreenUntilItEnds() {
        onMain { signaling.setIncomingFromIntent(call) }
        SystemClock.sleep(1_000)
        lockAndWake()
        assertTrue("수신 중인 화면이 잠금 화면에 가려짐", waitFor { isResumed(MainActivity::class.java) })

        onMain { signaling.dismissIncoming(call.callId) }

        assertTrue("수신이 끝난 뒤에도 메인 화면이 보임", waitFor { !isResumed(MainActivity::class.java) })
        SystemClock.sleep(2_000)
        assertFalse(isResumed(MainActivity::class.java))
    }

    @Test
    fun incomingNotificationOpensCallScreenOverLockScreen() {
        assertTrue("수신 대기 서비스가 시작되지 않음", waitFor { signaling.onIncomingCallReceived != null })
        lockAndWake()
        onMain { signaling.setIncomingFromIntent(call) }

        onMain { signaling.onIncomingCallReceived?.invoke(call) }

        assertTrue("잠금 화면 위에 수신 화면이 뜨지 않음", waitFor { isResumed(InCallActivity::class.java) })
        assertTrue(isLocked())

        onMain { signaling.dismissIncoming(call.callId) }

        assertTrue("수신이 끝나도 화면이 닫히지 않음", waitFor { !isResumed(InCallActivity::class.java) })
        SystemClock.sleep(2_000)
        assertFalse("통화가 끝난 뒤 메인 화면이 보임", isResumed(MainActivity::class.java))
        assertTrue(isLocked())
    }

    private fun lockAndWake() {
        shell("input keyevent KEYCODE_SLEEP")
        val power = app.getSystemService(PowerManager::class.java)
        assertTrue(waitFor { !power.isInteractive && isLocked() })
        SystemClock.sleep(1_000)
        shell("input keyevent KEYCODE_WAKEUP")
        assertTrue(waitFor { power.isInteractive })
        assertTrue("잠기지 않음", isLocked())
        SystemClock.sleep(1_000)
    }

    private fun isLocked() = app.getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun resumedActivities(): Collection<Activity> =
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)

    private fun isResumed(type: Class<out Activity>): Boolean {
        var found = false
        onMain { found = resumedActivities().any(type::isInstance) }
        return found
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(timeoutMs: Long = 20_000, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            SystemClock.sleep(200)
        }
        return condition()
    }

    private fun shell(command: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command)
        ).use { it.readBytes() }
    }

    private companion object {
        const val PIN = "1234"
    }
}
