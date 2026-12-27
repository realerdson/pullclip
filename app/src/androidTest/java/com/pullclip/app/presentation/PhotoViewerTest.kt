package com.pullclip.app.presentation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.screens.gallery.PhotoViewer
import com.pullclip.app.presentation.theme.PullClipTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Swiping between photos, and zooming one without turning the page. */
@RunWith(AndroidJUnit4::class)
class PhotoViewerTest {
    @get:Rule val compose = createComposeRule()

    private val photos = (1L..3L).map {
        Download(
            id = it, sourceUrl = "https://cdn.example/$it.jpg", title = "Trip $it", fileName = "Trip $it.jpg", mimeType = "image/jpeg",
            kind = MediaKind.IMAGE, totalBytes = 1_000, downloadedBytes = 1_000, status = DownloadStatus.COMPLETED,
            contentUri = "content://media/$it", durationMs = null, note = null, createdAt = it, batchId = 1, postTitle = "Trip",
        )
    }
    private val deleted = mutableListOf<Long>()

    private fun show(start: Int = 0) = compose.setContent {
        PullClipTheme(darkTheme = false) { PhotoViewer(photos, start, onBack = {}, onDelete = { deleted += it }) }
    }

    @Test fun opensAtThePhotoTappedAndSwipesToTheNext() {
        show(start = 1)
        compose.onNodeWithText("2 / 3").assertIsDisplayed()
        compose.onNodeWithText("Trip 2").assertIsDisplayed()

        compose.onNodeWithContentDescription("Trip 2").performTouchInput { swipeLeft() }
        compose.onNodeWithText("3 / 3").assertIsDisplayed()
    }

    @Test fun aZoomedPhotoPansInsteadOfTurningThePage() {
        show()
        compose.onNodeWithContentDescription("Trip 1").performTouchInput { doubleClick() }
        compose.onNodeWithContentDescription("Trip 1").performTouchInput { swipeLeft() }
        // Still the first photo: zoomed, the swipe panned it.
        compose.onNodeWithText("1 / 3").assertIsDisplayed()

        // Back to normal size, a swipe turns the page again.
        compose.onNodeWithContentDescription("Trip 1").performTouchInput { doubleClick() }
        compose.onNodeWithContentDescription("Trip 1").performTouchInput { swipeLeft() }
        compose.onNodeWithText("2 / 3").assertIsDisplayed()
    }

    @Test fun deleteAsksFirst() {
        show()
        compose.onNodeWithContentDescription("Delete").performClick()
        compose.onNodeWithText("Delete this download?", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf(1L), deleted)
    }
}
