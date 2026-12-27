package com.pullclip.app.presentation.screens.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pullclip.app.domain.model.Album
import com.pullclip.app.domain.model.Artist
import com.pullclip.app.domain.model.AudioEffectsSettings
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.EqualizerInfo
import com.pullclip.app.domain.model.MusicFolder
import com.pullclip.app.domain.model.PlaybackState
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.model.TrackInfo
import com.pullclip.app.domain.repository.ArtworkRepository
import com.pullclip.app.domain.repository.AudioEffects
import com.pullclip.app.domain.repository.MusicLibrary
import com.pullclip.app.domain.repository.MusicPlayer
import com.pullclip.app.domain.repository.PlaylistRepository
import com.pullclip.app.domain.util.MusicGrouping
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The library, grouped every way the Music screen shows it. */
data class MusicLibraryState(
    val loading: Boolean = true,
    val tracks: List<Track> = emptyList(),
    val favourites: Set<String> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
    val hasFullAccess: Boolean = false,
    val playingUri: String? = null,
) {
    val downloaded: List<Track> by lazy { tracks.filter { it.fromPullClip } }
    val favouriteTracks: List<Track> by lazy {
        val keys = favourites.mapTo(HashSet(), Track::libraryUri)
        tracks.filter { it.uri in keys }
    }
    val albums: List<Album> by lazy { MusicGrouping.albums(tracks) }
    val artists: List<Artist> by lazy { MusicGrouping.artists(tracks) }
    val folders: List<MusicFolder> by lazy { MusicGrouping.folders(tracks) }

    fun songsOf(playlist: Playlist): List<Track> = MusicGrouping.songsOf(playlist, tracks)
}

