package com.pullclip.app.domain.repository

import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.ResolvedMedia

/**
 * Turns a link into downloadable media: a direct file link, or a post on a site such as TikTok
 * (found by the on-device extractor). One link can hold several files, e.g. a carousel.
 */
interface LinkResolver {
    /** Never empty. @throws com.pullclip.app.domain.model.DownloadError */
    suspend fun resolve(url: String, options: DownloadOptions = DownloadOptions()): List<ResolvedMedia>
}
