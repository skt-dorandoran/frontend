package org.duckdns.dorandoran.callaiassistant.screens

import android.app.Activity
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.rememberNavController
import org.duckdns.dorandoran.callaiassistant.AccessCodeActivity
import org.duckdns.dorandoran.callaiassistant.CallIntroPromptActivity
import org.duckdns.dorandoran.callaiassistant.CallPermissionsActivity
import org.duckdns.dorandoran.callaiassistant.ContactSearchResultsActivity
import org.duckdns.dorandoran.callaiassistant.MyPhoneNumberActivity
import org.duckdns.dorandoran.callaiassistant.OnboardingIntroScreen
import org.duckdns.dorandoran.callaiassistant.OneClickReplyActivity
import org.duckdns.dorandoran.callaiassistant.ServiceTermsActivity
import org.duckdns.dorandoran.callaiassistant.SettingsActivity
import org.duckdns.dorandoran.callaiassistant.SettingsStore
import org.duckdns.dorandoran.callaiassistant.VoiceCloneSettingsActivity
import org.duckdns.dorandoran.callaiassistant.VoiceTrainingActivity
import org.duckdns.dorandoran.callaiassistant.data.CallLogItem
import org.duckdns.dorandoran.callaiassistant.data.CallType
import org.duckdns.dorandoran.callaiassistant.ui.screens.CallHistoryItem
import org.duckdns.dorandoran.callaiassistant.ui.screens.CallHistoryScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.CallState
import org.duckdns.dorandoran.callaiassistant.ui.screens.CallTypingScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.DialerScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.InCallScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.IncomingCallScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.OnboardingPermissionsScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.WebRtcInCallScreen
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.CallViewModel
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.MessageOrigin
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import java.util.Date

/** 번호와 이름은 모두 지어낸 값이다. */
private const val NUMBER = "01000000000"

/** 화면 하나를 띄우는 방법. [content]가 있으면 빈 Activity에 그리고, 없으면 [activity]를 그대로 띄운다. */
class ScreenCase(
    val name: String,
    val activity: Class<out Activity> = ComponentActivity::class.java,
    val content: (@Composable () -> Unit)? = null,
    val hidesNavigationBar: Boolean = false,
    val keyboardHeightDp: Int = 0,
    val prepare: (Context) -> Unit = {},
    val act: ComposeTestRule.() -> Unit = {}
) {
    fun show(target: Activity) {
        val body = content ?: return
        (target as ComponentActivity).setContent { CallaiassistantTheme { body() } }
    }
}

/** MainActivity.kt 안의 비공개 화면을 부른다. */
@Composable
private fun MainActivityScreen(name: String, actions: Int) {
    val composer = currentComposer
    val action: () -> Unit = {}
    val types = Array<Class<*>>(actions) { Function0::class.java } +
        arrayOf<Class<*>>(Composer::class.java, Int::class.javaPrimitiveType!!)
    Class.forName("org.duckdns.dorandoran.callaiassistant.MainActivityKt")
        .getDeclaredMethod(name, *types)
        .apply { isAccessible = true }
        .invoke(null, *Array<Any>(actions) { action }, composer, 0)
}

private fun callViewModel(long: Boolean) = CallViewModel().apply {
    updateCallInfo("010-0000-0000", "010-0000-0000", "02:05")
    sendMessage("안녕하세요. 진료 예약을 하고 싶어요.", MessageOrigin.TEXT_MODE)
    addRemoteMessage("네, 어느 과로 예약해 드릴까요?")
    sendMessage("이비인후과로 부탁드려요.", MessageOrigin.AI_SUGGESTION)
    addRemoteMessage(
        if (long) {
            "이비인후과는 이번 주 목요일 오후 두 시와 금요일 오전 열 시에 자리가 있습니다. 처음 오시는 분은 신분증을 꼭 챙겨 오시고, " +
                "예약 시간보다 십오 분 일찍 오셔서 접수해 주세요."
        } else {
            "목요일 오후 두 시 괜찮으세요?"
        }
    )
}

@Composable
private fun InCall(state: WebRtcConnectionState, long: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    WebRtcInCallScreen(
        phoneNumber = NUMBER,
        connectionState = state,
        callDurationSeconds = 125,
        webRtcManager = androidx.compose.runtime.remember { WebRtcManager(context.applicationContext) },
        onEndCall = {},
        enableIntroPromptPlayback = false,
        viewModel = androidx.compose.runtime.remember { callViewModel(long) }
    )
}

@Composable
private fun Typing() {
    val context = androidx.compose.ui.platform.LocalContext.current
    CallTypingScreen(
        navController = rememberNavController(),
        viewModel = androidx.compose.runtime.remember { callViewModel(false) },
        webRtcManager = androidx.compose.runtime.remember { WebRtcManager(context.applicationContext) },
        onEndCall = {}
    )
}

private val historyItems = listOf(
    CallLogItem(1L, "02-000-0000", "행복 병원", CallType.INCOMING, Date(0), 754),
    CallLogItem(2L, "010-0000-0000", null, CallType.MISSED, Date(0), 0)
)

