import Foundation

public enum StartResult: Equatable, Sendable {
    /// New downloads were queued; `allImages`: every one a picture (a photo post).
    case started(id: Int64, count: Int, allImages: Bool)
    /// The link was already paused, so that download was resumed instead of starting another.
    case resumed(id: Int64)
}

/// What starting a download needs from the rest of the app.
public protocol DownloadStarting {
    /// Never empty. Throws `DownloadError`.
    func resolve(_ url: String, options: DownloadOptions) async throws -> [ResolvedMedia]
    /// The newest download of any of `urls` that still counts: unfinished, or completed with its
    /// file still there. A post's sound and its video are different downloads.
    func findExisting(_ urls: [String], audioOnly: Bool) async -> Download?
    /// Records the files of one link and starts them; returns their ids, in order.
    func enqueue(_ files: [ResolvedMedia]) async -> [Int64]
    func resume(_ id: Int64) async
    /// Bytes free for new files, or -1 when it can't be told.
    func availableBytes() async -> Int64
}

public enum StartDownload {
    /// Room left free after the download, so the phone isn't filled to the last byte.
    public static let reserveBytes: Int64 = 50 * 1024 * 1024

    /// Validates, inspects and queues the link. Refuses a link that is already downloading or
    /// downloaded that way (unless `allowDuplicate`), resumes it if it was paused, and refuses
    /// files that won't fit in the free space.
    public static func run(
        _ input: String, options: DownloadOptions, allowDuplicate: Bool = false, using app: some DownloadStarting
    ) async throws -> StartResult {
        guard let url = LinkParser.extractUrl(input) else { throw DownloadError.invalidLink }
        // Check the link as given first: no network needed when it's an obvious repeat.
        if !allowDuplicate, let resumed = try await checkDuplicate([url], options, app) { return resumed }
        let files = try await app.resolve(url, options: options)
        // Redirects can lead to a URL we already know under another name.
        let others = files.map(\.url).filter { $0 != url }
        if !allowDuplicate, !others.isEmpty, let resumed = try await checkDuplicate(others, options, app) { return resumed }

        let knownSize = files.reduce(0) { $0 + max($1.sizeBytes, 0) }
        if knownSize > 0 {
            let free = await app.availableBytes()
            if free >= 0 && knownSize + reserveBytes > free {
                throw DownloadError.notEnoughSpace(needed: knownSize, available: free)
            }
        }
        let ids = await app.enqueue(files)
        return .started(id: ids[0], count: ids.count, allImages: files.allSatisfy { $0.kind == .image })
    }

    private static func checkDuplicate(_ urls: [String], _ options: DownloadOptions, _ app: some DownloadStarting) async throws -> StartResult? {
        guard let existing = await app.findExisting(urls, audioOnly: options.audioOnly) else { return nil }
        switch existing.status {
        case .paused:
            await app.resume(existing.id)
            return .resumed(id: existing.id)
        case .completed: throw DownloadError.alreadyDownloaded(existing.id)
        default: throw DownloadError.alreadyDownloading(existing.id)
        }
    }
}
