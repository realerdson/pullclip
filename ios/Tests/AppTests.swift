import AVFoundation
import PullClipCore
import XCTest
@testable import PullClip

/// Downloads from a server on this Mac, through the app as it is, and plays the result.
@MainActor
final class AppTests: XCTestCase {
    private let model = AppModel.shared
    private var server: MediaServer!

    override func setUp() async throws {
        server = try MediaServer()
        model.settings.addToPhotos = false
        model.settings.onlineCovers = false
        model.settings.options = DownloadOptions(highQuality: true)
        model.delete(model.store.downloads)
        model.player.stop()
    }

    private func wait(_ what: String, seconds: Double = 40, until done: () -> Bool) async throws {
        let end = Date().addingTimeInterval(seconds)
        while !done() {
            if Date() > end { return XCTFail("Waited too long: \(what). \(model.store.downloads) \(server.log)") }
            try await Task.sleep(nanoseconds: 100_000_000)
        }
    }

    private func enqueue(_ url: String, parts: [MediaPart]? = nil, name: String = "clip.bin", item: Int? = nil, kind: MediaKind = .other) -> Int64 {
        let size = (parts ?? []).reduce(0) { $0 + $1.size }
        return model.engine.enqueue([ResolvedMedia(
            url: url, fileName: name, title: "clip", mimeType: "application/octet-stream", kind: kind, sizeBytes: parts == nil ? -1 : size,
            parts: parts ?? [MediaPart(url: url, size: -1)], options: DownloadOptions(highQuality: true), extractorItem: item
        )])[0]
    }

    func testDownloadsALink() async throws {
        let body = Data((0..<300_000).map { UInt8(truncatingIfNeeded: $0 &* 31) })
        let link = server.add("/files/My%20notes.pdf", body, type: "application/pdf")
        model.submit(link)
        try await wait("finished") { model.store.downloads.first?.isReady == true }
        let download = try XCTUnwrap(model.store.downloads.first)
        XCTAssertEqual(download.filePath, "Files/My notes.pdf")
        XCTAssertEqual(try Data(contentsOf: AppFolders.url(download.filePath!)), body)
        XCTAssertEqual(download.totalBytes, 300_000)

        // The same link again is noticed.
        try await wait("ready for another") { !model.isSubmitting }
        model.submit(link)
        try await wait("noticed") { !model.isSubmitting }
        XCTAssertEqual(model.toast?.action, .downloadAgain(link))
        XCTAssertEqual(model.store.downloads.count, 1)

        model.delete([download])
        XCTAssertFalse(FileManager.default.fileExists(atPath: AppFolders.url(download.filePath!).path))
    }

    func testPiecesArePutTogether() async throws {
        let body = Data((0..<2_500_000).map { UInt8(truncatingIfNeeded: $0 / 7) })
        let link = server.add("/big.bin", body, type: "application/octet-stream")
        let id = enqueue(link, parts: [MediaPart(url: link, size: Int64(body.count), chunkSize: 1_000_000)])
        try await wait("finished") { model.store[id]?.isReady == true }
        XCTAssertEqual(try Data(contentsOf: AppFolders.url(model.store[id]!.filePath!)), body)
        XCTAssertEqual(server.log.filter { $0.hasPrefix("GET") && $0.contains("bytes=") }.count, 3)
        XCTAssertFalse(FileManager.default.fileExists(atPath: AppFolders.work.appendingPathComponent("\(id)").path))
    }

    func testPictureAndSoundAreJoined() async throws {
        let folder = TestMedia.folder()
        let picture = folder.appendingPathComponent("v.mp4"), sound = folder.appendingPathComponent("a.m4a")
        try await TestMedia.video(picture)
        try TestMedia.sound(sound)
        let parts = try [("/v", picture, "video/mp4"), ("/a", sound, "audio/mp4")].map { path, file, type -> MediaPart in
            let data = try Data(contentsOf: file)
            return MediaPart(url: server.add(path, data, type: type), size: Int64(data.count), chunkSize: 20_000)
        }
        let id = enqueue(parts[0].url, parts: parts, name: "joined.mp4", item: 1, kind: .video)
        try await wait("finished") { model.store[id]?.isReady == true }
        let path = try XCTUnwrap(model.store[id]?.filePath)
        XCTAssertEqual(path, "Videos/joined.mp4")
        let tracks = try await AVURLAsset(url: AppFolders.url(path)).load(.tracks)
        XCTAssertEqual(tracks.count, 2)
        XCTAssertEqual(Double(model.store[id]?.durationMs ?? 0), 3000, accuracy: 200)
    }

