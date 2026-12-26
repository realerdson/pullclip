package com.pullclip.app.data.api

import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.ResolvedMedia
import okhttp3.Headers
import java.io.IOException
import javax.inject.Inject

/** Resolves links that point straight at a media file (the URL itself serves the bytes). */
class DirectLinkResolver @Inject constructor(private val api: MediaApi) {

    suspend fun resolve(url: String): ResolvedMedia {
        val (headers, finalUrl) = try {
            fetchHeaders(url)
        } catch (e: IOException) {
            throw DownloadError.Unreachable(e.message ?: "network error")
        }

        val now = System.currentTimeMillis()
        val nameHint = MediaHeaders.fileNameFromDisposition(headers["Content-Disposition"])
            ?: MediaHeaders.fileNameFromUrl(finalUrl)
        val mime = MediaHeaders.resolveMime(headers["Content-Type"], nameHint.orEmpty())
        if (MediaHeaders.isWebPage(mime)) throw DownloadError.NotMedia(mime)

        val fileName = MediaHeaders.buildFileName(nameHint, mime, now)
        return ResolvedMedia(
            url = finalUrl,
            fileName = fileName,
            title = MediaHeaders.titleFromFileName(fileName),
            mimeType = mime,
            kind = MediaKind.fromMimeType(mime),
            sizeBytes = MediaHeaders.totalSize(headers["Content-Range"], headers["Content-Length"]),
        )
    }

    /** Headers plus the URL after redirects. Tries HEAD, then a one-byte ranged GET. */
    private suspend fun fetchHeaders(url: String): Pair<Headers, String> {
        val head = api.head(url)
        if (head.isSuccessful) return head.raw().headers to head.raw().request.url.toString()

        val probe = api.probe(url)
        probe.body()?.close()
        probe.errorBody()?.close()
        if (!probe.isSuccessful) throw DownloadError.Http(probe.code())
        return probe.raw().headers to probe.raw().request.url.toString()
    }
}
