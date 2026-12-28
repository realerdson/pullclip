import PullClipCore
import SwiftUI

struct NowPlayingView: View {
    private enum Sheet: String, Identifiable { case queue, playlist, equalizer; var id: String { rawValue } }

    @EnvironmentObject private var player: MusicPlayer
    @EnvironmentObject private var library: MusicLibrary
    @EnvironmentObject private var artwork: ArtworkStore
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme
    /// The spinning record, or the plain cover.
    @AppStorage("showsDisc") private var showsDisc = true
    @State private var sheet: Sheet?
    @State private var backdrop: UIImage?

    private var onArt: Color { scheme == .dark ? .white : .ink }

    var body: some View {
        VStack(spacing: 0) {
            top
            Spacer(minLength: 8)
            Group {
                if showsDisc { VinylDisc(track: player.current, spinning: player.isPlaying) }
                else { TrackArtwork(track: player.current, radius: 28).aspectRatio(1, contentMode: .fit) }
            }
            .frame(maxWidth: 380)
            .padding(8)
            .transition(.scale(scale: 0.92).combined(with: .opacity))
            Spacer(minLength: 8)
            titles
            SeekBar(color: onArt).padding(.top, 12)
            controls.padding(.vertical, 8)
            actions.padding(.bottom, 12)
        }
        .padding(.horizontal, 24)
        .frame(maxWidth: 600)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .foregroundStyle(onArt)
        .background { background }
        .task(id: player.current?.id) {
            guard let track = player.current else { return }
            backdrop = await artwork.cover(track)
        }
        // Everything was cleared: nothing to show.
        .onChange(of: player.current == nil) { if $0 { dismiss() } }
        .gesture(DragGesture(minimumDistance: 40).onEnded { if $0.translation.height > 120, abs($0.translation.width) < 80 { dismiss() } })
        .sheet(item: $sheet) { sheet in
            Group {
                switch sheet {
                case .queue: QueueView()
                case .playlist: if let track = player.current { PlaylistPicker(track: track) }
                case .equalizer: EqualizerView()
                }
            }
            .withModel()
        }
    }

    /// The cover, blurred, under a dark night or a light wash.
    private var background: some View {
        ZStack {
            Color.page
            if let backdrop {
                GeometryReader { box in
                    Image(uiImage: backdrop).resizable().scaledToFill()
                        .frame(width: box.size.width, height: box.size.height).blur(radius: 60, opaque: true).opacity(scheme == .dark ? 0.55 : 0.45)
                }
            }
            LinearGradient(
                colors: scheme == .dark ? [.black.opacity(0.25), .black.opacity(0.8)] : [Color.page.opacity(0.35), Color.page.opacity(0.85)],
                startPoint: .top, endPoint: .bottom
            )
        }
        .clipped()
        .ignoresSafeArea()
        .accessibilityHidden(true)
    }

    private var top: some View {
        HStack {
            Button { dismiss() } label: { Image(systemName: "chevron.down").font(.system(size: 20, weight: .semibold)).frame(width: 44, height: 44) }
                .accessibilityLabel(L("back")).accessibilityIdentifier("close")
            VStack(spacing: 2) {
                Text(L("music_now_playing").uppercased()).text(.small, weight: 600).opacity(0.7)
                if player.queue.tracks.count > 1 {
                    Text(L("music_queue_position", player.queue.index + 1, player.queue.tracks.count)).text(.tiny).opacity(0.55)
                }
            }
            .frame(maxWidth: .infinity)
            Button { withAnimation(.easeOut(duration: 0.25)) { showsDisc.toggle() } } label: {
                Image(systemName: showsDisc ? "photo" : "opticaldisc").font(.system(size: 19)).frame(width: 44, height: 44)
            }
            .accessibilityLabel(showsDisc ? L("music_show_cover") : L("music_show_disc"))
        }
        .padding(.top, 4)
    }

