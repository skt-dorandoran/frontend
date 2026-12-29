package org.duckdns.dorandoran.callaiassistant

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.duckdns.dorandoran.callaiassistant.ui.screens.AccessCodeScreen
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme

/** 설정에서 접속 코드를 등록하거나 다시 입력하는 화면 */
class AccessCodeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CallaiassistantTheme {
                AccessCodeScreen(
                    skipLabel = "닫기",
                    onSkip = { finish() },
                    onRegistered = {
                        Toast.makeText(this, "접속 코드를 등록했어요.", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                )
            }
        }
    }
}
