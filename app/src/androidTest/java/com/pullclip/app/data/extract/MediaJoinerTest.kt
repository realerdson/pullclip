package com.pullclip.app.data.extract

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
 * The parts are made with the phone's own encoders ([TestMedia]): an H.264 picture-only MP4
 * and an AAC sound-only M4A, as yt-dlp leaves them when it downloads picture and sound apart.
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
        picture = File(folder, "media.f137.mp4").also(TestMedia::encodePicture)
        sound = File(folder, "media.f140.m4a").also(TestMedia::encodeSound)
    }

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun joinsPictureAndSoundIntoOneMp4() {
        val joined = joiner.join(listOf(picture, sound), File(folder, "joined.mp4"), audioOnly = false)

        val tracks = TestMedia.tracksOf(joined)
        assertEquals(listOf("audio/mp4a-latm", "video/avc"), tracks.keys.sorted())
        tracks.values.forEach { assertTrue("about a second long: $it", it in 800_000L..1_200_000L) }
    }

    @Test
    fun takesTheSoundOutOfAVideo() {
        val video = joiner.join(listOf(picture, sound), File(folder, "video.mp4"), audioOnly = false)
        assertTrue(joiner.needsJoining(video, audioOnly = true))

        val audio = joiner.join(listOf(video), File(folder, "joined.m4a"), audioOnly = true)

        assertEquals(listOf("audio/mp4a-latm"), TestMedia.tracksOf(audio).keys.toList())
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
}
