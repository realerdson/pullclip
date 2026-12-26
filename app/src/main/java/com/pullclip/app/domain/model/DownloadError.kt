package com.pullclip.app.domain.model

/**
 * Failures the UI knows how to explain. The messages are for logs only: the UI shows its own
 * localized text for each type (presentation/util/Messages.kt), using the fields below.
 */
sealed class DownloadError(message: String) : Exception(message) {
    class InvalidLink : DownloadError("Not a web link")
    /** The extractor couldn't find a file behind the link; [detail] is its own message (logs only). */
    class ExtractFailed(val reason: ExtractFailure, detail: String) : DownloadError("Extract failed ($reason): $detail")
    class NotMedia(val contentType: String) : DownloadError("Web page, not media ($contentType)")
    class Unreachable(detail: String) : DownloadError("Unreachable: $detail")
    class Http(val code: Int) : DownloadError("HTTP $code")
    class AlreadyDownloading(val downloadId: Long) : DownloadError("Already downloading ($downloadId)")
    class AlreadyDownloaded(val downloadId: Long) : DownloadError("Already downloaded ($downloadId)")
    class NotEnoughSpace(val neededBytes: Long, val availableBytes: Long) :
        DownloadError("Not enough space: need $neededBytes, free $availableBytes")
}
