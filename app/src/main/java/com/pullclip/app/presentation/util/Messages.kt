package com.pullclip.app.presentation.util

import com.pullclip.app.R
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.ExtractFailure

/** What to tell the user when a download couldn't start. */
fun Throwable.toUiText(): UiText = when (this) {
    is DownloadError.InvalidLink -> UiText.Res(R.string.error_invalid_link)
    is DownloadError.ExtractFailed -> reason.toUiText()
    is DownloadError.NotMedia -> UiText.Res(R.string.error_not_media, contentType)
    is DownloadError.Unreachable -> UiText.Res(R.string.error_unreachable)
    is DownloadError.Http -> UiText.Res(R.string.error_http, code)
    is DownloadError.AlreadyDownloading -> UiText.Res(R.string.error_already_downloading)
    is DownloadError.AlreadyDownloaded -> UiText.Res(R.string.error_already_downloaded)
    is DownloadError.NotEnoughSpace ->
        UiText.Res(R.string.error_not_enough_space, formatBytes(neededBytes), formatBytes(availableBytes))
    else -> UiText.Res(R.string.error_start_failed)
}

/** Why a download is waiting or failed, as shown on its card and in the player. */
fun DownloadNote.toUiText(): UiText = when (this) {
    DownloadNote.ServerBusy -> UiText.Res(R.string.note_server_busy)
    DownloadNote.ConnectionLost -> UiText.Res(R.string.note_connection_lost)
    DownloadNote.WaitingToResume -> UiText.Res(R.string.note_waiting_to_resume)
    DownloadNote.StorageFull -> UiText.Res(R.string.note_storage_full)
    DownloadNote.UnexpectedRange -> UiText.Res(R.string.note_unexpected_range)
    DownloadNote.NoData -> UiText.Res(R.string.note_no_data)
    DownloadNote.NetworkFailed -> UiText.Res(R.string.note_network_failed)
    DownloadNote.Unexpected -> UiText.Res(R.string.note_unexpected)
    is DownloadNote.ExtractError -> reason.toUiText()
    is DownloadNote.HttpError -> UiText.Res(R.string.error_http, status)
    is DownloadNote.Legacy -> UiText.Plain(text)
}

private fun ExtractFailure.toUiText(): UiText = UiText.Res(
    when (this) {
        ExtractFailure.LOGIN_REQUIRED -> R.string.extract_login
        ExtractFailure.PRIVATE -> R.string.extract_private
        ExtractFailure.AGE_RESTRICTED -> R.string.extract_age
        ExtractFailure.REGION -> R.string.extract_region
        ExtractFailure.UNAVAILABLE -> R.string.extract_unavailable
        ExtractFailure.RATE_LIMITED -> R.string.extract_rate_limited
        ExtractFailure.NO_FILE -> R.string.extract_no_file
        ExtractFailure.UNSUPPORTED -> R.string.extract_unsupported
        ExtractFailure.OTHER -> R.string.extract_other
    },
)
