package com.pullclip.app.data.api

import com.pullclip.app.data.api.ResumeDecision.Append
import com.pullclip.app.data.api.ResumeDecision.Complete
import com.pullclip.app.data.api.ResumeDecision.HttpError
import com.pullclip.app.data.api.ResumeDecision.Restart
import com.pullclip.app.data.api.ResumeDecision.RetryWithoutRange

/** What to do with the answer to a (possibly ranged) download request. */
sealed interface ResumeDecision {
    /** 206 for the bytes we asked for: append the body to the partial file. */
    data class Append(val offset: Long, val total: Long) : ResumeDecision

    /** 200: the body is the whole file, so write it from byte 0. */
    data class Restart(val total: Long) : ResumeDecision

    /** 416 and the partial file already holds every byte. */
    data object Complete : ResumeDecision

    /** The server's range doesn't line up with ours (or the file changed): ask again without a range. */
    data object RetryWithoutRange : ResumeDecision

    data class HttpError(val code: Int) : ResumeDecision {
        /** Worth another attempt later: timeouts, rate limits and server-side failures. */
        val isTransient get() = code == 408 || code == 429 || code in 500..599
    }
}

/** Pure HTTP range logic for resuming downloads. Unit-tested without Android. */
object RangeResume {
    data class ContentRange(val start: Long, val end: Long, val total: Long?)

    /** `Range` header for the bytes after [offset], or null to ask for the whole file. */
    fun rangeHeader(offset: Long): String? = if (offset > 0) "bytes=$offset-" else null

    /** Parses `bytes 100-199/1000`, `bytes 100-199/*` and the 416 form `bytes */1000` (start = -1). */
    fun parseContentRange(header: String?): ContentRange? {
        val spec = header?.trim()?.takeIf { it.startsWith("bytes", ignoreCase = true) }
            ?.substring(5)?.trim() ?: return null
        val range = spec.substringBefore('/').trim()
        val total = spec.substringAfter('/', "").trim().let { if (it == "*") null else it.toLongOrNull() }
        if (range == "*") return total?.let { ContentRange(-1, -1, it) }
        val start = range.substringBefore('-').trim().toLongOrNull() ?: return null
        val end = range.substringAfter('-', "").trim().toLongOrNull() ?: return null
        return if (start <= end) ContentRange(start, end, total) else null
    }

    /**
     * A validator for `If-Range`: a strong ETag, else Last-Modified. Weak ETags (`W/"…"`) are not
     * allowed in If-Range, so they don't count.
     */
    fun validator(etag: String?, lastModified: String?): String? =
        etag?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("W/") }
            ?: lastModified?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * @param requestedOffset the byte we asked to start from (0 = no Range header sent)
     * @param contentLength the body length, or -1 when unknown
     * @param knownTotal the full size we recorded earlier, or -1
     * @param hasValidator whether an If-Range validator went with the request; without one, a
     *   changed total size is the only sign that the file on the server is different.
     */
    fun decide(
        code: Int,
        requestedOffset: Long,
        contentRange: String?,
        contentLength: Long,
        knownTotal: Long,
        hasValidator: Boolean,
    ): ResumeDecision {
        val range = parseContentRange(contentRange)
        return when (code) {
            200 -> Restart(total = contentLength.takeIf { it > 0 } ?: knownTotal)
            206 -> {
                if (range == null || range.start != requestedOffset) return RetryWithoutRange
                val total = range.total ?: if (contentLength > 0) range.start + contentLength else -1
                when {
                    requestedOffset == 0L -> Restart(total = total.takeIf { it > 0 } ?: knownTotal)
                    !hasValidator && knownTotal > 0 && total > 0 && total != knownTotal -> RetryWithoutRange
                    else -> Append(offset = requestedOffset, total = total)
                }
            }
            416 -> if (requestedOffset > 0 && range?.total == requestedOffset) Complete else RetryWithoutRange
            else -> HttpError(code)
        }
    }
}
