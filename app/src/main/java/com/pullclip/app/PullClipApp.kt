package com.pullclip.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import com.pullclip.app.data.extract.YtDlpExtractor
import com.pullclip.app.data.worker.DownloadNotifications
import com.pullclip.app.di.ApplicationScope
import com.pullclip.app.data.worker.KeepPartialFilesWorker
import com.pullclip.app.data.worker.UpdateExtractorWorker
import com.pullclip.app.data.worker.AppUpdateWorker
import com.pullclip.app.domain.repository.AppUpdates
import com.pullclip.app.domain.repository.ArtworkRepository
import com.pullclip.app.presentation.util.TrackArtFetcher
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PullClipApp : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var extractor: YtDlpExtractor
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    @Inject lateinit var appUpdates: AppUpdates
    @Inject lateinit var artwork: ArtworkRepository

    /** On-demand WorkManager init (the default initializer is removed in the manifest) so workers get Hilt. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        DownloadNotifications.createChannel(this)
        KeepPartialFilesWorker.schedule(WorkManager.getInstance(this))
        UpdateExtractorWorker.schedule(WorkManager.getInstance(this))
        AppUpdateWorker.schedule(this, WorkManager.getInstance(this), appUpdates)
        // Unpack yt-dlp now, off the main thread, so the first link doesn't wait for it.
        appScope.launch { runCatching { extractor.ensureReady() } }
    }

    /** Coil with video-frame thumbnails for downloaded clips, and covers for songs. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(VideoFrameDecoder.Factory())
                add(TrackArtFetcher.Factory(artwork))
                add(TrackArtFetcher.Key())
            }
            .crossfade(true)
            .build()
}
