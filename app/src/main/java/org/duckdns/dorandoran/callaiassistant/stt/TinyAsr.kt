package org.duckdns.dorandoran.callaiassistant.stt

import android.content.res.AssetManager

/** 음성 인식 라이브러리 tinyasr의 JNI. 스레드 하나에서만 부른다. */
internal object TinyAsr {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    /** 세션을 열 때 앞에 넣는 무음(초). 인식 결과의 시각은 이만큼 늦다. */
    const val LEAD_SEC = 1.2

    /** 모델을 올리지 못하면 예외를 던진다. */
    external fun load(assets: AssetManager, modelPath: String, vadPath: String): Long
    external fun free(models: Long)
    external fun openSession(models: Long): Long

    /** 16kHz 한 채널 음성을 넣고, 바뀐 인식 결과를 JSON(UTF-8)으로 받는다. */
    external fun push(session: Long, pcm: FloatArray, size: Int): ByteArray?

    /** 지금까지 넣은 음성에서 남은 말을 확정한다. 그 뒤에는 닫기만 한다. */
    external fun finish(session: Long): ByteArray?
    external fun closeSession(session: Long)
}
