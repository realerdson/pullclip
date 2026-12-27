package com.pullclip.app.domain.util

import java.text.Normalizer

/**
 * Turns a downloaded clip's title ("Artist - Song (Official Video) #fyp 🔥") into a search for
 * the song, and decides whether a search result really is that song. It errs on the side of no
 * cover over a wrong one: TikTok titles like "Best wallpapers ever" must not get some album's art.
 */
object SongQuery {

    /** A search to send, or null when the title doesn't look like a song. */
    data class Query(val term: String, val words: Set<String>, val artistKnown: Boolean)

    fun build(title: String, artist: String?): Query? {
        val knownArtist = artist?.takeUnless { it.isBlank() || it.equals("<unknown>", ignoreCase = true) }?.let(::clean)
        val cleanTitle = clean(title)
        if (cleanTitle.isBlank()) return null
        val term = listOfNotNull(knownArtist, cleanTitle).joinToString(" ").trim()
        val words = words(term)
        // With no artist, one or two words is too little to tell a song from a caption.
        if (knownArtist.isNullOrBlank() && words.size < MIN_WORDS_WITHOUT_ARTIST) return null
        if (term.length > MAX_TERM_LENGTH) return null
        return Query(term, words, artistKnown = !knownArtist.isNullOrBlank())
    }

    /** True when result [trackName] by [artistName] is the song [query] asked for. */
    fun matches(query: Query, trackName: String, artistName: String): Boolean {
        val trackWords = words(clean(trackName))
        if (trackWords.isEmpty() || !query.words.containsAll(trackWords)) return false
        val artistWords = words(clean(artistName)).filter { it.length >= 2 }
        val artistNamed = artistWords.isNotEmpty() && artistWords.any { it in query.words }
        return artistNamed || (!query.artistKnown && trackWords.size >= MIN_TRACK_WORDS_ALONE)
    }

    /** Lowercase words without accents, brackets, hashtags, emoji, "official video" and the like. */
    fun clean(text: String): String {
        var s = text
        s = s.replace(Regex("""https?://\S+"""), " ")
        s = s.replace(Regex("""[(\[{【「][^)\]}】」]*[)\]}】」]"""), " ")
        s = s.replace(Regex("""[#@]\S+"""), " ")
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")
        s = s.lowercase()
        s = s.replace(Regex("""[^\p{L}\p{N}'&]+"""), " ")
        return s.split(' ').filter { it.isNotBlank() && it !in NOISE }.joinToString(" ")
    }

    private fun words(text: String): Set<String> = text.split(' ').map { it.trim('\'') }.filter { it.isNotBlank() }.toSet()

    private val NOISE = setOf(
        "official", "video", "music", "lyrics", "lyric", "audio", "hd", "hq", "4k", "mv", "visualizer",
        "visualiser", "clip", "officiel", "oficial", "feat", "ft", "featuring", "prod", "remastered", "remaster",
        "live", "version", "full", "song", "new", "fyp", "foryou", "viral", "tiktok", "&",
    )

    private const val MIN_WORDS_WITHOUT_ARTIST = 2
    private const val MIN_TRACK_WORDS_ALONE = 3
    private const val MAX_TERM_LENGTH = 120
}
