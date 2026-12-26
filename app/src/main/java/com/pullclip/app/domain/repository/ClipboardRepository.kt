package com.pullclip.app.domain.repository

/** Android 10+ lets only the focused app read the clipboard: call these from the foreground. */
interface ClipboardRepository {
    /** Reads the clipboard text. On Android 12+ the system shows a "pasted" notice. */
    fun readText(): String?

    /**
     * Cheap check that does not read the contents (so no system notice): true when the clip
     * changed since the last call and may hold a link.
     */
    fun hasNewLinkCandidate(): Boolean
}
