package org.duckdns.dorandoran.callaiassistant.screens

import androidx.compose.ui.test.hasStateDescription
import org.duckdns.dorandoran.callaiassistant.ui.screens.HomeScreen
import org.duckdns.dorandoran.callaiassistant.stt.RealtimeSttPayload
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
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
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice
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
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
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
    val extras: Intent.() -> Unit = {},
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

private fun callViewModel(long: Boolean, model: CallViewModel = CallViewModel(), extra: CallViewModel.() -> Unit = {}) = model.apply {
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
    extra()
}

/** 추천 답변은 서버 응답으로만 바뀌므로 값을 직접 넣는다. */
private fun CallViewModel.setSuggestions(first: String, second: String) {
    listOf("_aiSuggestionTop1" to first, "_aiSuggestionTop2" to second).forEach { (name, text) ->
        val field = CallViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(this) as kotlinx.coroutines.flow.MutableStateFlow<String>).value = text
    }
}

private val longSuggestions: CallViewModel.() -> Unit = {
    setSuggestions(
        "네, 목요일 오후 두 시로 예약해 주세요. 신분증도 챙겨 갈게요.",
        "죄송하지만 금요일 오전 열 시로 바꿀 수 있을까요? 그날이 더 편해요."
    )
}

/** 통화 화면의 자막은 음성 인식 결과만 보여 준다. */
private fun caption(text: String): CallViewModel.() -> Unit = { updateRemoteSttMessage(RealtimeSttPayload(text = text), true) }

private val manyMessages: CallViewModel.() -> Unit = {
    repeat(4) {
        addRemoteMessage("처음 오시는 분은 신분증을 꼭 챙겨 오시고, 십오 분 일찍 오셔서 접수해 주세요.")
        sendMessage("네, 알겠습니다. 주차할 곳도 있나요?", MessageOrigin.TEXT_MODE)
    }
}

/** 목록에서 항목을 고른 뒤 다시 맨 위로 올려 제목까지 함께 캡처한다. */
private fun ComposeTestRule.openSetting(title: String) {
    onNodeWithText(title).performScrollTo().performClick()
    waitForIdle()
    if (onAllNodesWithText("설정").fetchSemanticsNodes().isNotEmpty()) onNodeWithText("설정").performScrollTo()
}

private lateinit var typingViewModel: CallViewModel
private lateinit var correctionViewModel: CallViewModel

private const val LONG_CAPTION =
    "이비인후과는 이번 주 목요일 오후 두 시와 금요일 오전 열 시에 자리가 있습니다. 처음 오시는 분은 신분증을 꼭 챙겨 오세요."

/** 접힌 것은 글이 [text]와 정확히 같다. 누르면 펼쳐졌다고 알려야 한다. */
private fun ComposeTestRule.openFolded(text: String) {
    val isFolded = hasText(text) and hasStateDescription("접힘")
    if (onAllNodes(isFolded).fetchSemanticsNodes().isEmpty()) return
    onNode(isFolded).performClick()
    waitForIdle()
    check(onAllNodes(isFolded).fetchSemanticsNodes().isEmpty()) { "$text 가 펼쳐지지 않았다" }
}

