import Foundation

/// Reads yt-dlp's description of a link (what `yt-dlp -J` prints): one video, or a playlist (a
/// carousel) whose `entries` are videos.
public enum YtDlpOutput {
    typealias Object = [String: Any]

    /// Headers the downloader sets itself, or that would stop it from decompressing.
    private static let ownHeaders: Set<String> = ["range", "if-range", "accept-encoding", "host", "content-length", "connection"]
    /// Attributes in yt-dlp's `cookies` field that are not cookies themselves.
    private static let cookieAttributes: Set<String> = [
        "domain", "path", "expires", "max-age", "secure", "httponly", "samesite", "version", "comment",
    ]

    /// `extractorItem`: set when it must be joined, converted or streamed; `url` is then the page.
    private struct File {
        var url: String
        var ext: String
        var kind: MediaKind
        var size: Int64
        var extractorItem: Int?
        var parts: [MediaPart]
    }

    /// Every file in `output` that PullClip can save, in order (`originIndex` counts these). Plain
    /// HTTP files are fetched by PullClip's own downloader (`parts`), which goes on in the
    /// background; streams are left to yt-dlp. Live streams are left out, and so are items without sound when
    /// only the sound is wanted. An Instagram item with no video at all is its largest image:
    /// yt-dlp lists a post's pictures as thumbnails.
    public static func parse(
        _ output: String, link: String, now: Int64, options: DownloadOptions = DownloadOptions()
    ) throws -> [ResolvedMedia] {
        guard let root = (try? JSONSerialization.jsonObject(with: Data(output.utf8))) as? Object else {
            throw DownloadError.extractFailed(.other, detail: "unreadable output")
        }
        let entries = (root["entries"] as? [Any])?.compactMap { $0 as? Object } ?? [root]
        let platform = Platform.of(link)
        let site = platform?.displayName ?? LinkParser.host(link)
        let usable: [(entry: Object, file: File)] = entries.compactMap { entry in
            let file = options.audioOnly
                ? sound(of: entry, link: link, mp3: options.mp3)
                : file(of: entry, allowImages: platform == .instagram, link: link)
            return file.map { (entry, $0) }
        }
        if usable.isEmpty { throw DownloadError.extractFailed(.noFile, detail: "nothing to save among \(entries.count)") }

        let several = usable.count > 1
        let rootTitle = root.string("title")
        var postTitle: String?
        return usable.enumerated().map { i, item in
            let (entry, file) = item
            var mime = MediaHeaders.resolveMime(nil, fileName: "file.\(file.ext)")
            if mime == "application/octet-stream" { mime = defaultMime(file.kind) }
            let title = cleanTitle(entry.string("title") ?? rootTitle)
                ?? "\(site) \(entry.string("id") ?? root.string("id") ?? String(now))"
            let numbered = several ? "\(title) \(i + 1)" : title
            if several && postTitle == nil { postTitle = cleanTitle(rootTitle) ?? title }
            return ResolvedMedia(
                url: file.url,
                fileName: MediaHeaders.buildFileName("\(numbered).\(file.ext)", mime: mime, now: now),
                title: numbered, mimeType: mime, kind: file.kind, sizeBytes: file.size,
                originUrl: link, originIndex: i,
                parts: file.parts,
                options: options, extractorItem: file.extractorItem, postTitle: postTitle
            )
        }
    }

    private static func file(of entry: Object, allowImages: Bool, link: String) -> File? {
        if entry.isLive { return nil }
        if entry.isPlainHttpFile {
            var ext = entry.string("ext")?.lowercased() ?? ""
            if ext.isEmpty || ext == "unknown_video" { ext = "mp4" }
            return File(url: entry.string("url")!, ext: ext, kind: kind(of: entry, ext: ext), size: entry.long("filesize") ?? -1, parts: parts(of: entry))
        }
        // Picture and sound kept apart (YouTube above 360p), or a stream.
        let parts = entry.requestedFormats
        if !parts.isEmpty || entry.string("url") != nil {
            let sound = entry.string("vcodec") == "none" && parts.isEmpty
            return File(url: link, ext: sound ? "m4a" : "mp4", kind: sound ? .audio : .video, size: size(of: parts), extractorItem: entry.item, parts: self.parts(of: entry))
        }
        // Only an item with no formats at all is a picture; a video with only streams is not.
        if !allowImages || !((entry["formats"] as? [Any]) ?? []).isEmpty { return nil }
        let images = ((entry["thumbnails"] as? [Any]) ?? []).compactMap { $0 as? Object }
            .filter { $0.string("url")?.hasPrefix("https://") == true }
        // Largest first; yt-dlp lists them smallest to largest, so later wins a tie.
        let best = images.enumerated().max { a, b in
            (area(a.element), a.offset) < (area(b.element), b.offset)
        }
        guard let url = best?.element.string("url") else { return nil }
        return File(url: url, ext: imageExtension(url), kind: .image, size: -1, parts: [MediaPart(url: url, headers: headers(of: entry))])
    }

