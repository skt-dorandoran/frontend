package org.duckdns.dorandoran.callaiassistant.stt

import android.content.res.AssetManager

/** 음성 인식 라이브러리 tinyasr의 JNI. 스레드 하나에서만 부른다. */
internal object TinyAsr {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    /** 모델을 올리지 못하면 예외를 던진다. */
    external fun load(assets: AssetManager, modelPath: String, vadPath: String): Long
    external fun free(models: Long)
    external fun openSession(models: Long): Long

    /** 16kHz 한 채널 음성을 넣고, 바뀐 인식 결과를 JSON(UTF-8)으로 받는다. */
    external fun push(session: Long, pcm: FloatArray, size: Int): ByteArray?
    external fun closeSession(session: Long)
}
