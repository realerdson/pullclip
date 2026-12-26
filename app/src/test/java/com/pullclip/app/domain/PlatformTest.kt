package com.pullclip.app.domain

import com.pullclip.app.domain.model.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlatformTest {

    @Test fun recognisesShareLinksAndSubdomains() {
        assertEquals(Platform.TIKTOK, Platform.of("https://vt.tiktok.com/ZStRs3gMf/"))
        assertEquals(Platform.TIKTOK, Platform.of("https://www.tiktok.com/@someone/video/123"))
        assertEquals(Platform.INSTAGRAM, Platform.of("https://www.instagram.com/reel/Dg2jHqmhfto/?hvrq=x"))
        assertEquals(Platform.YOUTUBE, Platform.of("https://youtu.be/abc"))
        assertEquals(Platform.YOUTUBE, Platform.of("https://m.youtube.com/watch?v=abc"))
        assertEquals(Platform.FACEBOOK, Platform.of("https://fb.watch/abc/"))
        assertEquals(Platform.X, Platform.of("https://twitter.com/someone/status/1"))
        assertEquals(Platform.X, Platform.of("HTTPS://X.COM/someone/status/1"))
    }

    @Test fun leavesOtherSitesAlone() {
        assertNull(Platform.of("https://test-videos.co.uk/vids/clip.mp4"))
        assertNull(Platform.of("https://nottiktok.com/a.mp4"))
        assertNull(Platform.of("https://tiktok.com.example.org/a.mp4"))
        assertNull(Platform.of("https://box.com/a.mp4")) // ends in "x.com" but isn't it
        // Media CDNs: a direct file link still downloads.
        assertNull(Platform.of("https://scontent.cdninstagram.com/v/clip.mp4"))
        assertNull(Platform.of("not a url"))
    }
}
