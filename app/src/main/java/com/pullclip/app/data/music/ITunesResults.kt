package com.pullclip.app.data.music

import com.pullclip.app.domain.model.TrackInfo
import com.pullclip.app.domain.util.SongQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Reads the iTunes Search API's answer. Pure Kotlin so it is tested on the JVM. */
object ITunesResults {
    private val json = Json { ignoreUnknownKeys = true }

    /** The first result that really is the song [query] asked for, with a 600×600 cover; else null. */
    fun bestMatch(body: String, query: SongQuery.Query): TrackInfo? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        return (root["results"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .firstNotNullOfOrNull { result ->
                val track = result.string("trackName") ?: return@firstNotNullOfOrNull null
                val artist = result.string("artistName") ?: return@firstNotNullOfOrNull null
                val art = result.string("artworkUrl100") ?: return@firstNotNullOfOrNull null
                if (!SongQuery.matches(query, track, artist)) return@firstNotNullOfOrNull null
                TrackInfo(title = track, artist = artist, album = result.string("collectionName"), artworkUrl = largeArtwork(art))
            }
    }

    /** ".../100x100bb.jpg" → ".../600x600bb.jpg": the same picture, larger. */
    fun largeArtwork(url: String): String = url.replace(Regex("""/\d+x\d+(bb)?\.(jpg|png|webp)$"""), "/600x600bb.jpg")

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
