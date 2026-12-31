package org.duckdns.dorandoran.callaiassistant

import android.app.Application
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.ParcelUuid
import android.telecom.CallEndpoint
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import org.duckdns.dorandoran.callaiassistant.screens.ScreenTestApp
import org.duckdns.dorandoran.callaiassistant.webrtc.CallAudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder

/** 통화 소리가 나가는 장치를 고르는 순서. 에뮬레이터에는 수화기와 블루투스가 없어 여기서 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 35], application = ScreenTestApp::class)
class CallAudioRouteTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val calls = CallAudioManager(app)

    private fun connect(vararg types: Int) = shadowOf(audioManager)
        .setAvailableCommunicationDevices(types.map { AudioDeviceInfoBuilder.newBuilder().setType(it).build() })

    private fun route() = audioManager.communicationDevice?.type

    @Test
    fun `수화기로 시작하고 스피커를 켜고 끌 수 있다`() {
        connect(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        calls.start()
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, route())
        calls.setSpeakerphone(true)
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, route())
        calls.setSpeakerphone(false)
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, route())
        calls.stop()
        assertNull(route())
        assertEquals(AudioManager.MODE_NORMAL, audioManager.mode)
    }

    @Test
    fun `블루투스가 연결되어 있으면 스피커보다 먼저 쓴다`() {
        connect(
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        )
        calls.start()
        calls.setSpeakerphone(true)
        assertEquals(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, route())
    }

    @Test
    fun `수화기가 없는 기기는 스피커를 쓴다`() {
        connect(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        calls.start()
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, route())
    }

    @Test
    @Config(sdk = [35])
    fun `일반 전화의 소리 장치가 바뀌면 스피커 표시를 맞춘다`() {
        val service = Robolectric.buildService(AppInCallService::class.java).create().get()
        fun endpoint(type: Int) = CallEndpoint("test", type, ParcelUuid(UUID.randomUUID()))
        service.onCallEndpointChanged(endpoint(CallEndpoint.TYPE_SPEAKER))
        assertTrue(InCallManager.speakerState.value)
        service.onCallEndpointChanged(endpoint(CallEndpoint.TYPE_BLUETOOTH))
        assertFalse(InCallManager.speakerState.value)
    }
}
