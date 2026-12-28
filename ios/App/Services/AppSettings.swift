import PullClipCore
import SwiftUI

enum ThemeMode: String, CaseIterable {
    case system, light, dark
    var colorScheme: ColorScheme? { self == .system ? nil : self == .light ? .light : .dark }
}

/// The user's choices, kept between app starts.
@MainActor
final class AppSettings: ObservableObject {
    private let defaults = UserDefaults.standard

    @Published var options: DownloadOptions {
        didSet {
            defaults.set(options.audioOnly, forKey: "audioOnly")
            defaults.set(options.highQuality, forKey: "highQuality")
            defaults.set(options.mp3, forKey: "mp3")
        }
    }
    @Published var theme: ThemeMode { didSet { defaults.set(theme.rawValue, forKey: "theme") } }
    @Published var addToPhotos: Bool { didSet { defaults.set(addToPhotos, forKey: "addToPhotos") } }
    @Published var onlineCovers: Bool { didSet { defaults.set(onlineCovers, forKey: "onlineCovers") } }

    init() {
        defaults.register(defaults: ["highQuality": true, "addToPhotos": true, "onlineCovers": true])
        options = DownloadOptions(
            audioOnly: defaults.bool(forKey: "audioOnly"), highQuality: defaults.bool(forKey: "highQuality"), mp3: defaults.bool(forKey: "mp3")
        )
        theme = ThemeMode(rawValue: defaults.string(forKey: "theme") ?? "") ?? .system
        addToPhotos = defaults.bool(forKey: "addToPhotos")
        onlineCovers = defaults.bool(forKey: "onlineCovers")
    }
}
