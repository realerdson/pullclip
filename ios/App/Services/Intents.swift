import AppIntents
import PullClipCore
import UIKit

/// "Download copied link", for the Shortcuts app, the Action button, Back Tap and Siri: what the
/// Quick Settings tile is on Android. iOS lets only an app on screen read the clipboard, so it
/// opens PullClip.
struct DownloadCopiedLinkIntent: AppIntent {
    static let title = LocalizedStringResource("intent_title")
    static let description = IntentDescription(LocalizedStringResource("intent_body"))
    static let openAppWhenRun = true

    @MainActor
    func perform() async throws -> some IntentResult {
        let model = AppModel.shared
        model.tab = .home
        // The app must be fully on screen first.
        for _ in 0..<30 where UIApplication.shared.applicationState != .active { try? await Task.sleep(nanoseconds: 100_000_000) }
        let pasteboard = UIPasteboard.general
        if let link = LinkParser.extractUrl(pasteboard.url?.absoluteString ?? pasteboard.string) {
            model.tell(L("tile_starting", LinkParser.host(link)))
            model.submit(link)
        } else {
            model.tell(L("tile_no_link"))
        }
        return .result()
    }
}

struct PullClipShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: DownloadCopiedLinkIntent(), phrases: ["Download copied link with \(.applicationName)"],
            shortTitle: LocalizedStringResource("intent_title"), systemImageName: "arrow.down.circle"
        )
    }
}
