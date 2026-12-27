package com.pullclip.app.data

import com.pullclip.app.data.db.PlaylistRow
import com.pullclip.app.data.music.AndroidAudioEffects
import com.pullclip.app.data.music.RoomPlaylistRepository
import com.pullclip.app.domain.model.AudioEffectsSettings
import com.pullclip.app.domain.model.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicDataTest {

    @Test fun joinedRowsBecomePlaylistsInOrderWithEmptyOnesKept() {
        val rows = listOf(
            PlaylistRow(2, "Gym", "u1"),
            PlaylistRow(2, "Gym", "u2"),
            PlaylistRow(1, "Empty", null),
        )
        assertEquals(
            listOf(Playlist(2, "Gym", listOf("u1", "u2")), Playlist(1, "Empty", emptyList())),
            RoomPlaylistRepository.toPlaylists(rows),
        )
    }

    @Test fun bassBoostIsOnByDefault() {
        val defaults = AudioEffectsSettings()
        assertTrue(defaults.enabled)
        assertTrue(defaults.bassBoost > 0)
    }

    @Test fun equalizerBassLiftsOnlyTheLowBands() {
        assertEquals(800, AndroidAudioEffects.bassBandBoost(60, AudioEffectsSettings.MAX_STRENGTH))
        assertEquals(400, AndroidAudioEffects.bassBandBoost(230, AudioEffectsSettings.MAX_STRENGTH))
        assertEquals(0, AndroidAudioEffects.bassBandBoost(910, AudioEffectsSettings.MAX_STRENGTH))
        assertEquals(480, AndroidAudioEffects.bassBandBoost(60, AudioEffectsSettings.DEFAULT_BASS_BOOST))
        assertEquals(0, AndroidAudioEffects.bassBandBoost(60, 0))
    }
}
