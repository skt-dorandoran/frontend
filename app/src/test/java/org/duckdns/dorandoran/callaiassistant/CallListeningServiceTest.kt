package org.duckdns.dorandoran.callaiassistant

import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
import org.junit.Assert.assertEquals
import org.junit.Test

class CallListeningServiceTest {
    @Test
    fun `통화 중이고 마이크 권한이 있을 때만 마이크 종류를 더한다`() {
        val phoneOnly = FOREGROUND_SERVICE_TYPE_PHONE_CALL
        assertEquals(phoneOnly, CallListeningService.foregroundTypes(callInProgress = false, canRecord = true))
        assertEquals(phoneOnly, CallListeningService.foregroundTypes(callInProgress = true, canRecord = false))
        assertEquals(
            phoneOnly or FOREGROUND_SERVICE_TYPE_MICROPHONE,
            CallListeningService.foregroundTypes(callInProgress = true, canRecord = true)
        )
    }
}
