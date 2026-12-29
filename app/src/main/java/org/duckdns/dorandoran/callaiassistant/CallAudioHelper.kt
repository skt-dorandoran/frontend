package org.duckdns.dorandoran.callaiassistant

import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * 통화 중 오디오 라우팅 (스피커폰 등) 제어
 * setSpeakerphoneOn 대신 setCommunicationDevice를 우선 사용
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
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = false
    }

    /**
     * 스피커폰 on/off 전환
     * @return 실제 적용된 스피커폰 상태
     */
    @Suppress("DEPRECATION")
    fun setSpeakerphone(audioManager: AudioManager, on: Boolean): Boolean {
        if (!on) {
            audioManager.clearCommunicationDevice()
            return true
        }
        val speaker = audioManager.availableCommunicationDevices
            .find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        if (speaker != null) {
            return audioManager.setCommunicationDevice(speaker)
        }
        audioManager.isSpeakerphoneOn = true
        return audioManager.isSpeakerphoneOn
    }

    /**
     * 현재 스피커폰 상태 확인
     */
    fun isSpeakerOn(audioManager: AudioManager): Boolean =
        audioManager.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
}
