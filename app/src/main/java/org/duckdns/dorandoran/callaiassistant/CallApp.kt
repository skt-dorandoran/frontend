package org.duckdns.dorandoran.callaiassistant

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.duckdns.dorandoran.callaiassistant.tts.TtsManager
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.util.AudioTempFiles
import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager

class CallApp : Application() {

    val callSignalingManager: CallSignalingManager by lazy {
        CallSignalingManager(applicationContext)
    }
    private val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        AudioTempFiles.clearStale(cacheDir)
        ApiClient.init(this)
        ApiClient.refreshTokenIfNeeded()
        prewarmScope.launch {
            // Prewarm TTS to reduce first utterance latency.
            TtsManager.prewarm(applicationContext)
        }
    }
}
