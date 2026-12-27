package com.pullclip.app.presentation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.screens.gallery.GalleryContent
import com.pullclip.app.presentation.screens.gallery.GalleryUiState
import com.pullclip.app.presentation.theme.PullClipTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GalleryContentTest {
    @get:Rule val compose = createComposeRule()

    private fun photo(id: Long) = Download(
        id = id, sourceUrl = "https://cdn.example/$id.jpg", title = "Trip $id", fileName = "Trip $id.jpg", mimeType = "image/jpeg",
        kind = MediaKind.IMAGE, totalBytes = 1_000, downloadedBytes = 1_000, status = DownloadStatus.COMPLETED,
        contentUri = "content://media/$id", durationMs = null, note = null, createdAt = id,
    )

    @Test fun showsEveryPhotoAndOpensTheOneTapped() {
        val opened = mutableListOf<Long>()
        compose.setContent {
            PullClipTheme(darkTheme = false) { GalleryContent(GalleryUiState.Ready(listOf(photo(1), photo(2))), onOpenPhoto = { opened += it.id }) }
        }
        compose.onNodeWithText("2 photos").assertIsDisplayed()
        compose.onNodeWithContentDescription("Trip 2").performClick()
        assertEquals(listOf(2L), opened)
    }

    @Test fun noPhotosYetSaysWhereTheyComeFrom() {
        compose.setContent { PullClipTheme(darkTheme = false) { GalleryContent(GalleryUiState.Ready(emptyList()), onOpenPhoto = {}) } }
        compose.onNodeWithText("No photos yet").assertIsDisplayed()
    }
}