    private var titles: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(player.current?.title ?? "").text(.title).lineLimit(2).minimumScaleFactor(0.8)
                Text(player.current?.artist ?? L("music_unknown_artist")).text(.body, weight: 500).opacity(0.7).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if let track = player.current {
                let favourite = library.isFavourite(track)
                Button { library.toggleFavourite(track) } label: {
                    Image(systemName: favourite ? "heart.fill" : "heart").font(.system(size: 24)).foregroundStyle(favourite ? Color.brandPink : onArt).frame(width: 44, height: 44)
                }
                .accessibilityLabel(favourite ? L("music_unfavourite") : L("music_favourite_add"))
            }
        }
    }

    private var controls: some View {
        HStack {
            toggle("shuffle", L("music_shuffle"), on: player.queue.shuffle, action: player.toggleShuffle)
            Spacer()
            Button(action: player.previous) { Image(systemName: "backward.end.fill").font(.system(size: 28)).frame(width: 56, height: 56) }
                .accessibilityLabel(L("music_previous"))
            Spacer()
            Button(action: player.togglePlayPause) {
                Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 32))
                    .foregroundStyle(scheme == .dark ? Color(uiColor: UIColor(rgb: 0x12071F)) : .white)
                    .frame(width: 76, height: 76).background(onArt, in: Circle())
            }
            .accessibilityLabel(player.isPlaying ? L("pause") : L("music_play"))
            .accessibilityIdentifier("playPause")
            Spacer()
            Button(action: player.next) { Image(systemName: "forward.end.fill").font(.system(size: 28)).frame(width: 56, height: 56) }
                .accessibilityLabel(L("music_next"))
            Spacer()
            toggle(player.queue.repeatMode == .one ? "repeat.1" : "repeat", repeatLabel, on: player.queue.repeatMode != .off, action: player.cycleRepeat)
        }
        .buttonStyle(.plain)
    }

    private var repeatLabel: String {
        switch player.queue.repeatMode {
        case .off: return L("music_repeat_off")
        case .all: return L("music_repeat_all")
        case .one: return L("music_repeat_one")
        }
    }

    private func toggle(_ icon: String, _ label: String, on: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 20, weight: .medium)).foregroundStyle(on ? Color.brandPink : onArt.opacity(0.75))
                .frame(width: 44, height: 44)
                .overlay(alignment: .bottom) { if on { Circle().fill(Color.brandPink).frame(width: 4, height: 4) } }
        }
        .accessibilityLabel(label)
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private var actions: some View {
        HStack(alignment: .top) {
            action("slider.vertical.3", L("equalizer")) { sheet = .equalizer }
            action("list.bullet", L("music_queue")) { sheet = .queue }
            action("text.badge.plus", L("music_add_to_playlist")) { sheet = .playlist }
            action("stop.fill", L("player_stop")) { player.stop() }
        }
        .buttonStyle(.plain)
    }

    private func action(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 19)).frame(height: 24)
                Text(label).text(.tiny, weight: 500).multilineTextAlignment(.center).lineLimit(2)
            }
            .opacity(0.8).padding(.vertical, 6).frame(maxWidth: .infinity).contentShape(Rectangle())
        }
    }
}

private struct SeekBar: View {
    let color: Color
    @EnvironmentObject private var player: MusicPlayer
    @State private var dragged: Double?

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.5)) { _ in
            let length = max(player.duration, 0.1)
            let shown = min(max(dragged ?? player.position, 0), length)
            VStack(spacing: 0) {
                Slider(value: Binding(get: { shown }, set: { dragged = $0 }), in: 0...length) { editing in
                    if editing { dragged = shown } else {
                        if let dragged { player.seek(to: dragged) }
                        dragged = nil
                    }
                }
                .tint(color)
                .accessibilityLabel(L("music_now_playing"))
                .accessibilityValue(time(shown))
                HStack {
                    Text(time(shown))
                    Spacer()
                    Text(time(player.duration))
                }
                .text(.small, weight: 500).monospacedDigit().opacity(0.7)
            }
        }
    }

    private func time(_ seconds: Double) -> String { formatDuration(ms: Int64(seconds * 1000)) }
}

/// A record with the cover as its label, turning while the song plays.
struct VinylDisc: View {
    let track: Track?
    let spinning: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// Turned so far, and since when it has been turning.
    @State private var angle = 0.0
    @State private var since = Date()

    var body: some View {
        let turning = spinning && !reduceMotion
        // Only the angle changes from frame to frame; the record itself is drawn once.
        let face = DiscFace(track: track)
        TimelineView(.animation(minimumInterval: 1 / 30, paused: !turning)) { time in
            face.rotationEffect(.degrees(turning ? turned(to: time.date) : angle))
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityHidden(true)
        .onChange(of: turning) { turns in
            if turns { since = Date() } else { angle = turned(to: Date()) }
        }
    }

    /// One turn in ten seconds.
    private func turned(to date: Date) -> Double { (angle + max(date.timeIntervalSince(since), 0) * 36).truncatingRemainder(dividingBy: 360) }
}

private struct DiscFace: View {
    let track: Track?

