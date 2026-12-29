import Foundation
import PullClipCore
import UIKit

/// Runs the downloads.
///
/// Plain files are handed to iOS (a background URLSession), which fetches them even while PullClip
/// is suspended, waits out lost connections, and starts the app again when they are done. A file
/// that a site only serves quickly in pieces (YouTube) is as many requests. The pieces are kept
/// in the download's work folder, so a pause or a restart loses little.
///
/// Streams are downloaded by yt-dlp itself. That runs only while the app does: iOS gives it about
/// half a minute in the background, and it continues when PullClip is opened again.
@MainActor
final class DownloadEngine: NSObject {
    private let store: DownloadStore
    /// A download finished: its file is in place.
    var onCompleted: ((Download) -> Void)?
    /// A download finished or failed.
    var onEnded: ((Download) -> Void)?
    /// iOS started the app only to deliver finished files, and wants to know when that is done.
    var backgroundEventsDone: (() -> Void)?

    /// What to fetch for each download, as found in this run of the app: links and cookies are
    /// never saved.
    private var known: [Int64: [MediaPart]] = [:]
    /// Finding files again, yt-dlp's downloads, joining, and waits before trying again.
    private var work: [Int64: Task<Void, Never>] = [:]
    private var attempts: [Int64: Int] = [:]
    private var foundAgain: Set<Int64> = []
    /// Bytes received of pieces still being fetched.
    private var live: [Int64: [String: Int64]] = [:]
    private var lastShown: [Int64: Date] = [:]
    private lazy var receiver = Receiver(engine: self)
    private lazy var session: URLSession = {
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionId)
        config.isDiscretionary = false
        config.sessionSendsLaunchEvents = true
        config.httpMaximumConnectionsPerHost = 4
        // The site's cookies are in the request's own headers.
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        return URLSession(configuration: config, delegate: receiver, delegateQueue: receiver.queue)
    }()

    static let sessionId = "com.pullclip.app.downloads"
    private static let maxAttempts = 4

    init(store: DownloadStore) {
        self.store = store
        super.init()
    }

    // MARK: What the user can do

    func enqueue(_ files: [ResolvedMedia]) -> [Int64] {
        let ids = store.insert(files)
        for (id, media) in zip(ids, files) {
            known[id] = media.parts
            start(id)
        }
        return ids
    }

    func pause(_ id: Int64) {
        guard store[id]?.isActive == true else { return }
        store.update(id) { $0.status = .paused; $0.note = nil }
        stop(id, keep: true)
    }

    func resume(_ id: Int64) { retry(id) }

    func retry(_ id: Int64) {
        guard let download = store[id], !download.isActive, download.status != .completed else { return }
        attempts[id] = nil
        foundAgain.remove(id)
        store.update(id) { $0.status = .queued; $0.note = nil }
        start(id)
    }

    func cancel(_ id: Int64) {
        guard store[id]?.isUnfinished == true else { return }
        store.update(id) { $0.status = .cancelled; $0.note = nil; $0.downloadedBytes = 0 }
        stop(id, keep: false)
    }

    func delete(_ id: Int64) {
        let path = store[id]?.filePath
        store.remove(id)
        stop(id, keep: false)
        if let path { try? FileManager.default.removeItem(at: AppFolders.url(path)) }
    }

    /// Picks up what was under way: when the app starts, and each time it is opened.
    func continueUnfinished() {
        session.getAllTasks { tasks in
            let running = Set(tasks.filter { $0.state == .running || $0.state == .suspended }.compactMap { PieceId($0)?.download })
            Task { @MainActor in
                for download in self.store.downloads.reversed()
                where download.isActive && !running.contains(download.id) && self.work[download.id] == nil {
                    self.start(download.id)
                }
            }
        }
    }

    // MARK: Fetching

    private func start(_ id: Int64) {
        run(id) { [weak self] in try await self?.fetch(id) }
    }

    /// Runs `job` as the download's work, and turns what goes wrong into its note.
    private func run(_ id: Int64, _ job: @escaping @MainActor () async throws -> Void) {
        work[id]?.cancel()
        let background = BackgroundTime()
        let task = Task { [weak self] in
            var problem: Error?
            do { try await job() } catch { problem = error }
            if let self, !Task.isCancelled || background.expired {
                self.work[id] = nil
                if let problem {
                    self.failed(id, problem, outOfTime: background.expired)
                } else {
                    // Small files can be in before the last request was even made.
                    self.finishIfComplete(id)
                }
            }
            background.end()
        }
        work[id] = task
        background.onExpired = { task.cancel() }
    }

    private func fetch(_ id: Int64) async throws {
        guard let download = store[id], download.isActive else { return }
        var parts = known[id]
        if parts == nil {
            if let origin = download.originUrl {
                // Such links expire: find the file again from its page.
                let files = try await LinkResolver.resolve(origin, options: download.options)
                try Task.checkCancellation()
                guard files.indices.contains(download.originIndex) else {
                    throw DownloadError.extractFailed(.unavailable, detail: "no longer there")
                }
                let found = files[download.originIndex]
                parts = found.parts
                store.update(id) { $0.sourceUrl = found.url; $0.extractorItem = found.extractorItem }
            } else {
                parts = [MediaPart(url: download.sourceUrl, size: download.totalBytes)]
            }
            known[id] = parts
        }
        guard let parts, !parts.isEmpty else { return try await fetchStream(id) }

        let folder = AppFolders.workFolder(id)
        let plan = FetchPlan(parts)
        let planFile = folder.appendingPathComponent("plan.json")
        let saved = (try? Data(contentsOf: planFile)).flatMap { try? JSONDecoder().decode(FetchPlan.self, from: $0) }
        if saved != plan {
            // Another file than before (or none yet): pieces of the old one are no use.
            AppFolders.deleteWork(id)
            AppFolders.workFolder(id)
            try JSONEncoder().encode(plan).write(to: planFile)
        }
        live[id] = [:]
        let missing = plan.pieces.filter { !FileManager.default.fileExists(atPath: folder.appendingPathComponent($0.fileName).path) }
        if missing.isEmpty { return try await finish(id) }
        store.update(id) {
            $0.status = .running
            $0.note = nil
            if plan.totalBytes > 0 { $0.totalBytes = plan.totalBytes }
        }
        for piece in missing {
            let part = parts[piece.part]
            guard let url = URL(string: part.url) else { throw DownloadError.invalidLink }
            var request = URLRequest(url: url)
            for (name, value) in part.headers { request.setValue(value, forHTTPHeaderField: name) }
            if let range = piece.range { request.setValue(range, forHTTPHeaderField: "Range") }
            // What iOS needs to go on with a half-fetched file, kept from a pause or a lost connection.
            let resumeFile = folder.appendingPathComponent(piece.fileName + ".resume")
            let task: URLSessionDownloadTask
            if let data = try? Data(contentsOf: resumeFile), !foundAgain.contains(id) {
                task = session.downloadTask(withResumeData: data)
            } else {
                task = session.downloadTask(with: request)
            }
            try? FileManager.default.removeItem(at: resumeFile)
            task.taskDescription = PieceId(download: id, piece: piece.fileName, size: piece.size, ranged: piece.range != nil).text
            task.resume()
        }
        showProgress(id, force: true)
    }

    private func fetchStream(_ id: Int64) async throws {
        guard let download = store[id], let origin = download.originUrl, let item = download.extractorItem else {
            throw DownloadError.extractFailed(.noFile, detail: "nothing to fetch")
        }
        store.update(id) { $0.status = .running; $0.note = nil }
        let folder = AppFolders.workFolder(id)
        // Sound from a site that only has sound streams is saved as M4A, like Audio only.
        var options = download.options
        if download.kind == .audio { options.audioOnly = true }
        let files = try await Extractor.shared.download(origin, item: item, options: options, folder: folder) { done, total in
            Task { @MainActor [weak self] in self?.streamProgress(id, done, total) }
        }
        try Task.checkCancellation()
        try await publish(id, files, options: options, finish: true)
    }

    private func streamProgress(_ id: Int64, _ done: Int64, _ total: Int64) {
        guard store[id]?.status == .running, Date().timeIntervalSince(lastShown[id] ?? .distantPast) > 0.4 else { return }
        lastShown[id] = Date()
        store.update(id, progressOnly: true) { $0.downloadedBytes = done; if total > 0 { $0.totalBytes = max(total, done) } }
    }

    /// Everything is fetched: puts the pieces together and saves the file.
    private func finish(_ id: Int64) async throws {
        guard let download = store[id] else { return }
        let folder = AppFolders.workFolder(id)
        let plan = try JSONDecoder().decode(FetchPlan.self, from: Data(contentsOf: folder.appendingPathComponent("plan.json")))
        // The sound and picture files' type is told by their extension; MP4 also covers sound.
        let ext = download.extractorItem == nil ? (download.fileName as NSString).pathExtension : "mp4"
        let files = try await Task.detached(priority: .userInitiated) {
            try plan.parts.indices.map { number -> URL in
                let target = folder.appendingPathComponent("file\(number)" + (ext.isEmpty ? "" : ".\(ext)"))
                let pieces = plan.pieces.filter { $0.part == number }.map { folder.appendingPathComponent($0.fileName) }
                try Self.assemble(pieces, into: target)
                return target
            }
        }.value
        try Task.checkCancellation()
        var options = download.options
        if download.kind == .audio { options.audioOnly = true }
        try await publish(id, files, options: options, finish: download.extractorItem != nil)
    }

    /// Puts the pieces of a part together, in order. They stay until the download is done, so it
    /// can be tried again when the storage is full.
    private nonisolated static func assemble(_ pieces: [URL], into target: URL) throws {
        let files = FileManager.default
        try? files.removeItem(at: target)
        if pieces.count == 1 { return try files.copyOrLink(pieces[0], to: target) }
        files.createFile(atPath: target.path, contents: nil)
        let output = try FileHandle(forWritingTo: target)
        defer { try? output.close() }
        for piece in pieces {
            let input = try FileHandle(forReadingFrom: piece)
            defer { try? input.close() }
            while let data = try autoreleasepool(invoking: { try input.read(upToCount: 1 << 20) }), !data.isEmpty {
                try output.write(contentsOf: data)
            }
        }
    }

    private func publish(_ id: Int64, _ files: [URL], options: DownloadOptions, finish: Bool) async throws {
        let folder = AppFolders.workFolder(id)
        let file = finish ? try await MediaFinisher.finish(files, options: options, in: folder) : files[0]
        try Task.checkCancellation()
        let size = AppFolders.size(file)
        guard size > 0 else { throw NoData() }
        let duration = store[id]?.kind == .video || store[id]?.kind == .audio ? await MediaFinisher.durationMs(file) : nil
        guard !Task.isCancelled, let download = store[id], download.isActive else { return }
        // The file can come out as another type than expected: its real extension wins.
        let ext = file.pathExtension
        var name = download.fileName
        if !ext.isEmpty, (name as NSString).pathExtension.lowercased() != ext.lowercased() {
            name = (name as NSString).deletingPathExtension + "." + ext
        }
        let path = try AppFolders.publish(file, name: name, kind: download.kind)
        AppFolders.deleteWork(id)
        forget(id)
        store.update(id) {
            $0.fileName = (path as NSString).lastPathComponent
            $0.mimeType = MediaHeaders.resolveMime(nil, fileName: name) == "application/octet-stream" ? $0.mimeType : MediaHeaders.resolveMime(nil, fileName: name)
            $0.filePath = path
            $0.durationMs = duration
            $0.totalBytes = size
            $0.downloadedBytes = size
            $0.status = .completed
            $0.note = nil
        }
        if let done = store[id] {
            onCompleted?(done)
            onEnded?(done)
        }
    }

    private struct NoData: Error {}

    // MARK: When it stops

    private func stop(_ id: Int64, keep: Bool) {
        work[id]?.cancel()
        work[id] = nil
        live[id] = nil
        if !keep { forget(id) }
        session.getAllTasks { tasks in
            for task in tasks {
                guard let piece = PieceId(task), piece.download == id, let download = task as? URLSessionDownloadTask else { continue }
                if keep {
                    download.cancel { data in
                        guard let data else { return }
                        Task { @MainActor in self.keepResumeData(data, piece) }
                    }
                } else {
                    download.cancel()
                }
            }
            if !keep { Task { @MainActor in if self.store[id]?.isActive != true { AppFolders.deleteWork(id) } } }
        }
    }

    private func keepResumeData(_ data: Data, _ piece: PieceId) {
        // Not if it was cancelled or deleted meanwhile, or is already running again.
        guard let status = store[piece.download]?.status, status == .paused || status == .queued else { return }
        try? data.write(to: AppFolders.workFolder(piece.download).appendingPathComponent(piece.piece + ".resume"))
    }

    private func forget(_ id: Int64) {
        known[id] = nil
        attempts[id] = nil
        foundAgain.remove(id)
        live[id] = nil
        lastShown[id] = nil
    }

    private func failed(_ id: Int64, _ error: Error, outOfTime: Bool = false) {
        guard store[id]?.isActive == true else { return }
        if outOfTime { return store.update(id) { $0.status = .queued; $0.note = .waitingToResume } }
        if error is CancellationError { return }
        if isStorageFull(error) { return fail(id, .storageFull) }
        switch error {
        case DownloadError.extractFailed(let reason, _): fail(id, .extract(reason))
        case DownloadError.unreachable: tryAgain(id, .connectionLost, orFail: .networkFailed)
        case is NoData: fail(id, .noData)
        default: fail(id, .unexpected)
        }
    }

    private func fail(_ id: Int64, _ note: DownloadNote) {
        // Its links may have expired by the time the user taps Retry.
        if store[id]?.originUrl != nil { known[id] = nil }
        store.update(id) { $0.status = .failed; $0.note = note }
        stop(id, keep: true)
        if let download = store[id] { onEnded?(download) }
    }

    private func tryAgain(_ id: Int64, _ note: DownloadNote, orFail failure: DownloadNote) {
        let tries = (attempts[id] ?? 0) + 1
        attempts[id] = tries
        guard tries < Self.maxAttempts else { return fail(id, failure) }
        store.update(id) { $0.status = .queued; $0.note = note }
        run(id) { [weak self] in
            // Lets the pieces that still run come in: they would be fetched twice.
            try await Task.sleep(nanoseconds: UInt64(5 << tries) * 1_000_000_000)
            guard let self else { return }
            await self.cancelPieces(id)
            try await self.fetch(id)
        }
    }

    private func cancelPieces(_ id: Int64) async {
        for task in await session.allTasks where PieceId(task)?.download == id { task.cancel() }
    }

    // MARK: From iOS

    fileprivate func received(_ piece: PieceId, bytes: Int64, expected: Int64) {
        guard let download = store[piece.download], download.isActive else { return }
        live[piece.download, default: [:]][piece.piece] = bytes
        if !piece.ranged, download.totalBytes <= 0, expected > 0, known[piece.download]?.count ?? 1 == 1 {
            store.update(piece.download, progressOnly: true) { $0.totalBytes = expected }
        }
        showProgress(piece.download)
    }

    private func showProgress(_ id: Int64, force: Bool = false) {
        guard force || Date().timeIntervalSince(lastShown[id] ?? .distantPast) > 0.4 else { return }
        lastShown[id] = Date()
        let folder = AppFolders.work.appendingPathComponent(String(id))
        let done = ((try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? [])
            .filter { $0.hasPrefix("part") && !$0.hasSuffix(".resume") }
            .reduce(Int64(0)) { $0 + AppFolders.size(folder.appendingPathComponent($1)) }
        let bytes = done + (live[id] ?? [:]).values.reduce(0, +)
        store.update(id, progressOnly: true) {
            // A piece that had to start over must not make the bar jump back and forth.
            if bytes > 0 { $0.downloadedBytes = $0.totalBytes > 0 ? min(bytes, $0.totalBytes) : bytes }
            if $0.status == .queued { $0.status = .running; $0.note = nil }
        }
    }

    /// A piece ended: `file` is it, moved out of iOS's temporary place, or `status` and `error`
    /// say what went wrong.
    fileprivate func ended(_ piece: PieceId, file: URL?, status: Int, error: Error?, resumeData: Data?) {
        let id = piece.download
        live[id]?[piece.piece] = nil
        guard let download = store[id], download.isActive || download.status == .paused else {
            if let file { try? FileManager.default.removeItem(at: file) }
            return
        }
        let folder = AppFolders.workFolder(id)
        if let file {
            let target = folder.appendingPathComponent(piece.piece)
            do {
                guard piece.size <= 0 || !piece.ranged || AppFolders.size(file) == piece.size else {
                    try? FileManager.default.removeItem(at: file)
                    return tryAgain(id, .connectionLost, orFail: .networkFailed)
                }
                try? FileManager.default.removeItem(at: target)
                try FileManager.default.moveItem(at: file, to: target)
            } catch {
                return failed(id, error)
            }
            attempts[id] = nil
            showProgress(id, force: true)
            if download.isActive { finishIfComplete(id) }
            return
        }
        guard download.isActive else { return }
        if let error {
            if (error as NSError).code == NSURLErrorCancelled { return }
            if let resumeData { try? resumeData.write(to: folder.appendingPathComponent(piece.piece + ".resume")) }
            let storage: Set = [NSURLErrorCannotWriteToFile, NSURLErrorCannotCreateFile]
            if isStorageFull(error) || (storage.contains((error as NSError).code) && AppFolders.availableBytes() < 20 << 20) {
                return fail(id, .storageFull)
            }
            // Another piece already has it waiting to try again.
            if download.note == .connectionLost { return }
            return tryAgain(id, .connectionLost, orFail: .networkFailed)
        }
        if [401, 403, 404, 410].contains(status), download.originUrl != nil, foundAgain.insert(id).inserted {
            // The link expired: find the file again from its page, once.
            known[id] = nil
            store.update(id) { $0.status = .queued }
            return run(id) { [weak self] in
                await self?.cancelPieces(id)
                try await self?.fetch(id)
            }
        }
        if status == 408 || status == 429 || status >= 500 {
            if download.note == .serverBusy { return }
            return tryAgain(id, .serverBusy, orFail: .http(status))
        }
        if work[id] == nil { fail(id, status == 200 ? .unexpected : .http(status)) }
    }

    private func finishIfComplete(_ id: Int64) {
        guard work[id] == nil, store[id]?.isActive == true else { return }
        let folder = AppFolders.workFolder(id)
        guard let data = try? Data(contentsOf: folder.appendingPathComponent("plan.json")),
              let plan = try? JSONDecoder().decode(FetchPlan.self, from: data),
              plan.pieces.allSatisfy({ FileManager.default.fileExists(atPath: folder.appendingPathComponent($0.fileName).path) })
        else { return }
        run(id) { [weak self] in try await self?.finish(id) }
    }

    fileprivate func allEventsDelivered() {
        Task {
            // Joining picture and sound may still be going on.
            for task in Array(work.values) { await task.value }
            backgroundEventsDone?()
            backgroundEventsDone = nil
        }
    }
}

