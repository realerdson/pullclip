package com.pullclip.app.data.music

import android.util.Log
import com.pullclip.app.domain.model.TrackInfo
import com.pullclip.app.domain.repository.TrackInfoLookup
import com.pullclip.app.domain.util.SongQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apple's free iTunes Search API (no account, no key). Only the cleaned-up song title and artist
 * are sent. Throws IOException when the search couldn't be made (offline, rate limited).
 */
@Singleton
class ITunesTrackInfo @Inject constructor(private val client: OkHttpClient) : TrackInfoLookup {

    override suspend fun lookup(title: String, artist: String?): TrackInfo? {
        val query = SongQuery.build(title, artist) ?: return null
        return withContext(Dispatchers.IO) {
            val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                .addQueryParameter("term", query.term)
                .addQueryParameter("media", "music")
                .addQueryParameter("entity", "song")
                .addQueryParameter("limit", "8")
                .build()
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("song search answered ${response.code}")
                    ITunesResults.bestMatch(response.body.string(), query)
                }
            } catch (e: IOException) {
                Log.i(TAG, "Song lookup failed: ${e.javaClass.simpleName}")
                throw e
            }
        }
    }

    private companion object {
        const val TAG = "SongLookup"
    }
}