    var body: some View {
        GeometryReader { box in
            let size = min(box.size.width, box.size.height)
            ZStack {
                Circle().fill(Color(uiColor: UIColor(rgb: 0x16101D)))
                ForEach(0..<7, id: \.self) { ring in
                    Circle().strokeBorder(.white.opacity(0.06), lineWidth: max(size / 400, 0.5)).padding(size * (0.03 + 0.032 * Double(ring)))
                }
                // Light on the grooves; it turns with the record, so the turning shows.
                Circle().fill(AngularGradient(
                    colors: [.white.opacity(0.14), .clear, .clear, .white.opacity(0.14), .clear, .clear, .white.opacity(0.14)], center: .center
                ))
                TrackArtwork(track: track, radius: size / 2).padding(size * 0.25)
                Circle().fill(Color.page).frame(width: size * 0.045, height: size * 0.045)
            }
            .frame(width: size, height: size)
            .position(x: box.size.width / 2, y: box.size.height / 2)
        }
    }
}

private struct QueueView: View {
    @EnvironmentObject private var player: MusicPlayer
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(Array(player.queue.tracks.enumerated()), id: \.offset) { index, track in
                    let playing = index == player.queue.index
                    Button { player.skip(to: index) } label: {
                        HStack(spacing: 12) {
                            TrackArtwork(track: track, radius: 10).frame(width: 44, height: 44)
                                .overlay {
                                    if playing {
                                        ZStack {
                                            RoundedRectangle(cornerRadius: 10).fill(.black.opacity(0.45))
                                            Image(systemName: "waveform").foregroundStyle(.white)
                                        }
                                    }
                                }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(track.title).text(.body, weight: playing ? 600 : 400).foregroundStyle(Color.ink).lineLimit(1)
                                Text(subtitle(track)).text(.small).foregroundStyle(Color.muted).lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(playing ? Color.tint : Color.page)
                    .swipeActions {
                        if !playing {
                            Button(role: .destructive) { player.remove(at: index) } label: { Label(L("music_remove_from_queue"), systemImage: "trash") }
                        }
                    }
                    .accessibilityAddTraits(playing ? .isSelected : [])
                }
                .onMove { from, to in
                    if let from = from.first { player.moveInQueue(from: from, to: to > from ? to - 1 : to) }
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .pageBackground()
            .navigationTitle(L("music_queue"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("done")) { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }
}

/// The bar above the tabs while music is queued. Tapping it opens Now Playing.
private struct MiniPlayer: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var player: MusicPlayer

    var body: some View {
        if let track = player.current {
            VStack(spacing: 6) {
                HStack(spacing: 4) {
                    Button { model.screen = .nowPlaying } label: {
                        HStack(spacing: 12) {
                            VinylDisc(track: track, spinning: player.isPlaying).frame(width: 44, height: 44)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(track.title).text(.label).foregroundStyle(Color.ink).lineLimit(1)
                                Text(track.artist ?? L("music_unknown_artist")).text(.small).foregroundStyle(Color.muted).lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("miniPlayer")
                    Button(action: player.togglePlayPause) {
                        Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 21)).frame(width: 44, height: 44)
                    }
                    .accessibilityLabel(player.isPlaying ? L("pause") : L("music_play"))
                    Button(action: player.next) { Image(systemName: "forward.end.fill").font(.system(size: 17)).frame(width: 40, height: 44) }
                        .accessibilityLabel(L("music_next"))
                }
                .foregroundStyle(Color.ink)
                .buttonStyle(.plain)
                TimelineView(.periodic(from: .now, by: 0.5)) { _ in
                    GeometryReader { box in
                        Capsule().fill(Color.brandPurple).frame(width: box.size.width * min(player.position / max(player.duration, 0.1), 1))
                    }
                    .frame(height: 2)
                }
            }
            .padding(.horizontal, 12).padding(.top, 8).padding(.bottom, 4)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Color.hairline))
            .shadow(color: .black.opacity(0.12), radius: 8, y: 2)
            .padding(.horizontal, 10).padding(.bottom, 6)
        }
    }
}

extension View {
    func withMiniPlayer() -> some View { safeAreaInset(edge: .bottom, spacing: 0) { MiniPlayer() } }
}
