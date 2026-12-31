package org.duckdns.dorandoran.callaiassistant.stt

import android.content.Context

/** AI 보정에 쓸 내 말을 받아쓴다. 휴대폰 안의 모델을 먼저 쓰고, 쓸 수 없으면 WhisperX 서버(주소를 넣은 빌드만)를 쓴다. */
object CorrectionTranscriber {
    /** 둘 다 안 되면 null. 이때는 실시간 자막의 글로 보정한다. */
    suspend fun transcribe(context: Context, recording: SpeechRecording): String? =
        when (val result = OnDeviceWhisper.transcribe(context, recording)) {
            is OnDeviceWhisper.Result.Text -> result.text
            // 이미 오래 기다렸으므로 서버까지 기다리게 하지 않는다.
            OnDeviceWhisper.Result.TimedOut -> null
            OnDeviceWhisper.Result.Unavailable -> RemoteSttApi.recognize(recording.toWav())
        }
}
