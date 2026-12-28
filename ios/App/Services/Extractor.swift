import CryptoKit
import Foundation
import PullClipCore

/// yt-dlp, running inside the app (Python/pullclip_bridge.py), which finds the files behind links
/// to TikTok, Instagram, YouTube and many other sites.
actor Extractor {
    static let shared = Extractor()

    private var version: String?
    private var starting: Task<String, Error>?
    /// Jobs at once: solving YouTube's challenge takes much memory.
    private let gate = Gate(limit: 2)
    private let progress = ProgressHandlers()

    private struct Failure: Error { let kind: String, message: String }

    // MARK: Finding and downloading

    /// Every file `link` holds, in order, chosen as `options` say.
    func resolve(_ link: String, options: DownloadOptions) async throws -> [ResolvedMedia] {
        let json = try await job(UUID().uuidString, [
            "op": "resolve", "url": link, "photos": Platform.of(link) == .instagram,
            "audio_only": options.audioOnly, "high_quality": options.highQuality, "mp3": options.mp3,
        ])
        guard let text = json as? String else { throw DownloadError.extractFailed(.other, detail: "no answer") }
        return try YtDlpOutput.parse(text, link: link, now: Int64(Date().timeIntervalSince1970 * 1000), options: options)
    }

    /// Has yt-dlp download a stream: item `item` of `link` into `folder`, continuing parts already
    /// there. Runs only while the app does. Returns the files (picture and sound stay apart).
    func download(
        _ link: String, item: Int, options: DownloadOptions, folder: URL, onProgress: @escaping @Sendable (Int64, Int64) -> Void
    ) async throws -> [URL] {
        let id = UUID().uuidString
        progress.set(id, onProgress)
        defer { progress.set(id, nil) }
        let names = try await job(id, [
            "op": "download", "url": link, "item": item, "folder": folder.path,
            "audio_only": options.audioOnly, "high_quality": options.highQuality, "mp3": options.mp3,
        ])
        let files = ((names as? [String]) ?? []).map { folder.appendingPathComponent($0) }
        if files.isEmpty { throw DownloadError.extractFailed(.other, detail: "yt-dlp left no file") }
        return files
    }

    private func job(_ id: String, _ request: [String: Any]) async throws -> Any {
        _ = try await start()
        await gate.enter()
        defer { Task { await gate.leave() } }
        try Task.checkCancellation()
        do {
            return try await withTaskCancellationHandler {
                try await Self.call(request.merging(["job": id]) { $1 })
            } onCancel: {
                Task { try? await Self.call(["op": "cancel", "job": id]) }
            }
        } catch let failure as Failure {
            if failure.kind == "cancelled" { throw CancellationError() }
            if failure.kind == "storage" { throw DownloadError.storageFull }
            guard let reason = YtDlpOutput.classify(failure.message) else { throw DownloadError.unreachable("yt-dlp: network") }
            throw DownloadError.extractFailed(reason, detail: failure.message)
        }
    }

    // MARK: Starting and updating

    /// Its version, or nil if it can't start.
    func currentVersion() async -> String? { try? await start() }

    @discardableResult
    func start() async throws -> String {
        if let version { return version }
        if let starting { return try await starting.value }
        let task = Task { try await self.launch() }
        starting = task
        defer { starting = nil }
        do {
            let version = try await task.value
            self.version = version
            return version
        } catch let failure as Failure {
            throw DownloadError.extractFailed(.other, detail: failure.message)
        }
    }

    private func launch() async throws -> String {
        let app = Self.bundled
        let handlers = progress
        PCProgressHandler = { job, done, total in handlers.call(job, done, total) }
        let problem: String? = await Self.onLargeThread {
            // Python looks its certificates up here; iOS has no file of them.
            setenv("SSL_CERT_FILE", app.appendingPathComponent("certifi/cacert.pem").path, 1)
            return PCPythonStart(
                Bundle.main.resourceURL!.appendingPathComponent("python").path, [app.path],
                AppFolders.caches.appendingPathComponent("python").path
            )
        }
        if let problem { throw Failure(kind: "failed", message: problem) }
        return try await load()
    }

    /// The newest version on the phone: an update, unless the app came with a later one.
    private func load() async throws -> String {
        let updates = ((try? FileManager.default.contentsOfDirectory(at: Self.updates, includingPropertiesForKeys: nil)) ?? [])
            .sorted { AppVersions.isNewer($0.lastPathComponent, than: $1.lastPathComponent) }
        let own = Self.bundled.appendingPathComponent("ytdlp")
        let ownVersion = Self.bundledVersion
        let newer = updates.filter { AppVersions.isNewer($0.lastPathComponent, than: ownVersion) }
        let version = try await Self.call([
            "op": "setup", "yt_dlp": (newer + [own]).map(\.path),
            "plugins": Self.bundled.appendingPathComponent("plugins").path,
            "cache": AppFolders.caches.appendingPathComponent("yt-dlp").path,
        ]) as? String ?? ""
        for old in updates where old.lastPathComponent != version { try? FileManager.default.removeItem(at: old) }
        return version
    }

    struct UpdateResult: Sendable { let version: String, changed: Bool }

    /// Fetches the latest stable version from yt-dlp's own releases, checked against the
    /// checksum published with it.
    func update() async throws -> UpdateResult {
        let current = try await start()
        let releases = "https://github.com/yt-dlp/yt-dlp/releases"
        do {
            // "…/releases/latest" leads to "…/releases/tag/2026.12.12".
            var request = URLRequest(url: URL(string: releases + "/latest")!)
            request.httpMethod = "HEAD"
            request.cachePolicy = .reloadIgnoringLocalCacheData
            let (_, response) = try await URLSession.shared.data(for: request)
            let latest = response.url?.lastPathComponent ?? ""
            guard latest.range(of: #"^\d{4}\.\d+\.\d+(\.\d+)?$"#, options: .regularExpression) != nil else {
                throw DownloadError.unreachable("no release")
            }
            UserDefaults.standard.set(Date(), forKey: "extractorChecked")
            guard AppVersions.isNewer(latest, than: current) else { return UpdateResult(version: current, changed: false) }

            let base = "\(releases)/download/\(latest)/"
            let (sums, _) = try await URLSession.shared.data(from: URL(string: base + "SHA2-256SUMS")!)
            let (archive, _) = try await URLSession.shared.download(from: URL(string: base + "yt-dlp")!)
            defer { try? FileManager.default.removeItem(at: archive) }
            let digest = SHA256.hash(data: try Data(contentsOf: archive)).map { String(format: "%02x", $0) }.joined()
            guard String(decoding: sums, as: UTF8.self).split(separator: "\n").contains(where: {
                $0.split(separator: " ").map(String.init) == [digest, "yt-dlp"]
            }) else { throw DownloadError.unreachable("wrong checksum") }

            // Unpacked under another name first, so a half-made folder is never taken for a version.
            let partial = AppFolders.caches.appendingPathComponent("yt-dlp-new")
            try? FileManager.default.removeItem(at: partial)
            _ = try await Self.call(["op": "install", "archive": archive.path, "folder": partial.path])
            let target = AppFolders.made(Self.updates).appendingPathComponent(latest)
            try? FileManager.default.removeItem(at: target)
            try FileManager.default.moveItem(at: partial, to: target)

            // Swapped in once no job is using the old one.
            await gate.enterAlone()
            defer { Task { await gate.leaveAlone() } }
            let loaded = try await load()
            version = loaded
            return UpdateResult(version: loaded, changed: loaded != current)
        } catch let error as DownloadError {
            throw error
        } catch {
            throw DownloadError.unreachable("update failed")
        }
    }

    /// Sites change often, and an old yt-dlp stops working with them: looks for a new one weekly.
    func updateIfDue() async {
        let last = UserDefaults.standard.object(forKey: "extractorChecked") as? Date ?? .distantPast
        if Date().timeIntervalSince(last) > 7 * 24 * 3600 { _ = try? await update() }
    }

    private static let bundled = Bundle.main.resourceURL!.appendingPathComponent("PythonApp")
    private static let updates = AppFolders.support.appendingPathComponent("yt-dlp")
    private static var bundledVersion: String {
        let file = bundled.appendingPathComponent("ytdlp/yt_dlp/version.py")
        let text = (try? String(contentsOf: file, encoding: .utf8)) ?? ""
        return text.components(separatedBy: "__version__ = '").dropFirst().first?.components(separatedBy: "'").first ?? ""
    }

    // MARK: Python

    private static func call(_ request: [String: Any]) async throws -> Any {
        let json = String(decoding: try JSONSerialization.data(withJSONObject: request), as: UTF8.self)
        let text = await onLargeThread { PCPythonCall(json) }
        let answer = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [String: Any] ?? [:]
        if let result = answer["result"] { return result }
        #if DEBUG
        NSLog("yt-dlp: %@ %@", answer["error"] as? String ?? "", answer["trace"] as? String ?? "")
        #endif
        throw Failure(kind: answer["kind"] as? String ?? "failed", message: answer["error"] as? String ?? "")
    }

    /// Python and the JavaScript it runs nest deeply: the 512 KB of an ordinary thread isn't enough.
    private static func onLargeThread<T>(_ work: @escaping () -> T) async -> T {
        await withCheckedContinuation { continuation in
            let thread = Thread { autoreleasepool { continuation.resume(returning: work()) } }
            thread.stackSize = 16 << 20
            thread.qualityOfService = .userInitiated
            thread.start()
        }
    }
}

/// Lets up to `limit` jobs in at once, or one alone.
private actor Gate {
    private let limit: Int
    private var inside = 0
    private var alone = false

    init(limit: Int) { self.limit = limit }

    func enter() async {
        while alone || inside >= limit { try? await Task.sleep(nanoseconds: 50_000_000) ; if Task.isCancelled { break } }
        inside += 1
    }

    func leave() { inside -= 1 }

    func enterAlone() async {
        while alone { try? await Task.sleep(nanoseconds: 50_000_000) }
        alone = true
        while inside > 0 { try? await Task.sleep(nanoseconds: 50_000_000) }
    }

    func leaveAlone() { alone = false }
}

/// Who wants to know about each job's progress; yt-dlp reports it from its own threads.
private final class ProgressHandlers: @unchecked Sendable {
    private let lock = NSLock()
    private var handlers: [String: @Sendable (Int64, Int64) -> Void] = [:]

    func set(_ job: String, _ handler: (@Sendable (Int64, Int64) -> Void)?) {
        lock.lock()
        handlers[job] = handler
        lock.unlock()
    }

    func call(_ job: String, _ done: Int64, _ total: Int64) {
        lock.lock()
        let handler = handlers[job]
        lock.unlock()
        handler?(done, total)
    }
}
