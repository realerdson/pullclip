package com.pullclip.app.domain.repository

import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.ResolvedMedia
import kotlinx.coroutines.flow.Flow

interface DownloadRepository {
    fun observeDownloads(): Flow<List<Download>>
    fun observeDownload(id: Long): Flow<Download?>

    /**
     * The newest download of any of [urls] that still counts: unfinished (queued, running or
     * paused), or completed with its file still on the device. Failed and cancelled ones don't.
     * A post's sound and its video are different downloads: [audioOnly] says which is meant.
     */
    suspend fun findExisting(urls: Collection<String>, audioOnly: Boolean = false): Download?

    /**
     * Records the files of one link and schedules them in the background; several are kept as
     * one post. Returns their ids, in order.
     */
    suspend fun enqueue(files: List<ResolvedMedia>): List<Long>
    suspend fun cancel(id: Long)
    suspend fun retry(id: Long)

    /** Stops the download but keeps what was downloaded so far. */
    suspend fun pause(id: Long)

    /** Continues a paused download from where it stopped (from the start if the server can't). */
    suspend fun resume(id: Long)

    /** Cancels if running, removes the file from storage and forgets the record. */
    suspend fun delete(id: Long)
}
