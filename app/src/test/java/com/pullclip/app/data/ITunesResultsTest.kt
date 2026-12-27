package com.pullclip.app.data

import com.pullclip.app.data.music.ITunesResults
import com.pullclip.app.domain.util.SongQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ITunesResultsTest {
    private val body = """
        {"resultCount":2,"results":[
          {"wrapperType":"track","kind":"song","artistName":"Adele","collectionName":"25","trackName":"When We Were Young",
           "artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Music/v4/aa/bb/source/100x100bb.jpg"},
          {"wrapperType":"track","kind":"song","artistName":"Adele","collectionName":"25","trackName":"Hello",
           "artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Music/v4/cc/dd/source/100x100bb.jpg"}
        ]}
    """.trimIndent()

    @Test fun picksTheResultThatIsTheSongWithALargeCover() {
        val info = ITunesResults.bestMatch(body, SongQuery.build("Adele - Hello (Official Video)", null)!!)!!
        assertEquals("Hello", info.title)
        assertEquals("Adele", info.artist)
        assertEquals("25", info.album)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/v4/cc/dd/source/600x600bb.jpg", info.artworkUrl)
    }

    @Test fun noMatchingResultMeansNoCover() {
        assertNull(ITunesResults.bestMatch(body, SongQuery.build("Adele - Skyfall", null)!!))
    }

    @Test fun somethingThatIsNotTheApisAnswerMeansNoCover() {
        val query = SongQuery.build("Adele - Hello", null)!!
        assertNull(ITunesResults.bestMatch("<html>busy</html>", query))
        assertNull(ITunesResults.bestMatch("""{"resultCount":0,"results":[]}""", query))
    }

    @Test fun largeArtworkLeavesOtherUrlsAlone() {
        assertEquals("https://x/y/600x600bb.jpg", ITunesResults.largeArtwork("https://x/y/60x60bb.jpg"))
        assertEquals("https://x/y/cover.jpg", ITunesResults.largeArtwork("https://x/y/cover.jpg"))
    }
}
