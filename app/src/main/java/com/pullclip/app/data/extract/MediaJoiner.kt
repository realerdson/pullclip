package com.pullclip.app.data.extract

import android.annotation.SuppressLint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.ExtractFailure
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Joins what yt-dlp downloaded into one file with Android's own MediaExtractor and MediaMuxer:
 * a picture and a sound part into one MP4, or the sound of a video into an M4A. Nothing is
 * re-encoded, so it is quick, but the tracks must be ones MP4 can hold (H.264/H.265/AV1 and AAC):
 * the format choices in [YtDlpExtractor] ask for those.
 *
 * PullClip doesn't use ffmpeg for this: the ffmpeg youtubedl-android ships can't start on phones
 * with 16 KB memory pages, and it would add about 35 MB to the app.
 */
@Singleton
class MediaJoiner @Inject constructor() {

    /** Whether [file], the only part, must be rewritten to be saved as asked. */
    fun needsJoining(file: File, audioOnly: Boolean): Boolean =
        if (audioOnly) hasTrack(file, "video/") else isTransportStream(file)

    /** Whether [file] holds a sound track. */
    fun hasSound(file: File): Boolean = hasTrack(file, "audio/")

    /**
     * Copies the first picture track (unless [audioOnly]) and the first sound track found in
     * [parts] into [output], as MP4. Throws [DownloadError.ExtractFailed] when they can't be.
     */
    @SuppressLint("WrongConstant") // Extractor sample flags match the codec buffer flags.
    fun join(parts: List<File>, output: File, audioOnly: Boolean): File {
        val needed = parts.sumOf { it.length() }
        if (output.parentFile?.let { it.usableSpace < needed } == true) throw IOException("No space left on device")
        output.delete()

        val sources = mutableListOf<Source>()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            var hasVideo = false
            var hasAudio = false
            var rotation = 0
            var bufferSize = DEFAULT_BUFFER
            val picked = mutableListOf<Triple<Source, Int, MediaFormat>>()
            for (part in parts) {
                val extractor = MediaExtractor().apply { setDataSource(part.absolutePath) }
                val source = Source(extractor)
                sources += source
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    val take = when {
                        mime.startsWith("video/") -> !audioOnly && !hasVideo
                        mime.startsWith("audio/") -> !hasAudio
                        else -> false
                    }
                    if (!take) continue
                    if (mime.startsWith("video/")) {
                        hasVideo = true
                        if (format.containsKey(MediaFormat.KEY_ROTATION)) rotation = format.getInteger(MediaFormat.KEY_ROTATION)
                    } else {
                        hasAudio = true
                    }
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        bufferSize = maxOf(bufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    }
                    extractor.selectTrack(i)
                    source.selected = true
                    picked += Triple(source, i, format)
                }
            }
            if (if (audioOnly) !hasAudio else !(hasVideo || hasAudio)) {
                throw DownloadError.ExtractFailed(ExtractFailure.NO_FILE, "nothing to join")
            }

            val mux = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            if (rotation != 0) mux.setOrientationHint(rotation)
            for ((source, track, format) in picked) source.targets[track] = mux.addTrack(format)
            mux.start()
            started = true

            // Writes samples in time order across the parts, so picture and sound are interleaved.
            val buffer = ByteBuffer.allocateDirect(bufferSize)
            val info = MediaCodec.BufferInfo()
            val active = sources.filter { it.selected }.toMutableList()
            while (active.isNotEmpty()) {
                val next = active.minBy { it.extractor.sampleTime.let { t -> if (t < 0) Long.MAX_VALUE else t } }
                val extractor = next.extractor
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    active.remove(next)
                    continue
                }
                val target = next.targets[extractor.sampleTrackIndex]
                if (target != null) {
                    info.set(0, size, maxOf(extractor.sampleTime, 0L), extractor.sampleFlags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    mux.writeSampleData(target, buffer, info)
                }
                if (!extractor.advance()) active.remove(next)
            }
            mux.stop()
            started = false
            return output
        } catch (e: IllegalStateException) {
            output.delete()
            throw DownloadError.ExtractFailed(ExtractFailure.UNSUPPORTED, "couldn't join the parts")
        } catch (e: IllegalArgumentException) {
            output.delete()
            throw DownloadError.ExtractFailed(ExtractFailure.UNSUPPORTED, "couldn't join the parts")
        } catch (e: IOException) {
            // A part yt-dlp left can't be read; downloading it again won't help.
            output.delete()
            throw DownloadError.ExtractFailed(ExtractFailure.OTHER, "couldn't read a part")
        } catch (e: Throwable) {
            output.delete()
            throw e
        } finally {
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            sources.forEach { runCatching { it.extractor.release() } }
        }
    }

    private fun hasTrack(file: File, mimePrefix: String): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).any {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(mimePrefix) == true
            }
        } catch (e: IOException) {
            false
        } finally {
            extractor.release()
        }
    }

    /** yt-dlp saves HLS streams as MPEG-TS, which galleries don't play as .mp4. */
    private fun isTransportStream(file: File): Boolean {
        if (file.length() < TS_PACKET * 2) return false
        return file.inputStream().use { input ->
            val head = ByteArray(TS_PACKET + 1)
            input.read(head) == head.size && head[0] == TS_SYNC && head[TS_PACKET] == TS_SYNC
        }
    }

    private class Source(val extractor: MediaExtractor) {
        var selected = false
        val targets = mutableMapOf<Int, Int>()
    }

    private companion object {
        const val DEFAULT_BUFFER = 4 * 1024 * 1024
        const val TS_PACKET = 188
        const val TS_SYNC: Byte = 0x47
    }
}
