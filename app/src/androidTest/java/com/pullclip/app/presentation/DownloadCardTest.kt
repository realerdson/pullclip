package com.pullclip.app.presentation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.components.DownloadActions
import com.pullclip.app.presentation.components.DownloadCard
import com.pullclip.app.presentation.theme.PullClipTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The download card shows the right controls for each state and reports taps to its actions. */
@RunWith(AndroidJUnit4::class)
class DownloadCardTest {
    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = DownloadActions(
        onOpen = { calls += "open" },
        onCancel = { calls += "cancel" },
        onRetry = { calls += "retry" },
        onPause = { calls += "pause" },
        onResume = { calls += "resume" },
        onDelete = { calls += "delete" },
    )

    private fun download(status: DownloadStatus, downloaded: Long = 250, note: DownloadNote? = null) = Download(
        id = 1, sourceUrl = "https://example.com/clip.mp4", title = "Clip", fileName = "clip.mp4",
        mimeType = "video/mp4", kind = MediaKind.VIDEO, totalBytes = 1_000, downloadedBytes = downloaded,
        status = status, contentUri = null, durationMs = null, note = note, createdAt = 0,
    )

    private fun show(download: Download) = compose.setContent {
        PullClipTheme(darkTheme = false) { DownloadCard(download, actions) }
    }

    @Test fun runningShowsProgressAndPauses() {
        show(download(DownloadStatus.RUNNING))
        compose.onNodeWithText("25%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("pause"), calls)
    }

    @Test fun pausedShowsPausedAndResumes() {
        show(download(DownloadStatus.PAUSED))
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onNodeWithContentDescription("Resume").performClick()
        assertEquals(listOf("resume"), calls)
    }

    @Test fun runningMenuOffersPauseCancelAndDelete() {
        show(download(DownloadStatus.RUNNING))
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Pause").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("cancel"), calls)
    }

    @Test fun completedPlays() {
        show(download(DownloadStatus.COMPLETED, downloaded = 1_000))
        compose.onNodeWithText("Download completed").assertIsDisplayed()
        compose.onNodeWithText("Play").performClick()
        assertEquals(listOf("open"), calls)
    }

    @Test fun completedPictureOpens() {
        show(download(DownloadStatus.COMPLETED, downloaded = 1_000).copy(kind = MediaKind.IMAGE, mimeType = "image/jpeg"))
        compose.onNodeWithText("Play").assertDoesNotExist()
        compose.onNodeWithText("Open").performClick()
        assertEquals(listOf("open"), calls)
    }

    @Test fun queuedShowsWhyItIsWaiting() {
        show(download(DownloadStatus.QUEUED, note = DownloadNote.ConnectionLost))
        compose.onNodeWithText("Connection lost. Retrying…").assertIsDisplayed()
    }

    @Test fun failedShowsAnHttpErrorWithItsCode() {
        show(download(DownloadStatus.FAILED, note = DownloadNote.HttpError(404)))
        compose.onNodeWithText("The server answered with an error (404).").assertIsDisplayed()
    }

    @Test fun failedShowsTheReasonAndRetries() {
        show(download(DownloadStatus.FAILED, note = DownloadNote.StorageFull))
        compose.onNodeWithText("Your storage is full. Free up space, then tap Retry.").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(listOf("retry"), calls)
    }
}
