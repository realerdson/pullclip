package com.pullclip.app.data.worker

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.pullclip.app.di.ApplicationScope
import com.pullclip.app.domain.repository.DownloadRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The progress notification's Pause action. Goes through the same [DownloadRepository.pause]
 * as the in-app button, so the worker sees PAUSED and keeps the partial file.
 */
@AndroidEntryPoint
class PauseDownloadReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: DownloadRepository
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
        if (id < 0) return
        val pending = goAsync()
        appScope.launch {
            try {
                repository.pause(id)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't pause download $id", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "PauseDownloadReceiver"
        private const val EXTRA_DOWNLOAD_ID = "download_id"

        fun pendingIntent(context: Context, downloadId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            downloadId.toInt(), // one per download, so two notifications don't share an intent
            Intent(context, PauseDownloadReceiver::class.java).putExtra(EXTRA_DOWNLOAD_ID, downloadId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
