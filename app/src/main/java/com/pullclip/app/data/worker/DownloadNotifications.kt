package com.pullclip.app.data.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pullclip.app.R

object DownloadNotifications {
    const val CHANNEL_ID = "downloads"
    private const val RESULT_ID_OFFSET = 100_000

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_downloads),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun progress(
        context: Context,
        title: String,
        percent: Int?,
        pauseIntent: PendingIntent,
        cancelIntent: PendingIntent,
    ): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(percent?.let { context.getString(R.string.percent, it) } ?: context.getString(R.string.downloading))
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, context.getString(R.string.pause), pauseIntent)
            .addAction(0, context.getString(R.string.cancel), cancelIntent)
            .build()

    fun showResult(context: Context, downloadId: Long, title: String, success: Boolean) =
        notifyResult(context, downloadId, title, context.getString(if (success) R.string.download_complete else R.string.download_failed), success)

    /** One notice for all the files of a post, once none is left to download: [saved] of [count]. */
    fun showPostResult(context: Context, batchId: Long, title: String, saved: Int, count: Int, allImages: Boolean) {
        val text = when {
            saved == count -> context.resources.getQuantityString(
                if (allImages) R.plurals.post_photos_saved else R.plurals.post_files_saved, count, count,
            )
            else -> context.getString(R.string.post_some_saved, saved, count)
        }
        // Its id is the post's first file's: one notice per post, never shown twice.
        notifyResult(context, batchId, title, text, success = saved > 0)
    }

    private fun notifyResult(context: Context, id: Long, title: String, text: String, success: Boolean) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(RESULT_ID_OFFSET + id.toInt(), notification)
    }

    private fun openAppIntent(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
