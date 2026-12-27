package com.pullclip.app.domain.model

/** A song on the phone, as the music player sees it. Pure Kotlin: no Uri, no Context. */
data class Track(
    /** The phone's media index id; 0 for a file that isn't indexed (yet). */
    val id: Long,
    /** content:// URI string: what is played, and what favourites and playlists remember. */
    val uri: String,
    val title: String,
    /** Null when the file doesn't say (most downloaded clips). */
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long = 0,
    val durationMs: Long = 0,
    /** Folder path in shared storage, like "Music/PullClip/". */
    val folder: String = "",
    val dateAddedSec: Long = 0,
    val sizeBytes: Long = 0,
    val mimeType: String = "",
) {
    /** Saved by PullClip (Music/PullClip), not just found on the phone. */
    val fromPullClip: Boolean get() = folder.startsWith(PULLCLIP_FOLDER, ignoreCase = true)

    /** The last part of [folder]: "PullClip" for "Music/PullClip/". */
    val folderName: String get() = folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder }

    companion object {
        const val PULLCLIP_FOLDER = "Music/PullClip"

        /** The phone index id in a content URI, "…/audio/media/42" → 42 (else 0), to match URI spellings. */
        fun idFromUri(uri: String): Long = uri.substringAfterLast('/').toLongOrNull() ?: 0

        /**
         * The spelling the library uses for a song's URI ("content://media/external/audio/media/42"), so a
         * song played from Downloads ("…/external_primary/…") is saved under the same key in playlists and favourites.
         */
        fun libraryUri(uri: String): String {
            val id = idFromUri(uri)
            return if (id > 0 && uri.startsWith("content://media/") && "/audio/media/" in uri) "content://media/external/audio/media/$id" else uri
        }
    }
}

data class Album(val id: Long, val title: String, val artist: String?, val tracks: List<Track>)

data class Artist(val name: String, val tracks: List<Track>) {
    val albumCount: Int get() = tracks.mapNotNull { it.album }.distinct().size
}

data class MusicFolder(val path: String, val name: String, val tracks: List<Track>)

data class Playlist(val id: Long, val name: String, val trackUris: List<String>)

/** Shuffle and repeat, as the player understands them. */
enum class RepeatMode { OFF, ALL, ONE }

/** What the music player is doing now. */
data class PlaybackState(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
) {
    val current: Track? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index < queue.lastIndex || repeat != RepeatMode.OFF
}

/** Song details found online for a track, with its cover saved on the phone. */
data class TrackInfo(val title: String, val artist: String, val album: String?, val artworkUrl: String)

/**
 * Equalizer, bass boost and surround. Levels are in millibels (100 = 1 dB), keyed by band index;
 * strengths 0..1000. Bass boost is on out of the box.
 */
data class AudioEffectsSettings(
    val enabled: Boolean = true,
    /** A device preset index, or -1 for the user's own band levels. */
    val preset: Int = -1,
    val bandLevels: List<Int> = emptyList(),
    val bassBoost: Int = DEFAULT_BASS_BOOST,
    val virtualizer: Int = 0,
) {
    companion object {
        const val DEFAULT_BASS_BOOST = 600
        const val MAX_STRENGTH = 1000
    }
}

/** What this phone's equalizer offers. */
data class EqualizerInfo(
    /** Centre frequency of each band, in Hz. */
    val bandFrequencies: List<Int>,
    val minLevel: Int,
    val maxLevel: Int,
    val presets: List<String>,
    val bassBoostSupported: Boolean,
    val virtualizerSupported: Boolean,
)
