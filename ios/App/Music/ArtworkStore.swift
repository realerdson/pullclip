import AVFoundation
import CryptoKit
import MediaPlayer
import PullClipCore
import UIKit

/// Covers for songs, each found once and kept on the phone: the picture inside the file, else
/// (when allowed) one from Apple's free iTunes Search API, which needs no account. Only the
/// cleaned-up title and artist are sent.
@MainActor
final class ArtworkStore: ObservableObject {
    private struct Miss: Codable { var until: Date }
    private let settings: AppSettings
    private let folder = AppFolders.made(AppFolders.support.appendingPathComponent("artwork"))
    private let images = NSCache<NSString, UIImage>()
    private let missesFile = JSONFile<[String: Miss]>("artwork-misses.json")
    private lazy var misses = missesFile.load() ?? [:]
    private var searches: [String: Task<UIImage?, Never>] = [:]

    init(settings: AppSettings) { self.settings = settings }

    func cover(_ track: Track) async -> UIImage? {
        let key = Insecure.SHA1.hash(data: Data(track.id.utf8)).prefix(12).map { String(format: "%02x", $0) }.joined()
        if let image = images.object(forKey: key as NSString) { return image }
        if let search = searches[key] { return await search.value }
        let file = folder.appendingPathComponent(key + ".jpg")
        if let miss = misses[key], miss.until > Date() { return nil }
        let online = settings.onlineCovers
        let search = Task { () -> UIImage? in
            if let saved = await Self.decode(file) { return saved }
            var data = await Self.embedded(track)
            var offline = false
            if data == nil && online {
                do { data = try await Self.search(track) } catch { offline = true }
            }
            if let data, let image = UIImage(data: data)?.preparingThumbnail(of: Self.size(of: data)) {
                try? image.jpegData(compressionQuality: 0.9)?.write(to: file)
                return image
            }
            // Asked again in a week, or in half an hour when the search couldn't be made.
            misses[key] = Miss(until: Date().addingTimeInterval(offline ? 1800 : 7 * 24 * 3600))
            missesFile.save(misses)
            return nil
        }
        searches[key] = search
        let image = await search.value
        searches[key] = nil
        if let image { images.setObject(image, forKey: key as NSString) }
        return image
    }

    /// Looks again for songs that had no cover: after online covers are switched on.
    func forgetMisses() {
        misses = [:]
        missesFile.save(misses)
        objectWillChange.send()
    }

    private nonisolated static func decode(_ file: URL) async -> UIImage? {
        guard let data = try? Data(contentsOf: file) else { return nil }
        return await UIImage(data: data)?.byPreparingForDisplay()
    }

    /// At most 600 points on a side.
    private nonisolated static func size(of data: Data) -> CGSize {
        let size = UIImage(data: data)?.size ?? CGSize(width: 600, height: 600)
        let scale = min(1, 600 / max(size.width, size.height, 1))
        return CGSize(width: size.width * scale, height: size.height * scale)
    }

    private nonisolated static func embedded(_ track: Track) async -> Data? {
        if let path = track.filePath {
            let metadata = (try? await AVURLAsset(url: AppFolders.url(path)).load(.commonMetadata)) ?? []
            guard let item = AVMetadataItem.metadataItems(from: metadata, filteredByIdentifier: .commonIdentifierArtwork).first else { return nil }
            return (try? await item.load(.dataValue)) ?? nil
        }
        let id = URLComponents(string: track.id)?.queryItems?.first { $0.name == "id" }?.value.flatMap(UInt64.init)
        guard let id else { return nil }
        let query = MPMediaQuery(filterPredicates: [MPMediaPropertyPredicate(value: NSNumber(value: id), forProperty: MPMediaItemPropertyPersistentID)])
        return query.items?.first?.artwork?.image(at: CGSize(width: 600, height: 600))?.jpegData(compressionQuality: 0.9)
    }

    private nonisolated static func search(_ track: Track) async throws -> Data? {
        guard let query = SongQuery.build(title: track.title, artist: track.artist) else { return nil }
        var url = URLComponents(string: "https://itunes.apple.com/search")!
        url.queryItems = [("term", query.term), ("media", "music"), ("entity", "song"), ("limit", "8")].map { URLQueryItem(name: $0, value: $1) }
        let (body, response) = try await URLSession.shared.data(from: url.url!)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
        guard let info = ITunesResults.bestMatch(body, query: query), let art = URL(string: info.artworkUrl) else { return nil }
        let (image, _) = try await URLSession.shared.data(from: art)
        return image.count > 512 ? image : nil
    }
}
