package org.duckdns.dorandoran.callaiassistant

import android.Manifest
import android.app.Application
import android.telephony.SubscriptionManager
import androidx.test.core.app.ApplicationProvider
import org.duckdns.dorandoran.callaiassistant.screens.ScreenTestApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 35], application = ScreenTestApp::class)
class DevicePhoneNumberTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val subscriptions = shadowOf(app.getSystemService(SubscriptionManager::class.java))

    private fun grant() = shadowOf(app)
        .grantPermissions(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS)

    @Test
    fun `기본 회선의 번호를 숫자만 돌려준다`() {
        grant()
        subscriptions.setPhoneNumber(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID, "+82 2-1234-5678")
        assertEquals("82212345678", getDevicePhoneNumber(app))
    }

    @Test
    fun `기본 회선에 번호가 없으면 번호가 있는 회선을 찾는다`() {
        grant()
        subscriptions.setActiveSubscriptionInfoList(
            listOf(1, 2).map { SubscriptionInfoBuilder.newBuilder().setId(it).buildSubscriptionInfo() }
        )
        subscriptions.setPhoneNumber(2, "02-1234-5678")
        assertEquals("0212345678", getDevicePhoneNumber(app))
    }

    @Test
    fun `권한이 없으면 빈 문자열을 돌려준다`() {
        subscriptions.setPhoneNumber(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID, "0212345678")
        assertEquals("", getDevicePhoneNumber(app))
    }
}
