import XCTest

/// Goes through the app like a user, with files from a server on this Mac, and takes pictures.
/// Each test starts the app anew: after one tap fails, XCTest refuses all that follow.
@MainActor
final class ScreensTests: XCTestCase {
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private var server: MediaServer!

    override func setUp() async throws {
        continueAfterFailure = false
        server = try MediaServer()
    }

    override func tearDown() async throws {
        if (testRun?.failureCount ?? 0) > 0 { shot("failed-" + name.filter { $0.isLetter || $0.isNumber }) }
    }

    private func shot(_ name: String) {
        Thread.sleep(forTimeInterval: 0.8)
        let picture = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: picture)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
        if let folder = ProcessInfo.processInfo.environment["SCREENSHOTS"] {
            try? picture.pngRepresentation.write(to: URL(fileURLWithPath: folder).appendingPathComponent(name + ".png"))
        }
    }

    private func launch(_ more: [String] = []) {
        // Without Photos, iOS has only one question to ask: about notifications.
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-addToPhotos", "NO", "-onlineCovers", "NO"] + more
        app.launch()
        see(app.textFields["link"], "Home", 60)
    }

    private func see(_ element: XCUIElement, _ what: String, _ seconds: Double = 30, line: UInt = #line) {
        if element.waitForExistence(timeout: seconds) { return }
        XCTFail("Not there: \(what). \(onScreen())", line: line)
    }

    /// For the report: whether the app still runs (4), and what it shows.
    private func onScreen() -> String {
        let state = app.state.rawValue
        guard app.state == .runningForeground else { return "App state \(state)" }
        let texts = app.staticTexts.allElementsBoundByIndex.prefix(40).map(\.label)
        return "App state \(state), alerts \(springboard.alerts.count), texts \(texts), buttons \(app.buttons.allElementsBoundByIndex.prefix(40).map(\.label))"
    }

    private func becomes(_ element: XCUIElement, _ label: String, line: UInt = #line) {
        let changed = expectation(for: NSPredicate(format: "label == %@", label), evaluatedWith: element)
        XCTAssertEqual(XCTWaiter().wait(for: [changed], timeout: 20), .completed, "Not \(label) but \(element.label)", line: line)
    }

    private func gone(_ element: XCUIElement, _ what: String, line: UInt = #line) {
        let left = expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: element)
        XCTAssertEqual(XCTWaiter().wait(for: [left], timeout: 20), .completed, "Still there: \(what)", line: line)
    }

    /// Downloads a file unless an earlier test did, and waits until it is in the list.
    private func download(_ link: String, title: String) {
        if app.staticTexts[title].firstMatch.exists { return }
        app.textFields["link"].tap()
        app.textFields["link"].typeText(link)
        app.buttons["download"].tap()
        if springboard.buttons["Allow"].waitForExistence(timeout: 6) { springboard.buttons["Allow"].tap() }
        see(app.staticTexts[title].firstMatch, title, 60)
    }

    private func addSong() throws {
        let file = TestMedia.folder().appendingPathComponent("a.m4a")
        try TestMedia.sound(file, seconds: 600)
        download(server.add("/Quiet%20chord.m4a", try Data(contentsOf: file), type: "audio/mp4"), title: "Quiet chord")
    }

    private func tab(_ name: String) { app.tabBars.buttons[name].tap() }

    func testDownloadsPlayerAndGallery() async throws {
        let movie = TestMedia.folder().appendingPathComponent("v.mp4")
        try await TestMedia.video(movie, seconds: 6)
        launch()
        shot("01-home-start")
        download(server.add("/Morning%20in%20the%20hills.mp4", try Data(contentsOf: movie), type: "video/mp4"), title: "Morning in the hills")
        download(server.add("/Sunrise.jpg", TestMedia.picture(), type: "image/jpeg"), title: "Sunrise")
        shot("02-home")
        tab("Downloads")
        see(app.staticTexts["Sunrise"].firstMatch, "the photo's card")
        shot("03-downloads")
        for _ in 1...3 {
            app.staticTexts["Morning in the hills"].firstMatch.tap()
            see(app.buttons["close"], "the player")
            shot("04-player")
            app.buttons["close"].tap()
            gone(app.buttons["close"], "the player")
        }
        tab("Gallery")
        see(app.buttons["Sunrise"].firstMatch, "the photo")
        shot("05-gallery")
        app.buttons["Sunrise"].firstMatch.tap()
        see(app.staticTexts["1 / 1"], "the photo viewer")
        shot("06-photo")
        app.buttons["Back"].firstMatch.tap()
        gone(app.staticTexts["1 / 1"], "the photo viewer")
    }

    func testMusicWithSpinningRecord() throws { try music(["-showsDisc", "YES"], "disc") }
    func testMusicWithCover() throws { try music(["-showsDisc", "NO"], "cover") }

    private func music(_ arguments: [String], _ look: String) throws {
        launch(arguments)
        try addSong()
        tab("Music")
        see(app.staticTexts["Quiet chord"].firstMatch, "the song")
        shot("07-music-\(look)")
        app.staticTexts["Quiet chord"].firstMatch.tap()
        see(app.buttons["playPause"], "Now Playing")
        shot("08-now-playing-\(look)")
        app.buttons["Equalizer"].firstMatch.tap()
        see(app.buttons["Reset"], "the equalizer")
        shot("09-equalizer-\(look)")
        app.buttons["Done"].firstMatch.tap()
        gone(app.buttons["Reset"], "the equalizer")
        app.buttons["playPause"].tap()
        becomes(app.buttons["playPause"], "Play")
        app.buttons["playPause"].tap()
        becomes(app.buttons["playPause"], "Pause")
        app.buttons["close"].tap()
        see(app.buttons["miniPlayer"], "the mini player")
        gone(app.buttons["close"], "Now Playing")
        app.buttons["Playlists"].firstMatch.tap()
        see(app.staticTexts["New playlist"], "the playlists")
        shot("10-playlists-\(look)")
    }

    func testSettingsAndDarkMode() throws {
        launch()
        try addSong()
        app.buttons["settings"].tap()
        see(app.staticTexts["Appearance"], "the settings")
        shot("11-settings")
        app.buttons["Dark"].tap()
        app.buttons["Done"].firstMatch.tap()
        gone(app.staticTexts["Appearance"], "the settings")
        shot("12-home-dark")
        tab("Music")
        see(app.staticTexts["Quiet chord"].firstMatch, "the song")
        app.staticTexts["Quiet chord"].firstMatch.tap()
        see(app.buttons["playPause"], "Now Playing")
        shot("13-now-playing-dark")
        app.buttons["close"].tap()
        gone(app.buttons["close"], "Now Playing")
        tab("Home")
        app.buttons["settings"].tap()
        app.buttons["System"].tap()
    }
}
