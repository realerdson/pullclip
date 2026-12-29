import XCTest
@testable import PullClipCore

private func file(
    _ id: Int64, batch: Int64? = nil, _ status: DownloadStatus = .completed, kind: MediaKind = .image,
    downloaded: Int64 = 100, total: Int64 = 100, name: String? = nil, mime: String = "image/jpeg"
) -> Download {
    Download(
        id: id, sourceUrl: "https://cdn.example/\(id)", title: "Trip \(id)", fileName: name ?? "\(id).jpg", mimeType: mime,
        kind: kind, totalBytes: total, downloadedBytes: downloaded, status: status, filePath: "Pictures/\(id).jpg",
        createdAt: Date(timeIntervalSince1970: 0), originUrl: "https://www.tiktok.com/@a/photo/1", batchId: batch,
        postTitle: batch == nil ? nil : "Trip"
    )
}

final class DownloadTests: XCTestCase {
    func testTheTypeComesFromTheNameElseTheMimeType() {
        XCTAssertEqual(file(1, kind: .video, name: "Clip.mp4", mime: "video/mp4").fileType, "MP4")
        XCTAssertEqual(file(1, kind: .audio, name: "Song.MP3", mime: "audio/mpeg").fileType, "MP3")
        XCTAssertEqual(file(1, name: "Trip 1.jpeg").fileType, "JPG")
        XCTAssertEqual(file(1, kind: .audio, name: "Song", mime: "audio/mp4").fileType, "M4A")
        XCTAssertEqual(file(1, kind: .audio, name: "Song", mime: "audio/mpeg").fileType, "MP3")
        XCTAssertEqual(file(1, kind: .video, name: "Space facts. Part 2", mime: "video/mp4").fileType, "MP4")
    }

    func testNotesSurviveSavingAndTheirCodesAreStable() throws {
        let notes: [DownloadNote] = [
            .serverBusy, .connectionLost, .waitingToResume, .storageFull, .noData, .networkFailed, .unexpected,
            .http(503), .extract(.privatePost), .extract(.other),
        ]
        for note in notes { XCTAssertEqual(DownloadNote(code: note.code), note) }
        XCTAssertEqual(DownloadNote.extract(.loginRequired).code, "extract:login_required")
        XCTAssertEqual(DownloadNote.http(404).code, "http:404")
        XCTAssertNil(DownloadNote(code: ""))
        var saved = file(1, .failed)
        saved.note = .extract(.region)
        XCTAssertEqual(try JSONDecoder().decode(Download.self, from: JSONEncoder().encode(saved)), saved)
    }

    func testRetryIsOfferedOnlyWhenItCanHelp() {
        for note in [DownloadNote.networkFailed, .storageFull, .http(503), .extract(.rateLimited), .extract(.other)] { XCTAssertTrue(note.canRetry) }
        for reason in [ExtractFailure.privatePost, .loginRequired, .unavailable, .noFile] { XCTAssertFalse(DownloadNote.extract(reason).canRetry) }
    }

    func testAPostsFilesBecomeOneItemWhereItsNewestStood() {
        let items = [file(9), file(8, batch: 5), file(7, batch: 5), file(6), file(5, batch: 5), file(4)].groupedIntoPosts()
        XCTAssertEqual(items.map(\.id), ["d9", "p5", "d6", "d4"])
        XCTAssertEqual(items[1].downloads.map(\.id), [5, 7, 8])
        XCTAssertEqual([file(3), file(2, batch: 1)].groupedIntoPosts(), [.single(file(3)), .single(file(2, batch: 1))])
    }

    func testPostProgressCountsEachFileAlike() {
        let post = DownloadPost(id: 1, downloads: [
            file(1, batch: 1), file(2, batch: 1, .running, downloaded: 50),
            file(3, batch: 1, .queued, downloaded: 0, total: -1), file(4, batch: 1, .failed, downloaded: 0),
        ])
        XCTAssertEqual(post.progress, 1.5 / 4, accuracy: 0.0001)
        XCTAssertEqual(post.completedCount, 1)
        XCTAssertEqual(post.failed.map(\.id), [4])
        XCTAssertTrue(post.isUnfinished && post.isActive && !post.isCompleted)
        XCTAssertEqual(post.downloadedBytes, 150)
        XCTAssertEqual(post.title, "Trip")
        let paused = DownloadPost(id: 1, downloads: [file(1), file(2, .paused, downloaded: 10)])
        XCTAssertTrue(paused.isUnfinished && !paused.isActive)
    }

    func testCoverIsAFinishedPicture() {
        let post = DownloadPost(id: 1, downloads: [file(1, .running), file(2)])
        XCTAssertEqual(post.cover.id, 2)
        XCTAssertTrue(post.allImages)
        XCTAssertFalse(DownloadPost(id: 1, downloads: [file(1), file(2, kind: .video)]).allImages)
    }

    func testPhotosKeepAPostsOwnOrder() {
        XCTAssertEqual([file(9), file(3, batch: 1), file(2, batch: 1), file(1, .failed)].photos().map(\.id), [9, 2, 3])
    }
}

