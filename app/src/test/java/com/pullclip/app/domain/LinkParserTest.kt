package com.pullclip.app.domain

import com.pullclip.app.domain.util.LinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkParserTest {
    @Test fun `extracts link from surrounding sentence`() {
        assertEquals(
            "https://cdn.example.com/clip.mp4",
            LinkParser.extractUrl("Watch this: https://cdn.example.com/clip.mp4."),
        )
    }

    @Test fun `returns null when there is no link`() {
        assertNull(LinkParser.extractUrl("just some words"))
        assertNull(LinkParser.extractUrl(null))
        assertNull(LinkParser.extractUrl("ftp://example.com/file"))
    }

    @Test fun `validates scheme and host`() {
        assertTrue(LinkParser.isValidUrl("http://example.com/a"))
        assertFalse(LinkParser.isValidUrl("https://"))
        assertFalse(LinkParser.isValidUrl("example.com"))
    }

    @Test fun `host drops www`() {
        assertEquals("example.com", LinkParser.host("https://www.example.com/x"))
    }
}
