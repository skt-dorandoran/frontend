package org.duckdns.dorandoran.callaiassistant.webrtc

import kotlin.math.abs

/**
 * 침묵 안내("잠시만요")를 재생할지 정한다.
 * 음성 통화는 양쪽이 모두 조용할 때, 텍스트 통화는 상대방이 조용할 때 재생한다.
 * 글로 대화하면 내 말이 인식되지 않아 서버가 내 쪽 침묵을 다시 알리지 않기 때문이다.
 */
class SilenceInterventionGate(private val clock: () -> Long = System::currentTimeMillis) {
    private var localSilenceAtMs = 0L
    private var remoteSilenceAtMs = 0L
    private var localDurationSec = 0.0
    private var remoteDurationSec = 0.0
    private var suppressedUntilMs = 0L
    private var playbackActive = false
    private var lastTriggeredAtMs = 0L

    /** 안내를 재생해야 하면 침묵 시간(초), 아니면 null. */
    @Synchronized
    fun onLocalSilence(durationSec: Double): Double? {
        localSilenceAtMs = clock()
        localDurationSec = durationSec
        return triggerIfBothSilent()
    }

    /** 안내를 재생해야 하면 침묵 시간(초), 아니면 null. */
    @Synchronized
    fun onRemoteSilence(durationSec: Double, textCall: Boolean): Double? {
        remoteSilenceAtMs = clock()
        remoteDurationSec = durationSec
        return if (textCall) durationSec.takeIf { trigger() } else triggerIfBothSilent()
    }

    /** 상대방이 이해하지 못한 것으로 보일 때. 재생해야 하면 true. */
    @Synchronized
    fun onComprehensionAlert(remoteSpeaking: Boolean): Boolean = !remoteSpeaking && trigger()

    @Synchronized
    fun onPlaybackStarted() {
        playbackActive = true
        suppressedUntilMs = clock() + COOLDOWN_AFTER_PLAYBACK_MS
    }

    @Synchronized
    fun onPlaybackFinished() {
        playbackActive = false
        suppressedUntilMs = clock() + COOLDOWN_AFTER_PLAYBACK_MS
        // 안내 직후에는 침묵을 처음부터 다시 센다.
        localSilenceAtMs = 0L
        remoteSilenceAtMs = 0L
    }

    @Synchronized
    fun resetRemote() {
        remoteSilenceAtMs = 0L
        remoteDurationSec = 0.0
    }

    @Synchronized
    fun resetLocal() {
        localSilenceAtMs = 0L
        localDurationSec = 0.0
        suppressedUntilMs = 0L
        playbackActive = false
        lastTriggeredAtMs = 0L
    }

    private fun triggerIfBothSilent(): Double? {
        if (localSilenceAtMs <= 0L || remoteSilenceAtMs <= 0L) return null
        if (abs(localSilenceAtMs - remoteSilenceAtMs) > SYNC_WINDOW_MS) return null
        return maxOf(localDurationSec, remoteDurationSec).takeIf { trigger() }
    }

    private fun trigger(): Boolean {
        val now = clock()
        if (playbackActive || now < suppressedUntilMs || now - lastTriggeredAtMs < MIN_INTERVAL_MS) return false
        lastTriggeredAtMs = now
        return true
    }

    private companion object {
        /** 양쪽 음성 인식 연결의 알림 시각 차이를 흡수하는 여유 */
        const val SYNC_WINDOW_MS = 4500L
        const val MIN_INTERVAL_MS = 2500L
        const val COOLDOWN_AFTER_PLAYBACK_MS = 3200L
    }
}
