package org.duckdns.dorandoran.callaiassistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import android.os.Handler
import android.os.Looper
import org.duckdns.dorandoran.callaiassistant.util.formatPhoneNumberByRule
import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager.IncomingCallInfo

/**
 * 포그라운드 서비스 - 수신 전화 대기
 * 앱이 백그라운드에 있어도 WebSocket 유지, 수신 시 전체화면 인텐트로 수신 화면 표시
 */
class CallListeningService : Service() {

    companion object {
        private const val CHANNEL_ID = "call_listening"
        private const val CHANNEL_ID_INCOMING = "incoming_call"
        const val NOTIFICATION_ID = 1001
        const val ACTION_INCOMING_CALL = "org.duckdns.dorandoran.INCOMING_CALL"
        const val ACTION_CALL_HANDLED = "org.duckdns.dorandoran.CALL_HANDLED"
        const val ACTION_ANSWER_CALL = "org.duckdns.dorandoran.ANSWER_CALL"
        const val ACTION_REJECT_CALL = "org.duckdns.dorandoran.REJECT_CALL"
        const val EXTRA_CALL_ID = "call_id"
        const val EXTRA_ROOM_ID = "room_id"
        const val EXTRA_CALLER_NUMBER = "caller_number"
        private const val INCOMING_DEBOUNCE_MS = 1500L
        private const val RINGING_TIMEOUT_MS = 60_000L
        private var lastIncomingCallId: String? = null
        private var lastIncomingAt: Long = 0L

        @Volatile
        private var callInProgress = false
        private var instance: CallListeningService? = null

        /**
         * 통화가 시작되거나 끝났음을 알린다. 통화 중에는 앱을 내려도 마이크가 끊기지 않도록 서비스에 마이크 종류를 더한다.
         * 마이크 종류는 앱이 보일 때만 더할 수 있으므로 통화 화면이 떠 있는 동안 부른다. 메인 스레드에서 부른다.
         */
        fun setCallInProgress(context: Context, inProgress: Boolean) {
            callInProgress = inProgress
            if (!inProgress) {
                instance?.enterForeground()
                return
            }
            try {
                context.startForegroundService(Intent(context, CallListeningService::class.java))
            } catch (e: IllegalStateException) {
                // 앱이 백그라운드라 시작할 수 없다. 통화는 서비스 없이 계속한다.
                android.util.Log.w("CallListeningService", "Cannot start service for call: ${e.message}")
            }
        }

        internal fun foregroundTypes(callInProgress: Boolean, canRecord: Boolean): Int =
            if (callInProgress && canRecord) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            }
    }
        private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CALL_HANDLED) {
            stopIncomingNotification()
            return START_STICKY
        }
        if (intent?.action == ACTION_REJECT_CALL) {
            stopIncomingNotification()
            intent.getStringExtra(EXTRA_CALL_ID)?.let { callId ->
                (application as? CallApp)?.callSignalingManager?.rejectCall(callId)
            }
            return START_STICKY
        }
        createNotificationChannel()
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        setupIncomingListener()
        (application as? CallApp)?.callSignalingManager?.startListening()
        // 시스템이 서비스를 강제 종료하면 마지막 intent와 함께 다시 시작한다.
        return START_REDELIVER_INTENT
    }

    /** 지금 상태에 맞는 종류로 포그라운드 서비스를 시작하거나 종류를 바꾼다. 시작하지 못하면 false. */
    private fun enterForeground(): Boolean {
        val canRecord = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val types = foregroundTypes(callInProgress, canRecord)
        // 마이크 종류를 쓸 수 없는 상태면 전화 종류만으로 시작한다. startForeground를 부르지 못하면 앱이 종료된다.
        return tryStartForeground(types) ||
            (types != ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL &&
                tryStartForeground(ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL))
    }

    private fun tryStartForeground(types: Int): Boolean =
        try {
            startForeground(NOTIFICATION_ID, createNotification(), types)
            true
        } catch (e: Exception) {
            android.util.Log.w("CallListeningService", "startForeground failed: types=$types, ${e.message}")
            false
        }

    private fun stopIncomingNotification() {
        createNotificationChannel()
        enterForeground()
        releaseWakeLock()
        try {
            val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(NOTIFICATION_ID + 1)
            android.util.Log.d("CallListeningService", "Incoming notification cleared")
        } catch (e: Exception) {
            android.util.Log.w("CallListeningService", "Failed to clear incoming notification: ${e.message}")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        instance = null
        (application as? CallApp)?.callSignalingManager?.apply {
            // onIncomingCallReceived는 null로 설정하지 않음 (다시 시작될 때 필요)
            stopListening()
        }
        releaseWakeLock()
        super.onDestroy()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    private fun setupIncomingListener() {
        val manager = (application as? CallApp)?.callSignalingManager ?: return
        manager.onIncomingCallReceived = { info: IncomingCallInfo ->
            showIncomingCall(info.callId, info.roomId, info.callerNumber)
        }
        // 원격에서 hangup 신호 수신 시 알림 취소
        manager.onRemoteHangup = {
            stopIncomingNotification()
            android.util.Log.d("CallListeningService", "Remote hangup received - notification cleared")
        }
        // 통화 종료 시 알림 취소
        manager.onCallEnded = {
            stopIncomingNotification()
        }
    }

    @Suppress("DEPRECATION")
    private fun showIncomingCall(callId: String, roomId: String, callerNumber: String) {
        createIncomingCallChannel()
        persistLatestCallNumber(callerNumber)
        val now = System.currentTimeMillis()
        if (lastIncomingCallId == callId && (now - lastIncomingAt) < INCOMING_DEBOUNCE_MS) {
            android.util.Log.d("CallListeningService", "Duplicate incoming ignored")
            return
        }
        lastIncomingCallId = callId
        lastIncomingAt = now
        android.util.Log.d("CallListeningService", "showIncomingCall")
        
        // 전체 화면 알림이 꺼져 있으면 수신 화면이 열리지 않으므로, 울리는 동안 화면을 직접 켜 둔다.
        // 폐기 표시된 플래그지만 잠금 화면 알림만 뜰 때 화면을 켜는 대체 API가 없다.
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = wakeLock ?: powerManager.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "CallListeningService:IncomingCall"
        ).apply {
            setReferenceCounted(false)
        }.also { wakeLock = it }
        lock.acquire(RINGING_TIMEOUT_MS)
        
        fun inCallIntent(intentAction: String) = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            action = intentAction
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_ROOM_ID, roomId)
            putExtra(EXTRA_CALLER_NUMBER, callerNumber)
        }
        
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this, System.currentTimeMillis().toInt(),
            inCallIntent(ACTION_INCOMING_CALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        // 알림의 받기 버튼: 수신 화면에서 다시 누르지 않고 바로 받는다.
        val answerPendingIntent = PendingIntent.getActivity(
            this, callId.hashCode(),
            inCallIntent(ACTION_ANSWER_CALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val rejectPendingIntent = PendingIntent.getService(
            this, callId.hashCode(),
            Intent(this, CallListeningService::class.java).apply {
                action = ACTION_REJECT_CALL
                putExtra(EXTRA_CALL_ID, callId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val caller = Person.Builder()
            .setName(formatPhoneNumberByRule(callerNumber).ifBlank { "상대방" })
            .setImportant(true)
            .build()

        val contentIntent = MainActivity.internalIntent(this).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            action = ACTION_INCOMING_CALL
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_ROOM_ID, roomId)
            putExtra(EXTRA_CALLER_NUMBER, callerNumber)
        }
        
        val contentPendingIntent = PendingIntent.getActivity(
            this, 1, contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(this, CHANNEL_ID_INCOMING)
            .setContentTitle("전화가 왔어요")
            .setContentText("수신 전화")
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(false)
            .setTimeoutAfter(RINGING_TIMEOUT_MS)
            .setSound(android.provider.Settings.System.DEFAULT_RINGTONE_URI)
            .setVibrate(longArrayOf(0, 500, 200, 500))
            .setLights(-0x10000, 1000, 1000)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, rejectPendingIntent, answerPendingIntent))
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setColorized(true)
            .setColor(0xFF0099CC.toInt())
            .build()
        // 받거나 끊을 때까지 벨소리와 진동을 반복한다.
        notification.flags = notification.flags or Notification.FLAG_INSISTENT

        try {
            notificationManager.notify(NOTIFICATION_ID + 1, notification)
            android.util.Log.d("CallListeningService", "Incoming notification posted with ID ${NOTIFICATION_ID + 1}")
        } catch (e: Exception) {
            android.util.Log.w("CallListeningService", "Failed to post incoming notification: ${e.message}")
        }
    }

    private fun createIncomingCallChannel() {
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID_INCOMING)
        if (existing != null && existing.importance < NotificationManager.IMPORTANCE_HIGH) {
            notificationManager.deleteNotificationChannel(CHANNEL_ID_INCOMING)
        }

        val audioAttributes = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .build()
        val vibratePattern = longArrayOf(0, 500, 200, 500, 200, 500)

        val channel = NotificationChannel(
            CHANNEL_ID_INCOMING,
            "수신 전화",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setShowBadge(true)
            enableVibration(true)
            setBypassDnd(true)
            setSound(android.provider.Settings.System.DEFAULT_RINGTONE_URI, audioAttributes)
            vibrationPattern = vibratePattern
            lightColor = 0xFF0099CC.toInt()
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "수신 전화 대기",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun persistLatestCallNumber(number: String) {
        val normalized = number.filter { it.isDigit() }
        if (normalized.isBlank()) return
        getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("last_called_phone_number", normalized)
            .apply()
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("전화 대기 중")
            .setContentText("수신 전화를 기다리고 있습니다")
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
