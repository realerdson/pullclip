package com.pullclip.app.domain.model

/** The files one link gave together (a photo post, a carousel): shown and reported as one. */
data class DownloadPost(val id: Long, val downloads: List<Download>) {
    init {
        require(downloads.isNotEmpty())
    }

    private val first: Download get() = downloads.first()

    val title: String get() = first.postTitle ?: first.title
    val sourceName: String get() = first.sourceName
    val count: Int get() = downloads.size
    val completedCount: Int get() = downloads.count { it.status == DownloadStatus.COMPLETED }

    /** Failed or cancelled: they need a Retry. */
    val failed: List<Download> get() = downloads.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }

    val isUnfinished: Boolean get() = downloads.any { it.isUnfinished }

    /** Some are still downloading or waiting to; the rest may be paused. */
    val isActive: Boolean get() = downloads.any { it.isActive }

    val isCompleted: Boolean get() = downloads.all { it.status == DownloadStatus.COMPLETED }

    /** Every file a picture: "12 photos" rather than "12 files". */
    val allImages: Boolean get() = downloads.all { it.kind == MediaKind.IMAGE }

    val downloadedBytes: Long get() = downloads.sumOf { it.downloadedBytes.coerceAtLeast(0) }

    /** 0f..1f by files: a finished one counts whole, one under way by its own progress. */
    val progress: Float
        get() = downloads.sumOf { d ->
            when {
                d.status == DownloadStatus.COMPLETED -> 1.0
                d.isUnfinished -> (d.progress ?: 0f).toDouble()
                else -> 0.0
            }
        }.toFloat() / count

    /** What the card shows: the first file that can be previewed, or the first. */
    val cover: Download
        get() = downloads.firstOrNull {
            it.status == DownloadStatus.COMPLETED && it.contentUri != null && (it.kind == MediaKind.IMAGE || it.kind == MediaKind.VIDEO)
        } ?: first
}

/** One line of a downloads list: a single file, or the files of a post. */
sealed interface DownloadListItem {
    /** Stable across updates, and never the same for a file and a post. */
    val key: String

    data class Single(val download: Download) : DownloadListItem {
        override val key: String get() = "d${download.id}"
    }

    data class Post(val post: DownloadPost) : DownloadListItem {
        override val key: String get() = "p${post.id}"
    }
}

/**
 * Joins the files of each post into one item, where the post's newest file stood; keeps the
 * order otherwise. A post with one file left is shown as that file.
 */
fun List<Download>.groupIntoPosts(): List<DownloadListItem> {
    val byBatch = filter { it.batchId != null }.groupBy { it.batchId!! }
    val seen = HashSet<Long>()
    return mapNotNull { d ->
        val batch = d.batchId
        when {
            batch == null -> DownloadListItem.Single(d)
            !seen.add(batch) -> null
            else -> {
                val files = byBatch.getValue(batch).sortedBy { it.id }
                if (files.size == 1) DownloadListItem.Single(d) else DownloadListItem.Post(DownloadPost(batch, files))
            }
        }
    }
}

/**
 * The finished pictures, for the gallery: newest first, but a post's in their own order
 * (1, 2, 3…), so swiping through it follows the post.
 */
fun List<Download>.photos(): List<Download> = groupIntoPosts()
    .flatMap { item ->
        when (item) {
            is DownloadListItem.Single -> listOf(item.download)
            is DownloadListItem.Post -> item.post.downloads
        }
    }
    .filter { it.kind == MediaKind.IMAGE && it.status == DownloadStatus.COMPLETED && it.contentUri != null }
