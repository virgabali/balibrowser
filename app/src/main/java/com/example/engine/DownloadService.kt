package com.example.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/** Menjaga proses tetap hidup selama ada unduhan. */
class DownloadService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("dl_service", "Unduhan berjalan", NotificationManager.IMPORTANCE_LOW)
            )
            Notification.Builder(this, "dl_service")
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        startForeground(
            7001,
            builder.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Sedang mengunduh").build()
        )
        if (wakeLock == null) {
            wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "balibrowse:download")
                .apply { acquire(6 * 60 * 60 * 1000L) }
        }
        return START_NOT_STICKY
    }

    // Android 15 membatasi layanan dataSync
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        fun update(context: Context, active: Boolean) {
            val intent = Intent(context, DownloadService::class.java)
            runCatching {
                if (!active) context.stopService(intent)
                else if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            }
        }
    }
}
