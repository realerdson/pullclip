package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadListItem
import com.pullclip.app.domain.model.groupIntoPosts
import com.pullclip.app.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class ObserveDownloadsUseCase @Inject constructor(private val repository: DownloadRepository) {
    operator fun invoke(): Flow<List<Download>> = repository.observeDownloads()
}

/** The newest [limit] items, a post's files counting as one. */
class ObserveRecentDownloadsUseCase @Inject constructor(private val repository: DownloadRepository) {
    operator fun invoke(limit: Int = 5): Flow<List<DownloadListItem>> =
        repository.observeDownloads().map { it.groupIntoPosts().take(limit) }
}

class ObserveDownloadUseCase @Inject constructor(private val repository: DownloadRepository) {
    operator fun invoke(id: Long): Flow<Download?> = repository.observeDownload(id)
}
