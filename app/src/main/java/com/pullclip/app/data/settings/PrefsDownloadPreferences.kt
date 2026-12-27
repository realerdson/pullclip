package com.pullclip.app.data.settings

import android.content.Context
import androidx.core.content.edit
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.repository.DownloadPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** [DownloadPreferences] in SharedPreferences: three booleans, read once at start. */
@Singleton
class PrefsDownloadPreferences @Inject constructor(
    @ApplicationContext context: Context,
) : DownloadPreferences {

    private val prefs = context.getSharedPreferences("download_options", Context.MODE_PRIVATE)

    private val state = MutableStateFlow(
        DownloadOptions(
            audioOnly = prefs.getBoolean(KEY_AUDIO_ONLY, false),
            // On by default: YouTube's single files are often only 360p.
            highQuality = prefs.getBoolean(KEY_HIGH_QUALITY, true),
            // Off by default: M4A keeps the site's sound as it is, with no converting.
            mp3 = prefs.getBoolean(KEY_MP3, false),
        ),
    )
    override val options: StateFlow<DownloadOptions> = state.asStateFlow()

    override fun setAudioOnly(value: Boolean) {
        prefs.edit { putBoolean(KEY_AUDIO_ONLY, value) }
        state.update { it.copy(audioOnly = value) }
    }

    override fun setHighQuality(value: Boolean) {
        prefs.edit { putBoolean(KEY_HIGH_QUALITY, value) }
        state.update { it.copy(highQuality = value) }
    }

    override fun setMp3(value: Boolean) {
        prefs.edit { putBoolean(KEY_MP3, value) }
        state.update { it.copy(mp3 = value) }
    }

    private companion object {
        const val KEY_AUDIO_ONLY = "audio_only"
        const val KEY_HIGH_QUALITY = "high_quality"
        const val KEY_MP3 = "mp3"
    }
}
