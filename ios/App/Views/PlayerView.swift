import AVKit
import PullClipCore
import SwiftUI

/// A downloaded video, with iOS's own controls: speed, picture in picture, AirPlay, full screen.
struct PlayerView: View {
    let id: Int64
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var store: DownloadStore
    @Environment(\.dismiss) private var dismiss
    @State private var player: AVPlayer?
    @State private var aspect: CGFloat = 16 / 9
    @State private var unsupported = false
    @AppStorage("repeatVideo") private var repeats = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    ZStack {
                        Color.black
                        if unsupported {
                            Text(L("player_unsupported")).text(.label, weight: 400).foregroundStyle(.white).multilineTextAlignment(.center).padding(24)
                        } else if let player {
                            VideoFrame(player: player)
                        } else {
                            ProgressView().tint(.white)
                        }
                    }
                    .aspectRatio(aspect, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    if let download = store[id] { details(download) }
                }
                .padding(16)
                .frame(maxWidth: 800)
                .frame(maxWidth: .infinity)
            }
            .pageBackground()
            .navigationTitle(L("player_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Image(systemName: "chevron.down") }.accessibilityLabel(L("back")).accessibilityIdentifier("close")
                }
                ToolbarItem(placement: .primaryAction) {
                    if let download = store[id] { DownloadMenu(files: [download]) { dismiss() } }
                }
            }
        }
        .task { await load() }
        .onDisappear { player?.pause() }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { note in
            guard repeats, let player, note.object as? AVPlayerItem === player.currentItem else { return }
            player.seek(to: .zero)
            player.play()
        }
    }

    private func details(_ download: Download) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(download.title).text(.section).foregroundStyle(Color.ink)
            HStack(spacing: 8) {
                FileTypeBadge(type: download.fileType, audio: download.kind == .audio)
                Text(verbatim: "\(download.sourceName) · \(formatBytes(download.totalBytes))").text(.small).foregroundStyle(Color.muted)
            }
            Toggle(isOn: $repeats) { Label(L("player_repeat"), systemImage: "repeat").text(.label).foregroundStyle(Color.ink) }
                .card()
        }
    }

    private func load() async {
        guard player == nil, let path = store[id]?.filePath else { return }
        let asset = AVURLAsset(url: AppFolders.url(path))
        guard (try? await asset.load(.isPlayable)) == true else { return unsupported = true }
        if let track = try? await asset.loadTracks(withMediaType: .video).first,
           let (size, transform) = try? await track.load(.naturalSize, .preferredTransform) {
            let turned = CGRect(origin: .zero, size: size).applying(transform)
            // Very tall videos would push everything else off the screen.
            if turned.height > 0 { aspect = min(max(abs(turned.width / turned.height), 0.8), 2.4) }
        }
        model.player.pause()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
        self.player = player
        player.play()
    }
}

private struct VideoFrame: UIViewControllerRepresentable {
    let player: AVPlayer

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let controller = AVPlayerViewController()
        controller.player = player
        controller.allowsPictureInPicturePlayback = true
        controller.canStartPictureInPictureAutomaticallyFromInline = true
        return controller
    }

    func updateUIViewController(_ controller: AVPlayerViewController, context: Context) {}
}
