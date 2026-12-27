package com.pullclip.app.data.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import androidx.core.net.toUri
import com.pullclip.app.data.api.MediaApi
import com.pullclip.app.data.api.MediaHeaders
import com.pullclip.app.data.api.RangeResume
import com.pullclip.app.data.api.ResumeDecision
import com.pullclip.app.data.db.DownloadDao
import com.pullclip.app.data.db.DownloadEntity
import com.pullclip.app.data.db.options
import com.pullclip.app.data.storage.ExtractorWorkFiles
import com.pullclip.app.data.storage.MediaStorage
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * Streams one download into MediaStore. Runs as a foreground (dataSync) job so the system
 * keeps it alive, and writes progress to Room at most about once per percent. An interrupted
 * download keeps its partial file and resumes with an HTTP Range request.
 *
 * Files only yt-dlp can download (picture and sound to join, sound to take out of a video) go
 * through [downloadWithExtractor] instead: yt-dlp writes them to a private folder, continuing its
 * parts after a pause, and the finished file is copied into MediaStore.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadDao,
    private val api: MediaApi,
    private val storage: MediaStorage,
    private val pageLinks: PageFileLinks,
    private val workFiles: ExtractorWorkFiles,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val downloadId = inputData.getLong(KEY_DOWNLOAD_ID, -1L)
        val item = dao.get(downloadId) ?: return Result.failure()

        runCatching { setForeground(foregroundInfo(item, percent = null)) }
            .onFailure { Log.w(TAG, "Couldn't start in the foreground; continuing in the background", it) }

        if (item.originUrl != null && item.extractorItem != null) return downloadWithExtractor(item, item.originUrl, item.extractorItem)

        // A partial file from an earlier attempt, if it is still there.
        var target: Uri? = item.contentUri?.toUri()
        val offset = target?.let(storage::sizeOf)
        if (target != null && offset == null) {
            target = null
            dao.setContentUri(downloadId, null)
        }
        // A file found behind a page link (a TikTok post…) needs the headers found with it, and
        // its link expires. Unless this is the first attempt in the process that found it, find
        // the file again from the page.
        var sourceUrl = item.sourceUrl
        var headers: Map<String, String> = emptyMap()
        if (item.originUrl != null) {
            val known = pageLinks.headersFor(item.sourceUrl)
            if (runAttemptCount == 0 && known != null) {
                headers = known
            } else {
                val found = try {
                    pageLinks.findAgain(item.originUrl, item.originIndex, item.options)
                } catch (e: DownloadError.Unreachable) {
                    return if (runAttemptCount < MAX_ATTEMPTS - 1) {
                        waiting(downloadId, DownloadNote.ConnectionLost)
                        Result.retry()
                    } else {
                        fail(item, DownloadNote.NetworkFailed)
                    }
                } catch (e: DownloadError.ExtractFailed) {
                    return fail(item, DownloadNote.ExtractError(e.reason))
                }
                if (found.extractorItem != null) {
                    // The site no longer offers it as one file: yt-dlp takes over, from the start.
                    target?.let { storage.delete(it.toString()) }
                    dao.setContentUri(downloadId, null)
                    dao.setExtractorItem(downloadId, found.extractorItem)
                    return downloadWithExtractor(item.copy(contentUri = null), item.originUrl, found.extractorItem)
                }
                sourceUrl = found.url
                headers = found.headers
                if (sourceUrl != item.sourceUrl) dao.setSourceUrl(downloadId, sourceUrl)
            }
        }
        try {
            var start = offset ?: 0L
            val validator = item.resumeValidator.takeIf { start > 0 }
            var response = api.download(sourceUrl, RangeResume.rangeHeader(start), validator, headers)
            var decision = decide(response, start, item.totalBytes, hasValidator = validator != null)
            if (decision == ResumeDecision.RetryWithoutRange) {
                Log.i(TAG, "Can't resume $downloadId from $start; starting over")
                response.closeQuietly()
                start = 0
                response = api.download(sourceUrl, headers = headers)
                decision = decide(response, 0, item.totalBytes, hasValidator = false)
            }

            val (append, total) = when (decision) {
                is ResumeDecision.Append -> {
                    Log.i(TAG, "Resuming $downloadId from byte $start of ${decision.total}")
                    true to decision.total
                }
                is ResumeDecision.Restart -> false to decision.total
                ResumeDecision.Complete -> {
                    response.closeQuietly()
                    return complete(item, target!!, start)
                }
                is ResumeDecision.HttpError -> {
                    response.closeQuietly()
                    return if (decision.isTransient && runAttemptCount < MAX_ATTEMPTS - 1) {
                        waiting(downloadId, DownloadNote.ServerBusy)
                        Result.retry()
                    } else {
                        fail(item, DownloadNote.HttpError(decision.code))
                    }
                }
                ResumeDecision.RetryWithoutRange -> {
                    response.closeQuietly()
                    return fail(item, DownloadNote.UnexpectedRange)
                }
            }
            val body = response.body() ?: return fail(item, DownloadNote.NoData)
            if (!append) {
                // Whole file from byte 0: remember what identifies this version for a later resume.
                dao.setResumeValidator(
                    downloadId,
                    RangeResume.validator(response.headers()["ETag"], response.headers()["Last-Modified"]),
                )
            }
            dao.updateProgress(downloadId, start, total)

            val uri = target ?: storage.createPending(item.fileName, item.mimeType, item.kind).also {
                target = it
                dao.setContentUri(downloadId, it.toString())
            }

            val written = withContext(Dispatchers.IO) {
                val throttle = ProgressThrottle(total)
                var lastNotifiedAt = 0L
                var bytes = start
                body.byteStream().use { input ->
                    storage.openOutput(uri, append).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            bytes += read
                            if (throttle.shouldEmit(bytes)) {
                                dao.updateProgress(downloadId, bytes, total)
                                // Android drops a package's notification updates past ~5 a second,
                                // and each setForeground counts twice, so refresh it less often
                                // than the in-app progress.
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastNotifiedAt >= NOTIFICATION_INTERVAL_MS) {
                                    lastNotifiedAt = now
                                    val percent = if (total > 0) throttle.percentOf(bytes) else null
                                    runCatching { setForeground(foregroundInfo(item, percent)) }
                                }
                            }
                        }
                    }
                }
                bytes
            }
            if (total > 0 && written < total) throw IOException("Connection closed early ($written of $total bytes)")
            return complete(item, uri, written)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { onStopped(downloadId, target) }
            throw e
        } catch (e: IOException) {
            // Keep the partial file: the next attempt (or a manual retry) picks up from it.
            Log.i(TAG, "Download $downloadId interrupted: ${e.message}")
            if (isStopped) {
                // Stopping closed the socket before the coroutine saw the cancellation.
                withContext(NonCancellable) { onStopped(downloadId, target) }
                return Result.failure()
            }
            if (e.isStorageFull()) {
                // Retrying can't help until space is freed; the partial file stays for a later Retry.
                return fail(item, DownloadNote.StorageFull)
            }
            return if (runAttemptCount < MAX_ATTEMPTS - 1) {
                waiting(downloadId, DownloadNote.ConnectionLost)
                Result.retry()
            } else {
                fail(item, DownloadNote.NetworkFailed)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Download $downloadId failed", e)
            target?.let { storage.delete(it.toString()) }
            dao.setContentUri(downloadId, null)
            return fail(item, DownloadNote.Unexpected)
        }
    }

    /**
     * yt-dlp downloads item [extractorItem] of [pageUrl] into the download's private folder; the
     * finished file is then copied into MediaStore. A pause stops yt-dlp and keeps its parts in
     * the folder, and the next run continues them.
     */
    private suspend fun downloadWithExtractor(item: DownloadEntity, pageUrl: String, extractorItem: Int): Result {
        // A copy into MediaStore that an earlier run didn't finish: it is made again from the file.
        item.contentUri?.let {
            storage.delete(it)
            dao.setContentUri(item.id, null)
        }
        dao.updateProgress(item.id, 0, item.totalBytes)
        // Sound from a site that only has sound streams is saved as M4A, like audio only.
        val options = if (item.kind == MediaKind.AUDIO) item.options.copy(audioOnly = true) else item.options
        val file = try {
            coroutineScope {
                val bytes = MutableStateFlow<Long?>(null)
                val reporter = launch { reportProgress(item, bytes) }
                try {
                    pageLinks.download(pageUrl, extractorItem, options, workFiles.folder(item.id)) { bytes.value = it }
                } finally {
                    reporter.cancel()
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { onStopped(item.id, null) }
            throw e
        } catch (e: DownloadError.Unreachable) {
            // The parts stay in the folder: the next attempt continues them.
            return retryOrFail(item)
        } catch (e: DownloadError.ExtractFailed) {
            workFiles.delete(item.id)
            return fail(item, DownloadNote.ExtractError(e.reason))
        } catch (e: IOException) {
            return if (e.isStorageFull()) fail(item, DownloadNote.StorageFull) else retryOrFail(item)
        }
        return try {
            publishFromFolder(item, file)
        } catch (e: CancellationException) {
            // Stopped while copying: a cancel removes the half copy; otherwise the next run redoes it.
            withContext(NonCancellable) { onStopped(item.id, dao.get(item.id)?.contentUri?.toUri()) }
            throw e
        } catch (e: IOException) {
            // The finished file stays in the folder, so Retry only copies it again.
            dao.get(item.id)?.contentUri?.let(storage::delete)
            dao.setContentUri(item.id, null)
            if (e.isStorageFull()) fail(item, DownloadNote.StorageFull) else fail(item, DownloadNote.Unexpected)
        }
    }

    /** Copies yt-dlp's finished [file] into MediaStore, named as the download, with its real extension. */
    private suspend fun publishFromFolder(item: DownloadEntity, file: File): Result {
        val extension = file.extension.lowercase()
        val (name, mime) = if (item.fileName.endsWith(".$extension", ignoreCase = true)) {
            item.fileName to item.mimeType
        } else {
            val renamed = item.fileName.substringBeforeLast('.') + ".$extension"
            renamed to MediaHeaders.resolveMime(null, renamed)
        }
        val uri = storage.createPending(name, mime, item.kind)
        if (name != item.fileName) dao.setFile(item.id, name, mime)
        dao.setContentUri(item.id, uri.toString())
        withContext(Dispatchers.IO) {
            file.inputStream().use { input -> storage.openOutput(uri, append = false).use { input.copyTo(it, BUFFER_SIZE) } }
        }
        val bytes = file.length()
        workFiles.delete(item.id)
        return complete(item, uri, bytes)
    }

    /** Writes yt-dlp's progress to Room and the notification, as often as the HTTP downloader does. */
    private suspend fun reportProgress(item: DownloadEntity, bytes: MutableStateFlow<Long?>) {
        val throttle = ProgressThrottle(item.totalBytes)
        var lastNotifiedAt = 0L
        bytes.filterNotNull().collect { done ->
            if (!throttle.shouldEmit(done)) return@collect
            // The size known up front is yt-dlp's estimate; never show more than 100%.
            val total = if (item.totalBytes > 0) maxOf(item.totalBytes, done) else -1
            dao.updateProgress(item.id, done, total)
            val now = SystemClock.elapsedRealtime()
            if (now - lastNotifiedAt >= NOTIFICATION_INTERVAL_MS) {
                lastNotifiedAt = now
                val percent = if (total > 0) ((done * 100) / total).toInt() else null
                runCatching { setForeground(foregroundInfo(item, percent)) }
            }
        }
    }

    private suspend fun retryOrFail(item: DownloadEntity): Result =
        if (runAttemptCount < MAX_ATTEMPTS - 1) {
            waiting(item.id, DownloadNote.ConnectionLost)
            Result.retry()
        } else {
            fail(item, DownloadNote.NetworkFailed)
        }

    private fun decide(response: Response<ResponseBody>, offset: Long, knownTotal: Long, hasValidator: Boolean) =
        RangeResume.decide(
            code = response.code(),
            requestedOffset = offset,
            contentRange = response.headers()["Content-Range"],
            contentLength = response.body()?.contentLength() ?: -1,
            knownTotal = knownTotal,
            hasValidator = hasValidator,
        )

    private suspend fun complete(item: DownloadEntity, uri: Uri, bytes: Long): Result {
        storage.publish(uri)
        dao.markCompleted(item.id, bytes, storage.readDurationMs(uri))
        notifyResult(item, failure = null)
        return Result.success()
    }

    /**
     * Finished, or failed for [failure]. A file of a post: the post's one notice, once its last
     * file has finished (or failed).
     */
    private suspend fun notifyResult(item: DownloadEntity, failure: DownloadNote?) {
        val batchId = item.batchId
        if (batchId == null) {
            if (failure == null) DownloadNotifications.showCompleted(applicationContext, item.id, item.title)
            else DownloadNotifications.showFailed(applicationContext, item.id, item.title, failure)
            return
        }
        val files = dao.getBatch(batchId)
        if (files.any { it.status in UNFINISHED }) return
        DownloadNotifications.showPostResult(
            applicationContext,
            batchId,
            title = item.postTitle ?: item.title,
            saved = files.count { it.status == DownloadStatus.COMPLETED },
            count = files.size,
            allImages = files.all { it.kind == MediaKind.IMAGE },
            // Cancelled ones were the user's choice, not a failure to report.
            failures = files.filter { it.status == DownloadStatus.FAILED }.map { it.id to DownloadNote.fromCode(it.errorMessage) },
        )
    }

    private fun IOException.isStorageFull(): Boolean =
        generateSequence<Throwable>(this) { it.cause }.any { error ->
            (error is ErrnoException && error.errno == OsConstants.ENOSPC) ||
                error.message?.contains("ENOSPC") == true || error.message?.contains("No space left") == true
        }

    private fun Response<ResponseBody>.closeQuietly() {
        body()?.close()
        errorBody()?.close()
    }

    /**
     * Paused by the user: the partial file stays until they resume. Cancelled by the user: it goes.
     * Stopped by the system (network lost, quota): it stays and WorkManager reruns the work,
     * which resumes from it.
     */
    private suspend fun onStopped(downloadId: Long, target: Uri?) {
        val status = dao.get(downloadId)?.status
        if (status == DownloadStatus.PAUSED) return
        val cancelledByUser = status == DownloadStatus.CANCELLED ||
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP
            } else {
                // e.g. the notification's Cancel action, which cancels the work without touching Room
                WorkManager.getInstance(applicationContext).getWorkInfoByIdFlow(id).first()?.state == WorkInfo.State.CANCELLED
            }
        if (cancelledByUser) {
            target?.let { storage.delete(it.toString()) }
            dao.setContentUri(downloadId, null)
            workFiles.delete(downloadId)
            dao.updateStatus(downloadId, DownloadStatus.CANCELLED)
        } else {
            waiting(downloadId, DownloadNote.WaitingToResume)
        }
    }

    private suspend fun waiting(downloadId: Long, note: DownloadNote) =
        dao.updateStatus(downloadId, DownloadStatus.QUEUED, note.code)

    private suspend fun fail(item: DownloadEntity, note: DownloadNote): Result {
        dao.updateStatus(item.id, DownloadStatus.FAILED, note.code)
        notifyResult(item, failure = note)
        return Result.failure()
    }

    private fun foregroundInfo(item: DownloadEntity, percent: Int?): ForegroundInfo {
        val cancel = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val pause = PauseDownloadReceiver.pendingIntent(applicationContext, item.id)
        val notification = DownloadNotifications.progress(applicationContext, item.title, percent, pause, cancel)
        return ForegroundInfo(item.id.toInt(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
        const val TAG = "DownloadWorker"
        private const val BUFFER_SIZE = 64 * 1024
        private const val NOTIFICATION_INTERVAL_MS = 1_000L
        private const val MAX_ATTEMPTS = 4
        private val UNFINISHED = setOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.PAUSED)

        fun uniqueName(downloadId: Long) = "download-$downloadId"
    }
}
