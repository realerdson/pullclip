package com.pullclip.app.presentation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.groupIntoPosts
import com.pullclip.app.presentation.components.DownloadActions
import com.pullclip.app.presentation.screens.downloads.DownloadFilter
import com.pullclip.app.presentation.screens.downloads.DownloadsContent
import com.pullclip.app.presentation.screens.downloads.DownloadsUiState
import com.pullclip.app.presentation.theme.PullClipTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole Downloads screen, driven by its state. */
@RunWith(AndroidJUnit4::class)
class DownloadsContentTest {
    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = DownloadActions(
        onOpen = { calls += "open ${it.id}" }, onCancel = {}, onRetry = {}, onPause = {}, onResume = {}, onDelete = {},
    )

    private fun show(state: DownloadsUiState) = compose.setContent {
        PullClipTheme(darkTheme = false) {
            DownloadsContent(state, onFilterChange = { calls += "filter $it" }, actions = actions)
        }
    }

    private fun download(id: Long, title: String, kind: MediaKind) = Download(
        id = id, sourceUrl = "https://example.com/$id", title = title, fileName = "$id", mimeType = "video/mp4",
        kind = kind, totalBytes = 1_000, downloadedBytes = 1_000, status = DownloadStatus.COMPLETED,
        contentUri = "content://media/$id", durationMs = null, note = null, createdAt = id,
    )

    @Test fun aPhotoPostIsOneCardThatShowsEachPhoto() {
        val photos = (1L..3L).map {
            download(it, "Trip $it", MediaKind.IMAGE).copy(mimeType = "image/jpeg", batchId = 1, postTitle = "Trip")
        }
        show(DownloadsUiState.Content(DownloadFilter.ALL, photos.reversed().groupIntoPosts()))

        compose.onNodeWithText("Trip").assertIsDisplayed()
        compose.onNodeWithText("3 photos", substring = true).assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Trip 2").assertCountEquals(0)

        compose.onNodeWithText("Show").performClick()
        compose.onNodeWithContentDescription("Trip 2").performClick()
        assertEquals(listOf("open 2"), calls)
    }

    @Test fun nothingYetExplainsWhereFilesGo() {
        show(DownloadsUiState.Empty)
        compose.onNodeWithText("Your downloads live here").assertIsDisplayed()
    }

    @Test fun listsDownloadsAndOpensOne() {
        show(DownloadsUiState.Content(DownloadFilter.ALL, listOf(download(1, "Clip", MediaKind.VIDEO), download(2, "Song", MediaKind.AUDIO)).groupIntoPosts()))
        compose.onNodeWithText("All").assertIsSelected()
        compose.onNodeWithText("Song").assertIsDisplayed().performClick()
        assertEquals(listOf("open 2"), calls)
    }

    @Test fun filtersReportTheChoice() {
        show(DownloadsUiState.Content(DownloadFilter.ALL, listOf(download(1, "Clip", MediaKind.VIDEO)).groupIntoPosts()))
        compose.onNodeWithText("Audio").performClick()
        assertEquals(listOf("filter AUDIO"), calls)
    }

    @Test fun anEmptyFilterSaysSo() {
        show(DownloadsUiState.Content(DownloadFilter.AUDIO, emptyList()))
        compose.onNodeWithText("Audio").assertIsSelected()
        compose.onNodeWithText("Nothing in this category").assertIsDisplayed()
    }
}
