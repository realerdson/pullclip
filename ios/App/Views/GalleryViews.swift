import ImageIO
import PullClipCore
import SwiftUI

struct GalleryView: View {
    @EnvironmentObject private var store: DownloadStore
    @EnvironmentObject private var model: AppModel

    var body: some View {
        NavigationStack {
            let photos = store.downloads.photos()
            ScrollView {
                if photos.isEmpty {
                    EmptyState(icon: "photo.on.rectangle.angled", title: L("gallery_empty_title"), message: L("gallery_empty_body"))
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 6)], spacing: 6) {
                    ForEach(photos) { photo in
                        Button { model.screen = .photos(photo.id, batch: nil) } label: {
                            MediaThumbnail(download: photo, points: 200).aspectRatio(1, contentMode: .fit)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(photo.title)
                    }
                }
                .padding(.horizontal, 12)
            }
            .pageBackground()
            .navigationTitle(L("gallery"))
            .withMiniPlayer()
        }
    }
}

/// Photos over the whole screen: swipe between them, pinch or double tap to zoom.
struct PhotoViewer: View {
    let batch: Int64?
    @EnvironmentObject private var store: DownloadStore
    @Environment(\.dismiss) private var dismiss
    @State private var shown: Int64
    @State private var showsBars = true

    init(first: Int64, batch: Int64?) {
        self.batch = batch
        _shown = State(initialValue: first)
    }

    private var photos: [Download] { store.downloads.photos().filter { batch == nil || $0.batchId == batch } }

    var body: some View {
        let photos = self.photos
        let index = photos.firstIndex { $0.id == shown } ?? 0
        ZStack {
            Color.black.ignoresSafeArea()
            TabView(selection: $shown) {
                ForEach(photos) { photo in
                    Photo(path: photo.filePath ?? "", title: photo.title) { withAnimation { showsBars.toggle() } }.tag(photo.id)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .ignoresSafeArea()
        }
        .overlay(alignment: .top) {
            if showsBars, photos.indices.contains(index) {
                HStack {
                    Button { dismiss() } label: { Image(systemName: "xmark").frame(width: 44, height: 44) }.accessibilityLabel(L("back"))
                    Spacer()
                    Text(verbatim: "\(index + 1) / \(photos.count)").text(.label).monospacedDigit()
                    Spacer()
                    DownloadMenu(files: [photos[index]], color: .white) {
                        // The one after it, or before it when it was the last.
                        let rest = photos.filter { $0.id != photos[index].id }
                        if rest.isEmpty { dismiss() } else { shown = rest[min(index, rest.count - 1)].id }
                    }
                    .frame(width: 44)
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 8)
                .background(LinearGradient(colors: [.black.opacity(0.6), .clear], startPoint: .top, endPoint: .bottom).ignoresSafeArea())
            }
        }
        .statusBarHidden(!showsBars)
        .environment(\.colorScheme, .dark)
    }
}

private struct Photo: View {
    let path: String
    let title: String
    let onTap: () -> Void
    @State private var image: UIImage?

    var body: some View {
        ZStack {
            if let image { ZoomableImage(image: image, onTap: onTap) } else { ProgressView().tint(.white) }
        }
        .accessibilityElement()
        .accessibilityLabel(title)
        .accessibilityAddTraits(.isImage)
        .task { image = await Self.load(path) }
    }

    /// Large enough to zoom into, without holding a 100-megapixel picture in memory.
    private nonisolated static func load(_ path: String) async -> UIImage? {
        let options = [
            kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 4096, kCGImageSourceShouldCacheImmediately: true,
        ] as CFDictionary
        guard let source = CGImageSourceCreateWithURL(AppFolders.url(path) as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options) else { return nil }
        return UIImage(cgImage: image)
    }
}

private struct ZoomableImage: UIViewRepresentable {
    let image: UIImage
    let onTap: () -> Void

    func makeUIView(context: Context) -> ZoomView { ZoomView(image: image, onTap: onTap) }
    func updateUIView(_ view: ZoomView, context: Context) {}

    final class ZoomView: UIScrollView, UIScrollViewDelegate {
        private let picture: UIImageView
        private let onTap: () -> Void
        private var laidOut = CGSize.zero

        init(image: UIImage, onTap: @escaping () -> Void) {
            picture = UIImageView(image: image)
            self.onTap = onTap
            super.init(frame: .zero)
            delegate = self
            maximumZoomScale = 5
            showsHorizontalScrollIndicator = false
            showsVerticalScrollIndicator = false
            contentInsetAdjustmentBehavior = .never
            picture.contentMode = .scaleAspectFit
            addSubview(picture)
            let twice = UITapGestureRecognizer(target: self, action: #selector(tappedTwice))
            twice.numberOfTapsRequired = 2
            let once = UITapGestureRecognizer(target: self, action: #selector(tapped))
            once.require(toFail: twice)
            addGestureRecognizer(twice)
            addGestureRecognizer(once)
        }

        required init?(coder: NSCoder) { nil }

        override func layoutSubviews() {
            super.layoutSubviews()
            guard bounds.size != laidOut, let size = picture.image?.size, size.width > 0, size.height > 0 else { return }
            laidOut = bounds.size
            zoomScale = 1
            let scale = min(bounds.width / size.width, bounds.height / size.height)
            picture.frame = CGRect(origin: .zero, size: CGSize(width: size.width * scale, height: size.height * scale))
            contentSize = picture.frame.size
            center()
        }

        private func center() {
            contentInset = UIEdgeInsets(
                top: max((bounds.height - contentSize.height) / 2, 0), left: max((bounds.width - contentSize.width) / 2, 0), bottom: 0, right: 0
            )
        }

        func viewForZooming(in scrollView: UIScrollView) -> UIView? { picture }
        func scrollViewDidZoom(_ scrollView: UIScrollView) { center() }
        @objc private func tapped() { onTap() }

        @objc private func tappedTwice(_ tap: UITapGestureRecognizer) {
            if zoomScale > 1 { return setZoomScale(1, animated: true) }
            let point = tap.location(in: picture)
            let size = CGSize(width: bounds.width / 2.5, height: bounds.height / 2.5)
            zoom(to: CGRect(x: point.x - size.width / 2, y: point.y - size.height / 2, width: size.width, height: size.height), animated: true)
        }
    }
}
