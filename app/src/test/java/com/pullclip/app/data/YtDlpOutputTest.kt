package com.pullclip.app.data

import com.pullclip.app.data.extract.YtDlpOutput
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.ExtractFailure
import com.pullclip.app.domain.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpOutputTest {

    private val tiktok = "https://vt.tiktok.com/ZSabc/"
    private val now = 1_700_000_000_000L

    @Test fun readsOneVideoWithItsHeadersAndCookies() {
        val output = """
            {"id": "7717669538396917014", "title": "Space   facts\nyou didn't know", "ext": "mp4",
             "url": "https://v16m.tiktokcdn.com/abc/video.mp4?sig=1", "protocol": "https",
             "vcodec": "h264", "acodec": "aac", "filesize": 9542144,
             "http_headers": {"User-Agent": "Mozilla/5.0", "Accept": "*/*", "Accept-Encoding": "gzip", "Referer": "https://www.tiktok.com/"},
             "cookies": "tt_chain_token=xyz; Domain=.tiktok.com; Path=/; Expires=1798293246; Secure; msToken=m1; Domain=.tiktok.com"}
        """.trimIndent()

        val files = YtDlpOutput.parse(output, tiktok, now)

        assertEquals(1, files.size)
        val file = files.single()
        assertEquals("https://v16m.tiktokcdn.com/abc/video.mp4?sig=1", file.url)
        assertEquals("Space facts you didn't know", file.title)
        assertEquals("Space facts you didn't know.mp4", file.fileName)
        assertEquals("video/mp4", file.mimeType)
        assertEquals(MediaKind.VIDEO, file.kind)
        assertEquals(9_542_144L, file.sizeBytes)
        assertEquals(tiktok, file.originUrl)
        assertEquals(0, file.originIndex)
        assertNull(file.postTitle)
        assertEquals("Mozilla/5.0", file.headers["User-Agent"])
        assertEquals("https://www.tiktok.com/", file.headers["Referer"])
        assertNull("OkHttp decompresses only when it sets this itself", file.headers["Accept-Encoding"])
        assertEquals("tt_chain_token=xyz; msToken=m1", file.headers["Cookie"])
    }

    @Test fun readsEveryVideoOfACarouselAndLeavesStreamsToYtDlp() {
        val link = "https://www.instagram.com/p/Dg2jHqmhfto/"
        val output = """
            {"_type": "playlist", "id": "Dg2jHqmhfto", "title": "Trip",
             "entries": [
               {"id": "1", "ext": "mp4", "url": "https://cdn.example/1.mp4", "protocol": "https", "playlist_index": 1},
               {"id": "2", "ext": "mp4", "url": "https://cdn.example/2.m3u8", "protocol": "m3u8_native", "playlist_index": 2},
               null,
               {"id": "3", "ext": "mp4", "url": "https://cdn.example/3.mp4", "protocol": "https", "title": "Trip", "playlist_index": 3}
             ]}
        """.trimIndent()

        val files = YtDlpOutput.parse(output, link, now)

        assertEquals(listOf("https://cdn.example/1.mp4", link, "https://cdn.example/3.mp4"), files.map { it.url })
        // The stream is downloaded by yt-dlp itself: item 2 of the post.
        assertEquals(listOf(null, 2, null), files.map { it.extractorItem })
        assertEquals(listOf(0, 1, 2), files.map { it.originIndex })
        assertEquals(listOf("Trip 1", "Trip 2", "Trip 3"), files.map { it.title })
        assertEquals(-1L, files.first().sizeBytes)
    }

    @Test fun highQualityYouTubeIsJoinedByYtDlp() {
        val link = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
        val output = """
            {"id": "aqz-KE-bpKQ", "title": "Big Buck Bunny", "ext": "mp4", "format_id": "299+140", "vcodec": "avc1.64002A", "acodec": "mp4a.40.2",
             "requested_formats": [
               {"format_id": "299", "url": "https://rr1.googlevideo.com/v", "protocol": "https", "vcodec": "avc1.64002A", "acodec": "none", "filesize": 282214208},
               {"format_id": "140", "url": "https://rr1.googlevideo.com/a", "protocol": "https", "vcodec": "none", "acodec": "mp4a.40.2", "filesize_approx": 10266459}
             ],
             "http_headers": {"User-Agent": "Mozilla/5.0"}}
        """.trimIndent()
        val options = DownloadOptions(highQuality = true)

        val file = YtDlpOutput.parse(output, link, now, options = options).single()

        assertEquals(1, file.extractorItem)
        assertEquals(link, file.url)
        assertEquals(MediaKind.VIDEO, file.kind)
        assertEquals("Big Buck Bunny.mp4", file.fileName)
        assertEquals("video/mp4", file.mimeType)
        assertEquals(282214208L + 10266459L, file.sizeBytes)
        assertEquals(options, file.options)
        // yt-dlp sends its own headers when it downloads.
        assertTrue(file.headers.isEmpty())
    }

    @Test fun aJoinedVideoWithAPartOfUnknownSizeHasUnknownSize() {
        val output = """{"id": "v", "title": "V", "requested_formats": [
            {"url": "https://x/v", "vcodec": "avc1", "acodec": "none", "filesize": 100}, {"url": "https://x/a", "vcodec": "none", "acodec": "mp4a"}]}"""
        assertEquals(-1L, YtDlpOutput.parse(output, "https://youtu.be/v", now).single().sizeBytes)
    }

    @Test fun audioOnlyFetchesAPlainSoundFileItself() {
        val output = """{"id": "y", "title": "Song", "format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2",
            "url": "https://rr1.googlevideo.com/a", "protocol": "https", "filesize": 3000000}"""

        val file = YtDlpOutput.parse(output, "https://youtu.be/y", now, options = DownloadOptions(audioOnly = true)).single()

        assertNull(file.extractorItem)
        assertEquals("https://rr1.googlevideo.com/a", file.url)
        assertEquals(MediaKind.AUDIO, file.kind)
        assertEquals("Song.m4a", file.fileName)
        assertEquals(3000000L, file.sizeBytes)
        assertTrue(file.options.audioOnly)
    }

    @Test fun mp3LeavesAnM4aToYtDlpToConvert() {
        val output = """{"id": "y", "title": "Song", "format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2",
            "url": "https://rr1.googlevideo.com/a", "protocol": "https", "filesize": 3000000}"""

        val file = YtDlpOutput.parse(output, "https://youtu.be/y", now, options = DownloadOptions(audioOnly = true, mp3 = true)).single()

        assertEquals(1, file.extractorItem)
        assertEquals("https://youtu.be/y", file.url)
        assertEquals("Song.mp3", file.fileName)
        assertEquals("audio/mpeg", file.mimeType)
        assertTrue(file.options.mp3)
    }

    @Test fun mp3FetchesAnMp3TheSiteHasItself() {
        val output = """{"id": "7", "title": "Sound", "format_id": "audio", "ext": "mp3", "vcodec": "none", "acodec": "mp3",
            "url": "https://sf16.tiktokcdn.com/m.mp3", "protocol": "https"}"""

        val file = YtDlpOutput.parse(output, tiktok, now, options = DownloadOptions(audioOnly = true, mp3 = true)).single()

        assertNull(file.extractorItem)
        assertEquals("https://sf16.tiktokcdn.com/m.mp3", file.url)
        assertEquals("Sound.mp3", file.fileName)
    }

    @Test fun mp3TakesTheSoundOutOfAVideoToo() {
        val output = """{"id": "7", "title": "Dance", "ext": "mp4", "vcodec": "h264", "acodec": "aac",
            "url": "https://v16.tiktokcdn.com/v.mp4", "protocol": "https", "filesize": 9000000}"""

        val file = YtDlpOutput.parse(output, tiktok, now, options = DownloadOptions(audioOnly = true, mp3 = true)).single()

        assertEquals(1, file.extractorItem)
        assertEquals("Dance.mp3", file.fileName)
    }

    @Test fun audioOnlyTakesTheSoundOutOfAVideo() {
        // TikTok has no sound-only format: yt-dlp downloads the video and keeps the sound as M4A.
        val output = """{"id": "7", "title": "Dance", "ext": "mp4", "vcodec": "h264", "acodec": "aac",
            "url": "https://v16.tiktokcdn.com/v.mp4", "protocol": "https", "filesize": 9000000}"""

        val file = YtDlpOutput.parse(output, tiktok, now, options = DownloadOptions(audioOnly = true)).single()

        assertEquals(1, file.extractorItem)
        assertEquals(tiktok, file.url)
        assertEquals(MediaKind.AUDIO, file.kind)
        assertEquals("Dance.m4a", file.fileName)
        assertEquals("audio/mp4", file.mimeType)
        assertEquals(-1L, file.sizeBytes)
    }

    @Test fun audioOnlySkipsPhotosAndSilentVideos() {
        val output = """
            {"_type": "playlist", "title": "Post", "entries": [
              {"id": "1", "formats": [], "thumbnails": [{"url": "https://cdn.example/1.jpg"}], "playlist_index": 1},
              {"id": "2", "ext": "mp4", "vcodec": "h264", "acodec": "none", "url": "https://cdn.example/2.mp4", "protocol": "https", "playlist_index": 2},
              {"id": "3", "ext": "mp4", "vcodec": "h264", "acodec": "aac", "url": "https://cdn.example/3.mp4", "protocol": "https", "playlist_index": 3}
            ]}
        """.trimIndent()
        val link = "https://www.instagram.com/p/x/"

        val files = YtDlpOutput.parse(output, link, now, options = DownloadOptions(audioOnly = true))

        assertEquals(listOf(3), files.map { it.extractorItem })
        assertEquals(listOf(0), files.map { it.originIndex })

        val silent = """{"id": "s", "ext": "mp4", "vcodec": "h264", "acodec": "none", "url": "https://cdn.example/s.mp4", "protocol": "https"}"""
        val error = assertThrows(DownloadError.ExtractFailed::class.java) {
            YtDlpOutput.parse(silent, link, now, options = DownloadOptions(audioOnly = true))
        }
        assertEquals(ExtractFailure.NO_FILE, error.reason)
    }

    @Test fun namesAnUntitledVideoAfterTheSite() {
        val output = """{"id": "42", "title": "", "ext": "mp4", "url": "https://cdn.example/v.mp4"}"""
        assertEquals("TikTok 42", YtDlpOutput.parse(output, tiktok, now).single().title)
    }

    @Test fun anAudioOnlyResultIsAudio() {
        val output = """{"id": "s", "title": "Song", "ext": "m4a", "url": "https://cdn.example/s.m4a", "vcodec": "none", "acodec": "mp4a.40.2"}"""
        assertEquals(MediaKind.AUDIO, YtDlpOutput.parse(output, "https://soundcloud.com/a/b", now).single().kind)
    }

    @Test fun anInstagramPhotoIsItsLargestImage() {
        // yt-dlp with --ignore-no-formats-error: no formats, the pictures as thumbnails (small to large).
        val output = """
            {"id": "Cx1", "title": "Post by someone", "formats": [],
             "http_headers": {"Referer": "https://www.instagram.com/"},
             "thumbnails": [
               {"url": "https://scontent.cdninstagram.com/v/t51/small_n.jpg?stp=s320", "width": 320, "height": 400},
               {"url": "https://scontent.cdninstagram.com/v/t51/big_n.jpg?stp=s1080", "width": 1080, "height": 1350},
               {"url": "https://scontent.cdninstagram.com/v/t51/mid_n.jpg?stp=s640", "width": 640, "height": 800}
             ]}
        """.trimIndent()

        val file = YtDlpOutput.parse(output, "https://www.instagram.com/p/Cx1/", now).single()

        assertEquals("https://scontent.cdninstagram.com/v/t51/big_n.jpg?stp=s1080", file.url)
        assertEquals(MediaKind.IMAGE, file.kind)
        assertEquals("image/jpeg", file.mimeType)
        assertEquals("Post by someone.jpg", file.fileName)
        assertEquals("https://www.instagram.com/", file.headers["Referer"])
    }

    @Test fun anInstagramCarouselMixesVideosAndPhotos() {
        val output = """
            {"_type": "playlist", "title": "Post by someone", "entries": [
              {"id": "1", "ext": "mp4", "url": "https://cdn.example/1.mp4", "protocol": "https"},
              {"id": "2", "formats": [], "thumbnails": [{"url": "https://cdn.example/2.webp?x=1"}]},
              {"id": "3", "formats": [], "thumbnails": []}
            ]}
        """.trimIndent()

        val files = YtDlpOutput.parse(output, "https://www.instagram.com/p/Cx2/", now)

        assertEquals(listOf(MediaKind.VIDEO, MediaKind.IMAGE), files.map { it.kind })
        assertEquals("https://cdn.example/2.webp?x=1", files[1].url)
        assertEquals("image/webp", files[1].mimeType)
        assertEquals(listOf(0, 1), files.map { it.originIndex })
        // Several files from one link: they are kept as one post, under its title.
        assertEquals(listOf("Post by someone 1", "Post by someone 2"), files.map { it.title })
        assertEquals(listOf("Post by someone", "Post by someone"), files.map { it.postTitle })
    }

    @Test fun aVideoWithNoFormatsIsNotSavedAsItsThumbnail() {
        // Elsewhere (e.g. YouTube refusing every format), a thumbnail must not pass for the video.
        val output = """{"id": "y", "title": "Clip", "formats": [], "thumbnails": [{"url": "https://i.ytimg.com/vi/y/maxres.jpg"}]}"""
        val error = assertThrows(DownloadError.ExtractFailed::class.java) {
            YtDlpOutput.parse(output, "https://www.youtube.com/watch?v=y", now)
        }
        assertEquals(ExtractFailure.NO_FILE, error.reason)
    }

    @Test fun aStreamOnlyInstagramVideoIsAVideoNotAPhoto() {
        val output = """{"id": "r", "formats": [{"format_id": "dash-1", "url": "https://cdn.example/r.mpd", "protocol": "http_dash_segments"}],
            "url": "https://cdn.example/r.mpd", "protocol": "http_dash_segments", "thumbnails": [{"url": "https://cdn.example/r.jpg"}]}"""

        val file = YtDlpOutput.parse(output, "https://www.instagram.com/reel/r/", now).single()

        assertEquals(MediaKind.VIDEO, file.kind)
        assertEquals(1, file.extractorItem)
    }

    @Test fun aTikTokPhotoFromThePluginIsAnImage() {
        val output = """
            {"_type": "playlist", "title": "Trip photos", "entries": [
              {"id": "7_1", "title": "Trip photos", "format_id": "photo", "ext": "jpg", "vcodec": "none", "acodec": "none",
               "url": "https://p16-sign.tiktokcdn-us.com/a1.jpeg?x=1", "protocol": "https",
               "http_headers": {"Referer": "https://www.tiktok.com/"}}
            ]}
        """.trimIndent()

        val file = YtDlpOutput.parse(output, tiktok, now).single()

        assertEquals(MediaKind.IMAGE, file.kind)
        assertEquals("image/jpeg", file.mimeType)
        assertEquals("https://www.tiktok.com/", file.headers["Referer"])
    }

    @Test fun imageExtensionComesFromTheLink() {
        assertEquals("jpg", YtDlpOutput.imageExtension("https://x/a/photo_n.jpg?stp=dst-jpg"))
        assertEquals("webp", YtDlpOutput.imageExtension("https://x/a/photo.webp"))
        assertEquals("jpg", YtDlpOutput.imageExtension("https://x/a/photo.jpeg#f"))
        assertEquals("jpg", YtDlpOutput.imageExtension("https://x/a/photo"))
    }

    @Test fun aLiveStreamIsNothingToSave() {
        val output = """{"id": "live", "title": "Live", "ext": "mp4", "url": "https://cdn.example/l.m3u8", "protocol": "m3u8_native", "is_live": true}"""
        val error = assertThrows(DownloadError.ExtractFailed::class.java) { YtDlpOutput.parse(output, tiktok, now) }
        assertEquals(ExtractFailure.NO_FILE, error.reason)
    }

    @Test fun garbageIsAnError() {
        val error = assertThrows(DownloadError.ExtractFailed::class.java) { YtDlpOutput.parse("[download] 10%", tiktok, now) }
        assertEquals(ExtractFailure.OTHER, error.reason)
    }

    @Test fun classifiesYtDlpErrors() {
        fun c(message: String) = YtDlpOutput.classify(message)
        assertEquals(ExtractFailure.LOGIN_REQUIRED, c("ERROR: [Instagram] abc: Requested content is not available, rate-limit reached or login required. Use --cookies"))
        assertEquals(ExtractFailure.PRIVATE, c("ERROR: [youtube] x: Private video. Sign in if you've been granted access"))
        assertEquals(ExtractFailure.AGE_RESTRICTED, c("ERROR: [youtube] x: Sign in to confirm your age. This video may be inappropriate for some users."))
        assertEquals(ExtractFailure.REGION, c("ERROR: [youtube] x: The uploader has not made this video available in your country"))
        assertEquals(ExtractFailure.UNSUPPORTED, c("ERROR: Unsupported URL: https://example.com/"))
        assertEquals(ExtractFailure.NO_FILE, c("ERROR: [Instagram] abc: There is no video in this post"))
        assertEquals(ExtractFailure.UNAVAILABLE, c("ERROR: [TikTok] 123: Video unavailable"))
        assertEquals(ExtractFailure.RATE_LIMITED, c("ERROR: [TikTok] 123: HTTP Error 429: Too Many Requests"))
        assertEquals(ExtractFailure.OTHER, c("ERROR: [TikTok] 123: something new and strange"))
        assertNull("no network: not the site's fault", c("ERROR: [TikTok] 123: Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"))
    }

    @Test fun cookieHeaderKeepsOnlyCookies() {
        assertEquals("a=1; b=2", YtDlpOutput.cookieHeader("a=1; Domain=.x.com; Path=/; HttpOnly; b=2; SameSite=Lax; Max-Age=60"))
        assertTrue(YtDlpOutput.cookieHeader("Secure; Path=/").isEmpty())
    }

    @Test fun cookieValuesArePassedRawNotPythonQuoted() {
        // How yt-dlp writes TikTok's tt_chain_token; TikTok refuses the file (403) with the quotes.
        assertEquals(
            "ttwid=1|abc; tt_chain_token=Ab/c+d==",
            YtDlpOutput.cookieHeader("ttwid=1|abc; Domain=.tiktok.com; tt_chain_token=\"Ab/c+d==\"; Domain=.tiktok.com; Secure"),
        )
        assertEquals("a;b\"c\\d", YtDlpOutput.unquote("\"a\\073b\\\"c\\\\d\""))
        assertEquals("plain", YtDlpOutput.unquote("plain"))
    }
}