private val saveReplies: (Context) -> Unit = {
    SettingsStore.setOneClickReplies(it, listOf("지금은 통화가 어려워요", "문자로 보내 주세요", "잠시만 기다려 주세요"))
}

val screenCases = listOf(
    ScreenCase("onboarding-intro", content = { OnboardingIntroScreen(onStart = {}) }),
    ScreenCase("onboarding-terms", content = { OnboardingPermissionsScreen(onAgreeComplete = {}) }),
    ScreenCase("missing-permissions", content = { MainActivityScreen("MissingPermissionsWarningScreen", 2) }),
    ScreenCase("default-dialer", content = { MainActivityScreen("DefaultDialerRequestScreen", 3) }),
    ScreenCase("access-code", AccessCodeActivity::class.java),
    ScreenCase("dialer", content = { DialerScreen() }),
    ScreenCase("dialer-number", content = { DialerScreen(initialPhoneNumber = NUMBER, lastCalledNumber = NUMBER) }),
    ScreenCase("history-empty", content = { MainScaffold { CallHistoryScreen(modifier = it) } }),
    ScreenCase("history-items", content = {
        MainScaffold {
            androidx.compose.foundation.layout.Column(it) {
                historyItems.forEach { item -> CallHistoryItem(call = item, onClick = {}) }
            }
        }
    }),
    ScreenCase("incoming", hidesNavigationBar = true, content = {
        IncomingCallScreen(callerName = "행복 병원", callerNumber = "02-000-0000", onAccept = {}, onReject = {})
    }),
    ScreenCase("call-connecting", hidesNavigationBar = true, content = { InCall(WebRtcConnectionState.CONNECTED) }),
    ScreenCase("call-direct", hidesNavigationBar = true, content = { InCall(WebRtcConnectionState.IN_CALL) }),
    ScreenCase("call-direct-long", hidesNavigationBar = true, content = { InCall(WebRtcConnectionState.IN_CALL, true) }),
    ScreenCase(
        "call-keypad", hidesNavigationBar = true, content = { InCall(WebRtcConnectionState.IN_CALL) },
        act = { onNodeWithContentDescription("숫자 키패드").performClick() }
    ),
    ScreenCase(
        "call-ai-correction", hidesNavigationBar = true, content = { InCall(WebRtcConnectionState.IN_CALL) },
        act = { onNode(hasText("AI 보정") or hasText("AI\n보정")).performClick() }
    ),
    ScreenCase("typing", hidesNavigationBar = true, prepare = saveReplies, content = { Typing() }),
    ScreenCase("telecom-ringing", hidesNavigationBar = true, content = {
        InCallScreen(NUMBER, "행복 병원", CallState.RINGING, 0, onAnswerCall = {}, onEndCall = {})
    }),
    ScreenCase("telecom-active", hidesNavigationBar = true, content = {
        InCallScreen(NUMBER, "행복 병원", CallState.ACTIVE, 125, onSpeakText = {}, onToggleSpeaker = {}, onEndCall = {})
    }),
    ScreenCase("settings", SettingsActivity::class.java),
    ScreenCase(
        "voice-clone", VoiceCloneSettingsActivity::class.java,
        prepare = { SettingsStore.setVoiceCloneEnabled(it, true) }
    ),
    ScreenCase("voice-training-intro", VoiceTrainingActivity::class.java),
    ScreenCase(
        "voice-training-record", VoiceTrainingActivity::class.java,
        act = {
            onNodeWithText("내 목소리 학습 시작").performClick()
            onNodeWithText("다음 →").performClick()
        }
    ),
    ScreenCase("permissions", CallPermissionsActivity::class.java),
    ScreenCase(
        "intro-prompt", CallIntroPromptActivity::class.java,
        prepare = {
            SettingsStore.ensureCallIntroPromptDefaults(it)
            SettingsStore.setCallIntroPromptEnabled(it, true)
            SettingsStore.setCallIntroPromptStyle(it, "custom")
        }
    ),
    ScreenCase("my-number", MyPhoneNumberActivity::class.java),
    ScreenCase("one-click-reply", OneClickReplyActivity::class.java, prepare = saveReplies),
    ScreenCase("terms", ServiceTermsActivity::class.java),
    ScreenCase("contact-search", ContactSearchResultsActivity::class.java),
    ScreenCase("access-code-keyboard", AccessCodeActivity::class.java, keyboardHeightDp = 260),
    ScreenCase("my-number-keyboard", MyPhoneNumberActivity::class.java, keyboardHeightDp = 260),
    ScreenCase(
        "typing-keyboard", hidesNavigationBar = true, keyboardHeightDp = 260,
        prepare = saveReplies, content = { Typing() }
    )
)

/** 메인 화면의 바탕. 최근 기록은 배경과 글자색을 여기서 받는다. */
@Composable
private fun MainScaffold(content: @Composable (androidx.compose.ui.Modifier) -> Unit) {
    androidx.compose.material3.Scaffold(
        containerColor = org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors.current.background
    ) { padding -> content(androidx.compose.ui.Modifier.padding(padding)) }
}
