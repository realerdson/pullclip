import Foundation
import PullClipCore

/// Direct file links download as they are. Links to sites like TikTok go to yt-dlp. Any other link
/// that turns out to be a web page is offered to it too, since it knows many more sites; if it
/// finds nothing, the page error stands.
enum LinkResolver {
    static func resolve(_ url: String, options: DownloadOptions) async throws -> [ResolvedMedia] {
        if Platform.of(url) != nil { return try await Extractor.shared.resolve(url, options: options) }
        do {
            return [try await direct(url)]
        } catch let page as DownloadError {
            guard case .notMedia = page else { throw page }
            do {
                return try await Extractor.shared.resolve(url, options: options)
            } catch DownloadError.extractFailed(let reason, _) where reason == .unsupported || reason == .other {
                throw page
            }
        }
    }

    /// Asks for the headers only (HEAD), or for one byte when the server refuses that.
    private static func direct(_ url: String) async throws -> ResolvedMedia {
        guard let address = URL(string: url) else { throw DownloadError.invalidLink }
        var response = try await ask(address, method: "HEAD")
        if !(200...299).contains(response.statusCode) {
            response = try await ask(address, method: "GET")
            guard (200...299).contains(response.statusCode) else { throw DownloadError.http(response.statusCode) }
        }
        let final = response.url?.absoluteString ?? url
        let hint = MediaHeaders.fileName(disposition: response.value(forHTTPHeaderField: "Content-Disposition")) ?? MediaHeaders.fileName(url: final)
        let mime = MediaHeaders.resolveMime(response.value(forHTTPHeaderField: "Content-Type"), fileName: hint ?? "")
        if MediaHeaders.isWebPage(mime) { throw DownloadError.notMedia(mime) }
        let name = MediaHeaders.buildFileName(hint, mime: mime, now: Int64(Date().timeIntervalSince1970 * 1000))
        let size = MediaHeaders.totalSize(
            contentRange: response.value(forHTTPHeaderField: "Content-Range"), contentLength: response.value(forHTTPHeaderField: "Content-Length")
        )
        return ResolvedMedia(
            url: final, fileName: name, title: MediaHeaders.title(fileName: name), mimeType: mime, kind: MediaKind(mimeType: mime),
            sizeBytes: size, parts: [MediaPart(url: final, size: size)]
        )
    }

    private static func ask(_ url: URL, method: String) async throws -> HTTPURLResponse {
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        request.httpMethod = method
        // Otherwise the size is that of the compressed answer.
        request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        if method == "GET" { request.setValue("bytes=0-0", forHTTPHeaderField: "Range") }
        do {
            // Only the headers matter: a server that ignores the range must not send the whole file.
            let (bytes, response) = try await URLSession.shared.bytes(for: request)
            bytes.task.cancel()
            guard let http = response as? HTTPURLResponse else { throw DownloadError.unreachable("no answer") }
            return http
        } catch let error as DownloadError {
            throw error
        } catch {
            if error is CancellationError { throw error }
            throw DownloadError.unreachable(error.localizedDescription)
        }
    }
}
