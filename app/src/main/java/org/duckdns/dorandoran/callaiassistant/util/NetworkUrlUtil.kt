package org.duckdns.dorandoran.callaiassistant.util

import org.duckdns.dorandoran.callaiassistant.BuildConfig

/** 서버 주소. 값은 빌드할 때 .env 또는 환경 변수에서 주입한다. */
object NetworkUrlUtil {
    const val DORANDORAN_HTTPS_BASE_URL = BuildConfig.API_BASE_URL
    const val DORANDORAN_WSS_BASE_URL = BuildConfig.WS_BASE_URL
    const val SIGNALING_URL = BuildConfig.SIGNALING_URL

    /** WhisperX STT 서버. 비어 있으면 호출하지 않고 실시간 STT 결과를 쓴다. */
    const val WHISPER_X_BASE_URL = BuildConfig.WHISPER_X_BASE_URL
}
