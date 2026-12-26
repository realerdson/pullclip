package com.pullclip.app.domain.repository

/** The on-device extractor (yt-dlp) that finds the files behind links to sites like TikTok. */
interface MediaExtractor {
    /** Its version, e.g. "2025.11.12", or null if it can't start on this device. */
    suspend fun version(): String?

    /**
     * Fetches the latest stable version. Sites change often, and an update is how support for
     * them gets fixed. @return the version now installed, and whether it changed.
     * @throws com.pullclip.app.domain.model.DownloadError
     */
    suspend fun update(): UpdateResult

    data class UpdateResult(val version: String, val changed: Boolean)
}
