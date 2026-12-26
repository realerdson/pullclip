package com.pullclip.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.ResolvedMedia

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUrl: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val kind: MediaKind,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: DownloadStatus,
    val contentUri: String?,
    val durationMs: Long?,
    /** A [com.pullclip.app.domain.model.DownloadNote] code, never display text. */
    val errorMessage: String?,
    val createdAt: Long,
    /** Strong ETag or Last-Modified of the file being written, sent as If-Range on resume. */
    val resumeValidator: String? = null,
    /** The page link the user gave, when [sourceUrl] is a file link found behind it (these expire). */
    val originUrl: String? = null,
    /** Which of that link's files this is. */
    val originIndex: Int = 0,
)

fun DownloadEntity.toDomain() = Download(
    id = id,
    sourceUrl = sourceUrl,
    title = title,
    fileName = fileName,
    mimeType = mimeType,
    kind = kind,
    totalBytes = totalBytes,
    downloadedBytes = downloadedBytes,
    status = status,
    contentUri = contentUri,
    durationMs = durationMs,
    note = DownloadNote.fromCode(errorMessage),
    createdAt = createdAt,
    originUrl = originUrl,
)

fun ResolvedMedia.toEntity(now: Long) = DownloadEntity(
    sourceUrl = url,
    title = title,
    fileName = fileName,
    mimeType = mimeType,
    kind = kind,
    totalBytes = sizeBytes,
    downloadedBytes = 0,
    status = DownloadStatus.QUEUED,
    contentUri = null,
    durationMs = null,
    errorMessage = null,
    createdAt = now,
    originUrl = originUrl,
    originIndex = originIndex,
)
