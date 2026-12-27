package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.repository.DownloadPreferences
import com.pullclip.app.domain.repository.DownloadRepository
import com.pullclip.app.domain.repository.LinkResolver
import com.pullclip.app.domain.repository.StorageSpace
import com.pullclip.app.domain.util.LinkParser
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

sealed interface StartResult {
    val downloadId: Long

    /**
     * New downloads were queued: [count] files (a photo carousel has several), first [downloadId].
     * [allImages]: every one a picture (a photo post).
     */
    data class Started(override val downloadId: Long, val count: Int = 1, val allImages: Boolean = false) : StartResult

    /** The link was already paused, so that download was resumed instead of starting another. */
    data class Resumed(override val downloadId: Long) : StartResult
}

class StartDownloadUseCase @Inject constructor(
    private val resolver: LinkResolver,
    private val repository: DownloadRepository,
    private val storage: StorageSpace,
    private val preferences: DownloadPreferences,
) {
    /**
     * Validates, inspects and queues the link with the user's current choices (video or audio
     * only, quality). Refuses a link that is already downloading or downloaded that way (unless
     * [allowDuplicate]), resumes it if it was paused, and refuses files that won't fit in the
     * free space.
     */
    suspend operator fun invoke(input: String, allowDuplicate: Boolean = false): Result<StartResult> {
        val url = LinkParser.extractUrl(input) ?: return Result.failure(DownloadError.InvalidLink())
        val options = preferences.options.value
        return try {
            // Check the link as given first: no network needed when it's an obvious repeat.
            if (!allowDuplicate) duplicateOf(listOf(url), options.audioOnly)?.let { return it }
            val files = resolver.resolve(url, options)
            // Redirects can lead to a URL we already know under another name.
            val others = files.map { it.url }.filter { it != url }
            if (!allowDuplicate && others.isNotEmpty()) duplicateOf(others, options.audioOnly)?.let { return it }

            val knownSize = files.sumOf { it.sizeBytes.coerceAtLeast(0) }
            if (knownSize > 0) {
                val free = storage.availableBytes()
                if (free >= 0 && knownSize + RESERVE_BYTES > free) {
                    return Result.failure(DownloadError.NotEnoughSpace(knownSize, free))
                }
            }
            val ids = repository.enqueue(files)
            Result.success(StartResult.Started(ids.first(), ids.size, allImages = files.all { it.kind == MediaKind.IMAGE }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun duplicateOf(urls: List<String>, audioOnly: Boolean): Result<StartResult>? {
        val existing = repository.findExisting(urls, audioOnly) ?: return null
        return when (existing.status) {
            DownloadStatus.PAUSED -> {
                repository.resume(existing.id)
                Result.success(StartResult.Resumed(existing.id))
            }
            DownloadStatus.COMPLETED -> Result.failure(DownloadError.AlreadyDownloaded(existing.id))
            else -> Result.failure(DownloadError.AlreadyDownloading(existing.id))
        }
    }

    companion object {
        /** Room left free after the download, so the device isn't filled to the last byte. */
        const val RESERVE_BYTES = 50L * 1024 * 1024
    }
}
