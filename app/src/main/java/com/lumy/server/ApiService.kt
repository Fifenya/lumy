package com.lumy.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lumy.MainActivity
import com.lumy.R

/** Держит API-сервер живым, пока включён. Выключается кнопкой в приложении или в шторке. */
class ApiService : Service() {

    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Lumy API", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            LumyServer.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, notification("запуск…"))
        if (!LumyServer.start()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (wake == null) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lumy:api").also { it.acquire() }
        }
        val url = LumyServer.status.value.urls.lastOrNull() ?: ""
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(url))
        return START_STICKY
    }

    override fun onDestroy() {
        LumyServer.stop()
        wake?.takeIf { it.isHeld }?.release()
        wake = null
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ApiService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Lumy API работает")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_lumy_logo)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Стоп", stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "lumy_api"
        private const val NOTIF_ID = 4711
        private const val ACTION_STOP = "com.lumy.api.STOP"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ApiService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ApiService::class.java).setAction(ACTION_STOP))
        }
    }
}
