package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.withoutNarrowbandDtmf
import org.junit.Assert.assertEquals
import org.junit.Test

class DtmfSdpTest {
    private fun sdp(payloads: String, vararg lines: String) =
        (listOf("v=0", "m=audio 9 UDP/TLS/RTP/SAVPF $payloads", "a=rtpmap:111 opus/48000/2") + lines + "").joinToString("\r\n")

    @Test
    fun `48kHz가 있으면 8kHz 번호음만 뺀다`() {
        val wide = "a=rtpmap:110 telephone-event/48000"
        assertEquals(
            sdp("111 0 110", "a=rtpmap:0 PCMU/8000", wide),
            withoutNarrowbandDtmf(
                sdp("111 0 110 126", "a=rtpmap:0 PCMU/8000", wide, "a=rtpmap:126 telephone-event/8000", "a=fmtp:126 0-16")
            )
        )
    }

    @Test
    fun `48kHz가 없으면 그대로 둔다`() {
        val narrow = sdp("111 126", "a=rtpmap:126 telephone-event/8000")
        assertEquals(narrow, withoutNarrowbandDtmf(narrow))
        assertEquals(sdp("111"), withoutNarrowbandDtmf(sdp("111")))
    }
}
