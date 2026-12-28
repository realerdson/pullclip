import Foundation

/// Turns a downloaded clip's title ("Artist - Song (Official Video) #fyp 🔥") into a search for
/// the song, and decides whether a search result really is that song. It errs on the side of no
/// cover over a wrong one: "Best wallpapers ever" must not get some album's art.
public enum SongQuery {
    public struct Query: Equatable, Sendable {
        public let term: String
        public let words: Set<String>
        public let artistKnown: Bool
    }

    private static let noise: Set<String> = [
        "official", "video", "music", "lyrics", "lyric", "audio", "hd", "hq", "4k", "mv", "visualizer",
        "visualiser", "clip", "officiel", "oficial", "feat", "ft", "featuring", "prod", "remastered", "remaster",
        "live", "version", "full", "song", "new", "fyp", "foryou", "viral", "tiktok", "&",
    ]

    /// A search to send, or nil when the title doesn't look like a song.
    public static func build(title: String, artist: String?) -> Query? {
        var known = artist ?? ""
        known = known.lowercased() == "<unknown>" ? "" : clean(known)
        let cleanTitle = clean(title)
        if cleanTitle.isEmpty { return nil }
        let term = known.isEmpty ? cleanTitle : known + " " + cleanTitle
        let words = words(term)
        // With no artist, one word is too little to tell a song from a caption.
        if (known.isEmpty && words.count < 2) || term.count > 120 { return nil }
        return Query(term: term, words: words, artistKnown: !known.isEmpty)
    }

    /// True when result `trackName` by `artistName` is the song `query` asked for.
    public static func matches(_ query: Query, trackName: String, artistName: String) -> Bool {
        let trackWords = words(clean(trackName))
        if trackWords.isEmpty || !query.words.isSuperset(of: trackWords) { return false }
        let artistNamed = words(clean(artistName)).contains { $0.count >= 2 && query.words.contains($0) }
        return artistNamed || (!query.artistKnown && trackWords.count >= 3)
    }

    /// Lowercase words without accents, brackets, hashtags, emoji, "official video" and the like.
    static func clean(_ text: String) -> String {
        var s = text.replacing(pattern: #"https?://\S+"#, with: " ")
            .replacing(pattern: #"[(\[{【「][^)\]}】」]*[)\]}】」]"#, with: " ")
            .replacing(pattern: #"[#@]\S+"#, with: " ")
        s = s.decomposedStringWithCanonicalMapping.replacing(pattern: #"\p{Mn}+"#, with: "").lowercased()
        s = s.replacing(pattern: #"[^\p{L}\p{N}'&]+"#, with: " ")
        return s.split(separator: " ").map(String.init).filter { !noise.contains($0) }.joined(separator: " ")
    }

    private static func words(_ text: String) -> Set<String> {
        Set(text.split(separator: " ").map { $0.trimmingCharacters(in: CharacterSet(charactersIn: "'")) }.filter { !$0.isEmpty })
    }
}

/// Song details found online.
public struct TrackInfo: Codable, Equatable, Sendable {
    public let title: String
    public let artist: String
    public let album: String?
    public let artworkUrl: String
}

/// Reads the iTunes Search API's answer.
public enum ITunesResults {
    /// The first result that really is the song `query` asked for, with a 600×600 cover.
    public static func bestMatch(_ body: Data, query: SongQuery.Query) -> TrackInfo? {
        let root = (try? JSONSerialization.jsonObject(with: body)) as? [String: Any]
        for case let result as [String: Any] in (root?["results"] as? [Any]) ?? [] {
            guard let track = result["trackName"] as? String, let artist = result["artistName"] as? String,
                  let art = result["artworkUrl100"] as? String,
                  SongQuery.matches(query, trackName: track, artistName: artist) else { continue }
            return TrackInfo(title: track, artist: artist, album: result["collectionName"] as? String, artworkUrl: largeArtwork(art))
        }
        return nil
    }

    static func largeArtwork(_ url: String) -> String {
        url.replacing(pattern: #"/\d+x\d+(bb)?\.(jpg|png|webp)$"#, with: "/600x600bb.jpg")
    }
}
