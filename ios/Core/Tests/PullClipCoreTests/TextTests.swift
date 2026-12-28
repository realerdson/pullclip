import XCTest
@testable import PullClipCore

final class TextTests: XCTestCase {
    func testExtractsALinkFromASentence() {
        XCTAssertEqual(LinkParser.extractUrl("Watch this: https://cdn.example.com/clip.mp4."), "https://cdn.example.com/clip.mp4")
        for text in ["just some words", "ftp://example.com/file", "https://"] { XCTAssertNil(LinkParser.extractUrl(text)) }
        XCTAssertNil(LinkParser.extractUrl(nil))
        XCTAssertFalse(LinkParser.isValidUrl("example.com"))
        XCTAssertEqual(LinkParser.host("https://www.example.com/x"), "example.com")
    }

    func testRecognisesSites() {
        let known: [(String, Platform)] = [
            ("https://vt.tiktok.com/ZStRs3gMf/", .tiktok), ("https://www.instagram.com/reel/Dg2/?h=x", .instagram),
            ("https://youtu.be/abc", .youtube), ("https://m.youtube.com/watch?v=abc", .youtube), ("https://fb.watch/abc/", .facebook),
            ("https://twitter.com/someone/status/1", .x), ("HTTPS://X.COM/someone/status/1", .x),
        ]
        for (link, site) in known { XCTAssertEqual(Platform.of(link), site, link) }
        for link in ["https://nottiktok.com/a.mp4", "https://tiktok.com.example.org/a.mp4", "https://box.com/a.mp4",
                     "https://scontent.cdninstagram.com/v/clip.mp4", "not a url"] { XCTAssertNil(Platform.of(link), link) }
    }

    func testHeaders() {
        XCTAssertEqual(MediaHeaders.resolveMime("video/mp4; charset=binary", fileName: "x.bin"), "video/mp4")
        XCTAssertEqual(MediaHeaders.resolveMime("application/octet-stream", fileName: "song.MP3"), "audio/mpeg")
        XCTAssertEqual(MediaHeaders.resolveMime(nil, fileName: "noext"), "application/octet-stream")
        XCTAssertTrue(MediaHeaders.isWebPage(MediaHeaders.resolveMime("text/html; charset=utf-8", fileName: "")))
        XCTAssertEqual(MediaHeaders.totalSize(contentRange: "bytes 0-0/12345", contentLength: "1"), 12345)
        XCTAssertEqual(MediaHeaders.totalSize(contentRange: nil, contentLength: "500"), 500)
        XCTAssertEqual(MediaHeaders.totalSize(contentRange: "bytes 0-0/*", contentLength: nil), -1)
        XCTAssertEqual(MediaHeaders.fileName(disposition: "attachment; filename*=UTF-8''a%20b.mp4"), "a b.mp4")
        XCTAssertEqual(MediaHeaders.fileName(disposition: "attachment; filename=\"clip.mp4\""), "clip.mp4")
        XCTAssertEqual(MediaHeaders.fileName(url: "https://x.io/media/video?sig=1"), "video")
        XCTAssertNil(MediaHeaders.fileName(url: "https://x.io/"))
        XCTAssertEqual(MediaHeaders.buildFileName("my/clip", mime: "video/mp4", now: 1), "my_clip.mp4")
        XCTAssertEqual(MediaHeaders.buildFileName("song.mp3", mime: "audio/mpeg", now: 1), "song.mp3")
        XCTAssertEqual(MediaHeaders.buildFileName(nil, mime: "video/mp4", now: 7), "pullclip_7.mp4")
        XCTAssertEqual(MediaHeaders.title(fileName: "my_clip-1.mp4"), "my clip 1")
    }

    func testVersions() {
        for (a, b) in [("1.0.1", "1.0.0"), ("v1.1.0", "1.0.9"), ("1.10", "1.9"), ("2", "1.9.9"), ("1.2.0", "1.2.0-beta"), ("2026.12.12", "2026.9.30")] {
            XCTAssertTrue(AppVersions.isNewer(a, than: b), a)
            XCTAssertFalse(AppVersions.isNewer(b, than: a), b)
        }
        for text in ["1.0.0", "v1.0", "nightly", ""] { XCTAssertFalse(AppVersions.isNewer(text, than: "1.0.0"), text) }
    }

    func testSizesDurationsAndPlurals() {
        let en = Locale(identifier: "en_US")
        XCTAssertEqual(formatBytes(-1, locale: en), "—")
        XCTAssertEqual(formatBytes(900, locale: en), "900 B")
        XCTAssertEqual(formatBytes(1_468_006, locale: en), "1.4 MB")
        XCTAssertEqual(formatDuration(ms: 187_000), "3:07")
        XCTAssertEqual(formatDuration(ms: 3_723_000), "1:02:03")
        XCTAssertTrue(isSingular(1, language: "en") && isSingular(0, language: "fr") && isSingular(0, language: "pt-BR"))
        XCTAssertFalse(isSingular(0, language: "en") || isSingular(2, language: "fr"))
    }
}
