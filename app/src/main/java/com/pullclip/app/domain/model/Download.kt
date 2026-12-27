package com.pullclip.app.domain.model

import com.pullclip.app.domain.util.LinkParser

/** A download as the rest of the app sees it. Pure Kotlin: no Room, no Uri, no Context. */
data class Download(
    val id: Long,
    val sourceUrl: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val kind: MediaKind,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: DownloadStatus,
    /** Where the finished file lives (a content:// URI string), once known. */
    val contentUri: String?,
    val durationMs: Long?,
    /** Why it is waiting or failed, if known. */
    val note: DownloadNote?,
    val createdAt: Long,
    /** The page link the user shared (TikTok, Instagram...) when the file was found behind it. */
    val originUrl: String? = null,
    /** Set on the files of one link that gave several (a photo post): see [DownloadPost]. */
    val batchId: Long? = null,
    /** That post's title. */
    val postTitle: String? = null,
) {
    /** The link to show and credit: the shared page, or the file link itself. */
    val pageUrl: String get() = originUrl ?: sourceUrl

    /** "TikTok", "Instagram"... or the site's host name. */
    val sourceName: String get() = Platform.of(pageUrl)?.displayName ?: LinkParser.host(pageUrl)

    val sizeKnown: Boolean get() = totalBytes > 0

    /** "MP4", "M4A", "MP3", "JPG"…: the file's type, from its name, else from its MIME type. */
    val fileType: String
        get() {
            val ext = fileName.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= 5 && it.all(Char::isLetterOrDigit) }
                ?: mimeType.substringAfter('/', "").substringBefore(';').let { sub ->
                    when (sub) {
                        "mpeg" -> if (kind == MediaKind.AUDIO) "mp3" else "mpg"
                        "mp4" -> if (kind == MediaKind.AUDIO) "m4a" else "mp4"
                        else -> sub.takeIf { it.isNotBlank() && it.length <= 5 } ?: "file"
                    }
                }
            return when (val type = ext.lowercase()) {
                "jpeg" -> "JPG"
                else -> type.uppercase()
            }
        }

    /** 0f..1f, or null when the server did not tell us the size. */
    val progress: Float?
        get() = if (sizeKnown) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null

    val isActive: Boolean get() = status == DownloadStatus.QUEUED || status == DownloadStatus.RUNNING

    /** Started but not finished: active, or paused by the user with a partial file kept. */
    val isUnfinished: Boolean get() = isActive || status == DownloadStatus.PAUSED
}

/** PAUSED: stopped by the user, partial file kept; resuming continues from it. */
enum class DownloadStatus { QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

enum class MediaKind {
    VIDEO, AUDIO, IMAGE, OTHER;

    companion object {
        fun fromMimeType(mime: String?): MediaKind = when {
            mime == null -> OTHER
            mime.startsWith("video/") -> VIDEO
            mime.startsWith("audio/") -> AUDIO
            mime.startsWith("image/") -> IMAGE
            else -> OTHER
        }
    }
}
