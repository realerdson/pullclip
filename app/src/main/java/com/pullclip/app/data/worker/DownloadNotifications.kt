package com.pullclip.app.data.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pullclip.app.R
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.presentation.util.asString
import com.pullclip.app.presentation.util.toUiText

object DownloadNotifications {
    const val CHANNEL_ID = "downloads"

    /** Failed downloads: their own channel, so they can make a sound while progress stays quiet. */
    const val PROBLEMS_CHANNEL_ID = "download_problems"
    private const val RESULT_ID_OFFSET = 100_000

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.notification_channel_downloads), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(
                PROBLEMS_CHANNEL_ID,
                context.getString(R.string.notification_channel_problems),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.notification_channel_problems_body) },
        )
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
            .setColor(ContextCompat.getColor(context, R.color.notification_accent))
            .setContentTitle(title)
            .setContentText(percent?.let { context.getString(R.string.percent, it) } ?: context.getString(R.string.downloading))
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, context.getString(R.string.pause), pauseIntent)
            .addAction(0, context.getString(R.string.cancel), cancelIntent)
            .build()

    fun showCompleted(context: Context, downloadId: Long, title: String) =
        notify(context, downloadId, completed(context, title, context.getString(R.string.download_complete)))

    /** Why it failed, in the words the app uses, with Retry when trying again can help. */
    fun showFailed(context: Context, downloadId: Long, title: String, note: DownloadNote) {
        val id = notificationId(downloadId)
        notify(context, downloadId, failed(context, id, title, note.toUiText().asString(context), note, listOf(downloadId).filter { note.canRetry }))
    }

    /**
     * One notice for all the files of a post, once none is left to download: [saved] of [count].
     * [failures] are the files that failed, with why; Retry tries those that can be.
     */
    fun showPostResult(
        context: Context,
        batchId: Long,
        title: String,
        saved: Int,
        count: Int,
        allImages: Boolean,
        failures: List<Pair<Long, DownloadNote?>>,
    ) {
        if (failures.isEmpty()) {
            if (saved == 0) return // all cancelled: nothing to tell
            val text = if (saved == count) {
                context.resources.getQuantityString(if (allImages) R.plurals.post_photos_saved else R.plurals.post_files_saved, count, count)
            } else {
                context.resources.getQuantityString(R.plurals.post_some_saved, saved, saved, count) // the rest were cancelled
            }
            notify(context, batchId, completed(context, title, text))
            return
        }
        // The first reason stands for the rest: a post's files usually fail for the same one.
        val note = failures.firstNotNullOfOrNull { it.second } ?: DownloadNote.Unexpected
        val summary = context.resources.getQuantityString(R.plurals.post_failed, failures.size, failures.size, count)
        val retryable = failures.filter { it.second?.canRetry != false }.map { it.first }
        val id = notificationId(batchId)
        notify(context, batchId, failed(context, id, title, "$summary\n${note.toUiText().asString(context)}", note, retryable, short = summary))
    }

    private fun completed(context: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify_done)
            .setColor(ContextCompat.getColor(context, R.color.notification_accent))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()

    /**
     * Header "PullClip · Download failed", the file or post as title, and the reason in full
     * when expanded ([short] when collapsed, if given). Retry for [retryIds], and a way to free
     * up space when that's the problem.
     */
    private fun failed(
        context: Context,
        notificationId: Int,
        title: String,
        reason: String,
        note: DownloadNote,
        retryIds: List<Long>,
        short: String = reason,
    ): Notification {
        val builder = NotificationCompat.Builder(context, PROBLEMS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify_problem)
            .setColor(ContextCompat.getColor(context, R.color.notification_problem))
            .setSubText(context.getString(R.string.download_failed))
            .setContentTitle(title)
            .setContentText(short)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
        if (retryIds.isNotEmpty()) {
            builder.addAction(0, context.getString(R.string.retry), RetryDownloadReceiver.pendingIntent(context, notificationId, retryIds))
        }
        if (note == DownloadNote.StorageFull) {
            builder.addAction(0, context.getString(R.string.notify_free_space), freeSpaceIntent(context))
        }
        return builder.build()
    }

    private fun notificationId(downloadId: Long) = RESULT_ID_OFFSET + downloadId.toInt()

    private fun notify(context: Context, downloadId: Long, notification: Notification) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        NotificationManagerCompat.from(context).notify(notificationId(downloadId), notification)
    }

    private fun openAppIntent(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** The phone's storage settings, where space can be freed. */
    private fun freeSpaceIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        1,
        Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )
}
