package com.pullclip.app.domain.model

/**
 * What the user wants from a link to a site (TikTok, YouTube…). Direct file links download as
 * they are, whatever these say.
 *
 * @property audioOnly just the sound: as the site has it (usually M4A), or as MP3 with [mp3].
 * @property highQuality up to 1080p, joining picture and sound on the phone when a site keeps
 *   them apart (YouTube above 360p). Off: one ready-made file, which is often smaller.
 * @property mp3 with [audioOnly]: always an MP3, converted on the phone when the site has none.
 */
data class DownloadOptions(
    val audioOnly: Boolean = false,
    val highQuality: Boolean = false,
    val mp3: Boolean = false,
)
