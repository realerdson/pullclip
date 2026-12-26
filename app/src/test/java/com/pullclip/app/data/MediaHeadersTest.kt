package com.pullclip.app.data

import com.pullclip.app.data.api.MediaHeaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaHeadersTest {
    @Test fun `server type wins unless it is generic`() {
        assertEquals("video/mp4", MediaHeaders.resolveMime("video/mp4; charset=binary", "x.bin"))
        assertEquals("audio/mpeg", MediaHeaders.resolveMime("application/octet-stream", "song.MP3"))
        assertEquals("video/webm", MediaHeaders.resolveMime(null, "clip.webm"))
        assertEquals("application/octet-stream", MediaHeaders.resolveMime(null, "noext"))
    }

    @Test fun `detects web pages`() {
        assertTrue(MediaHeaders.isWebPage(MediaHeaders.resolveMime("text/html; charset=utf-8", "")))
    }

    @Test fun `total size prefers content range`() {
        assertEquals(12345L, MediaHeaders.totalSize("bytes 0-0/12345", "1"))
        assertEquals(500L, MediaHeaders.totalSize(null, "500"))
        assertEquals(-1L, MediaHeaders.totalSize("bytes 0-0/*", null))
    }

    @Test fun `parses content disposition`() {
        assertEquals("a b.mp4", MediaHeaders.fileNameFromDisposition("attachment; filename*=UTF-8''a%20b.mp4"))
        assertEquals("clip.mp4", MediaHeaders.fileNameFromDisposition("attachment; filename=\"clip.mp4\""))
    }

    @Test fun `builds safe names with extensions`() {
        assertEquals("my_clip.mp4", MediaHeaders.buildFileName("my/clip", "video/mp4", 1))
        assertEquals("song.mp3", MediaHeaders.buildFileName("song.mp3", "audio/mpeg", 1))
        assertEquals("pullclip_7.mp4", MediaHeaders.buildFileName(null, "video/mp4", 7))
        assertEquals("video", MediaHeaders.fileNameFromUrl("https://x.io/media/video?sig=1"))
    }
}
