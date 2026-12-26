package com.pullclip.app.data.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Private folders where yt-dlp downloads a file it handles itself (picture and sound joined, or
 * sound taken out of a video), one per download. The partial parts stay there while a download
 * is paused, so it can continue; the finished file is copied into shared storage and the folder
 * goes. Not backed up, and not in the cache, which Android may clear while a download is paused.
 */
@Singleton
class ExtractorWorkFiles @Inject constructor(@ApplicationContext private val context: Context) {
    fun folder(downloadId: Long): File = File(context.noBackupFilesDir, "$ROOT/$downloadId")

    fun delete(downloadId: Long) {
        folder(downloadId).deleteRecursively()
    }

    private companion object {
        const val ROOT = "extractor-downloads"
    }
}
