import Foundation

/// A song on the phone, as the music player sees it.
public struct Track: Codable, Equatable, Identifiable, Hashable, Sendable {
    /// What is played, and what favourites and playlists remember: "file:Music/Song.m4a" for a
    /// file in PullClip's folder, or the Music app's own link ("ipod-library://…").
    public var id: String
    public var title: String
    /// Nil when the file doesn't say (most downloaded clips).
    public var artist: String?
    public var album: String?
    public var durationMs: Int64
    public var dateAdded: Date

    public init(id: String, title: String, artist: String? = nil, album: String? = nil, durationMs: Int64 = 0, dateAdded: Date = .distantPast) {
        self.id = id
        self.title = title
        self.artist = artist
        self.album = album
        self.durationMs = durationMs
        self.dateAdded = dateAdded
    }

    public static let filePrefix = "file:"
    public static func id(filePath: String) -> String { filePrefix + filePath }

    /// Path in the app's Documents folder; nil for a song of the Music app.
    public var filePath: String? { id.hasPrefix(Self.filePrefix) ? String(id.dropFirst(Self.filePrefix.count)) : nil }
    public var fromPullClip: Bool { filePath != nil }
}

public struct Album: Equatable, Identifiable, Sendable {
    public var id: String { title + "\u{1}" + (artist ?? "") }
    public let title: String
    public let artist: String?
    public let tracks: [Track]
}

public struct Artist: Equatable, Identifiable, Sendable {
    public var id: String { name }
    public let name: String
    public let tracks: [Track]
    public var albumCount: Int { Set(tracks.compactMap(\.album)).count }
}

public struct Playlist: Codable, Equatable, Identifiable, Hashable, Sendable {
    public var id: UUID
    public var name: String
    public var trackIds: [String]

    public init(id: UUID = UUID(), name: String, trackIds: [String] = []) {
        self.id = id
        self.name = name
        self.trackIds = trackIds
    }
}

public enum RepeatMode: String, Codable, Sendable {
    case off, all, one
    public var next: RepeatMode { self == .off ? .all : self == .all ? .one : .off }
}

/// Ways to group and look through the songs on the phone.
public enum MusicGrouping {
    /// Songs with an album, grouped by it, A to Z.
    public static func albums(_ tracks: [Track]) -> [Album] {
        grouped(tracks) { $0.album?.trimmed }.map { title, songs in
            Album(title: title, artist: songs.compactMap(\.artist).first, tracks: songs)
        }
    }

    /// Songs with a known artist, by artist, A to Z.
    public static func artists(_ tracks: [Track]) -> [Artist] {
        grouped(tracks) { $0.artist?.trimmed }.map { Artist(name: $0, tracks: $1) }
    }

    private static func grouped(_ tracks: [Track], by key: (Track) -> String?) -> [(String, [Track])] {
        let named = tracks.filter { !(key($0) ?? "").isEmpty }
        return Dictionary(grouping: named) { key($0)! }
            .sorted { ($0.key.lowercased(), $0.key) < ($1.key.lowercased(), $1.key) }
            .map { ($0.key, $0.value) }
    }

    /// A playlist's songs in its order; songs no longer on the phone are left out.
    public static func songs(of ids: [String], in tracks: [Track]) -> [Track] {
        let byId = Dictionary(tracks.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        return ids.compactMap { byId[$0] }
    }

    /// Songs whose title, artist or album contains every word of `query`, ignoring case.
    public static func search(_ tracks: [Track], _ query: String) -> [Track] {
        let words = query.lowercased().split(separator: " ")
        if words.isEmpty { return tracks }
        return tracks.filter { track in
            let text = [track.title, track.artist, track.album].compactMap { $0 }.joined(separator: " ").lowercased()
            return words.allSatisfy { text.contains($0) }
        }
    }
}

/// The songs being played, in playing order, and where in them the player is.
public struct PlayQueue: Equatable, Sendable {
    public private(set) var tracks: [Track] = []
    public private(set) var index = -1
    public private(set) var shuffle = false
    public var repeatMode = RepeatMode.off
    /// The order before shuffling, to go back to when shuffle is switched off.
    private var original: [Track] = []

    public init() {}

