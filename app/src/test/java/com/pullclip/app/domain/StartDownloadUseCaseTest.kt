package com.pullclip.app.domain

import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.ResolvedMedia
import com.pullclip.app.domain.repository.DownloadPreferences
import com.pullclip.app.domain.repository.DownloadRepository
import com.pullclip.app.domain.repository.LinkResolver
import com.pullclip.app.domain.repository.StorageSpace
import com.pullclip.app.domain.usecase.StartDownloadUseCase
import com.pullclip.app.domain.usecase.StartDownloadUseCase.Companion.RESERVE_BYTES
import com.pullclip.app.domain.usecase.StartResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StartDownloadUseCaseTest {
    private val media = ResolvedMedia("https://x.io/a.mp4", "a.mp4", "a", "video/mp4", MediaKind.VIDEO, 10)

    private var resolved = 0
    private var resolvedWith: DownloadOptions? = null
    private fun resolver(block: () -> List<ResolvedMedia>) = object : LinkResolver {
        override suspend fun resolve(url: String, options: DownloadOptions): List<ResolvedMedia> {
            resolved++
            resolvedWith = options
            return block()
        }
    }

    private class FakePreferences(initial: DownloadOptions = DownloadOptions()) : DownloadPreferences {
        override val options = MutableStateFlow(initial)
        override fun setAudioOnly(value: Boolean) { options.value = options.value.copy(audioOnly = value) }
        override fun setHighQuality(value: Boolean) { options.value = options.value.copy(highQuality = value) }
        override fun setMp3(value: Boolean) { options.value = options.value.copy(mp3 = value) }
    }
    private val preferences = FakePreferences()

    private fun space(bytes: Long) = object : StorageSpace {
        override fun availableBytes() = bytes
    }

    private class FakeRepo(private val existing: List<Download> = emptyList()) : DownloadRepository {
        val enqueued = mutableListOf<ResolvedMedia>()
        val resumed = mutableListOf<Long>()
        override fun observeDownloads(): Flow<List<Download>> = emptyFlow()
        override fun observeDownload(id: Long): Flow<Download?> = emptyFlow()
        var askedAudioOnly: Boolean? = null
        override suspend fun findExisting(urls: Collection<String>, audioOnly: Boolean): Download? {
            askedAudioOnly = audioOnly
            return existing.firstOrNull { it.sourceUrl in urls }
        }
        override suspend fun enqueue(files: List<ResolvedMedia>): List<Long> { enqueued += files; return files.indices.map { 42L + it } }
        override suspend fun cancel(id: Long) = Unit
        override suspend fun retry(id: Long) = Unit
        override suspend fun pause(id: Long) = Unit
        override suspend fun resume(id: Long) { resumed += id }
        override suspend fun delete(id: Long) = Unit
    }

    private fun download(url: String, status: DownloadStatus, id: Long = 7) = Download(
        id = id, sourceUrl = url, title = "a", fileName = "a.mp4", mimeType = "video/mp4", kind = MediaKind.VIDEO,
        totalBytes = 10, downloadedBytes = 0, status = status, contentUri = null, durationMs = null,
        note = null, createdAt = 0,
    )

    private fun useCase(repo: FakeRepo, free: Long = Long.MAX_VALUE, resolve: () -> ResolvedMedia = { media }) =
        StartDownloadUseCase(resolver { listOf(resolve()) }, repo, space(free), preferences)

    @Test fun `queues a resolved link`() = runTest {
        val repo = FakeRepo()
        val result = useCase(repo)("see https://x.io/a.mp4")
        assertEquals(StartResult.Started(42), result.getOrThrow())
        assertEquals(listOf(media), repo.enqueued)
    }

    @Test fun `rejects text without a link and never resolves`() = runTest {
        val repo = FakeRepo()
        val result = useCase(repo) { error("should not resolve") }("hello")
        assertTrue(result.exceptionOrNull() is DownloadError.InvalidLink)
        assertTrue(repo.enqueued.isEmpty())
    }

    @Test fun `queues every file of a carousel and checks their total size`() = runTest {
        val photos = (1..3).map { media.copy(url = "https://cdn.example/$it.jpg", kind = MediaKind.IMAGE, mimeType = "image/jpeg", sizeBytes = 100, originUrl = "https://x.io/p", originIndex = it - 1) }
        val repo = FakeRepo()
        val result = StartDownloadUseCase(resolver { photos }, repo, space(Long.MAX_VALUE), preferences)("https://x.io/p")
        assertEquals(StartResult.Started(42, count = 3, allImages = true), result.getOrThrow())
        assertEquals(photos, repo.enqueued)

        val tight = FakeRepo()
        val full = StartDownloadUseCase(resolver { photos }, tight, space(RESERVE_BYTES + 250), preferences)("https://x.io/p")
        assertEquals(300L, (full.exceptionOrNull() as DownloadError.NotEnoughSpace).neededBytes)
        assertTrue(tight.enqueued.isEmpty())
    }

    @Test fun `passes resolver errors through`() = runTest {
        val repo = FakeRepo()
        val result = useCase(repo) { throw DownloadError.NotMedia("text/html") }("https://x.io")
        assertTrue(result.exceptionOrNull() is DownloadError.NotMedia)
        assertTrue(repo.enqueued.isEmpty())
    }

    @Test fun `a downloaded link is refused without touching the network`() = runTest {
        val repo = FakeRepo(listOf(download(media.url, DownloadStatus.COMPLETED)))
        val error = useCase(repo)(media.url).exceptionOrNull()
        assertTrue(error is DownloadError.AlreadyDownloaded)
        assertEquals(7L, (error as DownloadError.AlreadyDownloaded).downloadId)
        assertEquals(0, resolved)
        assertTrue(repo.enqueued.isEmpty())
    }

    @Test fun `a link that is downloading is refused`() = runTest {
        val repo = FakeRepo(listOf(download(media.url, DownloadStatus.RUNNING)))
        assertTrue(useCase(repo)(media.url).exceptionOrNull() is DownloadError.AlreadyDownloading)
    }

    @Test fun `a paused link is resumed instead of started again`() = runTest {
        val repo = FakeRepo(listOf(download(media.url, DownloadStatus.PAUSED, id = 9)))
        assertEquals(StartResult.Resumed(9), useCase(repo)(media.url).getOrThrow())
        assertEquals(listOf(9L), repo.resumed)
        assertTrue(repo.enqueued.isEmpty())
    }

    @Test fun `a short link that redirects to a known file is a duplicate too`() = runTest {
        val repo = FakeRepo(listOf(download(media.url, DownloadStatus.COMPLETED)))
        val result = useCase(repo)("https://short.link/abc")
        assertTrue(result.exceptionOrNull() is DownloadError.AlreadyDownloaded)
        assertEquals(1, resolved)
    }

    @Test fun `download again skips the duplicate check`() = runTest {
        val repo = FakeRepo(listOf(download(media.url, DownloadStatus.COMPLETED)))
        assertEquals(StartResult.Started(42), useCase(repo)(media.url, allowDuplicate = true).getOrThrow())
    }

    @Test fun `refuses a file that won't fit, keeping a reserve free`() = runTest {
        val big = media.copy(sizeBytes = 500L * 1024 * 1024)
        val repo = FakeRepo()
        val error = useCase(repo, free = big.sizeBytes + RESERVE_BYTES - 1) { big }(big.url).exceptionOrNull()
        assertTrue(error is DownloadError.NotEnoughSpace)
        assertTrue(repo.enqueued.isEmpty())
        // Exactly enough (file + reserve) is fine.
        assertTrue(useCase(repo, free = big.sizeBytes + RESERVE_BYTES) { big }(big.url).isSuccess)
    }

    @Test fun `unknown size or unknown free space doesn't block a download`() = runTest {
        assertTrue(useCase(FakeRepo(), free = 0) { media.copy(sizeBytes = -1) }(media.url).isSuccess)
        assertTrue(useCase(FakeRepo(), free = -1)(media.url).isSuccess)
    }

    @Test fun `finds the file with the user's current choices`() = runTest {
        preferences.setAudioOnly(true)
        preferences.setHighQuality(true)
        val repo = FakeRepo()
        useCase(repo)(media.url)
        assertEquals(DownloadOptions(audioOnly = true, highQuality = true), resolvedWith)
        // A post's sound is a different download from its video.
        assertEquals(true, repo.askedAudioOnly)
    }
}
