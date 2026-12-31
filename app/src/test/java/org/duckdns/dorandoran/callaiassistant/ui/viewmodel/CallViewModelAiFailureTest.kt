package org.duckdns.dorandoran.callaiassistant.ui.viewmodel

import android.app.Application
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.ai.AiSpeechCorrectionResponse
import org.duckdns.dorandoran.callaiassistant.ai.AiSuggestedAnswer
import org.duckdns.dorandoran.callaiassistant.ai.AiSuggestionResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** AI 서버가 실패했을 때 화면에 남는 글을 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CallViewModelAiFailureTest {
    private fun corrected(text: String) = AiSpeechCorrectionResponse("", text, "", 1.0, 0, "", "")

    @Test
    fun showsRecognizedTextWhenCorrectionFails() = runBlocking {
        for (response in listOf(null, corrected(" "))) {
            val viewModel = CallViewModel(correctSpeech = { _, _, _, _ -> response })
            assertFalse(viewModel.requestAiCorrection(" 받아쓴 글 ", "010"))
            assertEquals("받아쓴 글", viewModel.aiCorrectionDraftText.value)
            assertFalse(viewModel.isAiCorrectionProcessing.value)
        }
    }

    @Test
    fun showsCorrectedText() = runBlocking {
        val viewModel = CallViewModel(correctSpeech = { _, _, _, _ -> corrected("보정한 글") })
        assertTrue(viewModel.requestAiCorrection("받아쓴 글", "010"))
        assertEquals("보정한 글", viewModel.aiCorrectionDraftText.value)
    }

    @Test
    fun cancelledCorrectionDoesNotTouchNextRecording() = runBlocking {
        val viewModel = CallViewModel(correctSpeech = { _, _, _, _ -> CompletableDeferred<Nothing>().await() })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { viewModel.requestAiCorrection("이전 말", "010") }
        assertTrue(viewModel.isAiCorrectionProcessing.value)
        job.cancelAndJoin()
        assertEquals("", viewModel.aiCorrectionDraftText.value)
        assertFalse(viewModel.isAiCorrectionProcessing.value)
    }

    @Test
    fun keepsPreviousSuggestionsWhenRefreshFails() {
        var response: AiSuggestionResponse? = null
        val viewModel = CallViewModel(generateResponse = { _, _, _, onPartial ->
            onPartial("받다 만", null)
            response
        })
        viewModel.refreshAiSuggestions()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("여보세요", viewModel.aiSuggestionTop1.value)
        assertEquals("안녕하세요", viewModel.aiSuggestionTop2.value)
        assertFalse(viewModel.isRefreshingAiSuggestions.value)

        response = AiSuggestionResponse("", listOf("첫째", "둘째").mapIndexed { i, text -> AiSuggestedAnswer("$i", text, "", i) })
        viewModel.refreshAiSuggestions()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("첫째", viewModel.aiSuggestionTop1.value)
        assertEquals("둘째", viewModel.aiSuggestionTop2.value)
    }
}