    private static func area(_ image: Object) -> Int64 { (image.long("width") ?? 0) * (image.long("height") ?? 0) }

    /// The sound of `entry`: a plain HTTP sound file is fetched as it is; otherwise yt-dlp fetches
    /// what the site has and the sound is taken out of it. With `mp3`, a sound that isn't one goes
    /// to yt-dlp too, and is converted after. Nil for a picture, a silent video or a live stream.
    private static func sound(of entry: Object, link: String, mp3: Bool) -> File? {
        if entry.isLive { return nil }
        let parts = entry.requestedFormats
        let hasSound = parts.isEmpty ? entry.string("acodec") != "none" : parts.contains { $0.string("acodec") != "none" }
        guard hasSound, !parts.isEmpty || entry.string("url") != nil else { return nil }
        if parts.isEmpty, entry.isPlainHttpFile, entry.string("vcodec") == "none" {
            let given = entry.string("ext")?.lowercased() ?? ""
            let ext = given.isEmpty ? "m4a" : given
            if !mp3 || ext == "mp3" || entry.string("acodec") == "mp3" {
                return File(url: entry.string("url")!, ext: ext, kind: .audio, size: entry.long("filesize") ?? -1, parts: self.parts(of: entry))
            }
        }
        return File(url: link, ext: mp3 ? "mp3" : "m4a", kind: .audio, size: -1, extractorItem: entry.item, parts: self.parts(of: entry))
    }

    /// What the app's own downloader fetches for `entry`; empty when any of it is a stream, or must
    /// come in pieces but doesn't say its size.
    private static func parts(of entry: Object) -> [MediaPart] {
        let formats = entry.requestedFormats.isEmpty ? [entry] : entry.requestedFormats
        let parts = formats.compactMap { format -> MediaPart? in
            guard format.isPlainHttpFile, let url = format.string("url") else { return nil }
            let chunk = (format["downloader_options"] as? Object)?.long("http_chunk_size")
            let size = format.long("filesize") ?? -1
            if chunk != nil && size <= 0 { return nil }
            return MediaPart(url: url, headers: headers(of: format), size: size, chunkSize: chunk)
        }
        return parts.count == formats.count ? parts : []
    }

    /// Total size of the parts, or -1 unless each says its size (or an estimate).
    private static func size(of parts: [Object]) -> Int64 {
        let sizes = parts.compactMap { $0.long("filesize") ?? $0.long("filesize_approx") }
        return parts.isEmpty || sizes.count < parts.count ? -1 : sizes.reduce(0, +)
    }

    /// "…/photo_n.jpg?stp=…" → "jpg"; JPEG unless the link says otherwise.
    static func imageExtension(_ url: String) -> String {
        let ext = url.before("?").before("#").afterLast("/").afterLast(".").lowercased()
        return ["png", "webp", "heic", "gif"].contains(ext) ? ext : "jpg"
    }

    /// Sorts yt-dlp's error text into what the UI can explain. Nil means a network problem on the
    /// phone's side.
    public static func classify(_ message: String) -> ExtractFailure? {
        let m = message.lowercased()
        // The site answered with an error status: about the post, not the phone's connection.
        if m.containsAny("http error 429", "too many requests") { return .rateLimited }
        if m.containsAny("http error 404", "http error 410") { return .unavailable }
        if !m.contains("http error"), m.containsAny(
            "unable to download webpage", "failed to resolve", "name or service not known", "nodename nor servname",
            "temporary failure in name resolution", "network is unreachable", "network is down", "timed out",
            "connection refused", "connection reset", "connection aborted", "urlopen error", "no address associated"
        ) { return nil }
        if m.containsAny("confirm your age", "age-restricted", "age restricted", "inappropriate for some users") { return .ageRestricted }
        if m.containsAny("private video", "is private", "this account is private") { return .privatePost }
        if m.containsAny("login required", "log in", "sign in", "--cookies", "requires authentication", "authentication required") {
            return .loginRequired
        }
        if m.containsAny("rate limit", "rate-limit") { return .rateLimited }
        if m.containsAny("available in your country", "geo restrict", "geo-restrict", "not available from your location") { return .region }
        if m.containsAny("requested format is not available", "no video formats found", "there is no video in this post",
                         "no video could be found") { return .noFile }
        if m.contains("unsupported url") { return .unsupported }
        if m.containsAny("video unavailable", "not available", "has been removed", "does not exist", "no longer available") {
            return .unavailable
        }
        // e.g. "Unable to extract …": the site changed, and a newer yt-dlp usually copes.
        return .other
    }

