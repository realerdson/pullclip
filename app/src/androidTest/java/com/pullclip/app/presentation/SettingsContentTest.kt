package com.pullclip.app.presentation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.ThemeMode
import com.pullclip.app.presentation.screens.settings.AppUpdateState
import com.pullclip.app.presentation.screens.settings.SettingsContent
import com.pullclip.app.presentation.screens.settings.SettingsUiState
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.UiText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings, driven by its state: theme, quality, audio format, yt-dlp, and app updates when they are set up. */
@RunWith(AndroidJUnit4::class)
class SettingsContentTest {
    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: SettingsUiState) = compose.setContent {
        PullClipTheme(darkTheme = false) {
            SettingsContent(
                state = state,
                onBack = { calls += "back" },
                onUpdate = { calls += "update" },
                onHighQualityChange = { calls += "quality $it" },
                onMp3Change = { calls += "mp3 $it" },
                onThemeModeChange = { calls += "theme $it" },
                onCheckAppUpdate = { calls += "check" },
                onDownloadRelease = { calls += "get ${it.version}" },
                onOnlineCoversChange = { calls += "covers $it" },
            )
        }
    }

    @Test fun highQualitySwitchReportsTheChange() {
        show(SettingsUiState(isLoading = false, version = "2026.12.12", highQuality = true))
        compose.onNodeWithText("High quality (up to 1080p)").assertIsOn().performClick()
        assertEquals(listOf("quality false"), calls)
    }

    @Test fun themeChoiceReportsTheChange() {
        show(SettingsUiState(isLoading = false, version = "2026.12.12", themeMode = ThemeMode.SYSTEM))
        compose.onNodeWithText("System").assertIsSelected()
        compose.onNodeWithText("Dark").assertIsNotSelected().performClick()
        compose.onNodeWithText("Light").performClick()
        assertEquals(listOf("theme DARK", "theme LIGHT"), calls)
    }

    @Test fun audioFormatChoiceReportsTheChange() {
        show(SettingsUiState(isLoading = false, version = "2026.12.12", mp3 = false))
        compose.onNodeWithText("M4A").assertIsSelected()
        compose.onNodeWithText("MP3").assertIsNotSelected().performClick()
        assertEquals(listOf("mp3 true"), calls)
    }

    @Test fun onlineCoversSwitchReportsTheChange() {
        show(SettingsUiState(isLoading = false, version = "2026.12.12", onlineCovers = true))
        compose.onNodeWithText("Find covers online").performScrollTo().assertIsOn().performClick()
        assertEquals(listOf("covers false"), calls)
    }

    @Test fun showsTheYtDlpVersionAndUpdates() {
        show(SettingsUiState(isLoading = false, version = "2026.12.12", highQuality = false))
        compose.onNodeWithText("High quality (up to 1080p)").assertIsOff()
        compose.onNodeWithText("yt-dlp 2026.12.12").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Update yt-dlp").performScrollTo().performClick()
        assertEquals(listOf("update"), calls)
    }

    @Test fun appUpdatesAreHiddenUntilSetUp() {
        show(SettingsUiState(isLoading = false, version = "2026.12.12"))
        compose.onNodeWithText("Check for updates").assertDoesNotExist()
    }

    @Test fun offersANewerRelease() {
        val release = AppRelease("1.1.0", "https://github.com/me/pullclip/releases/tag/v1.1.0", "https://github.com/d/a.apk")
        show(
            SettingsUiState(
                isLoading = false,
                version = "2026.12.12",
                app = AppUpdateState(isEnabled = true, currentVersion = "1.0.0", available = release, message = UiText.Plain("PullClip 1.1.0 is available.")),
            ),
        )
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Download PullClip 1.1.0"))
        compose.onNodeWithText("PullClip 1.0.0").assertIsDisplayed()
        compose.onNodeWithText("Download PullClip 1.1.0").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Check for updates"))
        compose.onNodeWithText("Check for updates").performClick()
        assertEquals(listOf("get 1.1.0", "check"), calls)
    }
}
