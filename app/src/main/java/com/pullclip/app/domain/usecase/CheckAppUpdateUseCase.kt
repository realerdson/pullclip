package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.AppVersions
import com.pullclip.app.domain.repository.AppUpdates
import javax.inject.Inject

/** Is a newer PullClip out? Null when it isn't. @throws com.pullclip.app.domain.model.DownloadError.Unreachable */
class CheckAppUpdateUseCase @Inject constructor(private val updates: AppUpdates) {
    suspend operator fun invoke(): AppRelease? =
        updates.latest()?.takeIf { AppVersions.isNewer(it.version, updates.currentVersion) }
}
