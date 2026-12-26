package com.pullclip.app.data.api

import java.net.URI
import java.net.URLDecoder

/** Pure helpers that turn HTTP headers into file metadata. Unit-tested without Android. */
object MediaHeaders {
    private val extensionToMime = mapOf(
        "mp4" to "video/mp4", "m4v" to "video/mp4", "webm" to "video/webm", "mkv" to "video/x-matroska",
        "mov" to "video/quicktime", "3gp" to "video/3gpp", "ts" to "video/mp2t",
        "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg",
        "opus" to "audio/opus", "wav" to "audio/wav", "flac" to "audio/flac",
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp",
    )
    private val mimeToExtension = mapOf(
        "video/mp4" to "mp4", "video/webm" to "webm", "video/x-matroska" to "mkv", "video/quicktime" to "mov",
        "audio/mpeg" to "mp3", "audio/mp4" to "m4a", "audio/aac" to "aac", "audio/ogg" to "ogg",
        "audio/wav" to "wav", "audio/flac" to "flac", "image/jpeg" to "jpg", "image/png" to "png",
        "image/gif" to "gif", "image/webp" to "webp",
    )
    private val illegalChars = Regex("""[\\/:*?"<>|\u0000-\u001f]""")

    fun normalizeMime(contentType: String?): String? =
        contentType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /** Uses the server's type unless it is missing or generic, then falls back to the extension. */
    fun resolveMime(contentType: String?, fileName: String): String {
        val normalized = normalizeMime(contentType)
        if (normalized != null && normalized != "application/octet-stream" && normalized != "binary/octet-stream") {
            return normalized
        }
        return extensionToMime[fileName.substringAfterLast('.', "").lowercase()]
            ?: normalized ?: "application/octet-stream"
    }

    fun isWebPage(mime: String): Boolean =
        mime == "text/html" || mime == "application/xhtml+xml" || mime == "application/json"

    /** Total size from `Content-Range: bytes 0-0/12345` (a ranged probe) or `Content-Length`. */
    fun totalSize(contentRange: String?, contentLength: String?): Long {
        contentRange?.substringAfterLast('/', "")?.trim()?.toLongOrNull()?.let { return it }
        return contentLength?.trim()?.toLongOrNull()?.takeIf { it > 0 } ?: -1L
    }

    fun fileNameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)""").find(disposition)?.let {
            return runCatching { URLDecoder.decode(it.groupValues[1].trim(), "UTF-8") }.getOrNull()
        }
        return Regex("""filename\s*=\s*"?([^";]+)"?""").find(disposition)?.groupValues?.get(1)?.trim()
    }

    fun fileNameFromUrl(url: String): String? = runCatching {
        val path = URI(url).rawPath ?: return null
        URLDecoder.decode(path.substringAfterLast('/'), "UTF-8").takeIf { it.isNotBlank() }
    }.getOrNull()

    /** A safe display name that always carries an extension matching [mime]. */
    fun buildFileName(candidate: String?, mime: String, now: Long): String {
        val cleaned = candidate?.replace(illegalChars, "_")?.trim()?.trim('.')?.take(120)
        val base = if (cleaned.isNullOrBlank()) "pullclip_$now" else cleaned
        val hasExtension = base.substringAfterLast('.', "").let { it.isNotEmpty() && it.length <= 5 }
        val extension = mimeToExtension[mime]
        return if (hasExtension || extension == null) base else "$base.$extension"
    }

    fun titleFromFileName(fileName: String): String =
        fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifEmpty { fileName }
}