    public var current: Track? { tracks.indices.contains(index) ? tracks[index] : nil }

    public mutating func play(_ list: [Track], startAt start: Int, shuffled: Bool) {
        original = list
        tracks = list
        shuffle = false
        index = list.isEmpty ? -1 : min(max(start, 0), list.count - 1)
        if shuffled && !list.isEmpty {
            index = Int.random(in: 0..<list.count)
            setShuffle(true)
        }
    }

    /// The current song stays; the others are mixed after it, or go back to their own order.
    public mutating func setShuffle(_ on: Bool) {
        guard on != shuffle else { return }
        shuffle = on
        guard let current else { return }
        if on {
            original = tracks
            var rest = tracks
            rest.remove(at: index)
            tracks = [current] + rest.shuffled()
            index = 0
        } else {
            tracks = original
            index = tracks.firstIndex(of: current) ?? 0
        }
    }

    /// Moves on; false when the queue is over. `automatic`: the song ended by itself, so
    /// "repeat this song" plays it again; the Next button always goes on.
    public mutating func advance(automatic: Bool) -> Bool {
        guard !tracks.isEmpty else { return false }
        if automatic && repeatMode == .one { return true }
        if index + 1 < tracks.count { index += 1; return true }
        if repeatMode == .off { return false }
        index = 0
        return true
    }

    public mutating func goBack() {
        guard !tracks.isEmpty else { return }
        if index > 0 { index -= 1 } else if repeatMode == .all { index = tracks.count - 1 }
    }

    public mutating func skip(to i: Int) { if tracks.indices.contains(i) { index = i } }

    public mutating func playNext(_ track: Track) {
        original.append(track)
        tracks.insert(track, at: tracks.isEmpty ? 0 : index + 1)
        if index < 0 { index = 0 }
    }

    public mutating func append(_ track: Track) {
        original.append(track)
        tracks.append(track)
        if index < 0 { index = 0 }
    }

    /// Returns true when the song being played was the one removed.
    @discardableResult
    public mutating func remove(at i: Int) -> Bool {
        guard tracks.indices.contains(i) else { return false }
        let removed = tracks.remove(at: i)
        if let j = original.firstIndex(of: removed) { original.remove(at: j) }
        let wasCurrent = i == index
        if i < index { index -= 1 }
        if index >= tracks.count { index = tracks.count - 1 }
        return wasCurrent
    }

    public mutating func move(from: Int, to: Int) {
        guard tracks.indices.contains(from), tracks.indices.contains(to), from != to else { return }
        let track = tracks.remove(at: from)
        tracks.insert(track, at: to)
        if from == index { index = to }
        else if from < index && to >= index { index -= 1 }
        else if from > index && to <= index { index += 1 }
        if !shuffle { original = tracks }
    }

    public mutating func clear() { self = PlayQueue() }
}

/// Equalizer and bass boost. Bass boost is on out of the box, as on Android.
public struct SoundSettings: Codable, Equatable, Sendable {
    public static let frequencies: [Float] = [60, 230, 910, 3600, 14000]
    public static let maxGain: Float = 12
    /// Band gains in dB, the presets phones usually offer.
    public static let presets: [(name: String, gains: [Float])] = [
        ("Normal", [3, 0, 0, 0, 3]), ("Classical", [5, 3, -2, 4, 4]), ("Dance", [6, 0, 2, 4, 1]),
        ("Flat", [0, 0, 0, 0, 0]), ("Folk", [3, 0, 0, 2, -1]), ("Heavy Metal", [4, 1, 9, 3, 0]),
        ("Hip Hop", [5, 3, 0, 1, 3]), ("Jazz", [4, 2, -2, 2, 5]), ("Pop", [-1, 2, 5, 1, -2]), ("Rock", [5, 3, -1, 3, 5]),
    ]

    public var enabled = true
    public var gains: [Float] = [0, 0, 0, 0, 0]
    /// 0...1
    public var bass: Float = 0.6

    public init() {}

    /// The preset these gains are, if any.
    public var preset: String? { Self.presets.first { $0.gains == gains }?.name }
    /// What the bass boost adds to the low end, in dB.
    public var bassGain: Float { enabled ? bass * 8 : 0 }
}
