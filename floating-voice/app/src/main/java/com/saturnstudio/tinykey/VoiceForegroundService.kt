package com.saturnstudio.tinykey

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * A constant, low-priority foreground service of type `microphone`.
 *
 * Android 11+ only lets a background app record when a foreground service of type microphone is running,
 * and Android 14/15 refuse to *start* such a service from the background (SecurityException /
 * ForegroundServiceStartNotAllowedException). So it is started from MainActivity while the app is visible
 * (and kept alive), not from the accessibility service. If it is ever missing (e.g. after a reboot), the
 * accessibility service brings [MicProxyActivity] to the front for a moment and starts it from there.
 * It does not touch the microphone itself; AudioRecord opens only while the floating button is held.
 */
class VoiceForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, "마이크 준비 상태", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
            description = "누르고 말하기 버튼을 쓰는 동안 조용히 떠 있는 알림"
        }
        nm.createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, buildNotification())
            }
        }.isSuccess
        if (!started) {
            Store.log("microphone foreground service refused by the system")
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("누르고 말하기")
            .setContentText("키보드가 뜨면 작은 마이크 버튼이 떠요")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(open)
            .build()
    }

    companion object {
        const val CHANNEL = "voice_ready"
        const val NOTIFICATION_ID = 4101

        @Volatile
        var running = false
            private set

        /** Called from a visible activity (MainActivity). Never throws. */
        fun start(context: Context) {
            if (running) return
            val intent = Intent(context, VoiceForegroundService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            }.onFailure { Store.log("could not request foreground service: $it") }
        }

        /**
         * Called from the accessibility service (background). On Android 14/15 this is refused unless the
         * caller is exempt; returns false then so the caller can fall back to [MicProxyActivity].
         */
        fun tryStartFromBackground(context: Context): Boolean {
            if (running) return true
            val intent = Intent(context, VoiceForegroundService::class.java)
            return runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
                true
            }.getOrDefault(false)
        }
    }
}
