package com.pullclip.app.domain

import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadListItem
import com.pullclip.app.domain.model.DownloadPost
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.domain.model.groupIntoPosts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPostTest {

    private fun file(
        id: Long,
        batch: Long? = null,
        status: DownloadStatus = DownloadStatus.COMPLETED,
        kind: MediaKind = MediaKind.IMAGE,
        downloaded: Long = 100,
        total: Long = 100,
    ) = Download(
        id = id, sourceUrl = "https://cdn.example/$id", title = "Trip $id", fileName = "$id.jpg", mimeType = "image/jpeg",
        kind = kind, totalBytes = total, downloadedBytes = downloaded, status = status, contentUri = "content://media/$id",
        durationMs = null, note = null, createdAt = id, originUrl = "https://www.tiktok.com/@a/photo/1",
        batchId = batch, postTitle = batch?.let { "Trip" },
    )

    @Test fun aPostsFilesBecomeOneItemWhereItsNewestStood() {
        // Newest first, as the list comes from the database.
        val items = listOf(file(9), file(8, batch = 5), file(7, batch = 5), file(6), file(5, batch = 5), file(4)).groupIntoPosts()

        assertEquals(listOf("d9", "p5", "d6", "d4"), items.map { it.key })
        val post = (items[1] as DownloadListItem.Post).post
        assertEquals(listOf(5L, 7L, 8L), post.downloads.map { it.id })
        assertEquals("Trip", post.title)
    }

    @Test fun aPostWithOneFileLeftIsThatFile() {
        val items = listOf(file(3), file(2, batch = 1)).groupIntoPosts()
        assertEquals(listOf(DownloadListItem.Single(file(3)), DownloadListItem.Single(file(2, batch = 1))), items)
    }

    @Test fun progressCountsEachFileAlike() {
        val post = DownloadPost(
            1,
            listOf(
                file(1, batch = 1),
                file(2, batch = 1, status = DownloadStatus.RUNNING, downloaded = 50),
                file(3, batch = 1, status = DownloadStatus.QUEUED, downloaded = 0, total = -1),
                file(4, batch = 1, status = DownloadStatus.FAILED, downloaded = 0),
            ),
        )
        assertEquals(1.5f / 4, post.progress, 0.0001f)
        assertEquals(1, post.completedCount)
        assertEquals(listOf(4L), post.failed.map { it.id })
        assertTrue(post.isUnfinished)
        assertTrue(post.isActive)
        assertFalse(post.isCompleted)
        assertEquals(150L, post.downloadedBytes)
    }

    @Test fun aPausedPostIsUnfinishedButNotActive() {
        val post = DownloadPost(1, listOf(file(1, batch = 1), file(2, batch = 1, status = DownloadStatus.PAUSED, downloaded = 10)))
        assertTrue(post.isUnfinished)
        assertFalse(post.isActive)
    }

    @Test fun photosOnlyOrMixed() {
        assertTrue(DownloadPost(1, listOf(file(1, batch = 1), file(2, batch = 1))).allImages)
        assertFalse(DownloadPost(1, listOf(file(1, batch = 1), file(2, batch = 1, kind = MediaKind.VIDEO))).allImages)
    }

    @Test fun theCoverIsAFinishedPicture() {
        val post = DownloadPost(1, listOf(file(1, batch = 1, status = DownloadStatus.RUNNING), file(2, batch = 1)))
        assertEquals(2L, post.cover.id)
    }
}
