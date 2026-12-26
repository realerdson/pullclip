package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class ObserveDownloadsUseCase @Inject constructor(private val repository: DownloadRepository) {
    operator fun invoke(): Flow<List<Download>> = repository.observeDownloads()
}

class ObserveRecentDownloadsUseCase @Inject constructor(private val repository: DownloadRepository) {
    operator fun invoke(limit: Int = 5): Flow<List<Download>> =
        repository.observeDownloads().map { it.take(limit) }
}

class ObserveDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    operator fun invoke(id: Long): Flow<Download?> = repository.observeDownload(id)
}
