package com.pullclip.app.data.repository

import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pullclip.app.data.db.DownloadDao
import com.pullclip.app.data.db.toDomain
import com.pullclip.app.data.db.toEntity
import com.pullclip.app.data.storage.ExtractorWorkFiles
import com.pullclip.app.data.storage.MediaStorage
import com.pullclip.app.data.worker.DownloadWorker
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.ResolvedMedia
import com.pullclip.app.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepositoryImpl @Inject constructor(
    private val dao: DownloadDao,
    private val workManager: WorkManager,
    private val storage: MediaStorage,
    private val workFiles: ExtractorWorkFiles,
) : DownloadRepository {

    override fun observeDownloads(): Flow<List<Download>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeDownload(id: Long): Flow<Download?> =
        dao.observe(id).map { it?.toDomain() }

    override suspend fun findExisting(urls: Collection<String>, audioOnly: Boolean): Download? =
        dao.findBySource(urls.toList(), audioOnly).firstOrNull { row ->
            // A completed download only counts while its file is still there (not deleted in Files).
            row.status != DownloadStatus.COMPLETED || row.contentUri?.let { storage.sizeOf(it.toUri()) } != null
        }?.toDomain()

    override suspend fun enqueue(files: List<ResolvedMedia>): List<Long> {
        val now = System.currentTimeMillis()
        val ids = dao.insertPost(files.map { it.toEntity(now) })
        ids.forEach(::schedule)
        return ids
    }

    override suspend fun cancel(id: Long) {
        dao.updateStatus(id, DownloadStatus.CANCELLED)
        workManager.cancelUniqueWork(DownloadWorker.uniqueName(id))
        // A cancelled download may be waiting to resume, with no worker to clean up its partial file.
        dao.get(id)?.contentUri?.let(storage::delete)
        dao.setContentUri(id, null)
        workFiles.delete(id)
    }

    /** Resumes from the partial file when one was kept; the worker restarts if it can't. */
    override suspend fun retry(id: Long) {
        dao.prepareRetry(id)
        schedule(id)
    }

    override suspend fun pause(id: Long) {
        // Status first: the stopping worker reads it to know it must keep the partial file.
        dao.updateStatus(id, DownloadStatus.PAUSED)
        workManager.cancelUniqueWork(DownloadWorker.uniqueName(id))
        // Restart the system's one-week clock on the partial file from the moment of pausing.
        dao.get(id)?.contentUri?.let { storage.renewPending(it.toUri()) }
    }

    override suspend fun resume(id: Long) {
        dao.prepareRetry(id)
        schedule(id)
    }

    override suspend fun delete(id: Long) {
        workManager.cancelUniqueWork(DownloadWorker.uniqueName(id))
        dao.get(id)?.contentUri?.let(storage::delete)
        workFiles.delete(id)
        dao.delete(id)
    }

    private fun schedule(id: Long) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(WORK_TAG)
            .build()
        workManager.enqueueUniqueWork(DownloadWorker.uniqueName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val WORK_TAG = "download"
    }
}
