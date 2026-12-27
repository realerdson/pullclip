package com.pullclip.app.data.extract

import com.pullclip.app.data.api.MediaHeaders
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.ExtractFailure
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.Platform
import com.pullclip.app.domain.model.ResolvedMedia
import com.pullclip.app.domain.util.LinkParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Reads what yt-dlp prints with `-J`: one video, or a playlist (a carousel) whose `entries`
 * are videos. Pure Kotlin so it is tested on the JVM.
 */
object YtDlpOutput {

    private val json = Json { ignoreUnknownKeys = true }

    /** Headers the downloader sets itself (ranges), or that would stop OkHttp from decompressing. */
    private val ownHeaders = setOf("range", "if-range", "accept-encoding", "host", "content-length", "connection")

    /** Attributes in yt-dlp's `cookies` field that are not cookies themselves. */
    private val cookieAttributes = setOf("domain", "path", "expires", "max-age", "secure", "httponly", "samesite", "version", "comment")

    /**
     * Every file in [output] that PullClip can save, in order ([ResolvedMedia.originIndex] counts
     * these). A plain HTTP file is fetched by PullClip's own downloader. Anything else (picture
     * and sound to join, a stream, or with [DownloadOptions.audioOnly] the sound of a video) is
     * marked for yt-dlp to download itself ([ResolvedMedia.extractorItem]). Live streams are left
     * out, and so are items without sound when only the sound is wanted.
     * With [allowImages], an item with no video at all (a photo in an Instagram post) is its
     * largest image: yt-dlp lists a post's pictures as thumbnails.
     * @throws DownloadError.ExtractFailed when there is none.
     */
    fun parse(
        output: String,
        link: String,
        now: Long,
        allowImages: Boolean = Platform.of(link) == Platform.INSTAGRAM,
        options: DownloadOptions = DownloadOptions(),
    ): List<ResolvedMedia> {
        val root = runCatching { json.parseToJsonElement(output) as? JsonObject }.getOrNull()
            ?: throw DownloadError.ExtractFailed(ExtractFailure.OTHER, "unreadable output")
        val entries = (root["entries"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: listOf(root)
        val site = Platform.of(link)?.displayName ?: LinkParser.host(link)
        val usable = entries.mapNotNull { entry ->
            val file = if (options.audioOnly) soundOf(entry, link, options.mp3) else fileOf(entry, allowImages, link)
            file?.let { entry to it }
        }
        if (usable.isEmpty()) throw DownloadError.ExtractFailed(ExtractFailure.NO_FILE, "nothing to save among ${entries.size}")

        val rootTitle = root.string("title")
        var postTitle: String? = null
        return usable.mapIndexed { i, (entry, file) ->
            val mime = MediaHeaders.resolveMime(null, "file.${file.ext}").let {
                if (it == "application/octet-stream") defaultMime(file.kind) else it
            }
            val title = cleanTitle(entry.string("title") ?: rootTitle)
                ?: "$site ${entry.string("id") ?: root.string("id") ?: now}"
            val numbered = if (usable.size > 1) "$title ${i + 1}" else title
            if (usable.size > 1 && postTitle == null) postTitle = cleanTitle(rootTitle) ?: title
            ResolvedMedia(
                url = file.url,
                fileName = MediaHeaders.buildFileName("$numbered.${file.ext}", mime, now),
                title = numbered,
                mimeType = mime,
                kind = file.kind,
                sizeBytes = file.size,
                originUrl = link,
                originIndex = i,
                headers = if (file.extractorItem == null) headersOf(entry) else emptyMap(),
                options = options,
                extractorItem = file.extractorItem,
                postTitle = postTitle,
            )
        }
    }

    /** [extractorItem]: set when yt-dlp must download it itself; [url] is then the page. */
    private class File(val url: String, val ext: String, val kind: MediaKind, val size: Long, val extractorItem: Int? = null)

    private fun fileOf(entry: JsonObject, allowImages: Boolean, link: String): File? {
        if (entry.isLive()) return null
        if (entry.isPlainHttpFile()) {
            val ext = entry.string("ext")?.lowercase()?.takeIf { it.isNotBlank() && it != "unknown_video" } ?: "mp4"
            return File(entry.string("url")!!, ext, kindOf(entry, ext), entry.long("filesize") ?: -1)
        }
        // Picture and sound kept apart (YouTube above 360p), or a stream: yt-dlp joins or fetches it.
        val parts = entry.requestedFormats()
        if (parts.isNotEmpty() || entry.string("url") != null) {
            val sound = entry.string("vcodec") == "none" && parts.isEmpty()
            return File(link, if (sound) "m4a" else "mp4", if (sound) MediaKind.AUDIO else MediaKind.VIDEO, sizeOf(parts), entry.item())
        }
        // Only an item with no formats at all is a picture; a video with only streams is not.
        val formats = entry["formats"] as? JsonArray
        if (!allowImages || (formats != null && formats.isNotEmpty())) return null
        val image = (entry["thumbnails"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.filter { it.string("url")?.startsWith("https://") == true }
            ?.withIndex()
            // Largest first; yt-dlp lists them smallest to largest, so later wins a tie.
            ?.maxWithOrNull(compareBy({ (it.value.long("width") ?: 0) * (it.value.long("height") ?: 0) }, { it.index }))
            ?.value ?: return null
        val url = image.string("url")!!
        val ext = imageExtension(url)
        return File(url, ext, MediaKind.IMAGE, -1)
    }

    /**
     * The sound of [entry]: a plain HTTP sound file is fetched as it is; otherwise yt-dlp takes
     * the sound out of whatever the site has and saves it as M4A. Null for a picture, a silent
     * video or a live stream.
     */
    /** With [mp3], a sound that isn't one goes to yt-dlp, and is converted after. */
    private fun soundOf(entry: JsonObject, link: String, mp3: Boolean): File? {
        if (entry.isLive()) return null
        val parts = entry.requestedFormats()
        val hasSound = if (parts.isNotEmpty()) parts.any { it.string("acodec") != "none" } else entry.string("acodec") != "none"
        val hasFormat = parts.isNotEmpty() || entry.string("url") != null
        if (!hasSound || !hasFormat) return null
        if (parts.isEmpty() && entry.isPlainHttpFile() && entry.string("vcodec") == "none") {
            val ext = entry.string("ext")?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4a"
            if (!mp3 || ext == "mp3" || entry.string("acodec") == "mp3") {
                return File(entry.string("url")!!, ext, MediaKind.AUDIO, entry.long("filesize") ?: -1)
            }
        }
        return File(link, if (mp3) "mp3" else "m4a", MediaKind.AUDIO, -1, entry.item())
    }

    /** The formats yt-dlp would join (picture, then sound); empty for a single file. */
    private fun JsonObject.requestedFormats(): List<JsonObject> =
        (get("requested_formats") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    /** Total size of the parts, or -1 unless each says its size (or an estimate). */
    private fun sizeOf(parts: List<JsonObject>): Long {
        if (parts.isEmpty()) return -1
        val sizes = parts.map { it.long("filesize") ?: it.long("filesize_approx") }
        return if (sizes.any { it == null }) -1 else sizes.sumOf { it!! }
    }

    /** Its number in the post or playlist (from 1), as yt-dlp's --playlist-items counts. */
    private fun JsonObject.item(): Int = long("playlist_index")?.toInt() ?: 1

    private fun JsonObject.isLive(): Boolean =
        (get("is_live") as? JsonPrimitive)?.booleanOrNull == true || string("live_status") == "is_live"

    /** "…/photo_n.jpg?stp=…" → "jpg"; JPEG unless the link says otherwise. */
    internal fun imageExtension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val ext = path.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "png", "webp", "heic", "gif" -> ext
            "jpeg" -> "jpg"
            else -> "jpg"
        }
    }

    /**
     * Sorts yt-dlp's error text ("ERROR: [Instagram] abc: … login required …") into what the UI
     * can explain. Null means a network problem on the phone's side.
     */
    fun classify(message: String): ExtractFailure? = with(message.lowercase()) {
        when {
            // The site answered with an error status: about the post, not the phone's connection.
            containsAny("http error 429", "too many requests") -> ExtractFailure.RATE_LIMITED
            containsAny("http error 404", "http error 410") -> ExtractFailure.UNAVAILABLE
            !contains("http error") && containsAny("unable to download webpage", "failed to resolve",
                "name or service not known", "temporary failure in name resolution", "network is unreachable",
                "timed out", "connection refused", "connection reset", "urlopen error", "no address associated") -> null
            containsAny("confirm your age", "age-restricted", "age restricted", "inappropriate for some users") -> ExtractFailure.AGE_RESTRICTED
            containsAny("private video", "is private", "this account is private") -> ExtractFailure.PRIVATE
            containsAny("login required", "log in", "sign in", "--cookies", "requires authentication", "authentication required") ->
                ExtractFailure.LOGIN_REQUIRED
            containsAny("rate limit", "rate-limit") -> ExtractFailure.RATE_LIMITED
            containsAny("available in your country", "geo restrict", "geo-restrict", "not available from your location") ->
                ExtractFailure.REGION
            containsAny("requested format is not available", "no video formats found", "there is no video in this post",
                "no video could be found") -> ExtractFailure.NO_FILE
            containsAny("unsupported url") -> ExtractFailure.UNSUPPORTED
            containsAny("video unavailable", "not available", "has been removed", "does not exist", "no longer available") ->
                ExtractFailure.UNAVAILABLE
            // e.g. "Unable to extract …": the site changed, and a newer yt-dlp usually copes.
            else -> ExtractFailure.OTHER
        }
    }

    /** The headers to send with a file request, including yt-dlp's cookies as one Cookie header. */
    internal fun headersOf(entry: JsonObject): Map<String, String> {
        val headers = (entry["http_headers"] as? JsonObject)
            ?.filterKeys { it.lowercase() !in ownHeaders }
            ?.mapNotNull { (name, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { name to it } }
            ?.toMap(LinkedHashMap())
            ?: LinkedHashMap()
        val cookies = entry.string("cookies")?.let(::cookieHeader)
        if (!cookies.isNullOrEmpty() && headers.keys.none { it.equals("Cookie", ignoreCase = true) }) {
            headers["Cookie"] = cookies
        }
        return headers
    }

    /**
     * "a=1; Domain=.x.com; Path=/; b=\"x/y==\"; Secure" → "a=1; b=x/y==". yt-dlp writes values
     * with characters like / or = in Python's quoted cookie form; sites (TikTok) want them raw.
     */
    internal fun cookieHeader(raw: String): String =
        raw.split(';')
            .map { it.trim() }
            .filter { part ->
                val name = part.substringBefore('=').trim()
                part.contains('=') && name.isNotEmpty() && name.lowercase() !in cookieAttributes
            }
            .joinToString("; ") { part -> part.substringBefore('=').trim() + "=" + unquote(part.substringAfter('=').trim()) }

    /** Undoes Python's http.cookies quoting: surrounding quotes, \" and \\, and \ooo octal escapes. */
    internal fun unquote(value: String): String {
        if (value.length < 2 || !value.startsWith('"') || !value.endsWith('"')) return value
        val inner = value.substring(1, value.length - 1)
        val out = StringBuilder(inner.length)
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            if (c != '\\' || i + 1 >= inner.length) {
                out.append(c)
                i++
                continue
            }
            val octal = inner.substring(i + 1, minOf(i + 4, inner.length))
            if (octal.length == 3 && octal.all { it in '0'..'7' }) {
                out.append(octal.toInt(8).toChar())
                i += 4
            } else {
                out.append(inner[i + 1])
                i += 2
            }
        }
        return out.toString()
    }

    private fun JsonObject.isPlainHttpFile(): Boolean {
        val url = string("url") ?: return false
        val protocol = string("protocol")?.lowercase()
        val plain = protocol == null || protocol == "https" || protocol == "http"
        return plain && (url.startsWith("https://") || url.startsWith("http://"))
    }

    private fun kindOf(entry: JsonObject, ext: String): MediaKind = when {
        ext in setOf("jpg", "jpeg", "png", "webp", "heic") -> MediaKind.IMAGE
        entry.string("vcodec") == "none" && entry.string("acodec").let { it != null && it != "none" } -> MediaKind.AUDIO
        ext in setOf("mp3", "m4a", "opus", "ogg", "wav", "flac", "aac") -> MediaKind.AUDIO
        else -> MediaKind.VIDEO
    }

    private fun defaultMime(kind: MediaKind) = when (kind) {
        MediaKind.IMAGE -> "image/jpeg"
        MediaKind.AUDIO -> "audio/mp4"
        else -> "video/mp4"
    }

    /** One line, short enough for a file name. */
    private fun cleanTitle(raw: String?): String? =
        raw?.replace(Regex("\\s+"), " ")?.trim()?.take(80)?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull
    private fun String.containsAny(vararg parts: String) = parts.any { contains(it) }
}
