package com.pullclip.app.data.worker

import com.pullclip.app.data.extract.YtDlpExtractor
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.ExtractFailure
import java.io.File
import javax.inject.Inject

/**
 * A file link and the request headers its site wants (user agent, cookies…). With
 * [extractorItem] set there is no single file: yt-dlp must download that item itself.
 */
data class FileLink(val url: String, val headers: Map<String, String>, val extractorItem: Int? = null)

/**
 * What [DownloadWorker] needs from the extractor (yt-dlp) for downloads found behind a page link
 * (a TikTok post…): such file links expire and often need the headers found with them, and some
 * files only yt-dlp can download (picture and sound to join, sound to take out of a video).
 */
interface PageFileLinks {
    /** The headers found with [url], if this app process found it. */
    fun headersFor(url: String): Map<String, String>?

    /**
     * Finds file [index] of [pageUrl] again, with the [options] it was first found with.
     * @throws DownloadError.Unreachable or DownloadError.ExtractFailed
     */
    suspend fun findAgain(pageUrl: String, index: Int, options: DownloadOptions): FileLink

    /**
     * Has yt-dlp download item [item] of [pageUrl] into [folder], continuing parts already there.
     * [onProgress] gets the bytes so far (null while unknown), possibly from another thread.
     * @return the finished file.
     * @throws DownloadError, or java.io.IOException when the storage is full
     */
    suspend fun download(pageUrl: String, item: Int, options: DownloadOptions, folder: File, onProgress: (Long?) -> Unit): File
}

class ExtractorPageFileLinks @Inject constructor(private val extractor: YtDlpExtractor) : PageFileLinks {
    override fun headersFor(url: String) = extractor.headersFor(url)

    override suspend fun findAgain(pageUrl: String, index: Int, options: DownloadOptions): FileLink =
        extractor.resolve(pageUrl, options).getOrNull(index)?.let { FileLink(it.url, it.headers, it.extractorItem) }
            ?: throw DownloadError.ExtractFailed(ExtractFailure.UNAVAILABLE, "file $index is no longer there")

    override suspend fun download(pageUrl: String, item: Int, options: DownloadOptions, folder: File, onProgress: (Long?) -> Unit): File =
        extractor.download(pageUrl, item, options, folder, onProgress)
}
