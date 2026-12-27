package com.pullclip.app.domain.repository

import com.pullclip.app.domain.model.AppRelease

/**
 * Where new versions of PullClip are published. PullClip is installed from an APK, not a store,
 * so nothing else tells the phone about updates.
 */
interface AppUpdates {
    /** False when the build doesn't say where releases are published: checking is then off. */
    val isEnabled: Boolean

    /** The version running now, e.g. "1.0.0". */
    val currentVersion: String

    /**
     * The latest published release; null while there is none yet.
     * @throws com.pullclip.app.domain.model.DownloadError.Unreachable
     */
    suspend fun latest(): AppRelease?
}
