import Foundation

public enum LinkParser {
    private static let trailingPunctuation: Set<Character> = [".", ",", ";", ":", "!", "?", ")", "]", "}"]

    /// First http(s) link in arbitrary text (shared text often wraps the link in a sentence).
    public static func extractUrl(_ text: String?) -> String? {
        guard let text, let range = text.range(of: #"https?://[^\s<>"']+"#, options: [.regularExpression, .caseInsensitive])
        else { return nil }
        var link = String(text[range])
        while let last = link.last, trailingPunctuation.contains(last) { link.removeLast() }
        return isValidUrl(link) ? link : nil
    }

    public static func isValidUrl(_ candidate: String) -> Bool {
        guard let parts = URLComponents(string: candidate.trimmed), let scheme = parts.scheme?.lowercased() else { return false }
        return (scheme == "http" || scheme == "https") && !(parts.host ?? "").isEmpty
    }

    /// "www.example.com/x" → "example.com"; the text itself when it has no host.
    public static func host(_ url: String) -> String {
        guard let host = URLComponents(string: url)?.host, !host.isEmpty else { return url }
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }
}

/// Sites whose links open the site's own player, not a media file. Their links go straight to
/// yt-dlp, without first checking whether the link itself is a file.
public enum Platform: CaseIterable, Sendable {
    case tiktok, instagram, youtube, facebook, x, snapchat

    public var displayName: String {
        switch self {
        case .tiktok: return "TikTok"
        case .instagram: return "Instagram"
        case .youtube: return "YouTube"
        case .facebook: return "Facebook"
        case .x: return "X"
        case .snapchat: return "Snapchat"
        }
    }

    private var domains: [String] {
        switch self {
        case .tiktok: return ["tiktok.com"]
        case .instagram: return ["instagram.com", "instagr.am"]
        case .youtube: return ["youtube.com", "youtu.be", "youtube-nocookie.com"]
        case .facebook: return ["facebook.com", "fb.com", "fb.watch"]
        case .x: return ["x.com", "twitter.com"]
        case .snapchat: return ["snapchat.com"]
        }
    }

    /// The site a link belongs to, including subdomains (vt.tiktok.com, m.youtube.com).
    public static func of(_ url: String) -> Platform? {
        guard var host = URLComponents(string: url.trimmed)?.host?.lowercased() else { return nil }
        while host.hasSuffix(".") { host.removeLast() }
        return allCases.first { site in site.domains.contains { host == $0 || host.hasSuffix("." + $0) } }
    }
}
