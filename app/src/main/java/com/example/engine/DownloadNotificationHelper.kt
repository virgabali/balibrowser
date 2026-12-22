package com.example.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.model.DownloadSpeedInfo
import com.example.model.formatBytes
import com.example.model.formatDurationSeconds
import com.example.util.PermissionHelper

object DownloadManagerHolder {
    @Volatile
    var instance: MultiThreadDownloadManager? = null
}

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val downloadId = intent.getLongExtra(DownloadNotificationHelper.EXTRA_DOWNLOAD_ID, -1L)
        if (downloadId <= 0L) return
        val dm = DownloadManagerHolder.instance ?: return
        when (intent.action) {
            DownloadNotificationHelper.ACTION_PAUSE -> dm.pause(downloadId)
            DownloadNotificationHelper.ACTION_RESUME -> dm.startOrResume(downloadId)
            DownloadNotificationHelper.ACTION_CANCEL -> dm.delete(downloadId, deleteFile = true)
        }
    }
}

class DownloadNotificationHelper(context: Context) {
    private val appContext = context.applicationContext
    private val nm = NotificationManagerCompat.from(appContext)

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sysNm = appContext.getSystemService(NotificationManager::class.java) ?: return
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS,
                "Proses Download Manager",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan progres, kecepatan, dan kontrol jeda/lanjut unduhan."
                setShowBadge(false)
            }
            val statusChannel = NotificationChannel(
                CHANNEL_STATUS,
                "Status Selesai / Gagal Unduhan",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Memberi tahu saat unduhan selesai atau gagal."
            }
            sysNm.createNotificationChannel(progressChannel)
            sysNm.createNotificationChannel(statusChannel)
        }
    }

    private fun canPost(): Boolean = PermissionHelper.hasNotificationAccess(appContext)

    private fun notificationId(downloadId: Long): Int = BASE_NOTIFICATION_ID + (downloadId % 10000).toInt()

    private fun openAppIntent(downloadId: Long): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            notificationId(downloadId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(action: String, downloadId: Long, reqOffset: Int): PendingIntent {
        val intent = Intent(appContext, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            notificationId(downloadId) + reqOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showProgress(
        downloadId: Long,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long,
        threadCount: Int,
        speedInfo: DownloadSpeedInfo?
    ) {
        if (!canPost()) return
        val hasTotal = totalBytes > 0L
        val percent = if (hasTotal) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val contentText = buildString {
            if (hasTotal) {
                append("$percent% • ${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}")
            } else {
                append(formatBytes(downloadedBytes))
            }
            append(" • ${speedInfo?.activeThreads ?: threadCount} thread")
            if (speedInfo != null && speedInfo.bytesPerSecond > 0L) {
                append(" • ${formatBytes(speedInfo.bytesPerSecond)}/s")
                if (speedInfo.etaSeconds >= 0L) {
                    append(" • ETA ${formatDurationSeconds(speedInfo.etaSeconds)}")
                }
            }
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(fileName)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setContentIntent(openAppIntent(downloadId))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, !hasTotal)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Jeda",
                actionIntent(ACTION_PAUSE, downloadId, 10001)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Batal",
                actionIntent(ACTION_CANCEL, downloadId, 10002)
            )

        runCatching { nm.notify(notificationId(downloadId), builder.build()) }
    }

    fun showPaused(
        downloadId: Long,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!canPost()) return
        val hasTotal = totalBytes > 0L
        val percent = if (hasTotal) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val text = if (hasTotal) {
            "Dijeda • $percent% (${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)})"
        } else {
            "Dijeda • ${formatBytes(downloadedBytes)}"
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle(fileName)
            .setContentText(text)
            .setContentIntent(openAppIntent(downloadId))
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, false)
            .addAction(
                android.R.drawable.ic_media_play,
                "Lanjutkan",
                actionIntent(ACTION_RESUME, downloadId, 10003)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Hapus",
                actionIntent(ACTION_CANCEL, downloadId, 10004)
            )

        runCatching { nm.notify(notificationId(downloadId), builder.build()) }
    }

    fun showMerging(downloadId: Long, fileName: String, threadCount: Int) {
        if (!canPost()) return
        val builder = NotificationCompat.Builder(appContext, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(fileName)
            .setContentText("Menggabungkan $threadCount bagian file...")
            .setContentIntent(openAppIntent(downloadId))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, 100, true)

        runCatching { nm.notify(notificationId(downloadId), builder.build()) }
    }

    fun showCompleted(downloadId: Long, fileName: String, sizeBytes: Long, pathLabel: String) {
        if (!canPost()) return
        val builder = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Unduhan selesai")
            .setContentText("$fileName (${formatBytes(sizeBytes)}) • $pathLabel")
            .setContentIntent(openAppIntent(downloadId))
            .setAutoCancel(true)
            .setOngoing(false)

        runCatching { nm.notify(notificationId(downloadId), builder.build()) }
    }

    fun showFailed(downloadId: Long, fileName: String, reason: String) {
        if (!canPost()) return
        val builder = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Unduhan gagal: $fileName")
            .setContentText(reason)
            .setContentIntent(openAppIntent(downloadId))
            .setAutoCancel(true)
            .setOngoing(false)
            .addAction(
                android.R.drawable.ic_media_play,
                "Coba Lagi",
                actionIntent(ACTION_RESUME, downloadId, 10005)
            )

        runCatching { nm.notify(notificationId(downloadId), builder.build()) }
    }

    fun cancel(downloadId: Long) {
        runCatching { nm.cancel(notificationId(downloadId)) }
    }

    companion object {
        const val CHANNEL_PROGRESS = "yarubrowse_downloads_progress"
        const val CHANNEL_STATUS = "yarubrowse_downloads_status"
        const val BASE_NOTIFICATION_ID = 7100
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"

        const val ACTION_PAUSE = "com.example.engine.DOWNLOAD_PAUSE"
        const val ACTION_RESUME = "com.example.engine.DOWNLOAD_RESUME"
        const val ACTION_CANCEL = "com.example.engine.DOWNLOAD_CANCEL"
    }
}
