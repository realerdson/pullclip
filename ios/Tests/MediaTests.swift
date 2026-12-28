import AVFoundation
import PullClipCore
import XCTest
@testable import PullClip

/// The parts that only exist on an iPhone: embedded Python, JavaScriptCore, AVFoundation, LAME.
final class MediaTests: XCTestCase {
    func testPythonAndYtDlpStart() async throws {
        let version = try await Extractor.shared.start()
        XCTAssertTrue(version.hasPrefix("20"), version)
    }

    func testJavaScript() {
        var error: NSString?
        XCTAssertEqual(PCRunJavaScript("console.log([1, 2].map(x => x * 2).join('-'))", &error), "2-4\n")
        XCTAssertNil(error)
        _ = PCRunJavaScript("nope()", &error)
        XCTAssertTrue(error?.contains("nope") == true, "\(error ?? "no error")")
    }

    func testUnknownSiteIsReported() async throws {
        let server = try MediaServer()
        let page = server.add("/page.html", Data("<html><title>Nothing</title></html>".utf8), type: "text/html")
        do {
            _ = try await LinkResolver.resolve(page, options: DownloadOptions())
            XCTFail("A page without media gave files")
        } catch DownloadError.notMedia(let type) { XCTAssertEqual(type, "text/html") }
    }

    func testJoinsPictureAndSound() async throws {
        let folder = TestMedia.folder()
        let picture = folder.appendingPathComponent("a.mp4"), sound = folder.appendingPathComponent("b.m4a")
        try await TestMedia.video(picture)
        try TestMedia.sound(sound)
        let joined = try await MediaFinisher.finish([picture, sound], options: DownloadOptions(highQuality: true), in: folder)
        XCTAssertEqual(joined.pathExtension, "mp4")
        let asset = AVURLAsset(url: joined)
        let videos = try await asset.loadTracks(withMediaType: .video), sounds = try await asset.loadTracks(withMediaType: .audio)
        XCTAssertEqual([videos.count, sounds.count], [1, 1])

        let extracted = try await MediaFinisher.finish([joined], options: DownloadOptions(audioOnly: true), in: folder)
        XCTAssertEqual(extracted.pathExtension, "m4a")
        XCTAssertNoThrow(try AVAudioFile(forReading: extracted))
        let length = await MediaFinisher.durationMs(extracted) ?? 0
        XCTAssertEqual(Double(length), 3000, accuracy: 200)
    }

    func testConvertsToMP3() async throws {
        let folder = TestMedia.folder()
        let sound = folder.appendingPathComponent("a.m4a")
        try TestMedia.sound(sound)
        let mp3 = try await MediaFinisher.finish([sound], options: DownloadOptions(audioOnly: true, mp3: true), in: folder)
        XCTAssertEqual(mp3.pathExtension, "mp3")
        let file = try AVAudioFile(forReading: mp3)
        XCTAssertEqual(file.fileFormat.settings[AVFormatIDKey] as? UInt32, kAudioFormatMPEGLayer3)
        XCTAssertEqual(Double(file.length) / file.fileFormat.sampleRate, 3, accuracy: 0.2)
        // 192 kbit/s.
        XCTAssertEqual(Double(AppFolders.size(mp3)), 72000, accuracy: 6000)
    }

    /// Real sites block data centres now and then, so this reports and never fails.
    func testLiveSites() async throws {
        let links = [
            ("youtube", "https://www.youtube.com/watch?v=jNQXAC9IVRw", DownloadOptions(highQuality: true)),
            ("youtube audio", "https://www.youtube.com/watch?v=jNQXAC9IVRw", DownloadOptions(audioOnly: true)),
            ("vimeo", "https://vimeo.com/76979871", DownloadOptions(highQuality: true)),
            ("archive", "https://archive.org/details/Popeye_forPresident", DownloadOptions(highQuality: true)),
        ]
        for (name, link, options) in links {
            do {
                let files = try await LinkResolver.resolve(link, options: options)
                print("LIVE \(name): ok, \(files.map { "\($0.fileName) \($0.parts.count) parts \($0.sizeBytes) bytes" })")
            } catch { print("LIVE \(name): \(error)") }
        }
    }
}
