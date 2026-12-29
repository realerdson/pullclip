import PullClipCore
import SwiftUI

/// A short message at the bottom of the screen, with a button if there is something to do.
struct Toast: Identifiable, Equatable {
    enum Action: Equatable { case downloadAgain(String), openSettings }
    let id = UUID()
    let text: String
    var action: Action?
}

/// Puts the app together. One for the app's lifetime.
@MainActor
final class AppModel: ObservableObject {
    static let shared = AppModel()

    enum Tab: Hashable { case home, downloads, gallery, music }

    enum Screen: Identifiable, Equatable {
        /// `batch`: only the photos of that post; nil for all of them.
        case player(Int64), photos(Int64, batch: Int64?), nowPlaying
        var id: String { "\(self)" }
    }

    let settings = AppSettings()
    let store = DownloadStore()
    let engine: DownloadEngine
    let notifier = DownloadNotifier()
    let library: MusicLibrary
    let player: MusicPlayer
    let artwork: ArtworkStore

    @Published var tab = Tab.home
    @Published var link = ""
    @Published private(set) var isSubmitting = false
    @Published var toast: Toast?
    @Published var showSettings = false
    /// What is open over the tabs.
    @Published var screen: Screen?
    /// A document shown by iOS itself.
    @Published var preview: URL?

    private init() {
        engine = DownloadEngine(store: store)
        library = MusicLibrary()
        artwork = ArtworkStore(settings: settings)
        player = MusicPlayer(artwork: artwork)
        engine.onCompleted = { [unowned self] download in
            if download.kind == .audio { library.refresh() }
            if settings.addToPhotos { Task { _ = await PhotoSaver.save(download) } }
        }
        engine.onEnded = { [unowned self] in notifier.ended($0, in: store) }
        notifier.onRetry = { [unowned self] in $0.forEach(engine.retry) }
        notifier.onOpen = { [unowned self] in tab = .downloads }
        notifier.start()
    }

    /// Each time the app comes on screen.
    func becameActive() {
        engine.continueUnfinished()
        library.refresh()
        Task.detached(priority: .utility) {
            // Python and yt-dlp take a few seconds to start: done before the first link needs them.
            _ = await Extractor.shared.currentVersion()
            await Extractor.shared.updateIfDue()
        }
    }

    /// pullclip://download?url=…, from the share extension.
    func open(_ url: URL) {
        guard url.scheme == "pullclip" else { return }
        let shared = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "url" }?.value
        tab = .home
        screen = nil
        showSettings = false
        guard let link = LinkParser.extractUrl(shared) else { return tell(L("shared_text_no_link")) }
        self.link = link
    }

    /// Pictures open with the rest of their post, songs in the music player with the other
    /// downloaded songs, videos in the video player, and the rest as iOS shows them.
    func open(_ download: Download) {
        guard download.isReady, let path = download.filePath else { return }
        let url = AppFolders.url(path)
        guard FileManager.default.fileExists(atPath: url.path) else { return tell(L("download_missing")) }
        switch download.kind {
        case .image: screen = .photos(download.id, batch: download.batchId)
        case .video: screen = .player(download.id)
        case .audio where MusicPlayer.canPlay(url):
            var songs = library.downloaded
            let id = Track.id(filePath: path)
            if !songs.contains(where: { $0.id == id }) {
                songs.insert(Track(id: id, title: download.title, durationMs: download.durationMs ?? 0, dateAdded: download.createdAt), at: 0)
            }
            player.play(songs, startAt: songs.firstIndex { $0.id == id } ?? 0)
            screen = .nowPlaying
        case .audio: screen = .player(download.id)
        case .other: preview = url
        }
    }

    func delete(_ downloads: [Download]) {
        for download in downloads {
            if let path = download.filePath { player.forget(Track.id(filePath: path)) }
            engine.delete(download.id)
        }
        if downloads.contains(where: { $0.kind == .audio }) { library.refresh() }
    }

    func saveToPhotos(_ downloads: [Download]) {
        Task {
            var saved = true
            for download in downloads where PhotoSaver.canSave(download) {
                if await !PhotoSaver.save(download) { saved = false }
            }
            tell(L(saved ? /*L*/ "saved_to_photos" : /*L*/ "photos_failed"))
        }
    }

    func tell(_ text: String, action: Toast.Action? = nil) { toast = Toast(text: text, action: action) }

    func perform(_ action: Toast.Action) {
        switch action {
        case .downloadAgain(let link): submit(link, allowDuplicate: true)
        case .openSettings:
            screen = nil
            showSettings = true
        }
        toast = nil
    }

    func submit(_ input: String, allowDuplicate: Bool = false) {
        guard !isSubmitting, !input.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        notifier.askPermission()
        isSubmitting = true
        let background = BackgroundTime()
        Task {
            do {
                let result = try await StartDownload.run(input, options: settings.options, allowDuplicate: allowDuplicate, using: self)
                if link == input { link = "" }
                switch result {
                case .resumed: tell(L("resumed_download"))
                case .started(_, let count, let allImages):
                    tell(count > 1 && allImages ? Lp("photos_started", count) : Lp("downloads_started", count))
                }
            } catch DownloadError.alreadyDownloaded {
                if link == input { link = "" }
                tell(L("error_already_downloaded"), action: .downloadAgain(input))
            } catch DownloadError.extractFailed(.other, _) {
                // Often a site changed and a newer yt-dlp fixes it: offer the way there.
                tell(L("extract_other"), action: .openSettings)
            } catch {
                tell(error.userMessage)
            }
            isSubmitting = false
            background.end()
        }
    }
}

extension AppModel: DownloadStarting {
    func resolve(_ url: String, options: DownloadOptions) async throws -> [ResolvedMedia] { try await LinkResolver.resolve(url, options: options) }
    func findExisting(_ urls: [String], audioOnly: Bool) async -> Download? { store.findExisting(urls, audioOnly: audioOnly) }
    func enqueue(_ files: [ResolvedMedia]) async -> [Int64] { engine.enqueue(files) }
    func resume(_ id: Int64) async { engine.resume(id) }
    func availableBytes() async -> Int64 { AppFolders.availableBytes() }
}
