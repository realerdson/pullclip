package com.pullclip.app.domain.model

/** What we learned about a link before downloading it. */
data class ResolvedMedia(
    val url: String,
    val fileName: String,
    val title: String,
    val mimeType: String,
    val kind: MediaKind,
    /** -1 when unknown. */
    val sizeBytes: Long,
    /**
     * The page link the user gave (a TikTok post…), when [url] was found behind it. Such file
     * links expire, so a later attempt finds the file again from this (and [originIndex]).
     */
    val originUrl: String? = null,
    /** Position among the files the page holds (a carousel holds several). */
    val originIndex: Int = 0,
    /** Request headers the site requires for [url] (user agent, cookies…). */
    val headers: Map<String, String> = emptyMap(),
)
