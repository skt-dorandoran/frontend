package org.duckdns.dorandoran.callaiassistant.screens

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import org.duckdns.dorandoran.callaiassistant.tts.TtsManager
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** 음성 모델 준비를 건너뛰는 시험용 Application */
class ScreenTestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ApiClient.init(this)
    }
}

/** 네이티브 WebRTC 라이브러리는 JVM에서 불러올 수 없다. */
@Implements(WebRtcManager::class)
class ShadowWebRtcManager {
    @Implementation
    @Suppress("unused")
    fun initPeerConnectionFactory() = Unit
}

@Implements(TtsManager::class)
class ShadowTtsManager {
    @Implementation
    @Suppress("unused", "UNUSED_PARAMETER")
    fun initializeForCall(
        context: Context,
        onReady: (TextToSpeech?) -> Unit,
        onDone: (() -> Unit)?
    ): TextToSpeech? = null

    @Implementation
    @Suppress("unused", "UNUSED_PARAMETER")
    fun shutdown(tts: TextToSpeech?) = Unit
}
