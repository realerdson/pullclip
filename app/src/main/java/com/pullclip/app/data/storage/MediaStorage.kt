package com.pullclip.app.data.storage

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.net.toUri
import com.pullclip.app.domain.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes downloads into shared storage through MediaStore (Scoped Storage), so no storage
 * permission is needed: Movies/PullClip, Music/PullClip, Pictures/PullClip or Download/PullClip.
 */
@Singleton
class MediaStorage @Inject constructor(@ApplicationContext private val context: Context) {
    private val resolver get() = context.contentResolver

    /** Creates a hidden (pending) entry; call [publish] when the bytes are all written. */
    fun createPending(fileName: String, mimeType: String, kind: MediaKind): Uri {
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val (collection, directory) = when (kind) {
            MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(volume) to Environment.DIRECTORY_MOVIES
            MediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(volume) to Environment.DIRECTORY_MUSIC
            MediaKind.IMAGE -> MediaStore.Images.Media.getContentUri(volume) to Environment.DIRECTORY_PICTURES
            MediaKind.OTHER -> MediaStore.Downloads.getContentUri(volume) to Environment.DIRECTORY_DOWNLOADS
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/PullClip")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return resolver.insert(collection, values) ?: throw IOException("Couldn't create the file in shared storage")
    }

    /** Opens [uri] to append to what is there, or emptied first to write from the start. */
    fun openOutput(uri: Uri, append: Boolean): OutputStream =
        resolver.openOutputStream(uri, if (append) "wa" else "wt")
            ?: throw IOException("Couldn't open the file for writing")

    /**
     * Bytes actually on disk for [uri], or null when the entry is gone (the user deleted it, or
     * the system cleared an expired pending file). The disk is the truth for resuming, not Room.
     */
    @SuppressLint("Recycle") // closed by use {}; lint misses it on a nullable descriptor
    fun sizeOf(uri: Uri): Long? = runCatching {
        resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    }.getOrNull()?.takeIf { it >= 0 }

    /**
     * Pushes back the expiry of a pending (unfinished) file. Android deletes pending files about
     * a week after they were last marked pending, which would throw away a long-paused download.
     * Returns false when the file is already gone.
     */
    fun renewPending(uri: Uri): Boolean = runCatching {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }
        resolver.update(uri, values, null, null) > 0
    }.getOrDefault(false)

    fun publish(uri: Uri) {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        resolver.update(uri, values, null, null)
    }

    fun delete(uri: String) {
        runCatching { resolver.delete(uri.toUri(), null, null) }
    }

    fun readDurationMs(uri: Uri): Long? = runCatching {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
    }.getOrNull()
}
