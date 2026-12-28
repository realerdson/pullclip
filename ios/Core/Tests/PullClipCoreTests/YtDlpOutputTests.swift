import XCTest
@testable import PullClipCore

func assertFails(_ expected: ExtractFailure, line: UInt = #line, _ body: () throws -> Any) {
    XCTAssertThrowsError(try body(), line: line) { error in
        guard case DownloadError.extractFailed(let reason, _) = error else { return XCTFail("\(error)", line: line) }
        XCTAssertEqual(reason, expected, line: line)
    }
}

final class YtDlpOutputTests: XCTestCase {
    private let tiktok = "https://vt.tiktok.com/ZSabc/"
    private let now: Int64 = 1_700_000_000_000
    private let mp3 = DownloadOptions(audioOnly: true, mp3: true)
    private let audio = DownloadOptions(audioOnly: true)

    private func parse(_ output: String, _ link: String? = nil, _ options: DownloadOptions = DownloadOptions()) throws -> [ResolvedMedia] {
        try YtDlpOutput.parse(output, link: link ?? tiktok, now: now, options: options)
    }

    func testReadsOneVideoWithItsHeadersAndCookies() throws {
        let files = try parse(#"""
        {"id": "7717669538396917014", "title": "Space   facts\nyou didn't know", "ext": "mp4",
         "url": "https://v16m.tiktokcdn.com/abc/video.mp4?sig=1", "protocol": "https",
         "vcodec": "h264", "acodec": "aac", "filesize": 9542144,
         "http_headers": {"User-Agent": "Mozilla/5.0", "Accept-Encoding": "gzip", "Referer": "https://www.tiktok.com/"},
         "cookies": "tt_chain_token=xyz; Domain=.tiktok.com; Path=/; Expires=1798293246; Secure; msToken=m1; Domain=.tiktok.com"}
        """#)
        XCTAssertEqual(files.count, 1)
        let file = files[0]
        XCTAssertEqual(file.url, "https://v16m.tiktokcdn.com/abc/video.mp4?sig=1")
        XCTAssertEqual(file.title, "Space facts you didn't know")
        XCTAssertEqual(file.fileName, "Space facts you didn't know.mp4")
        XCTAssertEqual(file.mimeType, "video/mp4")
        XCTAssertEqual(file.kind, .video)
        XCTAssertEqual(file.sizeBytes, 9_542_144)
        XCTAssertEqual(file.originUrl, tiktok)
        XCTAssertNil(file.postTitle)
        XCTAssertEqual(file.parts.count, 1)
        XCTAssertEqual(file.parts[0].headers, [
            "User-Agent": "Mozilla/5.0", "Referer": "https://www.tiktok.com/", "Cookie": "tt_chain_token=xyz; msToken=m1",
        ])
    }

    func testReadsEveryVideoOfACarouselAndLeavesStreamsToYtDlp() throws {
        let link = "https://www.instagram.com/p/Dg2jHqmhfto/"
        let files = try parse(#"""
        {"_type": "playlist", "id": "Dg2jHqmhfto", "title": "Trip", "entries": [
           {"id": "1", "ext": "mp4", "url": "https://cdn.example/1.mp4", "protocol": "https", "playlist_index": 1},
           {"id": "2", "ext": "mp4", "url": "https://cdn.example/2.m3u8", "protocol": "m3u8_native", "playlist_index": 2},
           null,
           {"id": "3", "ext": "mp4", "url": "https://cdn.example/3.mp4", "protocol": "https", "title": "Trip", "playlist_index": 3}]}
        """#, link)
        XCTAssertEqual(files.map(\.url), ["https://cdn.example/1.mp4", link, "https://cdn.example/3.mp4"])
        XCTAssertEqual(files.map(\.extractorItem), [nil, 2, nil])
        // The stream is left to yt-dlp.
        XCTAssertEqual(files.map(\.parts.count), [1, 0, 1])
        XCTAssertEqual(files.map(\.originIndex), [0, 1, 2])
        XCTAssertEqual(files.map(\.title), ["Trip 1", "Trip 2", "Trip 3"])
        XCTAssertEqual(files[0].sizeBytes, -1)
    }

    func testHighQualityYouTubeIsJoinedOnThePhone() throws {
        let link = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
        let options = DownloadOptions(highQuality: true)
        let file = try parse(#"""
        {"id": "aqz-KE-bpKQ", "title": "Big Buck Bunny", "ext": "mp4", "vcodec": "avc1.64002A", "acodec": "mp4a.40.2",
         "requested_formats": [
           {"url": "https://rr1.googlevideo.com/v", "vcodec": "avc1.64002A", "acodec": "none", "filesize": 282214208,
            "http_headers": {"User-Agent": "UA"}, "downloader_options": {"http_chunk_size": 10485760}},
           {"url": "https://rr1.googlevideo.com/a", "vcodec": "none", "acodec": "mp4a.40.2", "filesize": 10266459}],
         "http_headers": {"User-Agent": "Mozilla/5.0"}}
        """#, link, options)[0]
        XCTAssertEqual(file.extractorItem, 1)
        XCTAssertEqual(file.url, link)
        XCTAssertEqual(file.kind, .video)
        XCTAssertEqual(file.fileName, "Big Buck Bunny.mp4")
        XCTAssertEqual(file.sizeBytes, 282_214_208 + 10_266_459)
        XCTAssertEqual(file.options, options)
        XCTAssertEqual(file.parts, [
            MediaPart(url: "https://rr1.googlevideo.com/v", headers: ["User-Agent": "UA"], size: 282_214_208, chunkSize: 10_485_760),
            MediaPart(url: "https://rr1.googlevideo.com/a", size: 10_266_459),
        ])
    }

    func testAPartOfUnknownSizeMeansUnknownSize() throws {
        let output = #"{"id": "v", "requested_formats": [{"url": "https://x/v", "acodec": "none", "filesize": 100}, {"url": "https://x/a", "acodec": "mp4a"}]}"#
        XCTAssertEqual(try parse(output)[0].sizeBytes, -1)
        // In pieces, but of unknown size: it can't be cut up, so yt-dlp downloads it.
        let chunked = #"{"id": "v", "requested_formats": [{"url": "https://x/v", "downloader_options": {"http_chunk_size": 10}}]}"#
        XCTAssertTrue(try parse(chunked)[0].parts.isEmpty)
    }

    private let m4a = #"{"id": "y", "title": "Song", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2", "url": "https://rr1.googlevideo.com/a", "protocol": "https", "filesize": 3000000}"#
    private let video = #"{"id": "7", "title": "Dance", "ext": "mp4", "vcodec": "h264", "acodec": "aac", "url": "https://v16.tiktokcdn.com/v.mp4", "protocol": "https", "filesize": 9000000}"#

    func testAudioOnlyFetchesAPlainSoundFileItself() throws {
        let file = try parse(m4a, "https://youtu.be/y", audio)[0]
        XCTAssertNil(file.extractorItem)
        XCTAssertEqual(file.url, "https://rr1.googlevideo.com/a")
        XCTAssertEqual(file.kind, .audio)
        XCTAssertEqual(file.fileName, "Song.m4a")
        XCTAssertEqual(file.sizeBytes, 3_000_000)
    }

    func testMp3IsConvertedUnlessTheSiteHasOne() throws {
        let converted = try parse(m4a, "https://youtu.be/y", mp3)[0]
        XCTAssertEqual(converted.extractorItem, 1)
        XCTAssertEqual(converted.fileName, "Song.mp3")
        XCTAssertEqual(converted.mimeType, "audio/mpeg")
        let ready = try parse(#"{"id": "7", "title": "Sound", "ext": "mp3", "vcodec": "none", "acodec": "mp3", "url": "https://sf16.tiktokcdn.com/m.mp3"}"#, nil, mp3)[0]
        XCTAssertNil(ready.extractorItem)
        XCTAssertEqual(ready.url, "https://sf16.tiktokcdn.com/m.mp3")
        XCTAssertEqual(try parse(video, nil, mp3)[0].fileName, "Dance.mp3")
    }

    func testAudioOnlyTakesTheSoundOutOfAVideo() throws {
        let file = try parse(video, nil, audio)[0]
        XCTAssertEqual(file.extractorItem, 1)
        XCTAssertEqual(file.url, tiktok)
        XCTAssertEqual(file.kind, .audio)
        XCTAssertEqual(file.fileName, "Dance.m4a")
        XCTAssertEqual(file.sizeBytes, -1)
        XCTAssertEqual(file.parts, [MediaPart(url: "https://v16.tiktokcdn.com/v.mp4", size: 9_000_000)])
    }

    func testAudioOnlySkipsPhotosAndSilentVideos() throws {
        let link = "https://www.instagram.com/p/x/"
        let files = try parse(#"""
        {"title": "Post", "entries": [
          {"id": "1", "formats": [], "thumbnails": [{"url": "https://cdn.example/1.jpg"}], "playlist_index": 1},
          {"id": "2", "ext": "mp4", "vcodec": "h264", "acodec": "none", "url": "https://cdn.example/2.mp4", "playlist_index": 2},
          {"id": "3", "ext": "mp4", "vcodec": "h264", "acodec": "aac", "url": "https://cdn.example/3.mp4", "playlist_index": 3}]}
        """#, link, audio)
        XCTAssertEqual(files.map(\.extractorItem), [3])
        XCTAssertEqual(files.map(\.originIndex), [0])
        assertFails(.noFile) { try parse(#"{"id": "s", "ext": "mp4", "vcodec": "h264", "acodec": "none", "url": "https://cdn.example/s.mp4"}"#, link, audio) }
    }

    func testNamesAnUntitledVideoAfterTheSite() throws {
        XCTAssertEqual(try parse(#"{"id": "42", "title": "", "ext": "mp4", "url": "https://cdn.example/v.mp4"}"#)[0].title, "TikTok 42")
    }

    func testAnInstagramPhotoIsItsLargestImage() throws {
        let file = try parse(#"""
        {"id": "Cx1", "title": "Post by someone", "formats": [], "http_headers": {"Referer": "https://www.instagram.com/"},
         "thumbnails": [
           {"url": "https://scontent.cdninstagram.com/small_n.jpg?stp=s320", "width": 320, "height": 400},
           {"url": "https://scontent.cdninstagram.com/big_n.jpg?stp=s1080", "width": 1080, "height": 1350},
           {"url": "https://scontent.cdninstagram.com/mid_n.jpg?stp=s640", "width": 640, "height": 800}]}
        """#, "https://www.instagram.com/p/Cx1/")[0]
        XCTAssertEqual(file.url, "https://scontent.cdninstagram.com/big_n.jpg?stp=s1080")
        XCTAssertEqual(file.kind, .image)
        XCTAssertEqual(file.fileName, "Post by someone.jpg")
        XCTAssertEqual(file.parts[0].headers["Referer"], "https://www.instagram.com/")
    }

    func testAnInstagramCarouselMixesVideosAndPhotos() throws {
        let files = try parse(#"""
        {"title": "Post by someone", "entries": [
          {"id": "1", "ext": "mp4", "url": "https://cdn.example/1.mp4", "protocol": "https"},
          {"id": "2", "formats": [], "thumbnails": [{"url": "https://cdn.example/2.webp?x=1"}]},
          {"id": "3", "formats": [], "thumbnails": []}]}
        """#, "https://www.instagram.com/p/Cx2/")
        XCTAssertEqual(files.map(\.kind), [.video, .image])
        XCTAssertEqual(files[1].mimeType, "image/webp")
        XCTAssertEqual(files.map(\.title), ["Post by someone 1", "Post by someone 2"])
        XCTAssertEqual(files.map(\.postTitle), ["Post by someone", "Post by someone"])
    }

    func testAVideoWithNoFormatsIsNotSavedAsItsThumbnail() {
        assertFails(.noFile) { try parse(#"{"id": "y", "formats": [], "thumbnails": [{"url": "https://i.ytimg.com/x.jpg"}]}"#, "https://www.youtube.com/watch?v=y") }
    }

    func testAStreamOnlyInstagramVideoIsAVideoNotAPhoto() throws {
        let file = try parse(#"{"id": "r", "formats": [{"url": "https://cdn.example/r.mpd"}], "url": "https://cdn.example/r.mpd", "protocol": "http_dash_segments", "thumbnails": [{"url": "https://cdn.example/r.jpg"}]}"#, "https://www.instagram.com/reel/r/")[0]
        XCTAssertEqual(file.kind, .video)
        XCTAssertEqual(file.extractorItem, 1)
    }

    func testATikTokPhotoFromThePluginIsAnImage() throws {
        let file = try parse(#"{"title": "Trip", "entries": [{"id": "7_1", "ext": "jpg", "vcodec": "none", "acodec": "none", "url": "https://p16.tiktokcdn.com/a1.jpeg?x=1", "protocol": "https"}]}"#)[0]
        XCTAssertEqual(file.kind, .image)
        XCTAssertEqual(file.mimeType, "image/jpeg")
    }

    func testImageExtensionComesFromTheLink() {
        XCTAssertEqual(YtDlpOutput.imageExtension("https://x/a/photo_n.jpg?stp=dst-jpg"), "jpg")
        XCTAssertEqual(YtDlpOutput.imageExtension("https://x/a/photo.webp"), "webp")
        XCTAssertEqual(YtDlpOutput.imageExtension("https://x/a/photo.jpeg#f"), "jpg")
        XCTAssertEqual(YtDlpOutput.imageExtension("https://x/a/photo"), "jpg")
    }

    func testLiveStreamsAndGarbageAreErrors() {
        assertFails(.noFile) { try parse(#"{"id": "live", "url": "https://cdn.example/l.m3u8", "protocol": "m3u8_native", "is_live": true}"#) }
        assertFails(.other) { try parse("[download] 10%") }
    }

    func testClassifiesYtDlpErrors() {
        func c(_ message: String) -> ExtractFailure? { YtDlpOutput.classify(message) }
        XCTAssertEqual(c("ERROR: [Instagram] abc: Requested content is not available, rate-limit reached or login required. Use --cookies"), .loginRequired)
        XCTAssertEqual(c("ERROR: [youtube] x: Private video. Sign in if you've been granted access"), .privatePost)
        XCTAssertEqual(c("ERROR: [youtube] x: Sign in to confirm your age. This video may be inappropriate for some users."), .ageRestricted)
        XCTAssertEqual(c("ERROR: [youtube] x: The uploader has not made this video available in your country"), .region)
        XCTAssertEqual(c("ERROR: Unsupported URL: https://example.com/"), .unsupported)
        XCTAssertEqual(c("ERROR: [Instagram] abc: There is no video in this post"), .noFile)
        XCTAssertEqual(c("ERROR: [TikTok] 123: Video unavailable"), .unavailable)
        XCTAssertEqual(c("ERROR: [TikTok] 123: HTTP Error 429: Too Many Requests"), .rateLimited)
        XCTAssertEqual(c("ERROR: [TikTok] 123: something new and strange"), .other)
        XCTAssertNil(c("ERROR: [TikTok] 123: Unable to download webpage: [Errno 8] nodename nor servname provided, or not known"))
    }

    func testCookiesArePassedRaw() {
        XCTAssertEqual(YtDlpOutput.cookieHeader("a=1; Domain=.x.com; Path=/; HttpOnly; b=2; SameSite=Lax; Max-Age=60"), "a=1; b=2")
        XCTAssertEqual(YtDlpOutput.cookieHeader("Secure; Path=/"), "")
        XCTAssertEqual(
            YtDlpOutput.cookieHeader(#"ttwid=1|abc; Domain=.tiktok.com; tt_chain_token="Ab/c+d=="; Domain=.tiktok.com; Secure"#),
            "ttwid=1|abc; tt_chain_token=Ab/c+d=="
        )
        XCTAssertEqual(YtDlpOutput.unquote(#""a\073b\"c\\d""#), #"a;b"c\d"#)
        XCTAssertEqual(YtDlpOutput.unquote("plain"), "plain")
    }
}
