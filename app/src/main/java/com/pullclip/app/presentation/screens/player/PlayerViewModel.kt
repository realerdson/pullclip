package com.pullclip.app.presentation.screens.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.usecase.DeleteDownloadUseCase
import com.pullclip.app.domain.usecase.ObserveDownloadUseCase
import com.pullclip.app.presentation.PlayerRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PlayerUiState {
    data object Loading : PlayerUiState
    data object NotFound : PlayerUiState
    data class Ready(val download: Download) : PlayerUiState
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeDownload: ObserveDownloadUseCase,
    private val deleteDownload: DeleteDownloadUseCase,
) : ViewModel() {
    private val downloadId = savedStateHandle.toRoute<PlayerRoute>().downloadId

    val state: StateFlow<PlayerUiState> = observeDownload(downloadId)
        .map { it?.let(PlayerUiState::Ready) ?: PlayerUiState.NotFound }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerUiState.Loading)

    private val _deleted = MutableStateFlow(false)
    /** Becomes true once the file is gone; the screen then navigates back. */
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    fun onDelete() {
        viewModelScope.launch {
            deleteDownload(downloadId)
            _deleted.value = true
        }
    }
}
