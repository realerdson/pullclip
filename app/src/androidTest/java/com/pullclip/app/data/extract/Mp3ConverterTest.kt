package com.pullclip.app.data.extract

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pullclip.app.domain.model.DownloadError
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Converts sound made with the phone's own encoders ([TestMedia]) to MP3 with LAME. */
@RunWith(AndroidJUnit4::class)
class Mp3ConverterTest {

    private val converter = Mp3Converter()
    private lateinit var folder: File
    private lateinit var sound: File

    @Before
    fun makeSound() {
        folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "mp3-test").apply {
            deleteRecursively()
            mkdirs()
        }
        sound = File(folder, "media.f140.m4a").also(TestMedia::encodeSound)
    }

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun turnsAnM4aIntoAnMp3() = runTest {
        val mp3 = converter.convert(sound, File(folder, "joined.mp3"))

        assertIsAboutASecondOfMp3(mp3)
    }

    @Test
    fun takesTheSoundOfAVideo() = runTest {
        val picture = File(folder, "media.f137.mp4").also(TestMedia::encodePicture)
        val video = MediaJoiner().join(listOf(picture, sound), File(folder, "video.mp4"), audioOnly = false)

        val mp3 = converter.convert(video, File(folder, "joined.mp3"))

        assertIsAboutASecondOfMp3(mp3)
    }

    @Test
    fun failsWithoutSound() = runTest {
        val picture = File(folder, "media.f137.mp4").also(TestMedia::encodePicture)
        val output = File(folder, "joined.mp3")
        try {
            converter.convert(picture, output)
            fail("expected an error")
        } catch (e: DownloadError.ExtractFailed) {
            assertFalse(output.exists())
        }
    }

    private fun assertIsAboutASecondOfMp3(file: File) {
        val head = ByteArray(2).also { bytes -> file.inputStream().use { it.read(bytes) } }
        // An MPEG audio frame starts with 11 set bits (no ID3 tag is written).
        assertTrue("MP3 frame sync", head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0)
        val tracks = TestMedia.tracksOf(file)
        assertEquals(listOf("audio/mpeg"), tracks.keys.toList())
        assertTrue("about a second long: ${tracks.values}", tracks.values.single() in 800_000L..1_400_000L)
    }
}
