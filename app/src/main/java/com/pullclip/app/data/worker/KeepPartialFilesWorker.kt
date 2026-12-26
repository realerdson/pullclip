package com.pullclip.app.data.worker

import android.content.Context
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pullclip.app.data.db.DownloadDao
import com.pullclip.app.data.storage.MediaStorage
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Once a day, renews the expiry of every partial file an unfinished download keeps, so a
 * download paused for weeks can still resume instead of starting over. Partial files that the
 * system or the user already removed are forgotten: that download will start from the beginning.
 */
@HiltWorker
class KeepPartialFilesWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadDao,
    private val storage: MediaStorage,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        for (row in dao.getWithPartialFiles()) {
            val uri = row.contentUri?.toUri() ?: continue
            if (!storage.renewPending(uri)) dao.setContentUri(row.id, null)
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "keep-partial-files"

        fun schedule(workManager: WorkManager) {
            val request = PeriodicWorkRequestBuilder<KeepPartialFilesWorker>(1, TimeUnit.DAYS).build()
            workManager.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
