package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.MicMuteGate
import org.duckdns.dorandoran.callaiassistant.webrtc.MicTransmitControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class MicTransmitControlTest {
    @Volatile
    private var nativeMuted = false
    private var nativeAvailable = true
    private val gate = MicMuteGate(
        setNativeMuted = { if (nativeAvailable) nativeMuted = it else throw UnsatisfiedLinkError() },
        isNativeMuted = { nativeMuted }
    )
    private val control = MicTransmitControl(gate)

    @Volatile
    private var trackEnabled = true
    private val setTrack: (Boolean) -> Unit = { trackEnabled = it }
    private val micSent get() = trackEnabled && !nativeMuted

    @Test
    fun `사용자 음소거와 에코 차단이 모두 풀려야 마이크를 보낸다`() {
        control.attach(setTrack)
        for (userEnabled in listOf(true, false)) {
            for (echoSuppressed in listOf(true, false)) {
                control.setUserEnabled(userEnabled)
                control.setEchoSuppressed(echoSuppressed)
                assertEquals(userEnabled && !echoSuppressed, micSent)
                assertTrue("TTS가 나가도록 트랙은 켜져 있어야 한다", trackEnabled)
            }
        }
    }

    @Test
    fun `에코 차단이 끝나도 사용자 음소거는 유지된다`() {
        control.attach(setTrack)
        control.setEchoSuppressed(true)
        control.setUserEnabled(false)
        control.setEchoSuppressed(false)
        assertFalse(micSent)
        control.setUserEnabled(true)
        assertTrue(micSent)
    }

    @Test
    fun `통화 전에 누른 음소거는 트랙을 연결할 때부터 적용된다`() {
        control.setUserEnabled(false)
        control.attach(setTrack)
        assertTrue(nativeMuted)
        assertFalse(micSent)
    }

    @Test
    fun `네이티브 음소거를 쓸 수 없으면 트랙을 끈다`() {
        nativeAvailable = false
        control.setUserEnabled(false)
        control.attach(setTrack)
        assertFalse(trackEnabled)
        control.setUserEnabled(true)
        assertTrue(trackEnabled)
        control.setEchoSuppressed(true)
        assertFalse(trackEnabled)
    }

    @Test
    fun `네이티브 값이 바뀌지 않으면 트랙을 끈다`() {
        val control = MicTransmitControl(MicMuteGate(setNativeMuted = {}, isNativeMuted = { false }))
        control.attach(setTrack)
        control.setUserEnabled(false)
        assertFalse(trackEnabled)
    }

    @Test
    fun `통화가 끝나면 음소거로 두고 다음 통화에서 다시 연다`() {
        control.attach(setTrack)
        assertFalse(nativeMuted)
        control.detach()
        assertTrue(nativeMuted)
        trackEnabled = false
        control.setEchoSuppressed(false)
        assertFalse("해제한 트랙은 건드리지 않는다", trackEnabled)
        assertTrue(nativeMuted)

        control.attach(setTrack)
        assertTrue(micSent)
    }

    @Test
    fun `통화 중이 아닌 화면은 다른 통화의 음소거를 바꾸지 못한다`() {
        val idle = MicTransmitControl(gate)
        control.attach(setTrack)
        control.setUserEnabled(false)
        idle.setUserEnabled(true)
        idle.detach()
        assertTrue(nativeMuted)

        idle.attach {}
        assertTrue("한 통화라도 음소거면 음소거한다", nativeMuted)
        idle.detach()
        control.setUserEnabled(true)
        assertFalse(nativeMuted)
    }

    @Test
    fun `에코 차단 해제와 음소거가 동시에 일어나도 음소거가 남는다`() {
        control.attach(setTrack)
        repeat(500) {
            control.setUserEnabled(true)
            control.setEchoSuppressed(true)
            val start = CountDownLatch(1)
            val echo = thread { start.await(); control.setEchoSuppressed(false) }
            val user = thread { start.await(); control.setUserEnabled(false) }
            start.countDown()
            echo.join()
            user.join()
            assertFalse(micSent)
        }
    }
}
