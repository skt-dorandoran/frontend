package org.duckdns.dorandoran.callaiassistant

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.duckdns.dorandoran.callaiassistant.webrtc.CallRecovery
import org.duckdns.dorandoran.callaiassistant.webrtc.closeReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CallRecoveryTest {
    private val attempts = mutableListOf<Int>()
    private var gaveUp = 0
    private val recovery = CallRecovery(CoroutineScope(Dispatchers.Main), { attempts += it }, { gaveUp++ })

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    @Test
    fun `끊기면 1초 뒤부터 5초마다 시도하고 30초에 포기한다`() {
        recovery.onLost()
        pass(1)
        assertEquals(listOf(1), attempts)
        pass(28)
        assertEquals(listOf(1, 2, 3, 4, 5), attempts)
        assertTrue(recovery.active.value)
        assertEquals(0, gaveUp)
        pass(1)
        assertEquals(1, gaveUp)
        assertFalse(recovery.active.value)
    }

    @Test
    fun `이어지면 시도를 멈추고 다시 끊기면 처음부터 센다`() {
        recovery.onLost()
        pass(7)
        recovery.onRestored()
        assertFalse(recovery.active.value)
        pass(60)
        assertEquals(listOf(1, 2), attempts)

        recovery.onLost()
        pass(29)
        assertEquals(0, gaveUp)
        assertEquals(2, recovery.count)
    }

    @Test
    fun `끊김 알림이 겹쳐도 포기 시각이 늦어지지 않는다`() {
        recovery.onLost()
        pass(20)
        recovery.onLost()
        pass(10)
        assertEquals(1, gaveUp)
        assertEquals(1, recovery.count)
    }

    @Test
    fun `통화가 끝난 뒤에는 다음 통화를 끊지 않는다`() {
        recovery.onLost()
        pass(3)
        recovery.reset()
        pass(60)
        assertEquals(0, gaveUp)
        assertEquals(0, recovery.count)
    }

    @Test
    fun `서버가 닫을 때 통화 종료로 읽히는 1000을 새로 만들지 않는다`() {
        assertEquals(1001, closeReply(1001))
        assertEquals(1008, closeReply(1008))
        assertEquals(1000, closeReply(1000))
        assertEquals(1001, closeReply(1005))
        assertEquals(1001, closeReply(1006))
    }
}
