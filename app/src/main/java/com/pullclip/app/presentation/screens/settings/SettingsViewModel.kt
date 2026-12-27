package com.pullclip.app.presentation.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pullclip.app.R
import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.ThemeMode
import com.pullclip.app.domain.repository.AppUpdates
import com.pullclip.app.domain.repository.AppearancePreferences
import com.pullclip.app.domain.repository.ArtworkRepository
import com.pullclip.app.domain.repository.MusicPreferences
import com.pullclip.app.domain.repository.DownloadPreferences
import com.pullclip.app.domain.usecase.CheckAppUpdateUseCase
import com.pullclip.app.domain.usecase.GetExtractorVersionUseCase
import com.pullclip.app.domain.usecase.UpdateExtractorUseCase
import com.pullclip.app.presentation.util.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    /** True until the extractor is unpacked and has said its version. */
    val isLoading: Boolean = true,
    /** Null once loaded means yt-dlp can't start on this device. */
    val version: String? = null,
    val isUpdating: Boolean = false,
    /** Result of the last update: a success or an error to show under the button. */
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    /** Up to 1080p, joining picture and sound where a site keeps them apart. */
    val highQuality: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Audio only saves MP3 (converted on the phone) rather than the site's own sound. */
    val mp3: Boolean = false,
    val app: AppUpdateState = AppUpdateState(),
    /** Look song covers up with the iTunes Search API when a file has none. */
    val onlineCovers: Boolean = true,
) {
    val canUpdate: Boolean get() = !isLoading && !isUpdating && version != null
}

/** The "App updates" section; hidden when the build doesn't say where releases are published. */
data class AppUpdateState(
    val isEnabled: Boolean = false,
    val currentVersion: String = "",
    val isChecking: Boolean = false,
    /** A newer release found by the last check. */
    val available: AppRelease? = null,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val getVersion: GetExtractorVersionUseCase,
    private val updateExtractor: UpdateExtractorUseCase,
    private val preferences: DownloadPreferences,
    private val appearance: AppearancePreferences,
    private val checkAppUpdate: CheckAppUpdateUseCase,
    appUpdates: AppUpdates,
    private val music: MusicPreferences,
    private val artwork: ArtworkRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            highQuality = preferences.options.value.highQuality,
            mp3 = preferences.options.value.mp3,
            themeMode = appearance.themeMode.value,
            onlineCovers = music.onlineArtwork.value,
            app = AppUpdateState(isEnabled = appUpdates.isEnabled, currentVersion = appUpdates.currentVersion),
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val version = getVersion()
            _state.update { it.copy(isLoading = false, version = version) }
        }
        viewModelScope.launch {
            preferences.options.collect { options -> _state.update { it.copy(highQuality = options.highQuality, mp3 = options.mp3) } }
        }
        viewModelScope.launch {
            appearance.themeMode.collect { mode -> _state.update { it.copy(themeMode = mode) } }
        }
    }

    fun onHighQualityChange(value: Boolean) = preferences.setHighQuality(value)

    fun onMp3Change(value: Boolean) = preferences.setMp3(value)

    fun onThemeModeChange(mode: ThemeMode) = appearance.setThemeMode(mode)

    /** Switched on: songs that had no cover are looked up again. */
    fun onOnlineCoversChange(value: Boolean) {
        music.setOnlineArtwork(value)
        _state.update { it.copy(onlineCovers = value) }
        if (value) viewModelScope.launch { artwork.forgetMisses() }
    }

    fun onUpdate() {
        if (!_state.value.canUpdate) return
        viewModelScope.launch {
            _state.update { it.copy(isUpdating = true, message = null) }
            try {
                val result = updateExtractor()
                _state.update {
                    it.copy(
                        isUpdating = false,
                        version = result.version,
                        message = UiText.Res(if (result.changed) R.string.settings_updated else R.string.settings_up_to_date, result.version),
                        messageIsError = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DownloadError) {
                _state.update { it.copy(isUpdating = false, message = UiText.Res(R.string.settings_update_failed), messageIsError = true) }
            }
        }
    }

    fun onCheckAppUpdate() {
        val app = _state.value.app
        if (!app.isEnabled || app.isChecking) return
        viewModelScope.launch {
            setApp { it.copy(isChecking = true, message = null) }
            try {
                val release = checkAppUpdate()
                setApp {
                    it.copy(
                        isChecking = false,
                        available = release,
                        message = if (release == null) UiText.Res(R.string.settings_app_latest) else UiText.Res(R.string.settings_app_available, release.version),
                        messageIsError = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DownloadError) {
                setApp { it.copy(isChecking = false, message = UiText.Res(R.string.settings_app_check_failed), messageIsError = true) }
            }
        }
    }

    private inline fun setApp(change: (AppUpdateState) -> AppUpdateState) = _state.update { it.copy(app = change(it.app)) }
}
