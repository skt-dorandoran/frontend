package org.duckdns.dorandoran.callaiassistant

import android.media.AudioManager

/**
 * 일반 전화 통화의 오디오 모드 제어. 스피커폰은 [AppInCallService]가 전환한다.
 */
object CallAudioHelper {

    /**
     * 통화 시작 시 오디오 모드 설정
     */
    fun setCallAudioMode(audioManager: AudioManager) {
        audioManager.mode = AudioManager.MODE_IN_CALL
    }

    /**
     * 통화 종료 시 오디오 모드 복원
     */
    fun restoreAudioMode(audioManager: AudioManager) {
        audioManager.clearCommunicationDevice()
        audioManager.mode = AudioManager.MODE_NORMAL
    }
}
