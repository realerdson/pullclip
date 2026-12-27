package com.pullclip.app.data.extract

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/** Short test media made with the phone's own encoders: about a second of H.264 or AAC. */
object TestMedia {
    /** Each track's mime type and length in microseconds. */
    fun tracksOf(file: File): Map<String, Long> {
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

    fun encodePicture(file: File) {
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

    fun encodeSound(file: File) {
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
    fun encode(format: MediaFormat, file: File, count: Int, fill: (Int, java.nio.ByteBuffer) -> Long) {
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

    private const val WIDTH = 320
    private const val HEIGHT = 240
    private const val FPS = 30
    private const val RATE = 44_100
    private const val SAMPLES = 1024
    private const val TIMEOUT = 10_000L
}
