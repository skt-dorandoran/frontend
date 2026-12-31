package org.duckdns.dorandoran.callaiassistant.ui.screens

import org.duckdns.dorandoran.callaiassistant.ui.theme.readableWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.auth.AuthResult
import org.duckdns.dorandoran.callaiassistant.ui.theme.PretendardFamily
import org.duckdns.dorandoran.callaiassistant.util.ApiClient

/** 등록 실패를 원인별로 안내한다. 성공이면 null. */
internal fun accessCodeError(result: AuthResult): String? = when (result) {
    is AuthResult.Success -> null
    AuthResult.Unauthorized -> "접속 코드가 맞지 않아요. 다시 확인해 주세요."
    is AuthResult.TooManyAttempts -> {
        val wait = result.retryAfterSeconds?.let { if (it < 60) "${it}초 뒤에" else "${(it + 59) / 60}분 뒤에" }
        "입력을 너무 많이 시도했어요. ${wait ?: "잠시 후"} 다시 시도해 주세요."
    }
    AuthResult.Unavailable -> "서버에 연결하지 못했어요. 인터넷 연결을 확인하고 잠시 후 다시 시도해 주세요."
}

/** 접속 코드 입력. 코드는 화면이 떠 있는 동안에만 메모리에 두고 저장하지 않는다. */
@Composable
fun AccessCodeScreen(
    skipLabel: String?,
    onSkip: () -> Unit,
    onRegistered: () -> Unit,
    modifier: Modifier = Modifier
) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val colors = LocalAppColors.current

    fun submit() {
        if (code.isBlank() || isSubmitting) return
        isSubmitting = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { ApiClient.auth.register(code) }
            isSubmitting = false
            error = accessCodeError(result)
            if (result is AuthResult.Success) {
                code = ""
                onRegistered()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .readableWidth()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp)
    ) {
        Text(
            text = "접속 코드를 입력해 주세요",
            fontFamily = PretendardFamily,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textStrong,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "서비스 운영자에게 받은 코드를 입력하면 자막, 추천 답변, AI 보정, 음성 클론을 쓸 수 있어요. " +
                "등록하지 않아도 전화는 걸고 받을 수 있어요.",
            fontFamily = PretendardFamily,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = colors.textGuide
        )
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedTextField(
            value = code,
            onValueChange = {
                code = it
                error = null
            },
            label = { Text("접속 코드") },
            singleLine = true,
            enabled = !isSubmitting,
            isError = error != null,
            // 키보드가 코드를 학습하거나 추천하지 않도록 비밀번호 형식을 쓴다.
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.textStrong,
                unfocusedTextColor = colors.textStrong,
                errorTextColor = colors.textStrong,
                focusedBorderColor = colors.textLink,
                focusedLabelColor = colors.textLink
            ),
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = it,
                fontFamily = PretendardFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.textError,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = { submit() },
            enabled = code.isNotBlank() && !isSubmitting,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accentOnboarding, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        ) {
            Text(
                text = if (isSubmitting) "확인 중..." else "등록",
                fontFamily = PretendardFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (skipLabel != null) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(text = skipLabel, fontFamily = PretendardFamily, fontSize = 15.sp, color = colors.textGuide)
            }
        }
    }
}