/** The Music tab and the album, artist, folder and playlist pages. */
@HiltViewModel
class MusicLibraryViewModel @Inject constructor(
    private val library: MusicLibrary,
    private val playlistRepository: PlaylistRepository,
    private val player: MusicPlayer,
) : ViewModel() {

    val state: StateFlow<MusicLibraryState> = combine(
        library.tracks,
        playlistRepository.favourites,
        playlistRepository.playlists,
        library.hasFullAccess,
        player.state.map { it.current?.uri }.distinctUntilChangedBy { it },
    ) { tracks, favourites, playlists, access, playing ->
        MusicLibraryState(tracks == null, tracks.orEmpty(), favourites, playlists, access, playing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicLibraryState())

    fun play(tracks: List<Track>, index: Int) = player.play(tracks, index)
    fun shuffle(tracks: List<Track>) = player.play(tracks, 0, shuffle = true)
    fun playNext(track: Track) = player.playNext(listOf(track))
    fun addToQueue(track: Track) = player.addToQueue(listOf(track))

    fun toggleFavourite(track: Track) {
        val now = track.uri !in state.value.favourites
        viewModelScope.launch { playlistRepository.setFavourite(track.uri, now) }
    }

    fun createPlaylist(name: String, tracks: List<Track>) {
        viewModelScope.launch { playlistRepository.createPlaylist(name, tracks.map { it.uri }) }
    }

    fun addToPlaylist(playlist: Playlist, tracks: List<Track>) {
        viewModelScope.launch { playlistRepository.addToPlaylist(playlist.id, tracks.map { it.uri }) }
    }

    fun renamePlaylist(playlist: Playlist, name: String) {
        viewModelScope.launch { playlistRepository.renamePlaylist(playlist.id, name) }
    }

    fun deletePlaylist(playlist: Playlist) {
        viewModelScope.launch { playlistRepository.deletePlaylist(playlist.id) }
    }

    fun removeFromPlaylist(playlist: Playlist, track: Track) {
        viewModelScope.launch { playlistRepository.removeFromPlaylist(playlist.id, track.uri) }
    }

    /** After the read-audio permission was answered. */
    fun refreshLibrary() = library.refresh()
}

/** What is playing, for the mini player and the Now Playing screen. */
data class NowPlayingState(
    val playback: PlaybackState = PlaybackState(),
    val favourite: Boolean = false,
    /** Details found online for the song, when its file has none. */
    val found: TrackInfo? = null,
) {
    val title: String get() = playback.current?.title.orEmpty()
    val artist: String? get() = playback.current?.artist ?: found?.artist
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val player: MusicPlayer,
    private val library: MusicLibrary,
    private val playlistRepository: PlaylistRepository,
    private val artwork: ArtworkRepository,
) : ViewModel() {

    private val found = player.state
        .map { it.current }
        .distinctUntilChangedBy { it?.uri }
        .flatMapLatest { track ->
            if (track == null) flowOf<TrackInfo?>(null)
            else flow<TrackInfo?> {
                emit(null)
                artwork.artworkPath(track)?.let { player.artworkFound(track.uri, it) }
                emit(artwork.foundInfo(track))
            }
        }

    val state: StateFlow<NowPlayingState> = combine(player.state, playlistRepository.favourites, found) { playback, favourites, info ->
        val key = playback.current?.uri?.let(Track::libraryUri)
        NowPlayingState(playback, key != null && favourites.any { Track.libraryUri(it) == key }, info)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NowPlayingState(player.state.value))

    val playlists: StateFlow<List<Playlist>> = playlistRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val positionMs: Long get() = player.positionMs

    init {
        player.connect()
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(ms: Long) = player.seekTo(ms)
    fun toggleShuffle() = player.setShuffle(!player.state.value.shuffle)
    fun cycleRepeat() = player.cycleRepeat()
    fun skipTo(index: Int) = player.skipToQueueItem(index)
    fun removeFromQueue(index: Int) = player.removeFromQueue(index)
    fun moveInQueue(from: Int, to: Int) = player.moveInQueue(from, to)
    fun stop() = player.stop()

    /** The playing song's key in playlists and favourites. */
    private val currentKey: String? get() = player.state.value.current?.uri?.let(Track::libraryUri)

    fun toggleFavourite() {
        val key = currentKey ?: return
        val now = !state.value.favourite
        val raw = player.state.value.current?.uri
        viewModelScope.launch {
            playlistRepository.setFavourite(key, now)
            // An older entry saved under the other spelling goes too.
            if (!now && raw != null && raw != key) playlistRepository.setFavourite(raw, false)
        }
    }

    /** Whether the playing song is already in [playlist]. */
    fun currentIsIn(playlist: Playlist): Boolean {
        val key = currentKey ?: return false
        return playlist.trackUris.any { Track.libraryUri(it) == key }
    }

    /** Adds the playing song at the end of [playlist]; false when it was already there. */
    fun addCurrentToPlaylist(playlist: Playlist): Boolean {
        val key = currentKey ?: return false
        if (currentIsIn(playlist)) return false
        viewModelScope.launch { playlistRepository.addToPlaylist(playlist.id, listOf(key)) }
        return true
    }

    fun createPlaylistWithCurrent(name: String) {
        val key = currentKey ?: return
        viewModelScope.launch { playlistRepository.createPlaylist(name, listOf(key)) }
    }

    /**
     * A downloaded song opened from Home or Downloads: it plays with the other downloaded songs
     * after it, as one list. A file the library can't see yet plays on its own.
     */
    fun playDownload(download: Download) {
        val uri = download.contentUri ?: return
        viewModelScope.launch {
            val tracks = library.tracks.filterNotNull().first()
            val id = Track.idFromUri(uri)
            val downloaded = tracks.filter { it.fromPullClip }
            val index = downloaded.indexOfFirst { it.id == id && id > 0 }
            if (index >= 0) {
                player.play(downloaded, index)
            } else {
                player.play(listOf(Track(id = id, uri = uri, title = download.title, durationMs = download.durationMs ?: 0, mimeType = download.mimeType)))
            }
        }
    }
}

/** The equalizer page. */
@HiltViewModel
class EqualizerViewModel @Inject constructor(private val effects: AudioEffects) : ViewModel() {
    val settings: StateFlow<AudioEffectsSettings> = effects.settings
    val info: StateFlow<EqualizerInfo?> = effects.info

    fun setEnabled(enabled: Boolean) = effects.update { it.copy(enabled = enabled) }

    fun usePreset(index: Int) = effects.update { it.copy(preset = index) }

    /** Moving a band leaves any preset: its levels become the starting point. */
    fun setBand(band: Int, level: Int) = effects.update { s ->
        val bands = info.value?.bandFrequencies?.size ?: return@update s
        val base = if (s.preset >= 0) effects.presetLevels(s.preset) else s.bandLevels
        val levels = List(bands) { base.getOrElse(it) { 0 } }.toMutableList().also { it[band] = level }
        s.copy(preset = -1, bandLevels = levels)
    }

    fun setBassBoost(strength: Int) = effects.update { it.copy(bassBoost = strength) }
    fun setVirtualizer(strength: Int) = effects.update { it.copy(virtualizer = strength) }

    /** Flat bands, default bass boost, no surround. */
    fun reset() = effects.update { AudioEffectsSettings(enabled = it.enabled) }

    /** The level each band shows now: from the preset when one is chosen. */
    fun levels(s: AudioEffectsSettings, bands: Int): List<Int> {
        val base = if (s.preset >= 0) effects.presetLevels(s.preset) else s.bandLevels
        return List(bands) { base.getOrElse(it) { 0 } }
    }
}
