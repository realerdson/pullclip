package com.pullclip.app.domain

import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.util.MusicGrouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicGroupingTest {
    private fun track(id: Long, title: String, artist: String? = null, album: String? = null, albumId: Long = 0, folder: String = "Music/") =
        Track(id = id, uri = "content://media/external/audio/media/$id", title = title, artist = artist, album = album, albumId = albumId, folder = folder)

    private val songs = listOf(
        track(1, "Hello", "Adele", "25", 10, "Music/Adele/"),
        track(2, "Send My Love", "Adele", "25", 10, "Music/Adele/"),
        track(3, "Rolling in the Deep", "Adele", "21", 11, "Music/Adele/"),
        track(4, "Clip from TikTok", folder = "Music/PullClip/"),
        track(5, "Blinding Lights", "The Weeknd", "After Hours", 12, "Download/"),
    )

    @Test fun albumsGroupByAlbumAndSortByTitle() {
        val albums = MusicGrouping.albums(songs)
        assertEquals(listOf("21", "25", "After Hours"), albums.map { it.title })
        assertEquals(listOf(1L, 2L), albums[1].tracks.map { it.id })
        assertEquals("Adele", albums[1].artist)
    }

    @Test fun artistsLeaveOutSongsWithNoArtist() {
        val artists = MusicGrouping.artists(songs)
        assertEquals(listOf("Adele", "The Weeknd"), artists.map { it.name })
        assertEquals(2, artists[0].albumCount)
        assertEquals(3, artists[0].tracks.size)
    }

    @Test fun foldersAreNamedByTheirLastPart() {
        val folders = MusicGrouping.folders(songs)
        assertEquals(listOf("Adele", "Download", "PullClip"), folders.map { it.name })
        assertEquals("Music/PullClip/", folders[2].path)
    }

    @Test fun pullClipSongsAreTheOnesInItsFolder() {
        assertTrue(songs[3].fromPullClip)
        assertFalse(songs[0].fromPullClip)
    }

    @Test fun playlistKeepsItsOrderAndSkipsSongsNoLongerOnThePhone() {
        val playlist = Playlist(1, "Mix", listOf(songs[4].uri, "content://media/external/audio/media/99", songs[0].uri))
        assertEquals(listOf(5L, 1L), MusicGrouping.songsOf(playlist, songs).map { it.id })
    }

    @Test fun searchNeedsEveryWordInTitleArtistOrAlbum() {
        assertEquals(listOf(1L, 2L), MusicGrouping.search(songs, "adele 25").map { it.id })
        assertEquals(listOf(5L), MusicGrouping.search(songs, "LIGHTS").map { it.id })
        assertEquals(songs, MusicGrouping.search(songs, "  "))
    }

    @Test fun idComesFromTheEndOfAContentUri() {
        assertEquals(42L, Track.idFromUri("content://media/external_primary/audio/media/42"))
        assertEquals(0L, Track.idFromUri("file:///sdcard/a.mp3"))
    }

    @Test fun downloadUrisAreSavedUnderTheLibrarySpelling() {
        assertEquals("content://media/external/audio/media/42", Track.libraryUri("content://media/external_primary/audio/media/42"))
        assertEquals("content://media/external/audio/media/42", Track.libraryUri("content://media/external/audio/media/42"))
        assertEquals("file:///sdcard/a.mp3", Track.libraryUri("file:///sdcard/a.mp3"))
    }

    @Test fun playlistFindsASongSavedFromDownloads() {
        val playlist = Playlist(1, "Mix", listOf("content://media/external_primary/audio/media/4"))
        assertEquals(listOf(4L), MusicGrouping.songsOf(playlist, songs).map { it.id })
    }
}
