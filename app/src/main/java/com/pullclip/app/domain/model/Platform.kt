package com.pullclip.app.domain.model

import java.net.URI

/**
 * Sites whose links open the site's own player, not a media file. Their links go straight to
 * the on-device extractor, without first checking whether the link itself is a file.
 * Links to other sites are still tried with it when they turn out to be a web page.
 *
 * Their media CDNs use other domains, so a direct file link from one downloads directly.
 */
enum class Platform(val displayName: String, private val domains: List<String>) {
    TIKTOK("TikTok", listOf("tiktok.com")),
    INSTAGRAM("Instagram", listOf("instagram.com", "instagr.am")),
    YOUTUBE("YouTube", listOf("youtube.com", "youtu.be", "youtube-nocookie.com")),
    FACEBOOK("Facebook", listOf("facebook.com", "fb.com", "fb.watch")),
    X("X", listOf("x.com", "twitter.com")),
    SNAPCHAT("Snapchat", listOf("snapchat.com"));

    companion object {
        /** The site a link belongs to, including subdomains (vt.tiktok.com, m.youtube.com). */
        fun of(url: String): Platform? {
            val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()?.trimEnd('.') ?: return null
            return entries.firstOrNull { platform ->
                platform.domains.any { host == it || host.endsWith(".$it") }
            }
        }
    }
}
