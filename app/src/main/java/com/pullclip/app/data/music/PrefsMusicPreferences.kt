package com.pullclip.app.data.music

import android.content.Context
import androidx.core.content.edit
import com.pullclip.app.domain.repository.MusicPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PrefsMusicPreferences @Inject constructor(@ApplicationContext context: Context) : MusicPreferences {
    private val prefs = context.getSharedPreferences("music", Context.MODE_PRIVATE)

    private val _onlineArtwork = MutableStateFlow(prefs.getBoolean(KEY_ONLINE_ARTWORK, true))
    override val onlineArtwork: StateFlow<Boolean> = _onlineArtwork.asStateFlow()

    override fun setOnlineArtwork(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ONLINE_ARTWORK, enabled) }
        _onlineArtwork.value = enabled
    }

    private companion object {
        const val KEY_ONLINE_ARTWORK = "online_artwork"
    }
}
