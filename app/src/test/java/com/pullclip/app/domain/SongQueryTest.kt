package com.pullclip.app.domain

import com.pullclip.app.domain.util.SongQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongQueryTest {

    @Test fun cleanDropsBracketsHashtagsEmojiAndVideoWords() {
        assertEquals(
            "adele hello",
            SongQuery.clean("Adele - Hello (Official Music Video) [HD] #fyp @adele 🔥"),
        )
    }

    @Test fun cleanRemovesAccentsSoSpellingsMatch() {
        assertEquals("beyonce halo", SongQuery.clean("Beyoncé – Halo"))
    }

    @Test fun aShortCaptionWithNoArtistIsNotSearched() {
        assertNull(SongQuery.build("Wallpapers 🔥", artist = null))
        assertNull(SongQuery.build("#fyp #viral", artist = null))
    }

    @Test fun aKnownArtistIsPartOfTheSearch() {
        val query = SongQuery.build("Hello", artist = "Adele")
        assertNotNull(query)
        assertEquals("adele hello", query!!.term)
        assertTrue(query.artistKnown)
    }

    @Test fun theUnknownArtistMarkerIsIgnored() {
        assertNull(SongQuery.build("Hello", artist = "<unknown>"))
    }

    @Test fun matchesTheSongWhenItsTitleAndArtistAreInTheQuery() {
        val query = SongQuery.build("Adele - Hello (Official Video)", artist = null)!!
        assertTrue(SongQuery.matches(query, "Hello", "Adele"))
    }

    @Test fun matchesWithFeaturedArtistsAndRemasterNotesInTheResult() {
        val query = SongQuery.build("Calvin Harris - Summer", artist = null)!!
        assertTrue(SongQuery.matches(query, "Summer (Remastered)", "Calvin Harris"))
    }

    @Test fun rejectsADifferentSongByTheSameArtist() {
        val query = SongQuery.build("Adele - Hello", artist = null)!!
        assertFalse(SongQuery.matches(query, "Someone Like You", "Adele"))
    }

    @Test fun rejectsAShortTitleByAnArtistNotInTheQuery() {
        // "Best Marvel wallpapers ever" must not get the cover of some song called "Marvel".
        val query = SongQuery.build("Best Marvel wallpapers ever", artist = null)!!
        assertFalse(SongQuery.matches(query, "Marvel", "Some Band"))
    }

    @Test fun acceptsALongTitleWithoutTheArtist() {
        val query = SongQuery.build("Bohemian Rhapsody lyrics", artist = null)!!
        assertFalse(SongQuery.matches(query, "Bohemian Rhapsody", "Queen"))
        val longer = SongQuery.build("Somewhere Over The Rainbow", artist = null)!!
        assertTrue(SongQuery.matches(longer, "Somewhere Over the Rainbow", "Israel Kamakawiwo'ole"))
    }

    @Test fun aKnownArtistMustMatchTheResultsArtist() {
        val query = SongQuery.build("Somewhere Over The Rainbow", artist = "Judy Garland")!!
        assertFalse(SongQuery.matches(query, "Somewhere Over the Rainbow", "Israel Kamakawiwo'ole"))
        assertTrue(SongQuery.matches(query, "Over the Rainbow", "Judy Garland"))
    }
}
