package com.pullclip.app.domain.model

/**
 * Why a download is waiting or why it failed. It is saved as a stable [code], never as display
 * text, so the UI can show it in the user's language (and a language change applies to old rows).
 */
sealed interface DownloadNote {
    val code: String

    /**
     * Whether trying again can help: not for a post that is private, deleted, behind a login or
     * that has nothing to save, which stays so however often it is tried.
     */
    val canRetry: Boolean
        get() = this !is ExtractError || reason == ExtractFailure.RATE_LIMITED || reason == ExtractFailure.OTHER

    /** Waiting: the server returned a temporary error and the worker will try again. */
    data object ServerBusy : DownloadNote { override val code = "server_busy" }

    /** Waiting: the connection dropped and the worker will try again from the partial file. */
    data object ConnectionLost : DownloadNote { override val code = "connection_lost" }

    /** Waiting: the system stopped the work (network gone, quota) and will rerun it. */
    data object WaitingToResume : DownloadNote { override val code = "waiting_to_resume" }

    data object StorageFull : DownloadNote { override val code = "storage_full" }
    data object UnexpectedRange : DownloadNote { override val code = "unexpected_range" }
    data object NoData : DownloadNote { override val code = "no_data" }
    data object NetworkFailed : DownloadNote { override val code = "network_failed" }
    data object Unexpected : DownloadNote { override val code = "unexpected" }

    /** The extractor couldn't find the file again for a later attempt (e.g. the post was deleted). */
    data class ExtractError(val reason: ExtractFailure) : DownloadNote {
        override val code get() = "$EXTRACT_PREFIX${reason.name.lowercase()}"
    }

    data class HttpError(val status: Int) : DownloadNote {
        override val code get() = "$HTTP_PREFIX$status"
    }

    /** Free text saved before notes were stored as codes; shown as it is. */
    data class Legacy(val text: String) : DownloadNote {
        override val code get() = text
    }

    companion object {
        private const val HTTP_PREFIX = "http:"
        private const val EXTRACT_PREFIX = "extract:"

        // Lazy: built when first needed. Built with the class, it would run while a note object
        // is still being created (the interface's default methods make the JVM set it up then)
        // and hold a null for that note.
        private val byCode by lazy {
            listOf(
                ServerBusy, ConnectionLost, WaitingToResume, StorageFull,
                UnexpectedRange, NoData, NetworkFailed, Unexpected,
            ).associateBy { it.code }
        }

        fun fromCode(code: String?): DownloadNote? = when {
            code.isNullOrBlank() -> null
            code.startsWith(EXTRACT_PREFIX) ->
                ExtractFailure.entries.firstOrNull { it.name.lowercase() == code.removePrefix(EXTRACT_PREFIX) }
                    ?.let(::ExtractError) ?: Legacy(code)
            code.startsWith(HTTP_PREFIX) -> code.removePrefix(HTTP_PREFIX).toIntOrNull()?.let(::HttpError) ?: Legacy(code)
            else -> byCode[code] ?: Legacy(code)
        }
    }
}
