package com.pullclip.app.presentation.screens.home

import androidx.lifecycle.ViewModel
import com.pullclip.app.R
import androidx.lifecycle.viewModelScope
import com.pullclip.app.domain.model.DownloadListItem
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.ExtractFailure
import com.pullclip.app.domain.repository.DownloadPreferences
import com.pullclip.app.domain.usecase.CancelDownloadUseCase
import com.pullclip.app.domain.usecase.DeleteDownloadUseCase
import com.pullclip.app.domain.usecase.DetectClipboardLinkUseCase
import com.pullclip.app.domain.usecase.GetClipboardLinkUseCase
import com.pullclip.app.domain.usecase.ObserveRecentDownloadsUseCase
import com.pullclip.app.domain.usecase.PauseDownloadUseCase
import com.pullclip.app.domain.usecase.ResumeDownloadUseCase
import com.pullclip.app.domain.usecase.RetryDownloadUseCase
import com.pullclip.app.domain.usecase.StartDownloadUseCase
import com.pullclip.app.domain.usecase.StartResult
import com.pullclip.app.domain.util.LinkParser
import com.pullclip.app.presentation.share.IncomingLinks
import com.pullclip.app.presentation.util.UiText
import com.pullclip.app.presentation.util.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val linkInput: String = "",
    val isSubmitting: Boolean = false,
    /** A link found on the clipboard when the app regained focus, offered but not applied. */
    val clipboardSuggestion: String? = null,
    val recent: List<DownloadListItem> = emptyList(),
    val isLoadingRecent: Boolean = true,
    /** Video, or just the sound, for links to sites; remembered between starts. */
    val audioOnly: Boolean = false,
) {
    val canSubmit: Boolean get() = linkInput.isNotBlank() && !isSubmitting
}

sealed interface HomeEvent {
    /** [long]: a longer explanation, kept on screen until dismissed or a while has passed. */
    data class Message(val text: UiText, val long: Boolean = false) : HomeEvent

    /** Finding the file failed in a way an update of yt-dlp may fix; the action opens Settings. */
    data class SuggestUpdate(val text: UiText) : HomeEvent

    /** The link was downloaded before; the snackbar offers to download it again anyway. */
    data class AlreadyDownloaded(val link: String) : HomeEvent
}

private data class FormState(
    val linkInput: String = "",
    val isSubmitting: Boolean = false,
    val clipboardSuggestion: String? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    observeRecentDownloads: ObserveRecentDownloadsUseCase,
    private val startDownload: StartDownloadUseCase,
    private val getClipboardLink: GetClipboardLinkUseCase,
    private val detectClipboardLink: DetectClipboardLinkUseCase,
    private val cancelDownload: CancelDownloadUseCase,
    private val retryDownload: RetryDownloadUseCase,
    private val pauseDownload: PauseDownloadUseCase,
    private val resumeDownload: ResumeDownloadUseCase,
    private val deleteDownload: DeleteDownloadUseCase,
    private val incomingLinks: IncomingLinks,
    private val preferences: DownloadPreferences,
) : ViewModel() {

    private val form = MutableStateFlow(FormState())
    private val eventChannel = Channel<HomeEvent>(Channel.BUFFERED)
    val events: Flow<HomeEvent> = eventChannel.receiveAsFlow()

    val state: StateFlow<HomeUiState> = combine(form, observeRecentDownloads(), preferences.options) { f, recent, options ->
        HomeUiState(
            linkInput = f.linkInput,
            isSubmitting = f.isSubmitting,
            clipboardSuggestion = f.clipboardSuggestion,
            recent = recent,
            isLoadingRecent = false,
            audioOnly = options.audioOnly,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(audioOnly = preferences.options.value.audioOnly))

    init {
        viewModelScope.launch {
            incomingLinks.links.filterNotNull().collect { shared ->
                incomingLinks.consume()
                val link = LinkParser.extractUrl(shared)
                if (link == null) {
                    send(UiText.Res(R.string.shared_text_no_link))
                } else {
                    form.update { it.copy(linkInput = link, clipboardSuggestion = null) }
                }
            }
        }
    }

    fun onLinkChange(value: String) = form.update { it.copy(linkInput = value) }

    fun onClearLink() = form.update { it.copy(linkInput = "") }

    fun onAudioOnlyChange(value: Boolean) = preferences.setAudioOnly(value)

    fun onPasteClick() {
        val link = getClipboardLink()
        if (link == null) send(UiText.Res(R.string.clipboard_no_link))
        else form.update { it.copy(linkInput = link, clipboardSuggestion = null) }
    }

    /** The app has focus again, which is the only time Android 10+ lets us look at the clipboard. */
    fun onWindowFocused() {
        if (form.value.linkInput.isNotBlank()) return
        val link = detectClipboardLink() ?: return
        form.update { it.copy(clipboardSuggestion = link) }
    }

    fun onUseSuggestion() = form.update {
        it.copy(linkInput = it.clipboardSuggestion ?: it.linkInput, clipboardSuggestion = null)
    }

    fun onDismissSuggestion() = form.update { it.copy(clipboardSuggestion = null) }

    fun onDownloadClick() {
        val input = form.value.linkInput
        if (input.isBlank() || form.value.isSubmitting) return
        submit(input, allowDuplicate = false)
    }

    /** "Download again" on the already-downloaded snackbar. */
    fun onDownloadAgain(link: String) = submit(link, allowDuplicate = true)

    private fun submit(input: String, allowDuplicate: Boolean) {
        viewModelScope.launch {
            form.update { it.copy(isSubmitting = true) }
            startDownload(input, allowDuplicate)
                .onSuccess { result ->
                    form.update { it.copy(linkInput = "") }
                    send(
                        when (result) {
                            is StartResult.Resumed -> UiText.Res(R.string.resumed_download)
                            is StartResult.Started -> UiText.Plural(
                                if (result.count > 1 && result.allImages) R.plurals.photos_started else R.plurals.downloads_started,
                                result.count,
                            )
                        },
                    )
                }
                .onFailure { error ->
                    if (error is DownloadError.ExtractFailed && error.reason == ExtractFailure.OTHER) {
                        // Often a site changed and a newer yt-dlp fixes it: offer the way there.
                        eventChannel.trySend(HomeEvent.SuggestUpdate(error.toUiText()))
                    } else if (error is DownloadError.AlreadyDownloaded) {
                        form.update { it.copy(linkInput = "") }
                        eventChannel.trySend(HomeEvent.AlreadyDownloaded(input))
                    } else {
                        // These explain why a post can't be had, so they stay up longer.
                        send(error.toUiText(), long = error is DownloadError.ExtractFailed)
                    }
                }
            form.update { it.copy(isSubmitting = false) }
        }
    }

    fun onCancel(id: Long) = viewModelScope.launch { cancelDownload(id) }
    fun onRetry(id: Long) = viewModelScope.launch { retryDownload(id) }
    fun onPause(id: Long) = viewModelScope.launch { pauseDownload(id) }
    fun onResume(id: Long) = viewModelScope.launch { resumeDownload(id) }
    fun onDelete(id: Long) = viewModelScope.launch { deleteDownload(id) }

    private fun send(text: UiText, long: Boolean = false) {
        eventChannel.trySend(HomeEvent.Message(text, long))
    }
}
