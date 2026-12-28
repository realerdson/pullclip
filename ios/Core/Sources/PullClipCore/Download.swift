import Foundation

public enum MediaKind: String, Codable, Sendable {
    case video, audio, image, other

    public init(mimeType: String?) {
        let mime = mimeType ?? ""
        if mime.hasPrefix("video/") { self = .video }
        else if mime.hasPrefix("audio/") { self = .audio }
        else if mime.hasPrefix("image/") { self = .image }
        else { self = .other }
    }
}

/// `paused`: stopped by the user, what was downloaded is kept; resuming continues from it.
public enum DownloadStatus: String, Codable, Sendable {
    case queued, running, paused, completed, failed, cancelled
}

/// What the user wants from a link to a site (TikTok, YouTube…). Direct file links download as
/// they are, whatever these say.
public struct DownloadOptions: Codable, Equatable, Sendable {
    /// Just the sound: as the site has it (usually M4A), or as MP3 with `mp3`.
    public var audioOnly: Bool
    /// Up to 1080p, joining picture and sound on the phone when a site keeps them apart.
    public var highQuality: Bool
    /// With `audioOnly`: always an MP3, converted on the phone when the site has none.
    public var mp3: Bool

    public init(audioOnly: Bool = false, highQuality: Bool = false, mp3: Bool = false) {
        self.audioOnly = audioOnly
        self.highQuality = highQuality
        self.mp3 = mp3
    }
}

/// What we learned about a link before downloading it.
public struct ResolvedMedia: Equatable, Sendable {
    public var url: String
    public var fileName: String
    public var title: String
    public var mimeType: String
    public var kind: MediaKind
    /// -1 when unknown.
    public var sizeBytes: Int64
    /// The page link the user gave, when `url` was found behind it. Such file links expire, so a
    /// later attempt finds the file again from this (and `originIndex`).
    public var originUrl: String?
    public var originIndex: Int
    /// What the app's own downloader fetches. Empty: only yt-dlp can download it (a stream).
    public var parts: [MediaPart]
    public var options: DownloadOptions
    /// Set when what is fetched isn't the file to save yet: picture and sound to join, sound to
    /// take out of a video or to convert, or a stream. It is the item's number (from 1) in
    /// `originUrl`, for yt-dlp to download when there are no `parts`.
    public var extractorItem: Int?
    /// The post's title, when the link held several files: they show as one.
    public var postTitle: String?

    public init(
        url: String, fileName: String, title: String, mimeType: String, kind: MediaKind, sizeBytes: Int64,
        originUrl: String? = nil, originIndex: Int = 0, parts: [MediaPart] = [],
        options: DownloadOptions = DownloadOptions(), extractorItem: Int? = nil, postTitle: String? = nil
    ) {
        self.url = url
        self.fileName = fileName
        self.title = title
        self.mimeType = mimeType
        self.kind = kind
        self.sizeBytes = sizeBytes
        self.originUrl = originUrl
        self.originIndex = originIndex
        self.parts = parts
        self.options = options
        self.extractorItem = extractorItem
        self.postTitle = postTitle
    }
}

/// A download as it is saved and shown.
public struct Download: Codable, Equatable, Identifiable, Sendable {
    public var id: Int64
    public var sourceUrl: String
    public var title: String
    public var fileName: String
    public var mimeType: String
    public var kind: MediaKind
    public var totalBytes: Int64
    public var downloadedBytes: Int64
    public var status: DownloadStatus
    /// Where the finished file lives, relative to the app's Documents folder: iOS moves the
    /// folder itself on every app update, so a full path would go stale.
    public var filePath: String?
    public var durationMs: Int64?
    /// Why it is waiting or failed, if known.
    public var note: DownloadNote?
    public var createdAt: Date
    public var originUrl: String?
    public var originIndex: Int
    public var options: DownloadOptions
    public var extractorItem: Int?
    /// Set on the files of one link that gave several (a photo post): see `DownloadPost`.
    public var batchId: Int64?
    public var postTitle: String?

    public init(
        id: Int64, sourceUrl: String, title: String, fileName: String, mimeType: String, kind: MediaKind,
        totalBytes: Int64 = -1, downloadedBytes: Int64 = 0, status: DownloadStatus = .queued, filePath: String? = nil,
        durationMs: Int64? = nil, note: DownloadNote? = nil, createdAt: Date = Date(), originUrl: String? = nil,
        originIndex: Int = 0, options: DownloadOptions = DownloadOptions(), extractorItem: Int? = nil,
        batchId: Int64? = nil, postTitle: String? = nil
    ) {
        self.id = id
        self.sourceUrl = sourceUrl
        self.title = title
        self.fileName = fileName
        self.mimeType = mimeType
        self.kind = kind
        self.totalBytes = totalBytes
        self.downloadedBytes = downloadedBytes
        self.status = status
        self.filePath = filePath
        self.durationMs = durationMs
        self.note = note
        self.createdAt = createdAt
        self.originUrl = originUrl
        self.originIndex = originIndex
        self.options = options
        self.extractorItem = extractorItem
        self.batchId = batchId
        self.postTitle = postTitle
    }

    public init(id: Int64, media: ResolvedMedia, createdAt: Date, batchId: Int64?) {
        self.init(
            id: id, sourceUrl: media.url, title: media.title, fileName: media.fileName, mimeType: media.mimeType,
            kind: media.kind, totalBytes: media.sizeBytes, createdAt: createdAt, originUrl: media.originUrl,
            originIndex: media.originIndex, options: media.options, extractorItem: media.extractorItem,
            batchId: batchId, postTitle: media.postTitle
        )
    }

    /// The link to show and credit: the shared page, or the file link itself.
    public var pageUrl: String { originUrl ?? sourceUrl }

    /// "TikTok", "Instagram"… or the site's host name.
    public var sourceName: String { Platform.of(pageUrl)?.displayName ?? LinkParser.host(pageUrl) }

    public var sizeKnown: Bool { totalBytes > 0 }

    /// "MP4", "M4A", "MP3", "JPG"…: the file's type, from its name, else from its MIME type.
    public var fileType: String {
        var ext = fileName.afterLast(".")
        if ext.isEmpty || ext.count > 5 || !ext.allSatisfy({ $0.isLetter || $0.isNumber }) {
            let sub = mimeType.after("/").before(";")
            switch sub {
            case "mpeg": ext = kind == .audio ? "mp3" : "mpg"
            case "mp4": ext = kind == .audio ? "m4a" : "mp4"
            default: ext = !sub.isEmpty && sub.count <= 5 ? sub : "file"
            }
        }
        return ext.lowercased() == "jpeg" ? "JPG" : ext.uppercased()
    }

    /// 0...1, or nil when the server did not tell us the size.
    public var progress: Double? {
        sizeKnown ? min(max(Double(downloadedBytes) / Double(totalBytes), 0), 1) : nil
    }

    public var isActive: Bool { status == .queued || status == .running }
    public var isUnfinished: Bool { isActive || status == .paused }
    /// Finished, with a file to open.
    public var isReady: Bool { status == .completed && filePath != nil }
}
