package org.duckdns.dorandoran.callaiassistant.webrtc

/**
 * 통화를 끝내는 신호(hangup, reject)를 잠시 보관한다.
 * 끊긴 연결이나 죽은 연결로 보냈을 수 있어, 다시 연결되면 한 번 더 보낸다.
 * 신호마다 통화 ID가 들어 있어 서버는 그 통화만 끝내며, 이미 끝난 통화면 무시한다.
 */
class EndSignals(private val now: () -> Long) {
    private val signals = ArrayDeque<Pair<String, Long>>()

    @Synchronized
    fun add(message: String) {
        if (signals.size == MAX_SIGNALS) signals.removeFirst()
        signals.addLast(message to now())
    }

    /** 다시 보낼 신호를 꺼낸다. 오래된 신호는 버린다. */
    @Synchronized
    fun take(): List<String> {
        val fresh = signals.filter { now() - it.second < KEEP_MS }.map { it.first }
        signals.clear()
        return fresh
    }

    private companion object {
        const val KEEP_MS = 120_000L
        const val MAX_SIGNALS = 8
    }
}
