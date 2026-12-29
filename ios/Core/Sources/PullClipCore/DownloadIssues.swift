import Foundation

/// Why yt-dlp couldn't find a downloadable file behind a link.
public enum ExtractFailure: String, Codable, CaseIterable, Sendable {
    case loginRequired = "login_required"
    case privatePost = "private"
    case ageRestricted = "age_restricted"
    case region, unavailable
    case rateLimited = "rate_limited"
    /// The post has no file PullClip can save.
    case noFile = "no_file"
    case unsupported, other
}

/// Failures the UI knows how to explain. `detail` is for logs only.
public enum DownloadError: Error, Equatable {
    case invalidLink
    case extractFailed(ExtractFailure, detail: String)
    /// A web page, not a media file; the content type the server gave.
    case notMedia(String)
    case unreachable(String)
    case http(Int)
    case alreadyDownloading(Int64)
    case alreadyDownloaded(Int64)
    case notEnoughSpace(needed: Int64, available: Int64)
    case storageFull
}

/// Why a download is waiting or why it failed. Saved as a stable `code`, never as display text,
/// so it shows in the user's current language.
public enum DownloadNote: Equatable, Sendable {
    case serverBusy, connectionLost
    /// iOS stopped the work in the background; it goes on when the app is opened.
    case waitingToResume
    case storageFull, noData, networkFailed, unexpected
    case extract(ExtractFailure)
    case http(Int)

    private static let simple: [(DownloadNote, String)] = [
        (.serverBusy, "server_busy"), (.connectionLost, "connection_lost"), (.waitingToResume, "waiting_to_resume"),
        (.storageFull, "storage_full"), (.noData, "no_data"), (.networkFailed, "network_failed"), (.unexpected, "unexpected"),
    ]

    public var code: String {
        switch self {
        case .extract(let reason): return "extract:\(reason.rawValue)"
        case .http(let status): return "http:\(status)"
        default: return Self.simple.first { $0.0 == self }!.1
        }
    }

    public init?(code: String) {
        if code.hasPrefix("extract:"), let reason = ExtractFailure(rawValue: String(code.dropFirst(8))) {
            self = .extract(reason)
        } else if code.hasPrefix("http:"), let status = Int(code.dropFirst(5)) {
            self = .http(status)
        } else if let known = Self.simple.first(where: { $0.1 == code }) {
            self = known.0
        } else {
            return nil
        }
    }

    /// Whether trying again can help: not for a post that is private, deleted, behind a login or
    /// that has nothing to save, which stays so however often it is tried.
    public var canRetry: Bool {
        guard case .extract(let reason) = self else { return true }
        return reason == .rateLimited || reason == .other
    }
}

extension DownloadNote: Codable {
    public init(from decoder: Decoder) throws {
        let code = try decoder.singleValueContainer().decode(String.self)
        self = DownloadNote(code: code) ?? .unexpected
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        try container.encode(code)
    }
}
