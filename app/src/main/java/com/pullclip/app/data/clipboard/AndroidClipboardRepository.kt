package com.pullclip.app.data.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier
import com.pullclip.app.domain.repository.ClipboardRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wraps ClipboardManager. Android 10+ only lets the focused app read the clipboard, and
 * Android 12+ shows a "pasted from clipboard" notice on every read, so [hasNewLinkCandidate]
 * checks the clip's description (which shows no notice) before anything reads the text.
 */
@Singleton
class AndroidClipboardRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : ClipboardRepository {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private var lastSeenTimestamp = Long.MIN_VALUE

    override fun readText(): String? = runCatching {
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        clip.getItemAt(0).coerceToText(context)?.toString()
    }.getOrNull()

    override fun hasNewLinkCandidate(): Boolean {
        if (!clipboard.hasPrimaryClip()) return false
        val description = clipboard.primaryClipDescription ?: return false
        if (!description.hasMimeType("text/*")) return false
        if (description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return false

        val timestamp = description.timestamp
        if (timestamp == lastSeenTimestamp) return false
        lastSeenTimestamp = timestamp

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            description.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE
        ) {
            return description.getConfidenceScore(TextClassifier.TYPE_URL) >= 0.5f
        }
        return true
    }
}