private extension FileManager {
    /// A second name for the same file costs no space.
    func copyOrLink(_ from: URL, to: URL) throws {
        do { try linkItem(at: from, to: to) } catch { try copyItem(at: from, to: to) }
    }
}

/// Which piece of which download a request is for. iOS keeps it with the request, also while the
/// app isn't running.
struct PieceId: Sendable {
    let download: Int64
    let piece: String
    let size: Int64
    let ranged: Bool

    init(download: Int64, piece: String, size: Int64, ranged: Bool) {
        self.download = download
        self.piece = piece
        self.size = size
        self.ranged = ranged
    }

    init?(_ task: URLSessionTask) {
        let fields = (task.taskDescription ?? "").split(separator: "/").map(String.init)
        guard fields.count == 4, let download = Int64(fields[0]), let size = Int64(fields[2]) else { return nil }
        self.init(download: download, piece: fields[1], size: size, ranged: fields[3] == "r")
    }

    var text: String { "\(download)/\(piece)/\(size)/\(ranged ? "r" : "w")" }
}

/// Gets iOS's messages about the requests, on its own queue, and passes them to the engine.
private final class Receiver: NSObject, URLSessionDownloadDelegate {
    let queue: OperationQueue
    private weak var engine: DownloadEngine?
    /// Used on `queue` only.
    private var lastSent: [Int: Date] = [:]
    private var handled: Set<Int> = []