private fun ComposeTestRule.waitForText(text: String) =
    waitUntil(30_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

@Composable
private fun InCall(
    state: WebRtcConnectionState,
    long: Boolean = false,
    number: String = NUMBER,
    isReconnecting: Boolean = false,
    model: CallViewModel? = null,
    extra: CallViewModel.() -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    WebRtcInCallScreen(
        phoneNumber = number,
        connectionState = state,
        callDurationSeconds = 125,
        webRtcManager = androidx.compose.runtime.remember { WebRtcManager(context.applicationContext) },
        onEndCall = {},
        enableIntroPromptPlayback = false,
        viewModel = androidx.compose.runtime.remember { model ?: callViewModel(long, extra = extra) },
        isReconnecting = isReconnecting
    )
}

@Composable
private fun Typing(extra: CallViewModel.() -> Unit = {}, isReconnecting: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    CallTypingScreen(
        navController = rememberNavController(),
        viewModel = androidx.compose.runtime.remember { callViewModel(false, extra = extra) },
        webRtcManager = androidx.compose.runtime.remember { WebRtcManager(context.applicationContext) },
        onEndCall = {},
        isReconnecting = isReconnecting
    )
}

/** 시험에서는 접속 코드를 등록할 수 없어 안내를 직접 바꾼다. 화면이 끝나면 되돌린다. */
@Composable
private fun WithNotice(notice: AiNotice, content: @Composable () -> Unit) {
    androidx.compose.runtime.DisposableEffect(notice) {
        val field = ApiClient.auth.javaClass.getDeclaredField("_notice").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val shown = field.get(ApiClient.auth) as kotlinx.coroutines.flow.MutableStateFlow<AiNotice?>
        val previous = shown.value
        shown.value = notice
        onDispose { shown.value = previous }
    }
    content()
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
    ScreenCase(
        "call-ai-correction-failed", hidesNavigationBar = true,
        prepare = { correctionViewModel = callViewModel(false, CallViewModel(correctSpeech = { _, _, _, _ -> null })) },
        content = { InCall(WebRtcConnectionState.IN_CALL, model = correctionViewModel) },
        act = {
            onNode(hasText("AI 보정") or hasText("AI\n보정")).performClick()
            waitForIdle()
            Thread.sleep(800) // 화면을 연 직후의 자막은 이전 말로 보고 쓰지 않는다.
            correctionViewModel.updateMySttMessage(RealtimeSttPayload(text = "목요일 두 시로 예약할게요"), true)
            waitForIdle()
            onNodeWithText("보정 시작").performScrollTo().performClick()
            waitForText("보정하지 못해") // 큰 글자에서는 뒤에 줄바꿈이 들어간다.
            onNodeWithText("목요일 두 시로 예약할게요").assertExists()
            onNodeWithText("보내기").assertIsEnabled()
        }
    ),
    ScreenCase("typing", hidesNavigationBar = true, prepare = saveReplies, content = { Typing() }),
    ScreenCase("call-reconnecting", hidesNavigationBar = true, content = {
        InCall(WebRtcConnectionState.IN_CALL, isReconnecting = true)
    }),
    ScreenCase("typing-reconnecting", hidesNavigationBar = true, prepare = saveReplies, content = {
        Typing(isReconnecting = true)
    }),
    ScreenCase("call-ai-quota", hidesNavigationBar = true, content = {
        WithNotice(AiNotice.AI_QUOTA_EXCEEDED) { InCall(WebRtcConnectionState.IN_CALL, extra = caption("목요일 오후 두 시 괜찮으세요?")) }
    }),
    ScreenCase("call-ai-unavailable", hidesNavigationBar = true, content = {
        WithNotice(AiNotice.AI_UNAVAILABLE) { InCall(WebRtcConnectionState.IN_CALL, extra = caption("목요일 오후 두 시 괜찮으세요?")) }
    }),
    ScreenCase("typing-ai-quota", hidesNavigationBar = true, prepare = saveReplies, content = {
        WithNotice(AiNotice.AI_QUOTA_EXCEEDED) { Typing() }
    }),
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
    ),
    ScreenCase(
        "typing-keyboard-long", hidesNavigationBar = true, keyboardHeightDp = 260,
        prepare = saveReplies, content = { Typing(longSuggestions) }
    ),
    // 접힌 항목이 있으면 펼친다. 자리가 넉넉해 접히지 않은 크기에서는 그대로다.
    ScreenCase(
        "typing-keyboard-opened", hidesNavigationBar = true, keyboardHeightDp = 260,
        prepare = saveReplies, content = { Typing(longSuggestions) },
        act = {
            openFolded("빠른 문구 3개")
            openFolded("접속 코드를 등록하지 않아 자막과 AI 기능을 쓸 수 없어요.")
        }
    ),
    // 빠른 문구를 펼쳐 추천 답변이 가려진 동안 새 추천이 오면 글자로 알린다.
    ScreenCase(
        "typing-keyboard-new", hidesNavigationBar = true, keyboardHeightDp = 260,
        prepare = saveReplies, content = { Typing({ typingViewModel = this }) },
        act = {
            openFolded("빠른 문구 3개")
            longSuggestions(typingViewModel)
            waitForIdle()
            if (onAllNodesWithText("추천 답변 2개", substring = true).fetchSemanticsNodes().isNotEmpty()) {
                onNodeWithText("새 추천 답변 2개").assertExists()
            }
        }
    ),
    ScreenCase("call-caption-long-opened", hidesNavigationBar = true, content = {
        InCall(WebRtcConnectionState.IN_CALL, extra = caption(LONG_CAPTION))
    }, act = { openFolded("접속 코드를 등록하지 않아 자막과 AI 기능을 쓸 수 없어요.") }),
    // 아래는 내용이 많거나 긴 상태
    ScreenCase("dialer-last", content = { MainScaffold { DialerScreen(modifier = it, lastCalledNumber = NUMBER) } }),
    ScreenCase(
        "dialer-match", prepare = ::fakePhoneData,
        content = { MainScaffold { DialerScreen(modifier = it, initialPhoneNumber = "0100000000") } },
        act = { waitForText("행복 병원") }
    ),
    ScreenCase(
        "dialer-match-many", prepare = ::fakePhoneData,
        content = { MainScaffold { DialerScreen(modifier = it, initialPhoneNumber = "010") } },
        act = { waitForText("행복 병원") }
    ),
    ScreenCase(
        "dialer-match-long", prepare = ::fakePhoneData,
        content = { MainScaffold { DialerScreen(modifier = it, initialPhoneNumber = "01000001111") } },
        act = { waitForText("행복가정의학과의원") }
    ),
    ScreenCase(
        "history-many", prepare = ::fakePhoneData, content = { MainScaffold { CallHistoryScreen(modifier = it) } },
        act = { waitForText("김하나") }
    ),
    ScreenCase(
        "contact-search-many", ContactSearchResultsActivity::class.java, prepare = ::fakePhoneData,
        extras = { putExtra(ContactSearchResultsActivity.EXTRA_QUERY, "010") }, act = { waitForText("김하나") }
    ),
    ScreenCase("incoming-long", hidesNavigationBar = true, content = {
        IncomingCallScreen(
            callerName = "행복가정의학과의원 진료예약 상담창구 김하나 선생님", callerNumber = "010-0000-1111", onAccept = {}, onReject = {}
        )
    }),
    ScreenCase(
        "call-long-name", hidesNavigationBar = true, prepare = ::fakePhoneData,
        content = { InCall(WebRtcConnectionState.IN_CALL, number = "01000001111") },
        act = { waitForText("행복가정의학과의원") }
    ),
    ScreenCase("call-suggestions-long", hidesNavigationBar = true, content = {
        InCall(WebRtcConnectionState.IN_CALL, true, extra = longSuggestions)
    }),
    ScreenCase("call-silence", hidesNavigationBar = true, content = {
        InCall(WebRtcConnectionState.IN_CALL, true, extra = { onSilenceDetected(3.0) })
    }),
    ScreenCase("call-caption", hidesNavigationBar = true, content = {
        InCall(WebRtcConnectionState.IN_CALL, extra = caption("목요일 오후 두 시 괜찮으세요?"))
    }),
    ScreenCase("call-caption-long", hidesNavigationBar = true, content = {
        InCall(
            WebRtcConnectionState.IN_CALL,
            extra = caption(LONG_CAPTION)
        )
    }),
    ScreenCase("typing-many", hidesNavigationBar = true, prepare = saveReplies, content = {
        Typing({ manyMessages(); longSuggestions() })
    }),
    ScreenCase("typing-keypad", hidesNavigationBar = true, content = { Typing() }, act = {
        // 입력칸 왼쪽의 키패드 버튼에는 이름이 없어 위치로 찾는다.
        val field = onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val buttons = onAllNodes(hasClickAction())
        val index = buttons.fetchSemanticsNodes().indexOfFirst {
            it.boundsInRoot.right <= field.left + 1f && field.contains(androidx.compose.ui.geometry.Offset(field.left + 1f, it.boundsInRoot.center.y))
        }
        buttons[index].performClick()
    }),
    ScreenCase("access-code-error", AccessCodeActivity::class.java, act = {
        onNode(hasSetTextAction()).performTextInput("0000")
        onNodeWithText("등록").performScrollTo().performClick()
        waitForText("다시")
    }),
    ScreenCase("intro-prompt-keyboard", CallIntroPromptActivity::class.java, keyboardHeightDp = 260, prepare = {
        SettingsStore.ensureCallIntroPromptDefaults(it)
        SettingsStore.setCallIntroPromptEnabled(it, true)
        SettingsStore.setCallIntroPromptStyle(it, "custom")
    }),
    // 두 칸 배치에서만 달라지는 상태
    ScreenCase("tablet-home", prepare = ::fakePhoneData, content = {
        MainScaffold { HomeScreen(selectedTab = 0, onSelectTab = {}, modifier = it) }
    }, act = { waitForText("김하나") }),
    ScreenCase("tablet-home-match", prepare = ::fakePhoneData, content = {
        MainScaffold { HomeScreen(selectedTab = 0, onSelectTab = {}, modifier = it, initialPhoneNumber = "010") }
    }, act = { waitForText("검색 결과") }),
    ScreenCase("tablet-settings-reply", SettingsActivity::class.java, prepare = saveReplies, act = {
        openSetting("원클릭 답변")
    }),
    ScreenCase("tablet-settings-permissions", SettingsActivity::class.java, act = {
        openSetting("통화 필수 권한")
    }),
    ScreenCase("tablet-settings-number", SettingsActivity::class.java, keyboardHeightDp = 260, act = {
        openSetting("내 번호 설정")
    }),
    ScreenCase("one-click-keyboard", OneClickReplyActivity::class.java, keyboardHeightDp = 260, prepare = saveReplies)
)

/** 메인 화면의 바탕. 최근 기록은 배경과 글자색을 여기서 받는다. */
@Composable
private fun MainScaffold(content: @Composable (androidx.compose.ui.Modifier) -> Unit) {
    androidx.compose.material3.Scaffold(
        containerColor = org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors.current.background
    ) { padding -> content(androidx.compose.ui.Modifier.padding(padding)) }
}
