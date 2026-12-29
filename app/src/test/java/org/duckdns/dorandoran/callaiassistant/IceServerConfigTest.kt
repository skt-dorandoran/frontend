package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.IceServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IceServerConfigTest {
    @Test
    fun parsesStunAndCommaSeparatedTurnServers() {
        val servers = IceServerConfig.parse(
            stunUrl = "stun:example.com:3478",
            turnUrls = "turn:example.com:3478?transport=udp, turn:example.com:3478?transport=tcp",
            turnUsername = "user",
            turnPassword = "pass"
        )

        assertEquals(
            listOf(
                IceServerConfig("stun:example.com:3478"),
                IceServerConfig("turn:example.com:3478?transport=udp", "user", "pass"),
                IceServerConfig("turn:example.com:3478?transport=tcp", "user", "pass")
            ),
            servers
        )
    }

    @Test
    fun skipsServersWithoutValues() {
        assertTrue(IceServerConfig.parse("", "", "", "").isEmpty())
        assertTrue(IceServerConfig.parse("", "turn:example.com:3478", "", "").isEmpty())
    }
}
