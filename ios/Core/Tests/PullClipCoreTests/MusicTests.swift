import XCTest
@testable import PullClipCore

final class MusicTests: XCTestCase {
    private let songs = [
        Track(id: "1", title: "Hello", artist: "Adele", album: "25"),
        Track(id: "2", title: "Send My Love", artist: "Adele", album: "25"),
        Track(id: "3", title: "Rolling in the Deep", artist: "Adele", album: "21"),
        Track(id: Track.id(filePath: "Music/Clip.m4a"), title: "Clip from TikTok"),
        Track(id: "5", title: "Blinding Lights", artist: "The Weeknd", album: "After Hours"),
    ]

    func testGroupingAndSearch() {
        XCTAssertEqual(MusicGrouping.albums(songs).map(\.title), ["21", "25", "After Hours"])
        XCTAssertEqual(MusicGrouping.albums(songs)[1].tracks.map(\.id), ["1", "2"])
        XCTAssertEqual(MusicGrouping.artists(songs).map(\.name), ["Adele", "The Weeknd"])
        XCTAssertEqual(MusicGrouping.artists(songs)[0].albumCount, 2)
        XCTAssertEqual(MusicGrouping.songs(of: ["5", "gone", "1"], in: songs).map(\.id), ["5", "1"])
        XCTAssertEqual(MusicGrouping.search(songs, "adele 25").map(\.id), ["1", "2"])
        XCTAssertEqual(MusicGrouping.search(songs, "LIGHTS").map(\.id), ["5"])
        XCTAssertEqual(MusicGrouping.search(songs, "  "), songs)
        XCTAssertEqual(songs[3].filePath, "Music/Clip.m4a")
        XCTAssertFalse(songs[0].fromPullClip)
    }

    private func queue(at index: Int = 0) -> PlayQueue {
        var queue = PlayQueue()
        queue.play(songs, startAt: index, shuffled: false)
        return queue
    }

    func testTheQueueEndsRepeatsOrStaysOnOneSong() {
        var q = queue(at: 4)
        XCTAssertFalse(q.advance(automatic: true))
        XCTAssertEqual(q.index, 4)
        q.repeatMode = .one
        XCTAssertTrue(q.advance(automatic: true))
        XCTAssertEqual(q.index, 4)
        // Next always goes on, even on "repeat this song".
        XCTAssertTrue(q.advance(automatic: false))
        XCTAssertEqual(q.index, 0)
        q.repeatMode = .all
        q.goBack()
        XCTAssertEqual(q.index, 4)
        var empty = PlayQueue()
        XCTAssertFalse(empty.advance(automatic: true))
        XCTAssertNil(empty.current)
    }

    func testShuffleKeepsTheSongPlayingAndCanBeUndone() {
        var q = queue(at: 2)
        q.setShuffle(true)
        XCTAssertEqual(q.current?.id, "3")
        XCTAssertEqual(Set(q.tracks), Set(songs))
        q.setShuffle(false)
        XCTAssertEqual(q.tracks, songs)
        XCTAssertEqual(q.index, 2)
        q.play(songs, startAt: 0, shuffled: true)
        XCTAssertTrue(q.shuffle)
        XCTAssertEqual(q.index, 0)
        XCTAssertEqual(q.tracks.count, songs.count)
    }

    func testEditingTheQueueFollowsTheSongPlaying() {
        var q = queue(at: 2)
        q.move(from: 0, to: 4)
        XCTAssertEqual(q.current?.id, "3")
        q.move(from: 4, to: 0)
        XCTAssertEqual(q.current?.id, "3")
        XCTAssertFalse(q.remove(at: 0))
        XCTAssertEqual(q.current?.id, "3")
        q.playNext(Track(id: "n", title: "New"))
        XCTAssertEqual(q.tracks[q.index + 1].id, "n")
        XCTAssertTrue(q.remove(at: q.index))
        XCTAssertEqual(q.current?.id, "n")
    }

    func testSoundDefaults() {
        var sound = SoundSettings()
        XCTAssertTrue(sound.enabled && sound.bassGain > 0)
        XCTAssertEqual(sound.preset, "Flat")
        sound.enabled = false
        XCTAssertEqual(sound.bassGain, 0)
        XCTAssertTrue(SoundSettings.presets.allSatisfy { $0.gains.count == SoundSettings.frequencies.count })
    }

    func testCleansTitles() {
        XCTAssertEqual(SongQuery.clean("Adele - Hello (Official Music Video) [HD] #fyp @adele 🔥"), "adele hello")
        XCTAssertEqual(SongQuery.clean("Beyoncé – Halo"), "beyonce halo")
    }

    func testOnlySearchesForWhatLooksLikeASong() {
        for title in ["Wallpapers 🔥", "#fyp #viral"] { XCTAssertNil(SongQuery.build(title: title, artist: nil)) }
        XCTAssertNil(SongQuery.build(title: "Hello", artist: "<unknown>"))
        XCTAssertEqual(SongQuery.build(title: "Hello", artist: "Adele")?.term, "adele hello")
    }

    func testMatchesOnlyTheSameSong() {
        func matches(_ title: String, _ artist: String?, _ track: String, _ by: String) -> Bool {
            SongQuery.matches(SongQuery.build(title: title, artist: artist)!, trackName: track, artistName: by)
        }
        XCTAssertTrue(matches("Adele - Hello (Official Video)", nil, "Hello", "Adele"))
        XCTAssertTrue(matches("Calvin Harris - Summer", nil, "Summer (Remastered)", "Calvin Harris"))
        XCTAssertFalse(matches("Adele - Hello", nil, "Someone Like You", "Adele"))
        XCTAssertFalse(matches("Best Marvel wallpapers ever", nil, "Marvel", "Some Band"))
        XCTAssertFalse(matches("Bohemian Rhapsody lyrics", nil, "Bohemian Rhapsody", "Queen"))
        XCTAssertTrue(matches("Somewhere Over The Rainbow", nil, "Somewhere Over the Rainbow", "Israel Kamakawiwo'ole"))
        XCTAssertFalse(matches("Somewhere Over The Rainbow", "Judy Garland", "Somewhere Over the Rainbow", "Israel Kamakawiwo'ole"))
        XCTAssertTrue(matches("Somewhere Over The Rainbow", "Judy Garland", "Over the Rainbow", "Judy Garland"))
    }

    func testITunesAnswer() {
        let body = Data(#"""
        {"results":[
          {"artistName":"Adele","collectionName":"25","trackName":"When We Were Young","artworkUrl100":"https://x/aa/100x100bb.jpg"},
          {"artistName":"Adele","collectionName":"25","trackName":"Hello","artworkUrl100":"https://x/cc/100x100bb.jpg"}]}
        """#.utf8)
        let hello = SongQuery.build(title: "Adele - Hello (Official Video)", artist: nil)!
        XCTAssertEqual(ITunesResults.bestMatch(body, query: hello), TrackInfo(title: "Hello", artist: "Adele", album: "25", artworkUrl: "https://x/cc/600x600bb.jpg"))
        XCTAssertNil(ITunesResults.bestMatch(body, query: SongQuery.build(title: "Adele - Skyfall", artist: nil)!))
        XCTAssertNil(ITunesResults.bestMatch(Data("<html>busy</html>".utf8), query: hello))
        XCTAssertEqual(ITunesResults.largeArtwork("https://x/y/cover.jpg"), "https://x/y/cover.jpg")
    }
}
