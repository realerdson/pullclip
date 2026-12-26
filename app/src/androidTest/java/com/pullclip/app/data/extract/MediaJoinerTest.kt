package com.pullclip.app.data.extract

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pullclip.app.domain.model.DownloadError
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The parts are made here with the phone's own encoders: an H.264 picture-only MP4 and an
 * AAC sound-only M4A, as yt-dlp leaves them when it downloads picture and sound apart.
 */
@RunWith(AndroidJUnit4::class)
class MediaJoinerTest {

    private val joiner = MediaJoiner()
    private lateinit var folder: File
    private lateinit var picture: File
    private lateinit var sound: File

    @Before
    fun makeParts() {
        folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "joiner-test").apply {
            deleteRecursively()
            mkdirs()
        }
        picture = File(folder, "media.f137.mp4").also(::encodePicture)
        sound = File(folder, "media.f140.m4a").also(::encodeSound)
    }

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun joinsPictureAndSoundIntoOneMp4() {
        val joined = joiner.join(listOf(picture, sound), File(folder, "joined.mp4"), audioOnly = false)

        val tracks = tracksOf(joined)
        assertEquals(listOf("audio/mp4a-latm", "video/avc"), tracks.keys.sorted())
        tracks.values.forEach { assertTrue("about a second long: $it", it in 800_000L..1_200_000L) }
    }

    @Test
    fun takesTheSoundOutOfAVideo() {
        val video = joiner.join(listOf(picture, sound), File(folder, "video.mp4"), audioOnly = false)
        assertTrue(joiner.needsJoining(video, audioOnly = true))

        val audio = joiner.join(listOf(video), File(folder, "joined.m4a"), audioOnly = true)

        assertEquals(listOf("audio/mp4a-latm"), tracksOf(audio).keys.toList())
    }

    @Test
    fun leavesFilesThatAreAlreadyRightAlone() {
        assertFalse(joiner.needsJoining(sound, audioOnly = true))
        assertFalse(joiner.needsJoining(picture, audioOnly = false))
    }

    @Test
    fun failsWhenThereIsNoSoundToKeep() {
        val output = File(folder, "joined.m4a")
        try {
            joiner.join(listOf(picture), output, audioOnly = true)
            fail("expected an error")
        } catch (e: DownloadError.ExtractFailed) {
            assertFalse(output.exists())
        }
    }

    /** Each track's mime type and length in microseconds. */
    private fun tracksOf(file: File): Map<String, Long> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            return (0 until extractor.trackCount).associate {
                val format = extractor.getTrackFormat(it)
                format.getString(MediaFormat.KEY_MIME)!! to format.getLong(MediaFormat.KEY_DURATION)
            }
        } finally {
            extractor.release()
        }
    }

    private fun encodePicture(file: File) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val frame = ByteArray(WIDTH * HEIGHT * 3 / 2) { 100 }
        encode(format, file, FPS) { index, buffer ->
            buffer.put(frame, 0, minOf(frame.size, buffer.remaining()))
            index * 1_000_000L / FPS
        }
    }

    private fun encodeSound(file: File) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
        }
        val chunk = ByteArray(SAMPLES * 2)
        encode(format, file, RATE / SAMPLES + 1) { index, buffer ->
            buffer.put(chunk, 0, minOf(chunk.size, buffer.remaining()))
            index * SAMPLES * 1_000_000L / RATE
        }
    }

    /** Encodes [count] inputs filled by [fill] (which returns each one's time) into [file]. */
    private fun encode(format: MediaFormat, file: File, count: Int, fill: (Int, java.nio.ByteBuffer) -> Long) {
        val codec = MediaCodec.createEncoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var fed = 0
        var track = -1
        var done = false
        while (!done) {
            if (fed <= count) {
                val input = codec.dequeueInputBuffer(TIMEOUT)
                if (input >= 0) {
                    if (fed == count) {
                        codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        val buffer = codec.getInputBuffer(input)!!.apply { clear() }
                        val time = fill(fed, buffer)
                        codec.queueInputBuffer(input, 0, buffer.position(), time, 0)
                    }
                    fed++
                }
            }
            val output = codec.dequeueOutputBuffer(info, TIMEOUT)
            when {
                output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                output >= 0 -> {
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (info.size > 0 && !isConfig) muxer.writeSampleData(track, codec.getOutputBuffer(output)!!, info)
                    codec.releaseOutputBuffer(output, false)
                    done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                }
            }
        }
        codec.stop()
        codec.release()
        muxer.stop()
        muxer.release()
    }

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 240
        const val FPS = 30
        const val RATE = 44_100
        const val SAMPLES = 1024
        const val TIMEOUT = 10_000L
    }
}
