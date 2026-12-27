package com.pullclip.app.domain.util

import com.pullclip.app.domain.model.Album
import com.pullclip.app.domain.model.Artist
import com.pullclip.app.domain.model.MusicFolder
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track

/** Ways to group and look through the songs on the phone. */
object MusicGrouping {

    /** Songs with an album, grouped by it, A to Z; each album's songs in their stored order. */
    fun albums(tracks: List<Track>): List<Album> = tracks
        .filter { !it.album.isNullOrBlank() }
        .groupBy { it.albumId to it.album!! }
        .map { (key, songs) ->
            val artists = songs.mapNotNull { it.artist }.distinct()
            Album(id = key.first, title = key.second, artist = artists.singleOrNull() ?: artists.firstOrNull(), tracks = songs)
        }
        .sortedBy { it.title.lowercase() }

    /** Songs with a known artist, by artist, A to Z. */
    fun artists(tracks: List<Track>): List<Artist> = tracks
        .filter { !it.artist.isNullOrBlank() }
        .groupBy { it.artist!!.trim() }
        .map { (name, songs) -> Artist(name, songs) }
        .sortedBy { it.name.lowercase() }

    /** By the folder each song is in, A to Z. */
    fun folders(tracks: List<Track>): List<MusicFolder> = tracks
        .groupBy { it.folder }
        .map { (path, songs) -> MusicFolder(path, songs.first().folderName, songs) }
        .sortedBy { it.name.lowercase() }

    /** A playlist's songs in its order; songs no longer on the phone are left out. */
    fun songsOf(playlist: Playlist, tracks: List<Track>): List<Track> {
        val byUri = tracks.associateBy { it.uri }
        return playlist.trackUris.mapNotNull { byUri[it] ?: byUri[Track.libraryUri(it)] }
    }

    /** Songs whose title, artist or album contains every word of [query], ignoring case. */
    fun search(tracks: List<Track>, query: String): List<Track> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return tracks
        return tracks.filter { track ->
            val text = listOfNotNull(track.title, track.artist, track.album).joinToString(" ").lowercase()
            words.all { it in text }
        }
    }
}
