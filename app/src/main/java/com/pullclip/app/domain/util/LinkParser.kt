package com.pullclip.app.domain.util

import java.net.URI

object LinkParser {
    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}')

    /** First http(s) link in arbitrary text (shared text often wraps the link in a sentence). */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = urlRegex.find(text) ?: return null
        return match.value.trimEnd(*trailingPunctuation).takeIf(::isValidUrl)
    }

    fun isValidUrl(candidate: String): Boolean = runCatching {
        val uri = URI(candidate.trim())
        (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) && !uri.host.isNullOrBlank()
    }.getOrDefault(false)

    fun host(url: String): String =
        runCatching { URI(url).host?.removePrefix("www.") }.getOrNull() ?: url
}
