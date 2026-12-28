import XCTest

/// Goes through the app like a user, with files from a server on this Mac, and takes pictures.
final class ScreensTests: XCTestCase {
    private let app = XCUIApplication()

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

    /// Answers iOS's questions about notifications and photos.
    private func allow() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for name in ["Allow", "Allow Full Access", "OK"] where springboard.buttons[name].waitForExistence(timeout: 2) { springboard.buttons[name].tap() }
    }

    private func download(_ link: String) {
        let field = app.textFields["link"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        field.typeText(link)
        app.buttons["download"].tap()
        allow()
    }

    @MainActor
    func testScreens() async throws {
        continueAfterFailure = true
        let server = try MediaServer()
        let folder = TestMedia.folder()
        let movie = folder.appendingPathComponent("v.mp4"), song = folder.appendingPathComponent("a.m4a")
        try await TestMedia.video(movie, seconds: 6)
        try TestMedia.sound(song, seconds: 40)
        let links = [
            server.add("/Morning%20in%20the%20hills.mp4", try Data(contentsOf: movie), type: "video/mp4"),
            server.add("/Quiet%20chord.m4a", try Data(contentsOf: song), type: "audio/mp4"),
            server.add("/Sunrise.jpg", TestMedia.picture(), type: "image/jpeg"),
        ]

        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
        XCTAssertTrue(app.textFields["link"].waitForExistence(timeout: 30))
        shot("01-home-empty")
        for link in links { download(link) }
        download("http://127.0.0.1:9/nothing.mp4")
        shot("02-home")

        app.tabBars.buttons["Downloads"].tap()
        XCTAssertTrue(app.staticTexts["Sunrise"].waitForExistence(timeout: 20))
        shot("03-downloads")
        app.staticTexts["Morning in the hills"].tap()
        XCTAssertTrue(app.buttons["close"].waitForExistence(timeout: 10))
        shot("04-player")
        app.buttons["close"].tap()

        app.tabBars.buttons["Gallery"].tap()
        shot("05-gallery")
        app.buttons["Sunrise"].firstMatch.tap()
        shot("06-photo")
        app.buttons["Back"].firstMatch.tap()

        app.tabBars.buttons["Music"].tap()
        XCTAssertTrue(app.staticTexts["Quiet chord"].waitForExistence(timeout: 20))
        shot("07-music")
        app.staticTexts["Quiet chord"].firstMatch.tap()
        XCTAssertTrue(app.buttons["playPause"].waitForExistence(timeout: 10))
        shot("08-now-playing")
        app.buttons["Equalizer"].tap()
        shot("09-equalizer")
        app.buttons["Done"].tap()
        app.buttons["close"].tap()
        XCTAssertTrue(app.buttons["miniPlayer"].waitForExistence(timeout: 10))
        app.buttons["Playlists"].tap()
        shot("10-playlists-mini-player")

        app.tabBars.buttons["Home"].tap()
        app.buttons["settings"].tap()
        XCTAssertTrue(app.staticTexts["Appearance"].waitForExistence(timeout: 10))
        shot("11-settings")
        app.buttons["Dark"].tap()
        app.buttons["Done"].tap()
        shot("12-home-dark")
        app.buttons["miniPlayer"].tap()
        shot("13-now-playing-dark")
        app.buttons["close"].tap()
        app.buttons["settings"].tap()
        app.buttons["System"].tap()
    }
}
