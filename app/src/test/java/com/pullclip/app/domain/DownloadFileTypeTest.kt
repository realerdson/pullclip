package com.pullclip.app.domain

import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadFileTypeTest {
    private fun file(name: String, mime: String, kind: MediaKind) = Download(
        id = 1, sourceUrl = "https://x", title = "t", fileName = name, mimeType = mime, kind = kind, totalBytes = 1,
        downloadedBytes = 1, status = DownloadStatus.COMPLETED, contentUri = null, durationMs = null, note = null, createdAt = 0,
    )

    @Test fun theTypeComesFromTheName() {
        assertEquals("MP4", file("Clip.mp4", "video/mp4", MediaKind.VIDEO).fileType)
        assertEquals("M4A", file("Song.m4a", "audio/mp4", MediaKind.AUDIO).fileType)
        assertEquals("MP3", file("Song.MP3", "audio/mpeg", MediaKind.AUDIO).fileType)
        assertEquals("JPG", file("Trip 1.jpeg", "image/jpeg", MediaKind.IMAGE).fileType)
        assertEquals("WEBP", file("p.webp", "image/webp", MediaKind.IMAGE).fileType)
    }

    @Test fun withoutAnExtensionTheTypeComesFromTheMimeType() {
        assertEquals("M4A", file("Song", "audio/mp4", MediaKind.AUDIO).fileType)
        assertEquals("MP3", file("Song", "audio/mpeg", MediaKind.AUDIO).fileType)
        assertEquals("JPG", file("Photo", "image/jpeg", MediaKind.IMAGE).fileType)
        // "Space facts. Part 2" has no real extension: " Part 2" isn't one.
        assertEquals("MP4", file("Space facts. Part 2", "video/mp4", MediaKind.VIDEO).fileType)
    }
}
