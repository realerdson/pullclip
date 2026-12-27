package com.pullclip.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.pullclip.app.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observe(id: Long): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadEntity?

    /**
     * Newest first; failed and cancelled downloads never count as duplicates. Matches the link the
     * user gave, too. A post's sound and its video are different downloads; a direct file is one.
     */
    @Query("SELECT * FROM downloads WHERE (sourceUrl IN (:urls) OR originUrl IN (:urls)) AND status NOT IN ('FAILED', 'CANCELLED') AND (originUrl IS NULL OR audioOnly = :audioOnly) ORDER BY createdAt DESC")
    suspend fun findBySource(urls: List<String>, audioOnly: Boolean): List<DownloadEntity>

    /** yt-dlp will download it itself (see [DownloadEntity.extractorItem]). */
    @Query("UPDATE downloads SET extractorItem = :item WHERE id = :id")
    suspend fun setExtractorItem(id: Long, item: Int)

    /** Unfinished downloads that keep a partial file in shared storage. */
    @Query("SELECT * FROM downloads WHERE contentUri IS NOT NULL AND status != 'COMPLETED'")
    suspend fun getWithPartialFiles(): List<DownloadEntity>

    @Insert
    suspend fun insert(entity: DownloadEntity): Long

    /** Records the files of one link; several share a [DownloadEntity.batchId], the first one's id. */
    @Transaction
    suspend fun insertPost(entities: List<DownloadEntity>): List<Long> {
        val first = insert(entities.first())
        if (entities.size == 1) return listOf(first)
        setBatchId(first, first)
        return listOf(first) + entities.drop(1).map { insert(it.copy(batchId = first)) }
    }

    @Query("UPDATE downloads SET batchId = :batchId WHERE id = :id")
    suspend fun setBatchId(id: Long, batchId: Long)

    /** The files of one post (see [DownloadEntity.batchId]). */
    @Query("SELECT * FROM downloads WHERE batchId = :batchId ORDER BY id")
    suspend fun getBatch(batchId: Long): List<DownloadEntity>

    @Query("UPDATE downloads SET status = :status, errorMessage = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: DownloadStatus, error: String? = null)

    /** Leaves PAUSED and CANCELLED alone, so a late write from a stopping worker can't undo them. */
    @Query("UPDATE downloads SET status = CASE WHEN status IN ('PAUSED', 'CANCELLED') THEN status ELSE 'RUNNING' END, downloadedBytes = :downloaded, totalBytes = :total, errorMessage = NULL WHERE id = :id")
    suspend fun updateProgress(id: Long, downloaded: Long, total: Long)

    /** The file came out as another type than expected (yt-dlp chose it): its real name and type. */
    @Query("UPDATE downloads SET fileName = :fileName, mimeType = :mimeType WHERE id = :id")
    suspend fun setFile(id: Long, fileName: String, mimeType: String)

    @Query("UPDATE downloads SET contentUri = :uri WHERE id = :id")
    suspend fun setContentUri(id: Long, uri: String?)

    @Query("UPDATE downloads SET status = 'COMPLETED', downloadedBytes = :bytes, totalBytes = :bytes, durationMs = :durationMs, errorMessage = NULL WHERE id = :id")
    suspend fun markCompleted(id: Long, bytes: Long, durationMs: Long?)

    /**
     * A fresh link to the same file, found again from the page. The validator stays: sent as
     * If-Range, it makes the server send the whole file if it isn't the same one after all.
     */
    @Query("UPDATE downloads SET sourceUrl = :url WHERE id = :id")
    suspend fun setSourceUrl(id: Long, url: String)

    @Query("UPDATE downloads SET resumeValidator = :validator WHERE id = :id")
    suspend fun setResumeValidator(id: Long, validator: String?)

    /** Queues it again, keeping a partial file (and its progress) so the worker can resume it. */
    @Query("UPDATE downloads SET status = 'QUEUED', errorMessage = NULL, downloadedBytes = CASE WHEN contentUri IS NULL THEN 0 ELSE downloadedBytes END WHERE id = :id")
    suspend fun prepareRetry(id: Long)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)
}
