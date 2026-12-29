import Foundation

/// The files one link gave together (a photo post, a carousel): shown and reported as one.
public struct DownloadPost: Equatable, Sendable {
    public let id: Int64
    /// Never empty.
    public let downloads: [Download]

    public init(id: Int64, downloads: [Download]) {
        precondition(!downloads.isEmpty)
        self.id = id
        self.downloads = downloads
    }

    public var title: String { downloads[0].postTitle ?? downloads[0].title }
    public var sourceName: String { downloads[0].sourceName }
    public var count: Int { downloads.count }
    public var completedCount: Int { downloads.filter { $0.status == .completed }.count }
    /// Failed or cancelled: they need a Retry.
    public var failed: [Download] { downloads.filter { $0.status == .failed || $0.status == .cancelled } }
    public var isUnfinished: Bool { downloads.contains { $0.isUnfinished } }
    /// Some are still downloading or waiting to; the rest may be paused.
    public var isActive: Bool { downloads.contains { $0.isActive } }
    public var isCompleted: Bool { downloads.allSatisfy { $0.status == .completed } }
    /// Every file a picture: "12 photos" rather than "12 files".
    public var allImages: Bool { downloads.allSatisfy { $0.kind == .image } }
    public var downloadedBytes: Int64 { downloads.reduce(0) { $0 + max($1.downloadedBytes, 0) } }

    /// 0...1 by files: a finished one counts whole, one under way by its own progress.
    public var progress: Double {
        downloads.reduce(0) { sum, d in
            sum + (d.status == .completed ? 1 : d.isUnfinished ? d.progress ?? 0 : 0)
        } / Double(count)
    }

    /// What the card shows: the first file that can be previewed, or the first.
    public var cover: Download {
        downloads.first { $0.isReady && ($0.kind == .image || $0.kind == .video) } ?? downloads[0]
    }
}

/// One line of a downloads list: a single file, or the files of a post.
public enum DownloadListItem: Equatable, Identifiable, Sendable {
    case single(Download)
    case post(DownloadPost)

    /// Stable across updates, and never the same for a file and a post.
    public var id: String {
        switch self {
        case .single(let download): return "d\(download.id)"
        case .post(let post): return "p\(post.id)"
        }
    }

    public var downloads: [Download] {
        switch self {
        case .single(let download): return [download]
        case .post(let post): return post.downloads
        }
    }
}

public extension Array where Element == Download {
    /// Joins the files of each post into one item, where the post's newest file stood; keeps the
    /// order otherwise. A post with one file left is shown as that file.
    func groupedIntoPosts() -> [DownloadListItem] {
        let byBatch = Dictionary(grouping: filter { $0.batchId != nil }) { $0.batchId! }
        var seen = Set<Int64>()
        return compactMap { download in
            guard let batch = download.batchId else { return .single(download) }
            guard seen.insert(batch).inserted else { return nil }
            let files = byBatch[batch]!.sorted { $0.id < $1.id }
            return files.count == 1 ? .single(download) : .post(DownloadPost(id: batch, downloads: files))
        }
    }

    /// The finished pictures, for the gallery: newest first, but a post's in their own order.
    func photos() -> [Download] {
        groupedIntoPosts().flatMap(\.downloads).filter { $0.kind == .image && $0.isReady }
    }
}
