package com.pullclip.app.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.usecase.UpdateExtractorUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Keeps yt-dlp current without the user having to think about it. The copy bundled in the APK
 * ages fast: sites change, and an old yt-dlp then fails, sometimes with a misleading reason
 * (Instagram reels come back as "login required"). Runs soon after install, then once a week,
 * whenever the phone is online. The Update button in Settings still works for a fix right away.
 */
@HiltWorker
class UpdateExtractorWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val updateExtractor: UpdateExtractorUseCase,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        updateExtractor()
        Result.success()
    } catch (e: DownloadError) {
        // Usually a dropped connection: try again a few times, then wait for next week.
        if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "update-yt-dlp"
        private const val MAX_RETRIES = 3

        fun schedule(workManager: WorkManager) {
            val request = PeriodicWorkRequestBuilder<UpdateExtractorWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            workManager.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
