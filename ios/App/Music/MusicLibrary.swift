import AVFoundation
import MediaPlayer
import PullClipCore

/// The songs PullClip can play: every sound file in its Music folder (also ones put there with
/// the Files app), and with permission the songs synced to the Music app. Plus the user's
/// favourites and playlists.
@MainActor
final class MusicLibrary: ObservableObject {
    /// Newest first; nil until read for the first time.
    @Published private(set) var tracks: [Track]?
    @Published private(set) var hasFullAccess = MPMediaLibrary.authorizationStatus() == .authorized
    @Published private(set) var favourites: Set<String>
    @Published private(set) var playlists: [Playlist]

    private struct Saved: Codable { var favourites: [String], playlists: [Playlist] }
    private let file = JSONFile<Saved>("music.json")
    /// What reading each file gave, so only new files are read. By path and size.
    private let detailsFile = JSONFile<[String: Track]>("tracks.json")
    private lazy var details = detailsFile.load() ?? [:]
    private var reading = false
    private var again = false

    init() {
        let saved = file.load()
        favourites = Set(saved?.favourites ?? [])
        playlists = saved?.playlists ?? []
    }

    var all: [Track] { tracks ?? [] }
    var downloaded: [Track] { all.filter(\.fromPullClip) }
    var favouriteTracks: [Track] { all.filter { favourites.contains($0.id) } }
    func songs(of playlist: Playlist) -> [Track] { MusicGrouping.songs(of: playlist.trackIds, in: all) }

    func refresh() {
        guard !reading else { again = true; return }
        reading = true
        Task {
            let known = details
            let (own, found) = await Self.readFolder(known)
            if found != known {
                details = found
                detailsFile.save(found)
            }
            hasFullAccess = MPMediaLibrary.authorizationStatus() == .authorized
            let synced = hasFullAccess ? await Self.readMusicApp() : []
            let new = (own + synced).sorted { $0.dateAdded > $1.dateAdded }
            if new != tracks { tracks = new }
            reading = false
            if again { again = false; refresh() }
        }
    }

    func requestAccess() {
        Task {
            if MPMediaLibrary.authorizationStatus() == .denied, let settings = URL(string: UIApplication.openSettingsURLString) {
                await UIApplication.shared.open(settings) // iOS asks only once
            } else {
                _ = await MPMediaLibrary.requestAuthorization()
                refresh()
            }
        }
    }

    private nonisolated static func readFolder(_ known: [String: Track]) async -> ([Track], [String: Track]) {
        let folder = AppFolders.url(AppFolders.music)
        let types: Set = ["mp3", "m4a", "aac", "wav", "flac", "aif", "aiff", "caf", "mp4", "alac"]
        let files = (try? FileManager.default.subpathsOfDirectory(atPath: folder.path)) ?? []
        var tracks: [Track] = [], found: [String: Track] = [:]
        for name in files where types.contains((name as NSString).pathExtension.lowercased()) {
            let url = folder.appendingPathComponent(name)
            let key = "\(name)|\(AppFolders.size(url))"
            let track: Track
            if let saved = known[key] { track = saved } else { track = await read(url, name: name) }
            tracks.append(track)
            found[key] = track
        }
        return (tracks, found)
    }

    private nonisolated static func read(_ url: URL, name: String) async -> Track {
        let asset = AVURLAsset(url: url)
        let metadata = (try? await asset.load(.commonMetadata)) ?? []
        func text(_ id: AVMetadataIdentifier) async -> String? {
            guard let item = AVMetadataItem.metadataItems(from: metadata, filteredByIdentifier: id).first else { return nil }
            let value = (try? await item.load(.stringValue))??.trimmingCharacters(in: .whitespacesAndNewlines)
            return value?.isEmpty == false ? value : nil
        }
        let added = (try? url.resourceValues(forKeys: [.addedToDirectoryDateKey, .creationDateKey]))
        return Track(
            id: Track.id(filePath: AppFolders.music + "/" + name),
            title: await text(.commonIdentifierTitle) ?? ((name as NSString).lastPathComponent as NSString).deletingPathExtension,
            artist: await text(.commonIdentifierArtist), album: await text(.commonIdentifierAlbumName),
            durationMs: await MediaFinisher.durationMs(url) ?? 0, dateAdded: added?.addedToDirectoryDate ?? added?.creationDate ?? Date()
        )
    }

    /// Songs of an Apple Music subscription, or not on the phone, have no file to play.
    private nonisolated static func readMusicApp() async -> [Track] {
        (MPMediaQuery.songs().items ?? []).compactMap { item in
            guard let url = item.assetURL, !item.hasProtectedAsset else { return nil }
            return Track(
                id: url.absoluteString, title: item.title ?? "", artist: item.artist, album: item.albumTitle,
                durationMs: Int64(item.playbackDuration * 1000), dateAdded: item.dateAdded
            )
        }
    }

    // MARK: Favourites and playlists

    func isFavourite(_ track: Track) -> Bool { favourites.contains(track.id) }

    func toggleFavourite(_ track: Track) {
        if favourites.remove(track.id) == nil { favourites.insert(track.id) }
        save()
    }

    func createPlaylist(_ name: String, with tracks: [Track] = []) {
        playlists.insert(Playlist(name: name, trackIds: tracks.map(\.id)), at: 0)
        save()
    }

    func rename(_ playlist: Playlist, to name: String) { change(playlist) { $0.name = name } }

    func delete(_ playlist: Playlist) {
        playlists.removeAll { $0.id == playlist.id }
        save()
    }

    /// False when it was in there already.
    @discardableResult
    func add(_ track: Track, to playlist: Playlist) -> Bool {
        guard playlists.first(where: { $0.id == playlist.id })?.trackIds.contains(track.id) == false else { return false }
        change(playlist) { $0.trackIds.append(track.id) }
        return true
    }

    func remove(_ track: Track, from playlist: Playlist) { change(playlist) { $0.trackIds.removeAll { $0 == track.id } } }

    private func change(_ playlist: Playlist, _ change: (inout Playlist) -> Void) {
        guard let index = playlists.firstIndex(where: { $0.id == playlist.id }) else { return }
        change(&playlists[index])
        save()
    }

    private func save() { file.save(Saved(favourites: favourites.sorted(), playlists: playlists)) }
}
