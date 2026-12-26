package com.pullclip.app.domain.model

/**
 * What the user wants from a link to a site (TikTok, YouTube…). Direct file links download as
 * they are, whatever these say.
 *
 * @property audioOnly just the sound, as an M4A file where the site allows.
 * @property highQuality up to 1080p, joining picture and sound on the phone when a site keeps
 *   them apart (YouTube above 360p). Off: one ready-made file, which is often smaller.
 */
data class DownloadOptions(
    val audioOnly: Boolean = false,
    val highQuality: Boolean = false,
)
