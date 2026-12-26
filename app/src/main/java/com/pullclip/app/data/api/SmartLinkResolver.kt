package com.pullclip.app.data.api

import com.pullclip.app.data.extract.YtDlpExtractor
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.model.DownloadOptions
import com.pullclip.app.domain.model.ExtractFailure
import com.pullclip.app.domain.model.Platform
import com.pullclip.app.domain.model.ResolvedMedia
import com.pullclip.app.domain.repository.LinkResolver
import javax.inject.Inject

/**
 * Direct file links download as they are. Links to sites like TikTok go to the on-device
 * extractor (yt-dlp). Any other link that turns out to be a web page is offered to it too, since
 * it knows many more sites (Reddit, Vimeo, SoundCloud…); if it finds nothing, the page error stands.
 * The [DownloadOptions] (audio only, quality) apply to what the extractor finds.
 */
class SmartLinkResolver @Inject constructor(
    private val direct: DirectLinkResolver,
    private val extractor: YtDlpExtractor,
) : LinkResolver {

    override suspend fun resolve(url: String, options: DownloadOptions): List<ResolvedMedia> {
        if (Platform.of(url) != null) return extractor.resolve(url, options)
        return try {
            listOf(direct.resolve(url))
        } catch (page: DownloadError.NotMedia) {
            try {
                extractor.resolve(url, options)
            } catch (e: DownloadError.ExtractFailed) {
                // An ordinary web page: yt-dlp reports it as unsupported, or finds no file in it.
                throw if (e.reason == ExtractFailure.UNSUPPORTED || e.reason == ExtractFailure.OTHER) page else e
            }
        }
    }
}
