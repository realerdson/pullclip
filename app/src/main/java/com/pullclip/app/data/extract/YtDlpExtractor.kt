package com.pullclip.app.data.extract

import android.content.Context
import android.util.Log
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.ExtractFailure
import com.pullclip.app.domain.model.Platform
import com.pullclip.app.domain.model.ResolvedMedia
import com.pullclip.app.domain.repository.MediaExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs yt-dlp on the phone (Python and yt-dlp come with the app; see youtubedl-android) to find
 * the file behind a link to TikTok, Instagram, YouTube and many other sites. yt-dlp only finds
 * the file: [com.pullclip.app.data.worker.DownloadWorker] downloads it like any other link.
 */
@Singleton
class YtDlpExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
) : MediaExtractor {

    private val ytDlp get() = YoutubeDL.getInstance()
    private val initLock = Mutex()
    @Volatile private var ready = false

    /** Headers the site wants for each found file link; kept in memory while the app runs. */
    private val headersByUrl = object : LinkedHashMap<String, Map<String, String>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>) = size > MAX_REMEMBERED
    }

    /** Every file [link] holds that can be downloaded with a plain HTTP request, in order. */
    suspend fun resolve(link: String): List<ResolvedMedia> {
        val request = YoutubeDLRequest(link).apply {
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--no-playlist") // a video link inside a playlist means the video
            addOption("--playlist-items", "1:$MAX_FILES") // a carousel, or a playlist link
            addOption("-f", FORMAT)
            addOption("--plugin-dirs", File(context.filesDir, PLUGIN_ROOT).absolutePath)
            // Instagram reports a photo as "no video"; with this it lists the photo instead.
            if (Platform.of(link) == Platform.INSTAGRAM) addOption("--ignore-no-formats-error")
            addOption("--socket-timeout", 20)
            addOption("--cache-dir", File(context.cacheDir, "yt-dlp").absolutePath)
        }
        val files = YtDlpOutput.parse(run(request), link, System.currentTimeMillis())
        synchronized(headersByUrl) { files.forEach { headersByUrl[it.url] = it.headers } }
        return files
    }

    /** The headers found with [url] by [resolve], unless the app has restarted since. */
    fun headersFor(url: String): Map<String, String>? = synchronized(headersByUrl) { headersByUrl[url] }

    /** Asks yt-dlp itself: the library only knows the version after an in-app update. */
    override suspend fun version(): String? = try {
        run(YoutubeDLRequest(emptyList<String>()).apply { addOption("--version") }).trim().lines().lastOrNull()?.takeIf { it.isNotBlank() }
    } catch (e: DownloadError) {
        null
    }

    override suspend fun update(): MediaExtractor.UpdateResult {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val status = try {
                ytDlp.updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            } catch (e: YoutubeDLException) {
                // Android drops the stack trace when it holds an UnknownHostException, so name the causes.
                Log.w(TAG, "yt-dlp update failed: " + generateSequence<Throwable>(e) { it.cause }.joinToString(" <- ") { it.javaClass.simpleName }, e)
                throw DownloadError.Unreachable("update failed")
            }
            status
        }.let { status ->
            MediaExtractor.UpdateResult(version = version().orEmpty(), changed = status == YoutubeDL.UpdateStatus.DONE)
        }
    }

    /** Unpacks Python and yt-dlp on first use: a few seconds, once per install or update. */
    suspend fun ensureReady() {
        if (ready) return
        initLock.withLock {
            if (ready) return
            withContext(Dispatchers.IO) {
                try {
                    ytDlp.init(context)
                    installPlugin()
                } catch (e: YoutubeDLException) {
                    Log.e(TAG, "yt-dlp couldn't start", e)
                    throw DownloadError.ExtractFailed(ExtractFailure.OTHER, "yt-dlp couldn't start")
                }
            }
            ready = true
        }
    }

    /**
     * Copies PullClip's yt-dlp plugin (TikTok photo posts) out of the APK, where Python can load
     * it. Done at every start, so an app update brings its new version.
     */
    private fun installPlugin() {
        // yt-dlp refuses to run if the folder given with --plugin-dirs doesn't exist.
        File(context.filesDir, PLUGIN_ROOT).mkdirs()
        try {
            val target = File(context.filesDir, "$PLUGIN_ROOT/$PLUGIN_FILE")
            target.parentFile?.mkdirs()
            context.assets.open("$PLUGIN_ROOT/$PLUGIN_FILE").use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (e: IOException) {
            // Videos still work without it; only TikTok photo posts don't.
            Log.w(TAG, "Couldn't install the yt-dlp plugin", e)
        }
    }

    /** yt-dlp's output; the process is killed if the caller is cancelled. */
    private suspend fun run(request: YoutubeDLRequest): String {
        ensureReady()
        val processId = UUID.randomUUID().toString()
        return coroutineScope {
            val work = async(Dispatchers.IO) { ytDlp.execute(request, processId).out }
            try {
                work.await()
            } catch (e: CancellationException) {
                ytDlp.destroyProcessById(processId)
                throw e
            } catch (e: YoutubeDLException) {
                val message = e.message.orEmpty()
                val reason = YtDlpOutput.classify(message)
                // Only the category: the message can hold parts of the link, which came from the clipboard.
                Log.i(TAG, "yt-dlp found nothing: ${reason ?: "network"}")
                throw if (reason == null) {
                    DownloadError.Unreachable("network error while finding the file")
                } else {
                    DownloadError.ExtractFailed(reason, message.lines().lastOrNull { it.startsWith("ERROR") } ?: "exit")
                }
            } catch (e: YoutubeDL.CanceledException) {
                throw CancellationException("yt-dlp stopped")
            }
        }
    }

    companion object {
        private const val TAG = "YtDlpExtractor"
        private const val MAX_FILES = 30
        private const val MAX_REMEMBERED = 200
        private const val PLUGIN_ROOT = "ytdlp-plugins"
        private const val PLUGIN_FILE = "pullclip/yt_dlp_plugins/extractor/pullclip_tiktok.py"

        /**
         * One file holding both picture and sound, served over plain HTTP(S) so it can be
         * downloaded, paused and resumed like any link; MP4 first because every phone plays it.
         * (Sites that keep picture and sound apart, like YouTube above 360p, need merging, which
         * PullClip doesn't do.) Last, "photo": the format id the plugin gives TikTok photos.
         */
        const val FORMAT = "b[protocol^=http][protocol!*=dash][ext=mp4]/b[protocol^=http][protocol!*=dash]/b/photo"
    }
}
