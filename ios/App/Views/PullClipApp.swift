import QuickLook
import SwiftUI

@main
struct PullClipApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RootView()
                .withModel()
                .onOpenURL { AppModel.shared.open($0) }
                .onChange(of: phase) { if $0 == .active { AppModel.shared.becameActive() } }
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        for bar in [UINavigationBar.appearance()] {
            bar.largeTitleTextAttributes = [.font: DMSans.font(32, 700)]
            bar.titleTextAttributes = [.font: DMSans.font(17, 600)]
        }
        // Downloads that ended while the app was closed are waiting to be handed over.
        _ = AppModel.shared
        return true
    }

    func application(_ application: UIApplication, handleEventsForBackgroundURLSession id: String, completionHandler: @escaping () -> Void) {
        AppModel.shared.engine.backgroundEventsDone = completionHandler
        AppModel.shared.engine.continueUnfinished()
    }
}

private struct WithModel: ViewModifier {
    @ObservedObject private var settings = AppModel.shared.settings

    func body(content: Content) -> some View {
        let model = AppModel.shared
        content
            .environmentObject(model).environmentObject(settings).environmentObject(model.store)
            .environmentObject(model.library).environmentObject(model.player).environmentObject(model.artwork)
            .tint(.brandPurple)
            .preferredColorScheme(settings.theme.colorScheme)
    }
}

extension View {
    /// What every screen, and everything shown over one, needs around it.
    func withModel() -> some View { modifier(WithModel()) }
}

struct RootView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        TabView(selection: $model.tab) {
            HomeView().tabItem { Label(L("home"), systemImage: "house.fill") }.tag(AppModel.Tab.home)
            DownloadsView().tabItem { Label(L("downloads"), systemImage: "arrow.down.circle.fill") }.tag(AppModel.Tab.downloads)
            GalleryView().tabItem { Label(L("gallery"), systemImage: "photo.on.rectangle.angled") }.tag(AppModel.Tab.gallery)
            MusicView().tabItem { Label(L("music"), systemImage: "music.note.list") }.tag(AppModel.Tab.music)
        }
        .showsToasts()
        .fullScreenCover(item: $model.screen) { screen in
            Group {
                switch screen {
                case .player(let id): PlayerView(id: id)
                case .photos(let id, let batch): PhotoViewer(first: id, batch: batch)
                case .nowPlaying: NowPlayingView()
                }
            }
            .showsToasts()
            .withModel()
        }
        .sheet(isPresented: $model.showSettings) { SettingsView().withModel() }
        .quickLookPreview($model.preview)
    }
}
