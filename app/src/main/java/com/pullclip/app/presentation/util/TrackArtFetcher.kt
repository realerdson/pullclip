package com.pullclip.app.presentation.util

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.repository.ArtworkRepository
import okio.FileSystem
import okio.Path.Companion.toPath

/** Ask Coil for a song's cover with this: `AsyncImage(model = TrackArt(track), …)`. */
data class TrackArt(val track: Track)

/** Loads [TrackArt] through [ArtworkRepository]: the saved cover, found the first time. No cover is an error. */
class TrackArtFetcher(private val art: TrackArt, private val artwork: ArtworkRepository) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val path = artwork.artworkPath(art.track) ?: throw NoCoverException()
        return SourceFetchResult(
            source = ImageSource(file = path.toPath(), fileSystem = FileSystem.SYSTEM),
            mimeType = "image/jpeg",
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val artwork: ArtworkRepository) : Fetcher.Factory<TrackArt> {
        override fun create(data: TrackArt, options: Options, imageLoader: ImageLoader): Fetcher = TrackArtFetcher(data, artwork)
    }

    /** One memory-cache entry per song. */
    class Key : Keyer<TrackArt> {
        override fun key(data: TrackArt, options: Options): String = "track-art:${data.track.uri}"
    }

    class NoCoverException : RuntimeException("No cover")
}
