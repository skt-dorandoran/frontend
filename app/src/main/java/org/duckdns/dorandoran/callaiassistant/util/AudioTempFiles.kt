package org.duckdns.dorandoran.callaiassistant.util

import java.io.File
import java.util.UUID

/** 캐시에 잠깐 두는 음성 파일(목소리 학습 녹음, 합성한 음성)을 관리한다. */
object AudioTempFiles {
    private const val TRAINING_DIR_PREFIX = "voice_training_"
    private val STALE_PREFIXES = listOf(
        TRAINING_DIR_PREFIX,
        "voice_clone_tts_",
        "ai_correction_probe_",
        // 이전 버전이 캐시에 바로 저장하던 학습 녹음
        "voice_step",
        "voice_merged"
    )

    /** 목소리 학습 한 번에만 쓰는 폴더. 화면을 닫을 때 지운다. */
    fun createTrainingDir(cacheDir: File): File =
        File(cacheDir, TRAINING_DIR_PREFIX + UUID.randomUUID()).apply { mkdirs() }

    /** 앱이 강제로 종료되어 남은 음성 파일을 지운다. 음성 파일을 만들기 전, 앱을 시작할 때만 부른다. */
    fun clearStale(cacheDir: File) {
        cacheDir.listFiles()?.forEach { file ->
            if (STALE_PREFIXES.any(file.name::startsWith)) file.deleteRecursively()
        }
    }
}
