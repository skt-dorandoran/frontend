package org.duckdns.dorandoran.callaiassistant

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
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
    private val power get() = app.getSystemService(PowerManager::class.java)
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
        // 시스템의 전체 화면 안내가 응답 버튼을 가리지 않게 한다.
        shell("settings put secure immersive_mode_confirmations confirmed")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("메인 화면이 열리지 않음", waitFor { isResumed(MainActivity::class.java) })
        shell("locksettings set-pin $PIN")
    }

    @After
    fun tearDown() {
        onMain { signaling.rejectCall(call.callId) }
        shell("locksettings clear --old $PIN")
        onMain { resumedActivities().forEach { it.finish() } }
        // 화면을 껐다 켜야 PIN이 없어진 상태로 잠금 화면이 다시 만들어진다.
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        val unlocked = (1..5).any {
            shell("input keyevent KEYCODE_SLEEP")
            SystemClock.sleep(1_000)
            shell("input keyevent KEYCODE_WAKEUP")
            SystemClock.sleep(1_000)
            shell("wm dismiss-keyguard")
            waitFor(3_000) { !keyguard.isKeyguardLocked }
        }
        assertTrue("시험 뒤 잠금이 풀리지 않음", unlocked)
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
        assertTrue("수신 중인 화면이 잠금 화면에 가려짐", waitFor { isAnswerButtonVisible() })

        onMain { signaling.dismissIncoming(call.callId) }

        assertTrue("수신이 끝난 뒤에도 메인 화면이 보임", waitFor { !isResumed(MainActivity::class.java) })
        SystemClock.sleep(2_000)
        assertFalse(isResumed(MainActivity::class.java))
    }

    @Test
    fun incomingCallWakesLockedPhoneWithMainInFront() = receiveWhileLocked()

    @Test
    fun incomingCallWakesLockedPhoneWithAppInBackground() {
        shell("input keyevent KEYCODE_HOME")
        assertTrue(waitFor { !isResumed(MainActivity::class.java) })
        receiveWhileLocked()
    }

    private fun receiveWhileLocked() {
        assertTrue("수신 대기 서비스가 시작되지 않음", waitFor { signaling.onIncomingCallReceived != null })
        lock()
        onMain {
            signaling.setIncomingFromIntent(call)
            signaling.onIncomingCallReceived?.invoke(call)
        }

        assertTrue("화면이 켜지지 않음", waitFor { power.isInteractive })
        val answerVisible = waitFor { isAnswerButtonVisible() }
        assertTrue(
            "잠금 화면 위에 응답 버튼이 보이지 않음: 앞의 창=${instrumentation.uiAutomation.rootInActiveWindow?.packageName}, 화면=${resumedNames()}",
            answerVisible
        )
        assertTrue(isLocked())
        Log.i("LockScreenTest", "incoming screen=${resumedNames()}")

        onMain { signaling.dismissIncoming(call.callId) }

        assertTrue("수신이 끝난 뒤에도 앱 화면이 보임", waitFor { resumedNames().isEmpty() })
        SystemClock.sleep(2_000)
        assertTrue("수신이 끝난 뒤 앱 화면이 다시 보임", resumedNames().isEmpty())
        assertTrue(isLocked())
    }

    private fun isAnswerButtonVisible(): Boolean =
        instrumentation.uiAutomation.rootInActiveWindow?.let(::hasAnswerButton) == true

    // Compose 화면은 findAccessibilityNodeInfosByText로 찾을 수 없어 직접 훑는다.
    private fun hasAnswerButton(node: AccessibilityNodeInfo): Boolean =
        (node.isVisibleToUser && (node.text?.toString() == "응답" || node.contentDescription?.toString() == "응답")) ||
            (0 until node.childCount).any { i -> node.getChild(i)?.let(::hasAnswerButton) == true }

    private fun resumedNames(): List<String> {
        var names = emptyList<String>()
        onMain { names = resumedActivities().map { it.javaClass.simpleName } }
        return names
    }

    private fun lock() {
        shell("input keyevent KEYCODE_SLEEP")
        assertTrue(waitFor { !power.isInteractive && isLocked() })
        SystemClock.sleep(1_000)
    }

    private fun lockAndWake() {
        lock()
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
