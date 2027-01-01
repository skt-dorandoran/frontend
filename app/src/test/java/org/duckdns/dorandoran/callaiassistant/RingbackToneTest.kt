package org.duckdns.dorandoran.callaiassistant

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.duckdns.dorandoran.callaiassistant.webrtc.RingbackTone
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RingbackToneTest {
    private val beeps = mutableListOf<Int>()
    private var stops = 0
    private val tone = RingbackTone(CoroutineScope(Dispatchers.Main), object : RingbackTone.Player {
        override fun beep(durationMs: Int) { beeps += durationMs }
        override fun stop() { stops++ }
    })

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun ring() {
        tone.prepare()
        tone.onSignal("joined", peers = 0)
        pass(10)
    }

    @Test
    fun `서버가 통화를 접수하면 1초 울리고 2초 쉬기를 받을 때까지 되풀이한다`() {
        tone.prepare()
        pass(5_000)
        assertEquals(0, beeps.size)

        tone.onSignal("joined", peers = 0)
        pass(75_000)
        assertEquals(List(26) { 1_000 }, beeps)
        assertEquals(0, stops)
    }

    @Test
    fun `상대가 받거나 거절하면 바로 멈추고 다시 울리지 않는다`() {
        for ((type, peers) in listOf("callee_joined" to 0, "answer" to 0, "joined" to 1, "rejected" to 0)) {
            beeps.clear()
            stops = 0
            ring()
            tone.onSignal(type, peers)
            assertEquals(type, 1, stops)
            tone.onSignal("joined", peers = 0)
            pass(10_000)
            assertEquals(type, 1, beeps.size)
        }
    }

    @Test
    fun `끊거나 시간이 초과되면 바로 멈추고 다음 전화에서는 다시 울린다`() {
        ring()
        tone.stop()
        tone.stop()
        assertEquals(1, stops)
        pass(10_000)
        assertEquals(1, beeps.size)
        ring()
        assertEquals(2, beeps.size)
    }

    @Test
    fun `서버가 접수하기 전에 상대가 받았거나 끊었으면 울리지 않는다`() {
        tone.prepare()
        tone.onSignal("callee_joined", peers = 0)
        tone.onSignal("joined", peers = 0)
        tone.prepare()
        tone.stop()
        tone.onSignal("joined", peers = 0)
        pass(10_000)
        assertEquals(0, beeps.size)
    }

    @Test
    fun `벨이 울리는 동안 연결이 바뀌어도 겹쳐 울리지 않는다`() {
        ring()
        tone.onSignal("rejoined", peers = 0)
        tone.onSignal("joined", peers = 0)
        pass(100)
        assertEquals(1, beeps.size)
    }

    @Test
    fun `전화를 받는 쪽에서는 울리지 않는다`() {
        tone.onSignal("joined", peers = 0)
        pass(10_000)
        assertEquals(0, beeps.size)
    }
}
