package org.duckdns.dorandoran.callaiassistant

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.data.CallLogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 사용자가 연락처나 통화 기록 권한을 거두어도 통화 화면이 종료되지 않아야 한다. */
class ContactPermissionTest {
    private class DeniedContext : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun checkPermission(permission: String, pid: Int, uid: Int) = PackageManager.PERMISSION_DENIED
        override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_DENIED
        override fun getContentResolver(): ContentResolver = throw SecurityException("permission denied")
    }

    private val repository = CallLogRepository(DeniedContext())

    @Test
    fun `권한이 없으면 조회하지 않고 빈 결과를 돌려준다`() = runBlocking {
        assertNull(repository.getContactName("0212345678"))
        assertNull(repository.getLatestCallPhoneNumber())
        assertEquals(emptyList<Any>(), repository.getCallHistory())
        assertEquals(0, repository.searchContacts("02").second)
    }
}
