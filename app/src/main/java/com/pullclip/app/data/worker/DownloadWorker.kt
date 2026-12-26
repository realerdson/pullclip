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
import com.pullclip.app.data.api.RangeResume
import com.pullclip.app.data.api.ResumeDecision
import com.pullclip.app.data.db.DownloadDao
import com.pullclip.app.data.db.DownloadEntity
import com.pullclip.app.data.storage.MediaStorage
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.DownloadStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * Streams one download into MediaStore. Runs as a foreground (dataSync) job so the system
 * keeps it alive, and writes progress to Room at most about once per percent. An interrupted
 * download keeps its partial file and resumes with an HTTP Range request.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadDao,
    private val api: MediaApi,
    private val storage: MediaStorage,
    private val pageLinks: PageFileLinks,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val downloadId = inputData.getLong(KEY_DOWNLOAD_ID, -1L)
        val item = dao.get(downloadId) ?: return Result.failure()

        runCatching { setForeground(foregroundInfo(item, percent = null)) }
            .onFailure { Log.w(TAG, "Couldn't start in the foreground; continuing in the background", it) }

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
                    pageLinks.findAgain(item.originUrl, item.originIndex)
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
        DownloadNotifications.showResult(applicationContext, item.id, item.title, success = true)
        return Result.success()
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
            dao.updateStatus(downloadId, DownloadStatus.CANCELLED)
        } else {
            waiting(downloadId, DownloadNote.WaitingToResume)
        }
    }

    private suspend fun waiting(downloadId: Long, note: DownloadNote) =
        dao.updateStatus(downloadId, DownloadStatus.QUEUED, note.code)

    private suspend fun fail(item: DownloadEntity, note: DownloadNote): Result {
        dao.updateStatus(item.id, DownloadStatus.FAILED, note.code)
        DownloadNotifications.showResult(applicationContext, item.id, item.title, success = false)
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

        fun uniqueName(downloadId: Long) = "download-$downloadId"
    }
}
