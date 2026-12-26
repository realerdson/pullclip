package com.pullclip.app.data.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pullclip.app.R
import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.repository.AppUpdates
import com.pullclip.app.domain.usecase.CheckAppUpdateUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Once a week, asks whether a newer PullClip is published and, once per new version, posts a
 * notification that opens its download in the browser. Installing stays the user's choice.
 * Scheduled only when the build says where releases are published.
 */
@HiltWorker
class AppUpdateWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val checkAppUpdate: CheckAppUpdateUseCase,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val release = try {
            checkAppUpdate()
        } catch (e: DownloadError) {
            return Result.success() // try again next week
        } ?: return Result.success()
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_NOTIFIED, null) == release.version) return Result.success()
        if (notify(applicationContext, release)) prefs.edit { putString(KEY_NOTIFIED, release.version) }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "check-app-update"
        private const val CHANNEL_ID = "app_updates"
        private const val NOTIFICATION_ID = 200_000
        private const val PREFS = "app_updates"
        private const val KEY_NOTIFIED = "notified_version"

        fun schedule(context: Context, workManager: WorkManager, updates: AppUpdates) {
            if (!updates.isEnabled) {
                workManager.cancelUniqueWork(UNIQUE_NAME)
                return
            }
            val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.notification_channel_updates), NotificationManager.IMPORTANCE_DEFAULT)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            workManager.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** False when notifications aren't allowed. */
        private fun notify(context: Context, release: AppRelease): Boolean {
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
            // The browser opens the APK (or the release page); Android installs it from there.
            val view = Intent(Intent.ACTION_VIEW, (release.downloadUrl ?: release.pageUrl).toUri())
            val open = PendingIntent.getActivity(context, 0, view, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(context.getString(R.string.update_notification_title, release.version))
                .setContentText(context.getString(R.string.update_notification_text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            return true
        }
    }
}
