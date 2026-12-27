package com.pullclip.app.data.music

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import com.pullclip.app.di.ApplicationScope
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.repository.MusicLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Songs from the phone's media index. Read once when first asked for, then again whenever the
 * index changes (a download finishes, a file is deleted). Without the read-audio permission the
 * index still lists the files PullClip itself saved.
 */
@Singleton
class MediaStoreMusicLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) : MusicLibrary {

    private val _tracks = MutableStateFlow<List<Track>?>(null)
    override val tracks: StateFlow<List<Track>?> = _tracks.asStateFlow()

    private val _hasFullAccess = MutableStateFlow(checkAccess())
    override val hasFullAccess: StateFlow<Boolean> = _hasFullAccess.asStateFlow()

    private var observing = false
    private var pending: Job? = null

    init {
        refresh()
    }

    override fun refresh() {
        _hasFullAccess.value = checkAccess()
        if (!observing) {
            observing = true
            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = schedule(CHANGE_DELAY_MS)
                },
            )
        }
        schedule(0)
    }

    /** Several changes in a row (a post of files) cause one read. */
    private fun schedule(delayMs: Long) {
        pending?.cancel()
        pending = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            _tracks.value = runCatching { query() }
                .onFailure { Log.w(TAG, "Couldn't read the music library: ${it.javaClass.simpleName}") }
                .getOrDefault(_tracks.value ?: emptyList())
        }
    }

    private fun checkAccess(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("Recycle") // closed by use {}; lint misses it on a nullable cursor
    private fun query(): List<Track> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        // Music, plus anything in PullClip's folder; not ringtones, alarms or voice notes.
        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?)"
        val args = arrayOf("${Track.PULLCLIP_FOLDER}%")
        val tracks = mutableListOf<Track>()
        context.contentResolver.query(collection, projection, selection, args, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val duration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val path = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val added = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val size = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val mime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val name = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val mediaId = c.getLong(id)
                val folder = c.getString(path).orEmpty()
                tracks += Track(
                    id = mediaId,
                    uri = ContentUris.withAppendedId(collection, mediaId).toString(),
                    title = c.getString(title)?.takeIf { it.isNotBlank() } ?: c.getString(name)?.substringBeforeLast('.').orEmpty(),
                    artist = c.getString(artist)?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING },
                    // Files with no album tag get their folder's name as album: not a real album.
                    album = c.getString(album)?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING || folder.trimEnd('/').endsWith(it) },
                    albumId = c.getLong(albumId),
                    durationMs = c.getLong(duration),
                    folder = folder,
                    dateAddedSec = c.getLong(added),
                    sizeBytes = c.getLong(size),
                    mimeType = c.getString(mime).orEmpty(),
                )
            }
        }
        return tracks
    }

    private companion object {
        const val TAG = "MusicLibrary"
        const val CHANGE_DELAY_MS = 600L
    }
}
