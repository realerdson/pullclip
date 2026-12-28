import PullClipCore
import QuickLookThumbnailing
import SwiftUI

/// Primary call to action, filled with the brand gradient.
struct GradientButton: View {
    let title: String
    let icon: String
    var loading = false
    let action: () -> Void
    @Environment(\.isEnabled) private var enabled

    var body: some View {
        Button(action: action) {
            ZStack {
                if loading {
                    ProgressView().tint(.white)
                } else {
                    Label(title, systemImage: icon).text(.label).lineLimit(1).minimumScaleFactor(0.8)
                }
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(LinearGradient.brand.opacity(enabled || loading ? 1 : 0.45), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }
}

/// Small outlined button at the end of a line.
struct OutlineButton: View {
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title).text(.small, weight: 600).foregroundStyle(Color.brandPurple)
                .padding(.horizontal, 14).frame(minHeight: 32)
                .overlay(Capsule().strokeBorder(Color.outline))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

struct EmptyState: View {
    let icon: String
    var title: String?
    let message: String

    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: icon).font(.system(size: 26, weight: .medium)).foregroundStyle(Color.brandPurple)
                .frame(width: 64, height: 64)
                .background(Color.tint, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .padding(.bottom, 8)
                .accessibilityHidden(true)
            if let title { Text(title).text(.rowTitle).foregroundStyle(Color.ink) }
            Text(message).text(.label, weight: 400).foregroundStyle(Color.muted)
        }
        .multilineTextAlignment(.center)
        .padding(.vertical, 32).padding(.horizontal, 24)
        .frame(maxWidth: .infinity)
    }
}

/// A file's type ("MP4", "M4A"…), tinted by its kind.
struct FileTypeBadge: View {
    let type: String
    var audio = false

    var body: some View {
        let color = audio ? Color.brandPink : Color.brandPurple
        Text(type).text(.tiny).foregroundStyle(color).lineLimit(1)
            .padding(.horizontal, 6).padding(.vertical, 2)
            .background(color.opacity(0.12), in: RoundedRectangle(cornerRadius: 5))
    }
}

/// Small previews of pictures and videos.
@MainActor
enum Thumbnails {
    private static let cache = NSCache<NSString, UIImage>()

    static func image(_ path: String, points: CGFloat) async -> UIImage? {
        let key = "\(path)|\(Int(points))" as NSString
        if let image = cache.object(forKey: key) { return image }
        let request = QLThumbnailGenerator.Request(
            fileAt: AppFolders.url(path), size: CGSize(width: points, height: points), scale: UIScreen.main.scale, representationTypes: .thumbnail
        )
        guard let image = try? await QLThumbnailGenerator.shared.generateBestRepresentation(for: request).uiImage else { return nil }
        cache.setObject(image, forKey: key)
        return image
    }
}

/// Fills its frame with a file's preview, or a typed placeholder.
struct MediaThumbnail: View {
    let download: Download
    var points: CGFloat = 160
    var showsDuration = true
    @State private var image: UIImage?

    var body: some View {
        Color.clear
            .overlay {
                if let image {
                    Image(uiImage: image).resizable().scaledToFill()
                } else {
                    ZStack {
                        download.kind == .audio ? LinearGradient.audio : LinearGradient.brand
                        Image(systemName: icon).font(.system(size: 24)).foregroundStyle(.white)
                    }
                }
            }
            .overlay(alignment: .bottomTrailing) {
                if showsDuration, let ms = download.durationMs { Self.tag(formatDuration(ms: ms)) }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .accessibilityHidden(true)
            .task(id: download.filePath) {
                guard download.isReady, download.kind == .video || download.kind == .image, let path = download.filePath else { return image = nil }
                image = await Thumbnails.image(path, points: points)
            }
    }

    static func tag(_ text: String) -> some View {
        Text(text).font(.system(size: 10, weight: .medium)).monospacedDigit().foregroundStyle(.white)
            .padding(.horizontal, 5).padding(.vertical, 1)
            .background(.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 5))
            .padding(4)
    }

    private var icon: String {
        switch download.kind {
        case .audio: return "waveform"
        case .video: return "film"
        case .image: return "photo"
        case .other: return "doc"
        }
    }
}

/// How-to and FAQ: titles with a text under each.
struct InfoSheet: View {
    let title: String
    let entries: [(title: String, body: String)]
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    ForEach(entries, id: \.title) { entry in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(entry.title).text(.rowTitle).foregroundStyle(Color.ink)
                            Text(entry.body).text(.label, weight: 400).foregroundStyle(Color.muted)
                        }
                    }
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .pageBackground()
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("done")) { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Shows `AppModel.toast` over the bottom of a screen, for a few seconds.
private struct ToastOverlay: ViewModifier {
    @EnvironmentObject private var model: AppModel

    func body(content: Content) -> some View {
        content.overlay(alignment: .bottom) {
            if let toast = model.toast {
                HStack(spacing: 12) {
                    Text(toast.text).text(.label, weight: 500).frame(maxWidth: .infinity, alignment: .leading)
                    if let action = toast.action {
                        Button(label(action)) { model.perform(action) }.text(.label).foregroundStyle(Color(uiColor: UIColor(rgb: 0xD8B4FE)))
                    }
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 16).padding(.vertical, 14)
                .background(Color(uiColor: UIColor(rgb: 0x2E1A47)), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .shadow(color: .black.opacity(0.25), radius: 10, y: 4)
                .padding(.horizontal, 16).padding(.bottom, 130)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .onTapGesture { model.toast = nil }
                .task(id: toast.id) {
                    UIAccessibility.post(notification: .announcement, argument: toast.text)
                    try? await Task.sleep(nanoseconds: toast.action == nil ? 4_000_000_000 : 9_000_000_000)
                    if !Task.isCancelled, model.toast == toast { model.toast = nil }
                }
            }
        }
        .animation(.easeOut(duration: 0.2), value: model.toast)
    }

    private func label(_ action: Toast.Action) -> String {
        switch action {
        case .downloadAgain: return L("download_again")
        case .openSettings: return L("open_settings")
        }
    }
}

extension View {
    func showsToasts() -> some View { modifier(ToastOverlay()) }
}
