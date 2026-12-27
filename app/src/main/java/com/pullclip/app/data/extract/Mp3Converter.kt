package com.pullclip.app.data.extract

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.ExtractFailure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns the sound of a file (an M4A, a WebM, or a video) into an MP3: Android's own decoder
 * makes PCM, and [LameEncoder] encodes it at 192 kbit/s. Takes a few seconds per minute of sound.
 */
@Singleton
class Mp3Converter @Inject constructor() {

    /** Writes the first sound track of [input] to [output] as MP3. Stops when its coroutine is cancelled. */
    suspend fun convert(input: File, output: File): File {
        output.delete()
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: LameEncoder? = null
        try {
            extractor.setDataSource(input.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw DownloadError.ExtractFailed(ExtractFailure.NO_FILE, "no sound to convert")
            val format = extractor.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                // 192 kbit/s is 24 KB a second.
                val needed = format.getLong(MediaFormat.KEY_DURATION) / 1_000_000 * 24_000 + SPARE_BYTES
                if ((output.parentFile?.usableSpace ?: Long.MAX_VALUE) < needed) throw IOException("No space left on device")
            }
            extractor.selectTrack(track)
            // Ask for stereo: LAME takes no more than two channels.
            format.setInteger(KEY_MAX_CHANNELS, 2)
            format.setInteger(KEY_AAC_MAX_CHANNELS, 2)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { decoder = it }
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            var pcm = ShortArray(0)
            var mp3 = ByteArray(0)
            val info = MediaCodec.BufferInfo()
            var inputDone = false

            output.outputStream().buffered().use { out ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val index = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (index >= 0) {
                            val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val now = codec.outputFormat
                        sampleRate = now.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = now.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = now.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            now.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        continue
                    }
                    if (index < 0) continue

                    val buffer = codec.getOutputBuffer(index)!!.apply {
                        position(info.offset)
                        limit(info.offset + info.size)
                    }.slice().order(ByteOrder.nativeOrder())
                    val samples = if (floatPcm) info.size / 4 else info.size / 2
                    val frames = samples / channels
                    if (frames > 0) {
                        val lame = encoder ?: LameEncoder(sampleRate, minOf(channels, 2)).also { encoder = it }
                        val outChannels = lame.channels
                        if (pcm.size < frames * outChannels) pcm = ShortArray(frames * outChannels)
                        if (floatPcm) {
                            val floats = buffer.asFloatBuffer()
                            readFrames(frames, channels, outChannels, pcm) { i -> (floats.get(i) * Short.MAX_VALUE).toInt() }
                        } else {
                            val shorts = buffer.asShortBuffer()
                            readFrames(frames, channels, outChannels, pcm) { i -> shorts.get(i).toInt() }
                        }
                        val room = LameEncoder.outputSize(frames)
                        if (mp3.size < room) mp3 = ByteArray(room)
                        out.write(mp3, 0, lame.encode(pcm, frames, mp3))
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                val lame = encoder ?: throw DownloadError.ExtractFailed(ExtractFailure.NO_FILE, "the sound was empty")
                if (mp3.size < FLUSH_BYTES) mp3 = ByteArray(FLUSH_BYTES)
                out.write(mp3, 0, lame.flush(mp3))
            }
            return output
        } catch (e: IllegalStateException) {
            // MediaCodec.CodecException too: a sound this phone can't decode.
            output.delete()
            throw DownloadError.ExtractFailed(ExtractFailure.UNSUPPORTED, "couldn't convert to MP3")
        } catch (e: IllegalArgumentException) {
            output.delete()
            throw DownloadError.ExtractFailed(ExtractFailure.UNSUPPORTED, "couldn't convert to MP3")
        } catch (e: LinkageError) {
            // The LAME library didn't load (also ExceptionInInitializerError).
            output.delete()
            throw DownloadError.ExtractFailed(ExtractFailure.OTHER, "MP3 encoder unavailable")
        } catch (e: Throwable) {
            output.delete()
            throw e
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            encoder?.close()
            extractor.release()
        }
    }

    /**
     * Copies [frames] frames of [inChannels] channels into [pcm] as [outChannels] channels.
     * More than two (5.1, if the decoder ignored the stereo request) are mixed down:
     * front left/right plus some of the centre and the back of each side.
     */
    private inline fun readFrames(frames: Int, inChannels: Int, outChannels: Int, pcm: ShortArray, sample: (Int) -> Int) {
        for (f in 0 until frames) {
            val base = f * inChannels
            if (inChannels <= 2) {
                for (c in 0 until outChannels) pcm[f * outChannels + c] = clamp(sample(base + c))
            } else {
                val centre = sample(base + 2) * MIX
                val backLeft = if (inChannels > 4) sample(base + 4) * MIX else 0f
                val backRight = if (inChannels > 5) sample(base + 5) * MIX else 0f
                pcm[f * 2] = clamp(((sample(base) + centre + backLeft) * DOWNMIX_GAIN).toInt())
                pcm[f * 2 + 1] = clamp(((sample(base + 1) + centre + backRight) * DOWNMIX_GAIN).toInt())
            }
        }
    }

    private fun clamp(value: Int): Short = value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val SPARE_BYTES = 5L * 1024 * 1024
        const val FLUSH_BYTES = 7200
        const val MIX = 0.707f
        const val DOWNMIX_GAIN = 0.6f
        const val KEY_MAX_CHANNELS = "max-output-channel-count"
        const val KEY_AAC_MAX_CHANNELS = "aac-max-output-channel_count"
    }
}
