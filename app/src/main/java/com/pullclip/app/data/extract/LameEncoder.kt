package com.pullclip.app.data.extract

import java.io.Closeable

/**
 * LAME's MP3 encoder (built from src/main/cpp): interleaved 16-bit PCM in, MP3 frames out,
 * constant [kbps]. Not thread-safe; [close] it when done.
 */
class LameEncoder(sampleRate: Int, val channels: Int, kbps: Int = DEFAULT_KBPS) : Closeable {

    init {
        require(channels == 1 || channels == 2) { "LAME takes mono or stereo" }
    }

    private var handle = nativeInit(sampleRate, channels, kbps, QUALITY)
        .also { check(it != 0L) { "LAME didn't accept $sampleRate Hz, $channels channels" } }

    /** Encodes [frames] frames of [pcm] into [out]; returns the bytes written there. */
    fun encode(pcm: ShortArray, frames: Int, out: ByteArray): Int =
        nativeEncode(handle, pcm, frames, out).also { check(it >= 0) { "LAME error $it" } }

    /** The last frames; returns the bytes written to [out] (at least 7200 bytes long). */
    fun flush(out: ByteArray): Int = nativeFlush(handle, out).also { check(it >= 0) { "LAME error $it" } }

    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0
    }

    companion object {
        const val DEFAULT_KBPS = 192

        /** LAME's own default: good quality at a good speed. */
        private const val QUALITY = 5

        init {
            System.loadLibrary("pullclip_lame")
        }

        /** Room [encode] needs for [frames] frames, as LAME advises. */
        fun outputSize(frames: Int) = frames * 5 / 4 + 7200

        @JvmStatic private external fun nativeInit(sampleRate: Int, channels: Int, kbps: Int, quality: Int): Long
        @JvmStatic private external fun nativeEncode(handle: Long, pcm: ShortArray, frames: Int, out: ByteArray): Int
        @JvmStatic private external fun nativeFlush(handle: Long, out: ByteArray): Int
        @JvmStatic private external fun nativeClose(handle: Long)
    }
}
