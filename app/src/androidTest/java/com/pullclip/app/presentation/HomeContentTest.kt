package com.pullclip.app.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.groupIntoPosts
import com.pullclip.app.presentation.components.DownloadActions
import com.pullclip.app.presentation.screens.home.HomeContent
import com.pullclip.app.presentation.screens.home.HomeUiState
import com.pullclip.app.presentation.theme.PullClipTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole Home screen, driven by its state: what it shows, and what each control reports. */
@RunWith(AndroidJUnit4::class)
class HomeContentTest {
    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = DownloadActions(
        onOpen = { calls += "open ${it.id}" }, onCancel = {}, onRetry = {}, onPause = {}, onResume = {}, onDelete = {},
    )

    /** Shows Home; the link field and the mode switch update the state like the ViewModel does. */
    private fun show(initial: HomeUiState) {
        compose.setContent {
            var state by remember { mutableStateOf(initial) }
            PullClipTheme(darkTheme = false) {
                HomeContent(
                    state = state,
                    onOpenSettings = { calls += "settings" },
                    onOpenDownloads = { calls += "downloads" },
                    onLinkChange = { state = state.copy(linkInput = it) },
                    onClearLink = { state = state.copy(linkInput = "") },
                    onPaste = { calls += "paste" },
                    onDownload = { calls += "download ${state.linkInput}" },
                    onAudioOnlyChange = { calls += "audio $it"; state = state.copy(audioOnly = it) },
                    onUseSuggestion = { calls += "use" },
                    onDismissSuggestion = { calls += "dismiss" },
                    actions = actions,
                )
            }
        }
    }

    private fun download(id: Long, title: String) = Download(
        id = id, sourceUrl = "https://example.com/$id.mp4", title = title, fileName = "$id.mp4", mimeType = "video/mp4",
        kind = MediaKind.VIDEO, totalBytes = 1_000, downloadedBytes = 1_000, status = DownloadStatus.COMPLETED,
        contentUri = "content://media/$id", durationMs = 22_000, note = null, createdAt = id,
    )

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    @Test fun emptyHomeExplainsWhatToDoAndCantDownloadYet() {
        show(HomeUiState(isLoadingRecent = false))
        compose.onNodeWithText("Download").assertIsNotEnabled()
        scrollTo("Nothing downloaded yet")
        compose.onNodeWithText("Nothing downloaded yet").assertIsDisplayed()
    }

    @Test fun typingALinkEnablesDownload() {
        show(HomeUiState(isLoadingRecent = false))
        compose.onNodeWithText("Paste or type a media link").performTextInput("https://youtu.be/abc")
        compose.onNodeWithText("Download").assertIsEnabled().performClick()
        assertEquals(listOf("download https://youtu.be/abc"), calls)
    }

    @Test fun choosesBetweenVideoAndAudioOnly() {
        show(HomeUiState(isLoadingRecent = false))
        compose.onNodeWithText("Video").assertIsSelected()
        compose.onNodeWithText("Audio only").assertIsNotSelected().performClick()
        compose.onNodeWithText("Audio only").assertIsSelected()
        compose.onNodeWithText("Video").assertIsNotSelected()
        assertEquals(listOf("audio true"), calls)
    }

    @Test fun offersALinkFoundOnTheClipboard() {
        show(HomeUiState(isLoadingRecent = false, clipboardSuggestion = "https://www.tiktok.com/@a/video/1"))
        compose.onNodeWithText("Link found on your clipboard").assertIsDisplayed()
        compose.onNodeWithText("tiktok.com").assertIsDisplayed()
        compose.onNodeWithText("Use").performClick()
        assertEquals(listOf("use"), calls)
    }

    @Test fun listsRecentDownloadsAndOpensThem() {
        show(HomeUiState(isLoadingRecent = false, recent = listOf(download(1, "Big Buck Bunny")).groupIntoPosts()))
        scrollTo("Big Buck Bunny")
        compose.onNodeWithText("Big Buck Bunny").performClick()
        compose.onNodeWithText("See all").performClick()
        assertEquals(listOf("open 1", "downloads"), calls)
    }

    @Test fun theFaqOpensFromQuickActions() {
        show(HomeUiState(isLoadingRecent = false))
        compose.onNodeWithText("FAQ").performClick()
        compose.onNodeWithText("Which links work?").assertIsDisplayed()
    }
}
