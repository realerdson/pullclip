package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.repository.DownloadRepository
import javax.inject.Inject

class CancelDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    suspend operator fun invoke(id: Long) = repository.cancel(id)
}

class RetryDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    suspend operator fun invoke(id: Long) = repository.retry(id)
}

class PauseDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    suspend operator fun invoke(id: Long) = repository.pause(id)
}

class ResumeDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    suspend operator fun invoke(id: Long) = repository.resume(id)
}

class DeleteDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    suspend operator fun invoke(id: Long) = repository.delete(id)
}
