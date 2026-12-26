package com.pullclip.app.presentation.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pullclip.app.R
import com.pullclip.app.domain.model.DownloadError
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
) {
    val canUpdate: Boolean get() = !isLoading && !isUpdating && version != null
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val getVersion: GetExtractorVersionUseCase,
    private val updateExtractor: UpdateExtractorUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val version = getVersion()
            _state.update { it.copy(isLoading = false, version = version) }
        }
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
}
