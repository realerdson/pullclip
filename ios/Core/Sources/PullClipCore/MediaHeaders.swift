import Foundation

/// Turns HTTP headers into file metadata.
public enum MediaHeaders {
    private static let extensionToMime = [
        "mp4": "video/mp4", "m4v": "video/mp4", "webm": "video/webm", "mkv": "video/x-matroska",
        "mov": "video/quicktime", "3gp": "video/3gpp", "ts": "video/mp2t",
        "mp3": "audio/mpeg", "m4a": "audio/mp4", "aac": "audio/aac", "ogg": "audio/ogg",
        "opus": "audio/opus", "wav": "audio/wav", "flac": "audio/flac",
        "jpg": "image/jpeg", "jpeg": "image/jpeg", "png": "image/png", "gif": "image/gif", "webp": "image/webp",
        "heic": "image/heic",
    ]
    private static let mimeToExtension = [
        "video/mp4": "mp4", "video/webm": "webm", "video/x-matroska": "mkv", "video/quicktime": "mov",
        "audio/mpeg": "mp3", "audio/mp4": "m4a", "audio/aac": "aac", "audio/ogg": "ogg",
        "audio/wav": "wav", "audio/flac": "flac", "image/jpeg": "jpg", "image/png": "png",
        "image/gif": "gif", "image/webp": "webp", "image/heic": "heic",
    ]

    /// Uses the server's type unless it is missing or generic, then falls back to the extension.
    public static func resolveMime(_ contentType: String?, fileName: String) -> String {
        let normalized = contentType.map { $0.before(";").trimmed.lowercased() }.flatMap { $0.isEmpty ? nil : $0 }
        if let normalized, normalized != "application/octet-stream", normalized != "binary/octet-stream" { return normalized }
        return extensionToMime[fileName.afterLast(".").lowercased()] ?? normalized ?? "application/octet-stream"
    }

    public static func isWebPage(_ mime: String) -> Bool {
        mime == "text/html" || mime == "application/xhtml+xml" || mime == "application/json"
    }

    /// Total size from `Content-Range: bytes 0-0/12345` (a ranged probe) or `Content-Length`; -1 if unknown.
    public static func totalSize(contentRange: String?, contentLength: String?) -> Int64 {
        if let total = contentRange.flatMap({ Int64($0.afterLast("/").trimmed) }) { return total }
        if let length = contentLength.flatMap({ Int64($0.trimmed) }), length > 0 { return length }
        return -1
    }

    public static func fileName(disposition: String?) -> String? {
        guard let disposition else { return nil }
        if let range = disposition.range(of: #"filename\*\s*=\s*utf-8''[^;]+"#, options: [.regularExpression, .caseInsensitive]) {
            let raw = String(disposition[range])
            let encoded = raw.range(of: "''").map { String(raw[$0.upperBound...]) } ?? ""
            return encoded.trimmed.removingPercentEncoding
        }
        guard let range = disposition.range(of: #"filename\s*=\s*"?[^";]+"#, options: [.regularExpression, .caseInsensitive])
        else { return nil }
        let name = String(disposition[range]).after("=").trimmingCharacters(in: CharacterSet(charactersIn: "\" "))
        return name.isEmpty ? nil : name
    }

    public static func fileName(url: String) -> String? {
        guard let path = URLComponents(string: url)?.percentEncodedPath else { return nil }
        let name = path.afterLast("/").removingPercentEncoding ?? ""
        return name.trimmed.isEmpty ? nil : name
    }

    /// A safe display name that always carries an extension matching `mime`.
    public static func buildFileName(_ candidate: String?, mime: String, now: Int64) -> String {
        var cleaned = (candidate ?? "").replacing(pattern: #"[\\/:*?"<>|\u0000-\u001f]"#, with: "_").trimmed
        cleaned = String(cleaned.trimmingCharacters(in: CharacterSet(charactersIn: ".")).prefix(120))
        let base = cleaned.trimmed.isEmpty ? "pullclip_\(now)" : cleaned
        let ext = base.afterLast(".")
        if (!ext.isEmpty && ext.count <= 5) || mimeToExtension[mime] == nil { return base }
        return "\(base).\(mimeToExtension[mime]!)"
    }

    public static func title(fileName: String) -> String {
        let title = fileName.beforeLast(".").replacingOccurrences(of: "_", with: " ")
            .replacingOccurrences(of: "-", with: " ").trimmed
        return title.isEmpty ? fileName : title
    }
}
