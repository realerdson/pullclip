package com.pullclip.app.domain.repository

import com.pullclip.app.domain.model.AudioEffectsSettings
import com.pullclip.app.domain.model.EqualizerInfo
import com.pullclip.app.domain.model.PlaybackState
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.model.TrackInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The songs on the phone. Without the read-audio permission, only those PullClip saved. */
interface MusicLibrary {
    /** Every song, newest first; updates when files are added or removed. */
    val tracks: StateFlow<List<Track>?>

    /** True once the user let PullClip see all songs, not only its own. */
    val hasFullAccess: StateFlow<Boolean>

    /** Reads the library again, e.g. after the permission was given. */
    fun refresh()
}

/** Favourites and the user's playlists. Songs are remembered by their content URI. */
interface PlaylistRepository {
    val favourites: Flow<Set<String>>
    val playlists: Flow<List<Playlist>>

    suspend fun setFavourite(trackUri: String, favourite: Boolean)
    suspend fun createPlaylist(name: String, trackUris: List<String> = emptyList()): Long
    suspend fun renamePlaylist(id: Long, name: String)
    suspend fun deletePlaylist(id: Long)
    suspend fun addToPlaylist(id: Long, trackUris: List<String>)
    suspend fun removeFromPlaylist(id: Long, trackUri: String)
}

/** Looks a song up online by its title (and artist, when known). */
interface TrackInfoLookup {
    /** Null when nothing matches; throws java.io.IOException when the search couldn't be made. */
    suspend fun lookup(title: String, artist: String?): TrackInfo?
}

/** The music player, which keeps playing in the background. Call from the main thread. */
interface MusicPlayer {
    val state: StateFlow<PlaybackState>

    /** Where in the current song, in ms. Not a flow: ask while the position is on screen. */
    val positionMs: Long

    fun play(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false)
    fun togglePlayPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun skipToQueueItem(index: Int)
    fun setShuffle(shuffle: Boolean)
    fun cycleRepeat()
    fun playNext(tracks: List<Track>)
    fun addToQueue(tracks: List<Track>)
    fun removeFromQueue(index: Int)
    fun moveInQueue(from: Int, to: Int)
    fun stop()

    /** Connects to the player now, so music still playing from earlier shows up. */
    fun connect()

    /** A cover was found for a song after it was queued: show it in the notification too. */
    fun artworkFound(trackUri: String, path: String)
}

/**
 * Covers for songs, kept on the phone: the picture inside the file, else (when allowed) one found
 * online, downloaded once and saved.
 */
interface ArtworkRepository {
    /** A saved picture file's path, or null when the song has no cover. */
    suspend fun artworkPath(track: Track): String?

    /** Title and artist found online for [track], if it was looked up and matched. */
    suspend fun foundInfo(track: Track): TrackInfo?

    /** Look again for songs that had no cover: after online covers are switched on. */
    suspend fun forgetMisses()

    /** Deletes every saved cover. */
    suspend fun clear()
}

interface MusicPreferences {
    /** Look covers and song details up online (the iTunes Search API) when a file has none. */
    val onlineArtwork: StateFlow<Boolean>
    fun setOnlineArtwork(enabled: Boolean)
}

/** Equalizer, bass boost and surround, applied to whatever the music player plays. */
interface AudioEffects {
    val settings: StateFlow<AudioEffectsSettings>

    /** What this phone's equalizer offers; null if it has none. */
    val info: StateFlow<EqualizerInfo?>

    fun update(transform: (AudioEffectsSettings) -> AudioEffectsSettings)

    /** The band levels of device preset [index], to show on the sliders. */
    fun presetLevels(index: Int): List<Int>
}
