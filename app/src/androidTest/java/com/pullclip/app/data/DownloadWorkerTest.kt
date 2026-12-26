package com.pullclip.app.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.pullclip.app.data.api.MediaApi
import com.pullclip.app.data.db.DownloadDao
import com.pullclip.app.data.db.DownloadEntity
import com.pullclip.app.data.db.PullClipDatabase
import com.pullclip.app.data.storage.ExtractorWorkFiles
import com.pullclip.app.data.storage.MediaStorage
import com.pullclip.app.data.worker.FileLink
import com.pullclip.app.data.worker.PageFileLinks
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.ExtractFailure
import com.pullclip.app.data.worker.DownloadWorker
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import java.io.File

/**
 * Runs the real [DownloadWorker] against a local test server, with a real (in-memory) database
 * and real MediaStore files, which are deleted after each test.
 */
@RunWith(AndroidJUnit4::class)
class DownloadWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val storage = MediaStorage(context)
    private val server = MockWebServer()
    private val createdUris = mutableListOf<Uri>()
    private lateinit var db: PullClipDatabase
    private lateinit var dao: DownloadDao
    private lateinit var api: MediaApi

    private val file = ByteArray(300_000) { (it * 31 % 251).toByte() }
    /** What the extractor knows in these tests: headers found earlier, and what finding again returns. */
    private var knownHeaders: Map<String, Map<String, String>> = emptyMap()
    private var findAgain: suspend (String, Int) -> FileLink = { _, _ -> error("no page link in this test") }
    /** Stands in for yt-dlp downloading a file itself: gets the page, item, choices and folder. */
    private var extractorDownload: suspend (String, Int, DownloadOptions, File, (Long?) -> Unit) -> File =
        { _, _, _, _, _ -> error("yt-dlp isn't used in this test") }
    private val pageLinks = object : PageFileLinks {
        override fun headersFor(url: String) = knownHeaders[url]
        override suspend fun findAgain(pageUrl: String, index: Int, options: DownloadOptions) = findAgain.invoke(pageUrl, index)
        override suspend fun download(pageUrl: String, item: Int, options: DownloadOptions, folder: File, onProgress: (Long?) -> Unit) =
            extractorDownload(pageUrl, item, options, folder, onProgress)
    }
    private val workFiles = ExtractorWorkFiles(context)
    private val etag = "\"v1\""

    @Before fun setUp() {
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, PullClipDatabase::class.java).build()
        dao = db.downloadDao()
        api = Retrofit.Builder().baseUrl(server.url("/")).client(OkHttpClient()).build().create(MediaApi::class.java)
    }

    @After fun tearDown() {
        server.close()
        createdUris.forEach { storage.delete(it.toString()) }
        db.close()
    }

    // --- helpers ---------------------------------------------------------------------------

    private val url get() = server.url("/clip.mp4").toString()

    private suspend fun insert(
        partialBytes: Int? = null,
        validator: String? = etag,
        originUrl: String? = null,
        extractorItem: Int? = null,
        kind: MediaKind = MediaKind.VIDEO,
    ): Long {
        val name = "pullclip-test-${System.nanoTime()}." + if (kind == MediaKind.AUDIO) "m4a" else "mp4"
        val uri = partialBytes?.let { bytes ->
            storage.createPending(name, "video/mp4", MediaKind.VIDEO).also { uri ->
                createdUris += uri
                storage.openOutput(uri, append = false).use { it.write(file, 0, bytes) }
            }
        }
        return dao.insert(
            DownloadEntity(
                sourceUrl = url, title = "clip", fileName = name, mimeType = if (kind == MediaKind.AUDIO) "audio/mp4" else "video/mp4",
                kind = kind, totalBytes = file.size.toLong(), downloadedBytes = (partialBytes ?: 0).toLong(),
                status = DownloadStatus.QUEUED, contentUri = uri?.toString(), durationMs = null,
                errorMessage = null, createdAt = 0, resumeValidator = validator, originUrl = originUrl,
                extractorItem = extractorItem,
            ),
        )
    }

    private suspend fun run(id: Long, attempt: Int = 0): Result {
        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setRunAttemptCount(attempt)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, name: String, params: WorkerParameters): ListenableWorker =
                    DownloadWorker(appContext, params, dao, api, storage, pageLinks, workFiles)
            })
            .build()
        return worker.doWork().also { dao.get(id)?.contentUri?.let { createdUris += Uri.parse(it) } }
    }

    private fun full() = MockResponse.Builder().code(200).addHeader("ETag", etag).body(Buffer().write(file)).build()

    private fun partial(from: Int) = MockResponse.Builder().code(206)
        .addHeader("ETag", etag)
        .addHeader("Content-Range", "bytes $from-${file.size - 1}/${file.size}")
        .body(Buffer().write(file, from, file.size - from))
        .build()

    private suspend fun savedBytes(id: Long): ByteArray {
        val uri = Uri.parse(dao.get(id)?.contentUri ?: error("download $id has no file"))
        return context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    }

    // --- tests -----------------------------------------------------------------------------

    @Test fun sendsTheSitesHeadersWithAFileFoundJustNow() = runTest {
        knownHeaders = mapOf(url to mapOf("User-Agent" to "Site/1.0", "Cookie" to "tt=1"))
        val id = insert(originUrl = "https://vt.tiktok.com/abc/")
        server.enqueue(full())

        assertEquals(Result.success(), run(id))

        val request = server.takeRequest()
        assertEquals("Site/1.0", request.headers["User-Agent"])
        assertEquals("tt=1", request.headers["Cookie"])
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun findsTheFileAgainOnALaterAttemptAndResumes() = runTest {
        val asked = mutableListOf<Pair<String, Int>>()
        val fresh = server.url("/fresh.mp4").toString()
        findAgain = { page, index -> asked += page to index; FileLink(fresh, mapOf("Referer" to "https://www.tiktok.com/")) }
        // A retry of a download found behind a page link: the old file link may have expired.
        val id = insert(partialBytes = 100_000, originUrl = "https://vt.tiktok.com/abc/")
        server.enqueue(partial(from = 100_000))

        assertEquals(Result.success(), run(id, attempt = 1))

        assertEquals(listOf("https://vt.tiktok.com/abc/" to 0), asked)
        val request = server.takeRequest()
        assertEquals("/fresh.mp4", request.url.encodedPath)
        assertEquals("bytes=100000-", request.headers["Range"])
        assertEquals("the validator guards the resume on the new link", etag, request.headers["If-Range"])
        assertEquals("https://www.tiktok.com/", request.headers["Referer"])
        assertEquals(fresh, dao.get(id)?.sourceUrl)
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun findsTheFileAgainAfterARestart() = runTest {
        // First attempt, but the process that found the file is gone, so its headers are too.
        val fresh = server.url("/fresh.mp4").toString()
        findAgain = { _, _ -> FileLink(fresh, emptyMap()) }
        val id = insert(originUrl = "https://vt.tiktok.com/abc/")
        server.enqueue(full())

        assertEquals(Result.success(), run(id))
        assertEquals("/fresh.mp4", server.takeRequest().url.encodedPath)
    }

    @Test fun failsWithAClearNoteWhenThePostIsGone() = runTest {
        findAgain = { _, _ -> throw DownloadError.ExtractFailed(ExtractFailure.UNAVAILABLE, "deleted") }
        val id = insert(originUrl = "https://vt.tiktok.com/abc/")

        assertEquals(Result.failure(), run(id))
        val row = dao.get(id)!!
        assertEquals(DownloadStatus.FAILED, row.status)
        assertEquals(DownloadNote.ExtractError(ExtractFailure.UNAVAILABLE).code, row.errorMessage)
    }

    @Test fun copiesWhatYtDlpDownloadedIntoSharedStorage() = runTest {
        val page = "https://www.youtube.com/watch?v=abc"
        var asked: Pair<String, Int>? = null
        extractorDownload = { pageUrl, item, _, folder, onProgress ->
            asked = pageUrl to item
            onProgress(file.size / 2L)
            File(folder.apply { mkdirs() }, "media.mp4").apply { writeBytes(file) }
        }
        val id = insert(originUrl = page, extractorItem = 1)

        assertEquals(Result.success(), run(id))

        assertEquals(page to 1, asked)
        val row = dao.get(id)!!
        assertEquals(DownloadStatus.COMPLETED, row.status)
        assertEquals(file.size.toLong(), row.totalBytes)
        assertArrayEquals(file, savedBytes(id))
        assertFalse("the private copy is removed", workFiles.folder(id).exists())
        assertEquals("no plain file request", 0, server.requestCount)
    }

    @Test fun soundFromYtDlpIsSavedAsM4a() = runTest {
        var options: DownloadOptions? = null
        extractorDownload = { _, _, given, folder, _ ->
            options = given
            File(folder.apply { mkdirs() }, "media.m4a").apply { writeBytes(file) }
        }
        val id = insert(originUrl = "https://soundcloud.com/a/b", extractorItem = 1, kind = MediaKind.AUDIO)

        assertEquals(Result.success(), run(id))

        assertEquals("sound is always taken out as M4A", true, options?.audioOnly)
        assertTrue(dao.get(id)!!.fileName.endsWith(".m4a"))
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun keepsYtDlpsPartsWhenTheConnectionDrops() = runTest {
        extractorDownload = { _, _, _, folder, _ ->
            File(folder.apply { mkdirs() }, "media.f299.mp4.part").writeBytes(file.copyOf(1_000))
            throw DownloadError.Unreachable("connection lost")
        }
        val id = insert(originUrl = "https://www.youtube.com/watch?v=abc", extractorItem = 1)

        assertEquals(Result.retry(), run(id))

        assertEquals(DownloadStatus.QUEUED, dao.get(id)!!.status)
        assertTrue("parts kept for the next attempt", File(workFiles.folder(id), "media.f299.mp4.part").exists())
        workFiles.delete(id)
    }

    @Test fun handsOverToYtDlpWhenThePageNoLongerHasOneFile() = runTest {
        findAgain = { _, _ -> FileLink("https://www.youtube.com/watch?v=abc", emptyMap(), extractorItem = 2) }
        var askedItem = 0
        extractorDownload = { _, item, _, folder, _ ->
            askedItem = item
            File(folder.apply { mkdirs() }, "media.mp4").apply { writeBytes(file) }
        }
        val id = insert(partialBytes = 100_000, originUrl = "https://www.youtube.com/watch?v=abc")

        assertEquals(Result.success(), run(id, attempt = 1))

        assertEquals(2, askedItem)
        assertEquals(2, dao.get(id)!!.extractorItem)
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun downloadsAWholeFileAndRemembersItsValidator() = runTest {
        server.enqueue(full())
        val id = insert()

        assertEquals(Result.success(), run(id))

        val row = dao.get(id)!!
        assertEquals(DownloadStatus.COMPLETED, row.status)
        assertEquals(etag, row.resumeValidator)
        assertArrayEquals(file, savedBytes(id))
        assertNull(server.takeRequest().headers["Range"])
    }

    @Test fun resumesFromThePartialFileWithRangeAndIfRange() = runTest {
        server.enqueue(partial(from = 100_000))
        val id = insert(partialBytes = 100_000)

        assertEquals(Result.success(), run(id))

        val request = server.takeRequest()
        assertEquals("bytes=100000-", request.headers["Range"])
        assertEquals(etag, request.headers["If-Range"])
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun startsOverWhenTheServerSendsTheWholeFile() = runTest {
        // What a server does when it ignores ranges, or when If-Range says the file changed.
        server.enqueue(full())
        val id = insert(partialBytes = 100_000)

        assertEquals(Result.success(), run(id))
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun asksAgainWithoutARangeWhenTheServersRangeIsWrong() = runTest {
        server.enqueue(partial(from = 0))
        server.enqueue(full())
        val id = insert(partialBytes = 100_000)

        assertEquals(Result.success(), run(id))

        assertEquals("bytes=100000-", server.takeRequest().headers["Range"])
        assertNull(server.takeRequest().headers["Range"])
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun finishesAFileThatWasAlreadyComplete() = runTest {
        server.enqueue(MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${file.size}").build())
        val id = insert(partialBytes = file.size)

        assertEquals(Result.success(), run(id))
        assertEquals(DownloadStatus.COMPLETED, dao.get(id)!!.status)
        assertArrayEquals(file, savedBytes(id))
    }

    @Test fun keepsThePartialFileWhenTheConnectionDrops() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).addHeader("ETag", etag).body(Buffer().write(file))
                .onResponseBody(SocketEffect.CloseSocket())
                .build(),
        )
        val id = insert()

        assertEquals(Result.retry(), run(id))

        val row = dao.get(id)!!
        assertEquals(DownloadStatus.QUEUED, row.status)
        val kept = storage.sizeOf(Uri.parse(row.contentUri ?: error("partial file was dropped"))) ?: 0
        assertTrue("kept $kept bytes", kept in 1 until file.size)
    }

    @Test fun failsOnNotFoundButRetriesAServerError() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        val missing = insert()
        assertEquals(Result.failure(), run(missing))
        assertEquals(DownloadStatus.FAILED, dao.get(missing)!!.status)

        server.enqueue(MockResponse.Builder().code(503).build())
        val busy = insert()
        assertEquals(Result.retry(), run(busy))
        assertEquals(DownloadStatus.QUEUED, dao.get(busy)!!.status)
    }
}