    /// The headers to send with a file request, including yt-dlp's cookies as one Cookie header.
    static func headers(of entry: Object) -> [String: String] {
        var headers = ((entry["http_headers"] as? Object) ?? [:])
            .filter { !ownHeaders.contains($0.key.lowercased()) }
            .compactMapValues { $0 as? String }
        let cookies = entry.string("cookies").map(cookieHeader) ?? ""
        if !cookies.isEmpty, !headers.keys.contains(where: { $0.lowercased() == "cookie" }) { headers["Cookie"] = cookies }
        return headers
    }

    /// `a=1; Domain=.x.com; Path=/; b="x/y=="; Secure` → `a=1; b=x/y==`. yt-dlp writes values with
    /// characters like / or = in Python's quoted cookie form; sites (TikTok) want them raw.
    static func cookieHeader(_ raw: String) -> String {
        raw.split(separator: ";").map { String($0).trimmed }.compactMap { part -> String? in
            let name = part.before("=").trimmed
            guard part.contains("="), !name.isEmpty, !cookieAttributes.contains(name.lowercased()) else { return nil }
            return name + "=" + unquote(part.after("=").trimmed)
        }.joined(separator: "; ")
    }

    /// Undoes Python's http.cookies quoting: surrounding quotes, \" and \\, and \ooo octal escapes.
    static func unquote(_ value: String) -> String {
        guard value.count >= 2, value.hasPrefix("\""), value.hasSuffix("\"") else { return value }
        let inner = Array(value.dropFirst().dropLast())
        var out = ""
        var i = 0
        while i < inner.count {
            guard inner[i] == "\\", i + 1 < inner.count else {
                out.append(inner[i])
                i += 1
                continue
            }
            let octal = String(inner[(i + 1)..<min(i + 4, inner.count)])
            if octal.count == 3, let code = UInt32(octal, radix: 8), let scalar = Unicode.Scalar(code) {
                out.unicodeScalars.append(scalar)
                i += 4
            } else {
                out.append(inner[i + 1])
                i += 2
            }
        }
        return out
    }

    private static func kind(of entry: Object, ext: String) -> MediaKind {
        if ["jpg", "jpeg", "png", "webp", "heic"].contains(ext) { return .image }
        if entry.string("vcodec") == "none", let acodec = entry.string("acodec"), acodec != "none" { return .audio }
        return ["mp3", "m4a", "opus", "ogg", "wav", "flac", "aac"].contains(ext) ? .audio : .video
    }

    private static func defaultMime(_ kind: MediaKind) -> String {
        switch kind {
        case .image: return "image/jpeg"
        case .audio: return "audio/mp4"
        default: return "video/mp4"
        }
    }

    /// One line, short enough for a file name.
    private static func cleanTitle(_ raw: String?) -> String? {
        let title = String((raw ?? "").replacing(pattern: #"\s+"#, with: " ").trimmed.prefix(80)).trimmed
        return title.isEmpty ? nil : title
    }
}

private extension Dictionary where Key == String, Value == Any {
    func string(_ key: String) -> String? { self[key] as? String }
    func long(_ key: String) -> Int64? { self[key] is String ? nil : (self[key] as? NSNumber)?.int64Value }
    /// The formats yt-dlp would join (picture, then sound); empty for a single file.
    var requestedFormats: [[String: Any]] { ((self["requested_formats"] as? [Any]) ?? []).compactMap { $0 as? [String: Any] } }
    /// Its number in the post or playlist (from 1), as yt-dlp's --playlist-items counts.
    var item: Int { long("playlist_index").map(Int.init) ?? 1 }
    var isLive: Bool { (self["is_live"] as? Bool) == true || string("live_status") == "is_live" }
    var isPlainHttpFile: Bool {
        guard let url = string("url") else { return false }
        let proto = string("protocol")?.lowercased()
        return (proto == nil || proto == "https" || proto == "http") && (url.hasPrefix("https://") || url.hasPrefix("http://"))
    }
}
