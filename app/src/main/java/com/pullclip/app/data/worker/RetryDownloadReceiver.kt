package com.pullclip.app.data.worker

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.pullclip.app.di.ApplicationScope
import com.pullclip.app.domain.repository.DownloadRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The failure notification's Retry action: tries the downloads again (all those of a post that
 * can be), as the in-app Retry does, and takes the notification away.
 */
@AndroidEntryPoint
class RetryDownloadReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: DownloadRepository
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val ids = intent.getLongArrayExtra(EXTRA_DOWNLOAD_IDS) ?: return
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
        val pending = goAsync()
        appScope.launch {
            try {
                ids.forEach { repository.retry(it) }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't retry ${ids.size} download(s)", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "RetryDownloadReceiver"
        private const val EXTRA_DOWNLOAD_IDS = "download_ids"
        private const val EXTRA_NOTIFICATION_ID = "notification_id"

        fun pendingIntent(context: Context, notificationId: Int, downloadIds: List<Long>): PendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId, // one per notification, so two don't share an intent
            Intent(context, RetryDownloadReceiver::class.java)
                .putExtra(EXTRA_DOWNLOAD_IDS, downloadIds.toLongArray())
                .putExtra(EXTRA_NOTIFICATION_ID, notificationId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
