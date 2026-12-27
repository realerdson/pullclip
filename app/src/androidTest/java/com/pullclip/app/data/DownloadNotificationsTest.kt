package com.pullclip.app.data

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pullclip.app.data.worker.DownloadNotifications
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.ExtractFailure
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the finished and failed notices say, and which buttons they offer. */
@RunWith(AndroidJUnit4::class)
class DownloadNotificationsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before fun setUp() {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        DownloadNotifications.createChannel(context)
        manager.cancelAll()
    }

    /** Keeps a test's notice up for a look: `am instrument -e holdMs 8000 …` (the test process takes it away). */
    @After fun hold() {
        InstrumentationRegistry.getArguments().getString("holdMs")?.toLongOrNull()?.let(Thread::sleep)
    }

    private fun posted(): List<Notification> {
        // Posting is asynchronous; give the system a moment.
        repeat(20) {
            val active = manager.activeNotifications
            if (active.isNotEmpty()) return active.map { it.notification }
            Thread.sleep(100)
        }
        return emptyList()
    }

    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    private val Notification.bigText get() = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
    private val Notification.buttons get() = actions.orEmpty().map { it.title.toString() }

    @Test fun aFailureSaysWhyAndOffersRetry() {
        DownloadNotifications.showFailed(context, 1, "Space facts", DownloadNote.NetworkFailed)

        val n = posted().single()
        assertEquals(DownloadNotifications.PROBLEMS_CHANNEL_ID, n.channelId)
        assertEquals("Space facts", n.title)
        assertEquals("The connection kept dropping. Tap Retry to continue.", n.text)
        assertEquals("Download failed", n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
        assertEquals(listOf("Retry"), n.buttons)
    }

    @Test fun aPrivatePostHasNoRetry() {
        DownloadNotifications.showFailed(context, 2, "Trip", DownloadNote.ExtractError(ExtractFailure.PRIVATE))

        val n = posted().single()
        assertEquals("This post is private, so it can't be downloaded.", n.text)
        assertEquals(emptyList<String>(), n.buttons)
    }

    @Test fun fullStorageOffersAWayToFreeSpace() {
        DownloadNotifications.showFailed(context, 3, "Big video", DownloadNote.StorageFull)

        assertEquals(listOf("Retry", "Free up space"), posted().single().buttons)
    }

    @Test fun aPostWithSomeFailuresSaysHowMany() {
        DownloadNotifications.showPostResult(
            context, batchId = 10, title = "Photo gallery 14", saved = 33, count = 35, allImages = true,
            failures = listOf(11L to DownloadNote.NetworkFailed, 12L to DownloadNote.NetworkFailed),
        )

        val n = posted().single()
        assertEquals("Photo gallery 14", n.title)
        assertEquals("2 of 35 didn't download", n.text)
        assertEquals("2 of 35 didn't download\nThe connection kept dropping. Tap Retry to continue.", n.bigText)
        assertEquals(listOf("Retry"), n.buttons)
    }

    @Test fun aPostSavedWholeIsQuiet() {
        DownloadNotifications.showPostResult(context, 20, "Photo gallery 14", saved = 35, count = 35, allImages = true, failures = emptyList())

        val n = posted().single()
        assertEquals(DownloadNotifications.CHANNEL_ID, n.channelId)
        assertEquals("35 photos saved", n.text)
        assertEquals(emptyList<String>(), n.buttons)
    }
}
