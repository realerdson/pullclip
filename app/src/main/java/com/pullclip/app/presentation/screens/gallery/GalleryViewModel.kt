package com.pullclip.app.presentation.screens.gallery

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.photos
import com.pullclip.app.domain.usecase.DeleteDownloadUseCase
import com.pullclip.app.domain.usecase.ObserveDownloadsUseCase
import com.pullclip.app.presentation.PhotoViewerRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface GalleryUiState {
    data object Loading : GalleryUiState
    data class Ready(val photos: List<Download>) : GalleryUiState
}

/** Every finished picture. */
@HiltViewModel
class GalleryViewModel @Inject constructor(observeDownloads: ObserveDownloadsUseCase) : ViewModel() {
    val state: StateFlow<GalleryUiState> = observeDownloads()
        .map { GalleryUiState.Ready(it.photos()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GalleryUiState.Loading)
}

sealed interface PhotoViewerUiState {
    data object Loading : PhotoViewerUiState

    /** [photos] to swipe through, starting at [startIndex]. Empty once the last one is deleted. */
    data class Ready(val photos: List<Download>, val startIndex: Int) : PhotoViewerUiState
}

/** The photos of one post ([PhotoViewerRoute.batchId]), or all of them, opened at one. */
@HiltViewModel
class PhotoViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeDownloads: ObserveDownloadsUseCase,
    private val deleteDownload: DeleteDownloadUseCase,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<PhotoViewerRoute>()

    val state: StateFlow<PhotoViewerUiState> = observeDownloads()
        .map { all ->
            val photos = all.photos().filter { route.batchId < 0 || it.batchId == route.batchId }
            PhotoViewerUiState.Ready(photos, photos.indexOfFirst { it.id == route.downloadId }.coerceAtLeast(0))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhotoViewerUiState.Loading)

    fun onDelete(id: Long) = viewModelScope.launch { deleteDownload(id) }
}
