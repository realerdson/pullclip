package com.pullclip.app.data.music

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.pullclip.app.domain.model.PlaybackState
import com.pullclip.app.domain.model.RepeatMode
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.repository.MusicPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MusicPlayer] over a MediaController connected to [PlaybackService]. Connects when first
 * used; commands given before the connection is up run as soon as it is.
 */
@Singleton
class MediaControllerMusicPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
) : MusicPlayer {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = mutableListOf<(MediaController) -> Unit>()
    private var queue: List<Track> = emptyList()

    override val positionMs: Long get() = controller?.currentPosition ?: 0

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queue = readQueue(player)
            publish(player)
        }
    }

    /** Connects now, so a song still playing from earlier shows up in the mini player. */
    override fun connect() = withController { }

    override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        withController { c ->
            c.shuffleModeEnabled = shuffle
            val start = if (shuffle && startIndex == 0) tracks.indices.random() else startIndex.coerceIn(tracks.indices)
            c.setMediaItems(tracks.map(::toMediaItem), start, 0)
            c.prepare()
            c.play()
        }
    }

    override fun togglePlayPause() = withController { c ->
        when {
            c.playbackState == Player.STATE_ENDED -> { c.seekTo(c.currentMediaItemIndex, 0); c.play() }
            c.playbackState == Player.STATE_IDLE -> { c.prepare(); c.play() }
            c.isPlaying -> c.pause()
            else -> c.play()
        }
    }

    override fun next() = withController { it.seekToNext() }

    /** Back to the start of the song, or to the one before when near its start. */
    override fun previous() = withController { it.seekToPrevious() }

    override fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    override fun skipToQueueItem(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0)
            c.play()
        }
    }

    override fun setShuffle(shuffle: Boolean) = withController { it.shuffleModeEnabled = shuffle }

    override fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override fun playNext(tracks: List<Track>) = withController { c ->
        if (c.mediaItemCount == 0) return@withController play(tracks)
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map(::toMediaItem))
    }

    override fun addToQueue(tracks: List<Track>) = withController { c ->
        if (c.mediaItemCount == 0) return@withController play(tracks)
        c.addMediaItems(tracks.map(::toMediaItem))
    }

    override fun removeFromQueue(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    override fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    override fun stop() = withController { c ->
        c.stop()
        c.clearMediaItems()
    }

    /** Puts a cover found after the song started into its notification. */
    override fun artworkFound(trackUri: String, path: String) = withController { c ->
        for (i in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            if (item.mediaId == trackUri && item.mediaMetadata.artworkUri == null) {
                c.replaceMediaItem(i, item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(File(path).toUri()).build()).build())
            }
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let { return action(it) }
        waiting += action
        if (connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                connecting = false
                val c = runCatching { future.get() }.onFailure { Log.w(TAG, "No player: ${it.javaClass.simpleName}") }.getOrNull()
                    ?: return@addListener waiting.clear()
                controller = c
                c.addListener(listener)
                queue = readQueue(c)
                publish(c)
                val actions = waiting.toList()
                waiting.clear()
                actions.forEach { it(c) }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun publish(player: Player) {
        _state.value = PlaybackState(
            queue = queue,
            index = if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex,
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            durationMs = player.duration.takeIf { it > 0 } ?: queue.getOrNull(player.currentMediaItemIndex)?.durationMs ?: 0,
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
        )
    }

    private fun readQueue(player: Player): List<Track> = (0 until player.mediaItemCount).map { toTrack(player.getMediaItemAt(it)) }

    private fun toMediaItem(track: Track): MediaItem {
        val cover = LocalArtworkRepository.savedFile(context, track)
        val extras = Bundle().apply {
            putLong(EXTRA_ID, track.id)
            putLong(EXTRA_ALBUM_ID, track.albumId)
            putLong(EXTRA_DURATION, track.durationMs)
            putString(EXTRA_FOLDER, track.folder)
            putLong(EXTRA_ADDED, track.dateAddedSec)
            putLong(EXTRA_SIZE, track.sizeBytes)
            putString(EXTRA_MIME, track.mimeType)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(cover?.toUri())
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(extras)
            .build()
        return MediaItem.Builder().setMediaId(track.uri).setUri(track.uri).setMediaMetadata(metadata).build()
    }

    private fun toTrack(item: MediaItem): Track {
        val m = item.mediaMetadata
        val e = m.extras
        return Track(
            id = e?.getLong(EXTRA_ID) ?: Track.idFromUri(item.mediaId),
            uri = item.mediaId,
            title = m.title?.toString().orEmpty(),
            artist = m.artist?.toString(),
            album = m.albumTitle?.toString(),
            albumId = e?.getLong(EXTRA_ALBUM_ID) ?: 0,
            durationMs = e?.getLong(EXTRA_DURATION) ?: 0,
            folder = e?.getString(EXTRA_FOLDER).orEmpty(),
            dateAddedSec = e?.getLong(EXTRA_ADDED) ?: 0,
            sizeBytes = e?.getLong(EXTRA_SIZE) ?: 0,
            mimeType = e?.getString(EXTRA_MIME).orEmpty(),
        )
    }

    private companion object {
        const val TAG = "MusicPlayer"
        const val EXTRA_ID = "pullclip.id"
        const val EXTRA_ALBUM_ID = "pullclip.albumId"
        const val EXTRA_DURATION = "pullclip.duration"
        const val EXTRA_FOLDER = "pullclip.folder"
        const val EXTRA_ADDED = "pullclip.added"
        const val EXTRA_SIZE = "pullclip.size"
        const val EXTRA_MIME = "pullclip.mime"
    }
}
