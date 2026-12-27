package com.pullclip.app.data.extract

import android.content.Context
import android.util.Log
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadOptions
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
 * Runs yt-dlp on the phone (Python and yt-dlp come with the app; see youtubedl-android)
 * to find the file behind a link to TikTok, Instagram, YouTube and many other sites. When that is
 * one plain file, [com.pullclip.app.data.worker.DownloadWorker] downloads it like any other link,
 * resumable. When picture and sound must be joined, or the sound taken out of a video, yt-dlp
 * downloads it itself with [download].
 */
@Singleton
class YtDlpExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val joiner: MediaJoiner,
    private val mp3: Mp3Converter,
) : MediaExtractor {

    private val ytDlp get() = YoutubeDL.getInstance()
    private val initLock = Mutex()
    @Volatile private var ready = false

    /** Headers the site wants for each found file link; kept in memory while the app runs. */
    private val headersByUrl = object : LinkedHashMap<String, Map<String, String>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>) = size > MAX_REMEMBERED
    }

    /** Every file [link] holds, in order, chosen as [options] say. See [YtDlpOutput.parse]. */
    suspend fun resolve(link: String, options: DownloadOptions = DownloadOptions()): List<ResolvedMedia> {
        val request = YoutubeDLRequest(link).apply {
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--no-playlist") // a video link inside a playlist means the video
            addOption("--playlist-items", "1:$MAX_FILES") // a carousel, or a playlist link
            addFormat(options)
            // Instagram reports a photo as "no video"; with this it lists the photo instead.
            if (Platform.of(link) == Platform.INSTAGRAM) addOption("--ignore-no-formats-error")
            addCommonOptions()
        }
        val files = YtDlpOutput.parse(run(request), link, System.currentTimeMillis(), options = options)
        synchronized(headersByUrl) { files.filter { it.extractorItem == null }.forEach { headersByUrl[it.url] = it.headers } }
        return files
    }

    /**
     * Downloads item [item] (from 1) of [pageUrl] into [folder], joining picture and sound into
     * MP4, or with [DownloadOptions.audioOnly] keeping only the sound as M4A. Parts already in
     * [folder] are continued, so a paused download picks up where it stopped.
     * [onProgress] gets the bytes so far (null while unknown), from yt-dlp's thread.
     * @return the finished file in [folder].
     * @throws DownloadError, or IOException when the storage is full
     */
    suspend fun download(pageUrl: String, item: Int, options: DownloadOptions, folder: File, onProgress: (Long?) -> Unit): File {
        withContext(Dispatchers.IO) { folder.mkdirs() }
        val request = YoutubeDLRequest(pageUrl).apply {
            addOption("--no-playlist")
            addOption("--playlist-items", item)
            addFormat(options)
            addOption("-o", File(folder, "$OUTPUT_NAME.%(ext)s").absolutePath)
            addOption("--no-mtime")
            addOption("--no-warnings")
            addOption("--newline")
            addCommonOptions()
        }
        val progress = YtDlpProgress()
        run(request) { percent, _, line -> onProgress(progress.onLine(percent, line)) }
        return withContext(Dispatchers.IO) {
            // Without ffmpeg yt-dlp leaves picture and sound as parts ("media.f137.mp4", "media.f140.m4a").
            val parts = folder.listFiles()
                ?.filter { it.isFile && it.name.startsWith("$OUTPUT_NAME.") && it.extension !in UNFINISHED }
                ?.sortedBy { it.name }
                .orEmpty()
            if (parts.isEmpty()) throw DownloadError.ExtractFailed(ExtractFailure.OTHER, "yt-dlp left no file")
            if (options.audioOnly && options.mp3) return@withContext toMp3(parts, folder)
            val single = parts.singleOrNull()
            if (single != null && !joiner.needsJoining(single, options.audioOnly)) {
                single
            } else {
                // Named apart from the parts, so a retry after a crash joins them again.
                val joined = File(folder, "$JOINED_NAME.${if (options.audioOnly) "m4a" else "mp4"}")
                joiner.join(parts, joined, options.audioOnly).also { parts.forEach(File::delete) }
            }
        }
    }

    /** The sound of what yt-dlp left, as MP3; the parts are deleted once it is written. */
    private suspend fun toMp3(parts: List<File>, folder: File): File {
        parts.singleOrNull()?.takeIf { it.extension.equals("mp3", ignoreCase = true) }?.let { return it }
        val source = parts.firstOrNull { joiner.hasSound(it) }
            ?: throw DownloadError.ExtractFailed(ExtractFailure.NO_FILE, "no sound to convert")
        return mp3.convert(source, File(folder, "$JOINED_NAME.mp3")).also { parts.forEach(File::delete) }
    }

    private fun YoutubeDLRequest.addFormat(options: DownloadOptions) {
        when {
            options.audioOnly && options.mp3 -> addOption("-f", FORMAT_MP3)
            options.audioOnly -> addOption("-f", FORMAT_AUDIO)
            options.highQuality -> {
                addOption("-f", FORMAT_HIGH)
                addOption("-S", SORT_HIGH)
            }
            else -> addOption("-f", FORMAT)
        }
    }

    private fun YoutubeDLRequest.addCommonOptions() {
        addOption("--plugin-dirs", File(context.filesDir, PLUGIN_ROOT).absolutePath)
        addOption("--socket-timeout", 20)
        addOption("--cache-dir", File(context.cacheDir, "yt-dlp").absolutePath)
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
    private suspend fun run(request: YoutubeDLRequest, onProgress: ((Float, Long, String) -> Unit)? = null): String {
        ensureReady()
        val processId = UUID.randomUUID().toString()
        return coroutineScope {
            val work = async(Dispatchers.IO) { ytDlp.execute(request, processId, onProgress).out }
            try {
                work.await()
            } catch (e: CancellationException) {
                ytDlp.destroyProcessById(processId)
                throw e
            } catch (e: YoutubeDLException) {
                val message = e.message.orEmpty()
                if (message.contains("No space left", ignoreCase = true)) throw IOException("No space left on device")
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
        /** Files kept from one link: the most a TikTok photo post holds (Instagram carousels hold 20). */
        private const val MAX_FILES = 35
        private const val MAX_REMEMBERED = 200
        private const val PLUGIN_ROOT = "ytdlp-plugins"
        private const val PLUGIN_FILE = "pullclip/yt_dlp_plugins/extractor/pullclip_tiktok.py"
        private const val OUTPUT_NAME = "media"
        private const val JOINED_NAME = "joined"
        private val UNFINISHED = setOf("part", "ytdl", "temp")

        /**
         * Standard quality: one file holding both picture and sound, served over plain HTTP(S)
         * so PullClip's own downloader fetches, pauses and resumes it; MP4 first because every
         * phone plays it. Last, "photo": the format id the plugin gives TikTok photos.
         */
        const val FORMAT = "b[protocol^=http][protocol!*=dash][ext=mp4]/b[protocol^=http][protocol!*=dash]/b/photo"

        /**
         * High quality: a ready-made file when it is at least 720p (TikTok, Instagram), otherwise
         * the best H.264 picture and AAC sound, joined by [MediaJoiner] (YouTube), otherwise as
         * standard. [SORT_HIGH] caps it at 1080p (counted on the short side, so portrait videos
         * too). Every phone plays H.264 and AAC, and MP4 holds them without converting.
         */
        const val FORMAT_HIGH = "b[height>=720][protocol^=http][protocol!*=dash][ext=mp4]/bv[vcodec^=avc]+ba[acodec^=mp4a]/$FORMAT"
        const val SORT_HIGH = "res:1080,vcodec:h264,acodec:aac"

        /**
         * Sound only: an M4A file PullClip can fetch itself first; else AAC sound yt-dlp fetches;
         * else the video, whose sound [MediaJoiner] takes out.
         */
        const val FORMAT_AUDIO = "ba[ext=m4a][protocol^=http][protocol!*=dash]/ba[acodec^=mp4a]/ba[protocol^=http][protocol!*=dash]/ba/b"

        /** MP3: one the site has (TikTok), fetched by PullClip itself; else as [FORMAT_AUDIO], then converted. */
        const val FORMAT_MP3 = "ba[acodec=mp3][protocol^=http][protocol!*=dash]/$FORMAT_AUDIO"
    }
}
