package com.pullclip.app.presentation.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadListItem
import com.pullclip.app.domain.model.groupIntoPosts
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.usecase.CancelDownloadUseCase
import com.pullclip.app.domain.usecase.DeleteDownloadUseCase
import com.pullclip.app.domain.usecase.ObserveDownloadsUseCase
import com.pullclip.app.domain.usecase.PauseDownloadUseCase
import com.pullclip.app.domain.usecase.ResumeDownloadUseCase
import com.pullclip.app.domain.usecase.RetryDownloadUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DownloadFilter { ALL, VIDEO, AUDIO, OTHER }

sealed interface DownloadsUiState {
    data object Loading : DownloadsUiState
    data object Empty : DownloadsUiState
    data class Content(val filter: DownloadFilter, val items: List<DownloadListItem>) : DownloadsUiState
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    observeDownloads: ObserveDownloadsUseCase,
    private val cancelDownload: CancelDownloadUseCase,
    private val retryDownload: RetryDownloadUseCase,
    private val pauseDownload: PauseDownloadUseCase,
    private val resumeDownload: ResumeDownloadUseCase,
    private val deleteDownload: DeleteDownloadUseCase,
) : ViewModel() {

    private val filter = MutableStateFlow(DownloadFilter.ALL)

    val state: StateFlow<DownloadsUiState> = combine(filter, observeDownloads()) { f, all ->
        if (all.isEmpty()) DownloadsUiState.Empty
        else DownloadsUiState.Content(f, all.filter { it.matches(f) }.groupIntoPosts())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState.Loading)

    fun onFilterChange(value: DownloadFilter) { filter.value = value }
    fun onCancel(id: Long) = viewModelScope.launch { cancelDownload(id) }
    fun onRetry(id: Long) = viewModelScope.launch { retryDownload(id) }
    fun onPause(id: Long) = viewModelScope.launch { pauseDownload(id) }
    fun onResume(id: Long) = viewModelScope.launch { resumeDownload(id) }
    fun onDelete(id: Long) = viewModelScope.launch { deleteDownload(id) }

    private fun Download.matches(f: DownloadFilter) = when (f) {
        DownloadFilter.ALL -> true
        DownloadFilter.VIDEO -> kind == MediaKind.VIDEO
        DownloadFilter.AUDIO -> kind == MediaKind.AUDIO
        DownloadFilter.OTHER -> kind == MediaKind.IMAGE || kind == MediaKind.OTHER
    }
}