    func testTriesAgainAndReportsWhatFails() async throws {
        let link = server.add("/busy.bin", Data(count: 5000), type: "application/octet-stream")
        server.fail("/busy.bin", status: 503, times: 1)
        let busy = enqueue(link)
        try await wait("tried again") { model.store[busy]?.isReady == true }
        let gone = enqueue(server.add("/x", Data(), type: "a/b").replacingOccurrences(of: "/x", with: "/gone"))
        try await wait("failed") { model.store[gone]?.status == .failed }
        XCTAssertEqual(model.store[gone]?.note, .http(404))
    }

    func testPauseAndResume() async throws {
        let body = Data((0..<1_500_000).map { UInt8(truncatingIfNeeded: $0) })
        let link = server.add("/pause.bin", body, type: "application/octet-stream")
        let id = enqueue(link, parts: [MediaPart(url: link, size: Int64(body.count), chunkSize: 100_000)])
        model.engine.pause(id)
        XCTAssertEqual(model.store[id]?.status, .paused)
        try await Task.sleep(nanoseconds: 1_500_000_000)
        XCTAssertEqual(model.store[id]?.status, .paused)
        model.engine.resume(id)
        try await wait("finished") { model.store[id]?.isReady == true }
        XCTAssertEqual(try Data(contentsOf: AppFolders.url(model.store[id]!.filePath!)), body)
    }

    func testPlaysMusic() async throws {
        let folder = TestMedia.folder()
        var tracks: [Track] = []
        for number in 1...2 {
            let file = folder.appendingPathComponent("song\(number).m4a")
            try TestMedia.sound(file, seconds: 10)
            let path = try AppFolders.publish(file, name: "Test song \(number).m4a", kind: .audio)
            tracks.append(Track(id: Track.id(filePath: path), title: "Test song \(number)"))
        }
        defer { tracks.forEach { try? FileManager.default.removeItem(at: AppFolders.url($0.filePath!)) } }
        model.library.refresh()
        try await wait("in the library") { model.library.downloaded.count >= 2 }

        let player = model.player
        player.play(tracks)
        XCTAssertTrue(player.isPlaying)
        XCTAssertEqual(player.duration, 10, accuracy: 0.2)
        try await wait("moving", seconds: 10) { player.position > 0.5 }
        player.togglePlayPause()
        let paused = player.position
        XCTAssertGreaterThan(paused, 0.4)
        try await Task.sleep(nanoseconds: 500_000_000)
        XCTAssertEqual(player.position, paused, accuracy: 0.1)
        // Paused at its very end, the next song waits for Play.
        player.seek(to: player.duration)
        try await Task.sleep(nanoseconds: 500_000_000)
        XCTAssertFalse(player.isPlaying)
        XCTAssertEqual(player.current, tracks[0])
        player.togglePlayPause()
        XCTAssertEqual(player.current, tracks[1])
        XCTAssertTrue(player.isPlaying)
        player.previous()
        player.togglePlayPause()
        player.seek(to: 8)
        XCTAssertEqual(player.position, 8, accuracy: 0.05)
        player.togglePlayPause()
        // It goes on to the next song by itself, and stops after it.
        try await wait("next song", seconds: 20) { player.current == tracks[1] }
        try await wait("the end", seconds: 40) { !player.isPlaying }
        XCTAssertEqual(player.current, tracks[1])
    }

    func testEveryTextIsThere() {
        XCTAssertEqual(L("from_host", "TikTok"), "from TikTok")
        XCTAssertEqual(L("percent", 42), "42%")
        XCTAssertEqual(Lp("music_song_count", 1), "1 song")
        XCTAssertEqual(Lp("post_failed", 2, 5), "2 of 5 didn't download")
        XCTAssertNotNil(UIFont(name: "DMSans-9ptRegular", size: 12))
        XCTAssertNotEqual(DMSans.font(20, 700).fontDescriptor, DMSans.font(20, 400).fontDescriptor)
    }
}
