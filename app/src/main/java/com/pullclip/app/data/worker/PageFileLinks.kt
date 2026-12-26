package com.pullclip.app.data.worker

import com.pullclip.app.data.extract.YtDlpExtractor
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.ExtractFailure
import javax.inject.Inject

/** A file link and the request headers its site wants (user agent, cookies…). */
data class FileLink(val url: String, val headers: Map<String, String>)

/**
 * For downloads whose file was found behind a page link (a TikTok post…): such file links
 * expire and often need the headers found with them.
 */
interface PageFileLinks {
    /** The headers found with [url], if this app process found it. */
    fun headersFor(url: String): Map<String, String>?

    /**
     * Finds file [index] of [pageUrl] again.
     * @throws DownloadError.Unreachable or DownloadError.ExtractFailed
     */
    suspend fun findAgain(pageUrl: String, index: Int): FileLink
}

class ExtractorPageFileLinks @Inject constructor(private val extractor: YtDlpExtractor) : PageFileLinks {
    override fun headersFor(url: String) = extractor.headersFor(url)

    override suspend fun findAgain(pageUrl: String, index: Int): FileLink =
        extractor.resolve(pageUrl).getOrNull(index)?.let { FileLink(it.url, it.headers) }
            ?: throw DownloadError.ExtractFailed(ExtractFailure.UNAVAILABLE, "file $index is no longer there")
}
