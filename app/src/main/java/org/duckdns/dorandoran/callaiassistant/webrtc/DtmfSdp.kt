package org.duckdns.dorandoran.callaiassistant.webrtc

private val TELEPHONE_EVENT = Regex("a=rtpmap:(\\d+) telephone-event/(\\d+).*", RegexOption.IGNORE_CASE)

/**
 * 상대방이 보낸 SDP에서 8kHz 번호음(telephone-event)을 뺀다. 48kHz 번호음이 함께 있을 때만 뺀다.
 *
 * WebRTC 144는 Opus로 통화할 때 둘 중 8kHz를 고르는데, 길이는 48kHz로 흐르는 시각으로 재서
 * 번호음이 정한 길이의 6분의 1쯤에서 끝난다. 그러면 상대방이 번호를 놓칠 수 있다.
 */
internal fun withoutNarrowbandDtmf(sdp: String): String {
    val lines = sdp.split("\r\n")
    val rates = lines.mapNotNull { TELEPHONE_EVENT.matchEntire(it) }.associate { it.groupValues[1] to it.groupValues[2] }
    if ("48000" !in rates.values) return sdp
    val removed = rates.filterValues { it == "8000" }.keys
    if (removed.isEmpty()) return sdp
    return lines.mapNotNull { line ->
        when {
            line.startsWith("m=audio ") -> {
                val parts = line.split(" ")
                (parts.take(3) + parts.drop(3).filter { it !in removed }).joinToString(" ")
            }
            removed.any { line.startsWith("a=rtpmap:$it ") || line.startsWith("a=fmtp:$it ") || line.startsWith("a=rtcp-fb:$it ") } -> null
            else -> line
        }
    }.joinToString("\r\n")
}