private final class FakeApp: DownloadStarting, @unchecked Sendable {
    var existing: [Download] = []
    var free: Int64 = .max
    var files: [ResolvedMedia] = []
    var error: DownloadError?
    var resolvedWith: DownloadOptions?
    var enqueued: [ResolvedMedia] = []
    var resumed: [Int64] = []

    func resolve(_ url: String, options: DownloadOptions) async throws -> [ResolvedMedia] {
        resolvedWith = options
        if let error { throw error }
        return files
    }
    func findExisting(_ urls: [String], audioOnly: Bool) async -> Download? { existing.first { urls.contains($0.sourceUrl) } }
    func enqueue(_ files: [ResolvedMedia]) async -> [Int64] { enqueued += files; return files.indices.map { 42 + Int64($0) } }
    func resume(_ id: Int64) async { resumed.append(id) }
    func availableBytes() async -> Int64 { free }
}

final class StartDownloadTests: XCTestCase {
    private let media = ResolvedMedia(url: "https://x.io/a.mp4", fileName: "a.mp4", title: "a", mimeType: "video/mp4", kind: .video, sizeBytes: 10)

    private func app(_ status: DownloadStatus? = nil) -> FakeApp {
        let app = FakeApp()
        app.files = [media]
        if let status { app.existing = [Download(id: 7, sourceUrl: media.url, title: "a", fileName: "a", mimeType: "", kind: .video, status: status)] }
        return app
    }

    private func error(_ app: FakeApp, _ input: String? = nil) async -> DownloadError? {
        do { _ = try await StartDownload.run(input ?? media.url, options: .init(), using: app); return nil } catch { return error as? DownloadError }
    }

    func testQueuesAResolvedLinkWithTheChoices() async throws {
        let app = app()
        let options = DownloadOptions(audioOnly: true, highQuality: true)
        let result = try await StartDownload.run("see https://x.io/a.mp4", options: options, using: app)
        XCTAssertEqual(result, .started(id: 42, count: 1, allImages: false))
        XCTAssertEqual(app.enqueued, [media])
        XCTAssertEqual(app.resolvedWith, options)
    }

    func testRejectsTextWithoutALinkAndPassesErrorsOn() async {
        let app = app()
        let none = await error(app, "hello")
        XCTAssertEqual(none, .invalidLink)
        XCTAssertNil(app.resolvedWith)
        app.error = .notMedia("text/html")
        let page = await error(app)
        XCTAssertEqual(page, .notMedia("text/html"))
        XCTAssertTrue(app.enqueued.isEmpty)
    }

    func testRepeatsAreRefusedWithoutTheNetworkAndPausedOnesResumed() async throws {
        let done = app(.completed)
        let doneError = await error(done)
        XCTAssertEqual(doneError, .alreadyDownloaded(7))
        XCTAssertNil(done.resolvedWith)
        let runningError = await error(app(.running))
        XCTAssertEqual(runningError, .alreadyDownloading(7))
        let paused = app(.paused)
        let result = try await StartDownload.run(media.url, options: .init(), using: paused)
        XCTAssertEqual(result, .resumed(id: 7))
        XCTAssertEqual(paused.resumed, [7])
        // A short link that leads to a known file is a repeat too.
        let short = await error(app(.completed), "https://short.link/abc")
        XCTAssertEqual(short, .alreadyDownloaded(7))
        let again = try await StartDownload.run(media.url, options: .init(), allowDuplicate: true, using: done)
        XCTAssertEqual(again, .started(id: 42, count: 1, allImages: false))
    }

    func testRefusesWhatWontFitKeepingAReserve() async {
        let app = app()
        app.files = (1...3).map { i in var m = media; m.url = "https://cdn/\(i)"; m.kind = .image; m.sizeBytes = 100; return m }
        app.free = StartDownload.reserveBytes + 299
        let full = await error(app)
        XCTAssertEqual(full, .notEnoughSpace(needed: 300, available: app.free))
        app.free += 1
        let fits = await error(app)
        XCTAssertNil(fits)
        app.free = -1
        let unknown = await error(app)
        XCTAssertNil(unknown)
    }
}

final class FetchPlanTests: XCTestCase {
    func testAWholeFileIsOneRequest() {
        let plan = FetchPlan([MediaPart(url: "https://x/a"), MediaPart(url: "https://x/b", size: 25)])
        XCTAssertEqual(plan.pieces.map(\.range), [nil, nil])
        XCTAssertEqual(plan.pieces.map(\.fileName), ["part0.0", "part1.0"])
        XCTAssertEqual(plan.totalBytes, -1)
    }

    func testPiecesCoverThePartExactly() throws {
        let plan = FetchPlan([MediaPart(url: "https://x/a", size: 25, chunkSize: 10), MediaPart(url: "https://x/b", size: 10, chunkSize: 10)])
        XCTAssertEqual(plan.pieces.map(\.range), ["bytes=0-9", "bytes=10-19", "bytes=20-24", "bytes=0-9"])
        XCTAssertEqual(plan.pieces.map(\.size), [10, 10, 5, 10])
        XCTAssertEqual(plan.pieces.map(\.fileName), ["part0.0", "part0.1", "part0.2", "part1.0"])
        XCTAssertEqual(plan.totalBytes, 35)
        XCTAssertEqual(try JSONDecoder().decode(FetchPlan.self, from: JSONEncoder().encode(plan)), plan)
    }
}
