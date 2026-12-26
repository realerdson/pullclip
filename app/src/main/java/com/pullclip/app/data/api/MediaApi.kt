package com.pullclip.app.data.api

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.HEAD
import retrofit2.http.Header
import retrofit2.http.HeaderMap
import retrofit2.http.Streaming
import retrofit2.http.Url

/** Every call takes an absolute URL, so the Retrofit base URL is only a placeholder. */
interface MediaApi {
    @HEAD
    suspend fun head(@Url url: String): Response<Unit>

    /** Fallback for servers that refuse HEAD: asks for a single byte. */
    @Streaming
    @GET
    suspend fun probe(@Url url: String, @Header("Range") range: String = "bytes=0-0"): Response<ResponseBody>

    /**
     * The file, or with [range] (`bytes=N-`) only its rest. [ifRange] makes the server send the
     * whole file (200) instead of the range when it has changed since. Null headers are omitted.
     * [headers] are what the site wants for a file found behind a page link (user agent, cookies).
     */
    @Streaming
    @GET
    suspend fun download(
        @Url url: String,
        @Header("Range") range: String? = null,
        @Header("If-Range") ifRange: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap(),
    ): Response<ResponseBody>
}
