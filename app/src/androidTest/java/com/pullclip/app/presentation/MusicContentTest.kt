package com.pullclip.app.presentation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pullclip.app.domain.model.AudioEffectsSettings
import com.pullclip.app.domain.model.EqualizerInfo
import com.pullclip.app.domain.model.Track
import com.pullclip.app.presentation.screens.music.EqualizerContent
import com.pullclip.app.presentation.screens.music.MusicContent
import com.pullclip.app.presentation.screens.music.MusicLibraryState
import com.pullclip.app.presentation.screens.music.TrackActions
import com.pullclip.app.presentation.theme.PullClipTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicContentTest {
    @get:Rule val compose = createComposeRule()

    private val songs = listOf(
        Track(1, "content://media/external/audio/media/1", "Hello", "Adele", "25", 10, 295_000, "Music/"),
        Track(2, "content://media/external/audio/media/2", "Clip from TikTok", folder = "Music/PullClip/", durationMs = 24_000),
    )
    private val calls = mutableListOf<String>()
    private val actions = TrackActions(
        onPlayNext = { calls += "next ${it.id}" },
        onAddToQueue = { calls += "queue ${it.id}" },
        onAddToPlaylist = { calls += "playlist ${it.id}" },
        onToggleFavourite = { calls += "favourite ${it.id}" },
    )

    private fun show(state: MusicLibraryState) = compose.setContent {
        PullClipTheme(darkTheme = false) {
            MusicContent(
                state = state,
                actions = actions,
                onPlay = { list, i -> calls += "play ${list[i].id} of ${list.size}" },
                onShuffle = { calls += "shuffle ${it.size}" },
                onAllowAccess = { calls += "access" },
                onOpenCollection = { calls += "open $it" },
                onOpenEqualizer = { calls += "eq" },
                onCreatePlaylist = { calls += "create $it" },
                onRenamePlaylist = { _, _ -> },
                onDeletePlaylist = {},
            )
        }
    }

    @Test fun tappingASongPlaysTheWholeListFromIt() {
        show(MusicLibraryState(loading = false, tracks = songs, hasFullAccess = true))
        compose.onNodeWithText("2 songs").assertIsDisplayed()
        compose.onNodeWithText("Clip from TikTok").performClick()
        compose.onNodeWithText("Shuffle").performClick()
        assertEquals(listOf("play 2 of 2", "shuffle 2"), calls)
    }

    @Test fun withoutAccessItOffersToShowAllMusic() {
        show(MusicLibraryState(loading = false, tracks = songs, hasFullAccess = false))
        compose.onNodeWithText("Allow").performClick()
        assertEquals(listOf("access"), calls)
    }

    @Test fun searchFindsByArtist() {
        show(MusicLibraryState(loading = false, tracks = songs, hasFullAccess = true))
        compose.onNodeWithContentDescription("Search music").performClick()
        compose.onNodeWithTag("music_search").performTextInput("adele")
        compose.onNodeWithText("Hello").performClick()
        assertEquals(listOf("play 1 of 1"), calls)
    }

    @Test fun aSongsMenuAddsItToFavourites() {
        show(MusicLibraryState(loading = false, tracks = songs, hasFullAccess = true))
        compose.onNodeWithContentDescription("Options for Hello").performClick()
        compose.onNodeWithText("Add to favourites").performClick()
        assertEquals(listOf("favourite 1"), calls)
    }

    @Test fun equalizerShowsBassBoostOnAndCanBeSwitchedOff() {
        val info = EqualizerInfo(listOf(60, 230, 910, 3600, 14000), -1500, 1500, listOf("Normal", "Rock"), bassBoostSupported = true, virtualizerSupported = false)
        var enabled = true
        compose.setContent {
            PullClipTheme(darkTheme = false) {
                EqualizerContent(
                    settings = AudioEffectsSettings(),
                    info = info,
                    levels = List(5) { 0 },
                    onBack = {},
                    onEnabled = { enabled = it },
                    onPreset = { calls += "preset $it" },
                    onBand = { b, l -> calls += "band $b $l" },
                    onBass = {},
                    onVirtualizer = {},
                    onReset = {},
                )
            }
        }
        compose.onNodeWithText("Bass boost").assertIsDisplayed()
        compose.onNodeWithText("60%").assertIsDisplayed()
        compose.onNodeWithText("14 kHz").assertIsDisplayed()
        compose.onNodeWithTag("eq_switch").assertIsOn().performClick()
        assertEquals(false, enabled)
        compose.onNodeWithText("Rock").performClick()
        assertEquals(listOf("preset 1"), calls)
    }
}
