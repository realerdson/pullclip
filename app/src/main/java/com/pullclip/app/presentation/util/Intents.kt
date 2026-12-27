package com.pullclip.app.presentation.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import com.pullclip.app.R
import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.Download

fun Context.shareDownload(download: Download) {
    val uri = download.contentUri?.toUri() ?: return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = download.mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, getString(R.string.share)))
}

/** Shares the finished files together, as one message. */
fun Context.shareDownloads(downloads: List<Download>) {
    val files = downloads.filter { it.contentUri != null }
    if (files.size <= 1) return files.firstOrNull()?.let(::shareDownload) ?: Unit
    val types = files.map { it.mimeType }.distinct()
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = types.singleOrNull() ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { it.contentUri!!.toUri() }))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, getString(R.string.share)))
}

fun Context.openWithOtherApp(download: Download) {
    val uri = download.contentUri?.toUri() ?: return
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, download.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startSafely(Intent.createChooser(view, getString(R.string.open_with)))
}

fun Context.openBrowser() {
    val browser = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(browser)
    } catch (_: ActivityNotFoundException) {
        startSafely(Intent(Intent.ACTION_VIEW, "https://".toUri()))
    }
}

/** Opens a new PullClip's APK in the browser (or its release page); Android installs it from there. */
fun Context.openRelease(release: AppRelease) =
    startSafely(Intent(Intent.ACTION_VIEW, (release.downloadUrl ?: release.pageUrl).toUri()))

private fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
    }
}
