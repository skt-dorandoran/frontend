package org.duckdns.dorandoran.callaiassistant.webrtc

import org.webrtc.audio.TtsAudioInjector
import java.util.IdentityHashMap

/**
 * 네이티브 마이크 음소거. 프로세스 전체에 하나뿐이므로 통화별 요청을 모아서 적용한다.
 * 한 통화라도 음소거면 음소거하고, 통화가 없으면 음소거로 둔다.
 */
class MicMuteGate(
    private val setNativeMuted: (Boolean) -> Unit,
    private val isNativeMuted: () -> Boolean
) {
    private val requests = IdentityHashMap<Any, Boolean>()

    /** 네이티브에 적용된 것을 확인했으면 true. */
    @Synchronized
    fun request(owner: Any, muted: Boolean): Boolean {
        requests[owner] = muted
        return apply()
    }

    @Synchronized
    fun release(owner: Any) {
        if (requests.remove(owner) != null) apply()
    }

    private fun apply(): Boolean {
        val muted = requests.isEmpty() || requests.containsValue(true)
        return try {
            setNativeMuted(muted)
            isNativeMuted() == muted
        } catch (_: LinkageError) {
            // 라이브러리 로드 전이거나 네이티브 메서드가 없는 경우
            false
        }
    }

    companion object {
        val shared = MicMuteGate(TtsAudioInjector::nativeSetMicMuted, TtsAudioInjector::nativeIsMicMuted)
    }
}

/**
 * 사용자 음소거와 에코 차단을 합쳐 마이크 송신 여부를 정한다.
 * TTS는 마이크와 같은 트랙으로 나가므로 트랙은 켜 두고 마이크 성분만 네이티브에서 제거한다.
 * 네이티브 음소거를 확인하지 못하면 트랙을 꺼서 마이크가 새지 않게 한다(이때는 TTS도 나가지 않음).
 */
class MicTransmitControl(private val gate: MicMuteGate = MicMuteGate.shared) {
    private var userEnabled = true
    private var echoSuppressed = false
    private var setTrackEnabled: ((Boolean) -> Unit)? = null
    private var trackEnabled: Boolean? = null

    @Synchronized
    fun setUserEnabled(enabled: Boolean) {
        userEnabled = enabled
        apply()
    }

    @Synchronized
    fun setEchoSuppressed(suppressed: Boolean) {
        echoSuppressed = suppressed
        apply()
    }

    /** 트랙을 PeerConnection에 추가하기 전에 호출한다. */
    @Synchronized
    fun attach(setTrackEnabled: (Boolean) -> Unit) {
        this.setTrackEnabled = setTrackEnabled
        trackEnabled = null
        apply()
    }

    /** 트랙을 해제하기 전에 호출한다. 이후에는 트랙을 건드리지 않는다. */
    @Synchronized
    fun detach() {
        setTrackEnabled = null
        trackEnabled = null
        gate.release(this)
    }

    private fun apply() {
        val setEnabled = setTrackEnabled ?: return
        val muted = !userEnabled || echoSuppressed
        val nativeApplied = gate.request(this, muted)
        val enable = !muted || nativeApplied
        if (trackEnabled != enable) {
            setEnabled(enable)
            trackEnabled = enable
        }
    }
}
