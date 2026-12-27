package com.pullclip.app.data.music

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.Size
import androidx.core.net.toUri
import com.pullclip.app.data.db.ArtworkEntity
import com.pullclip.app.data.db.MusicDao
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.model.TrackInfo
import com.pullclip.app.domain.repository.ArtworkRepository
import com.pullclip.app.domain.repository.MusicPreferences
import com.pullclip.app.domain.repository.TrackInfoLookup
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Covers saved under the app's files (files/artwork), so each is found once and works offline:
 * first the picture inside the song file, then (if allowed) the iTunes Search API's.
 * A song with neither is remembered as such and tried again after [RETRY_AFTER_MS].
 */
@Singleton
class LocalArtworkRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: MusicDao,
    private val lookup: TrackInfoLookup,
    private val preferences: MusicPreferences,
    private val client: OkHttpClient,
) : ArtworkRepository {

    private val dir by lazy { File(context.filesDir, "artwork").apply { mkdirs() } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** One search per song at a time, however many views ask for its cover. */
    private val inFlight = ConcurrentHashMap<String, Deferred<ArtworkEntity>>()

    override suspend fun artworkPath(track: Track): String? = entry(track).path?.takeIf { File(it).exists() }

    override suspend fun foundInfo(track: Track): TrackInfo? {
        val entry = entry(track)
        val title = entry.foundTitle ?: return null
        val artist = entry.foundArtist ?: return null
        return TrackInfo(title, artist, entry.foundAlbum, artworkUrl = entry.path.orEmpty())
    }

    override suspend fun forgetMisses() = dao.forgetArtworkMisses()

    override suspend fun clear() {
        dao.clearArtwork()
        withContext(Dispatchers.IO) { dir.listFiles()?.forEach { it.delete() } }
    }

    private suspend fun entry(track: Track): ArtworkEntity {
        val key = keyOf(track)
        dao.artwork(key)?.let { saved ->
            val fresh = saved.path?.let { File(it).exists() } ?: (System.currentTimeMillis() - saved.checkedAt < RETRY_AFTER_MS)
            if (fresh) return saved
        }
        val job = inFlight.getOrPut(key) { scope.async { find(track, key).also { dao.saveArtwork(it) } } }
        return try { job.await() } finally { inFlight.remove(key, job) }
    }

    private suspend fun find(track: Track, key: String): ArtworkEntity {
        val now = System.currentTimeMillis()
        val file = File(dir, "$key.jpg")
        if (saveEmbedded(track, file)) return ArtworkEntity(key, file.path, null, null, null, now)
        if (preferences.onlineArtwork.value) {
            val info = try {
                lookup.lookup(track.title, track.artist)
            } catch (e: IOException) {
                // Offline or refused: no cover for now, but ask again in a while, not in a week.
                return ArtworkEntity(key, null, null, null, null, now - RETRY_AFTER_MS + RETRY_FAILED_AFTER_MS)
            }
            if (info != null && download(info.artworkUrl, file)) {
                return ArtworkEntity(key, file.path, info.title, info.artist, info.album, now)
            }
        }
        return ArtworkEntity(key, null, null, null, null, now)
    }

    /** The picture inside the song file, scaled to fit [COVER_SIZE]. */
    private fun saveEmbedded(track: Track, file: File): Boolean = runCatching {
        val bitmap = context.contentResolver.loadThumbnail(track.uri.toUri(), Size(COVER_SIZE, COVER_SIZE), null)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        bitmap.recycle()
        true
    }.getOrDefault(false)

    private fun download(url: String, file: File): Boolean = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return false
            val bytes = response.body.bytes()
            if (bytes.size < MIN_IMAGE_BYTES) return false
            val temp = File(dir, "${file.name}.part")
            temp.writeBytes(bytes)
            temp.renameTo(file)
        }
    }.onFailure { Log.i(TAG, "Cover download failed: ${it.javaClass.simpleName}") }.getOrDefault(false)

    companion object {
        /** The cover already saved for [track], without looking for one. */
        fun savedFile(context: Context, track: Track): File? =
            File(context.filesDir, "artwork/${keyOf(track)}.jpg").takeIf { it.exists() }

        private const val TAG = "Artwork"
        private const val COVER_SIZE = 600
        private const val JPEG_QUALITY = 90
        private const val MIN_IMAGE_BYTES = 512
        private const val RETRY_AFTER_MS = 7L * 24 * 60 * 60 * 1000
        private const val RETRY_FAILED_AFTER_MS = 30L * 60 * 1000

        /** The phone's index id when known; otherwise a hash of the URI. Safe as a file name. */
        private fun keyOf(track: Track): String = if (track.id > 0) "t${track.id}" else "u" + MessageDigest.getInstance("SHA-1")
            .digest(track.uri.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    }
}
