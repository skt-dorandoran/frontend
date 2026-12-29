package org.duckdns.dorandoran.callaiassistant

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Log

object DefaultDialerHelper {

    private const val TAG = "DefaultDialerHelper"

    /**
     * 기본 전화 앱으로 설정 가능한지 확인
     */
    fun isRoleAvailable(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java).isRoleAvailable(RoleManager.ROLE_DIALER)

    /**
     * 이미 기본 전화 앱인지 확인
     */
    fun isDefaultDialer(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_DIALER)

    /**
     * 기본 전화 앱 설정 요청 (시스템 다이얼로그 표시)
     * @param roleRequestLauncher RoleManager 인텐트용 startActivityForResult 런처
     */
    fun requestDefaultDialer(activity: Activity, roleRequestLauncher: ((Intent) -> Unit)? = null): Boolean {
        if (isDefaultDialer(activity)) return true

        // 1) RoleManager - startActivityForResult 필수, 다이얼로그 표시
        if (roleRequestLauncher != null) {
            val roleManager = activity.getSystemService(RoleManager::class.java)
            try {
                roleRequestLauncher(roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER))
                return true
            } catch (e: Exception) {
                Log.w(TAG, "RoleManager launch failed: ${e.message}", e)
            }
        }

        // 2) TelecomManager 폴백 (일부 기기에서 동작)
        val telecomIntent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
            putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, activity.packageName)
        }
        if (tryStartActivity(activity, telecomIntent)) {
            return true
        }

        // 3) 최종 폴백: 설정 화면
        openDefaultAppsSettings(activity)
        return true
    }

    private fun tryStartActivity(activity: Activity, intent: Intent): Boolean {
        return try {
            activity.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "startActivity failed: ${e.message}", e)
            false
        }
    }

    /**
     * 기본 앱 설정 화면 열기 (직접 호출 가능)
     */
    fun openDefaultAppsSettings(activity: Activity) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open default apps settings", e)
        }
    }
}