    init(engine: DownloadEngine) {
        self.engine = engine
        queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
    }

    /// In order: the main queue keeps the order messages are put in.
    private func tell(_ message: @escaping @MainActor (DownloadEngine) -> Void) {
        DispatchQueue.main.async { [weak engine] in
            MainActor.assumeIsolated { if let engine { message(engine) } }
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let piece = PieceId(downloadTask), Date().timeIntervalSince(lastSent[downloadTask.taskIdentifier] ?? .distantPast) > 0.3 else { return }
        lastSent[downloadTask.taskIdentifier] = Date()
        tell { $0.received(piece, bytes: totalBytesWritten, expected: totalBytesExpectedToWrite) }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let piece = PieceId(downloadTask) else { return }
        handled.insert(downloadTask.taskIdentifier)
        let status = (downloadTask.response as? HTTPURLResponse)?.statusCode ?? 0
        // A piece needs 206: a server that ignores the range sends the whole file. A whole file can
        // come as 206 too, when iOS went on with a half-fetched one.
        guard piece.ranged ? status == 206 : (200...299).contains(status) else {
            return tell { $0.ended(piece, file: nil, status: status, error: nil, resumeData: nil) }
        }
        // iOS deletes the file as soon as this method returns.
        let kept = AppFolders.work.appendingPathComponent("incoming-" + UUID().uuidString)
        do {
            try FileManager.default.moveItem(at: location, to: kept)
            tell { $0.ended(piece, file: kept, status: status, error: nil, resumeData: nil) }
        } catch {
            tell { $0.ended(piece, file: nil, status: status, error: error, resumeData: nil) }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        lastSent[task.taskIdentifier] = nil
        if handled.remove(task.taskIdentifier) != nil { return }
        guard let error, let piece = PieceId(task) else { return }
        let data = (error as NSError).userInfo[NSURLSessionDownloadTaskResumeData] as? Data
        tell { $0.ended(piece, file: nil, status: 0, error: error, resumeData: data) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        tell { $0.allEventsDelivered() }
    }
}

/// Asks iOS for time to go on after the user leaves the app: about half a minute.
@MainActor
final class BackgroundTime {
    private var id = UIBackgroundTaskIdentifier.invalid
    private(set) var expired = false
    var onExpired: (() -> Void)?

    init() {
        id = UIApplication.shared.beginBackgroundTask { [weak self] in
            MainActor.assumeIsolated {
                self?.expired = true
                self?.onExpired?()
                self?.end()
            }
        }
    }

    func end() {
        guard id != .invalid else { return }
        UIApplication.shared.endBackgroundTask(id)
        id = .invalid
    }
}
