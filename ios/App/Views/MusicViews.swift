import PullClipCore
import SwiftUI

/// A song's cover, or a note on the brand gradient. Fills its frame.
struct TrackArtwork: View {
    let track: Track?
    var radius: CGFloat = 12
    @EnvironmentObject private var artwork: ArtworkStore
    @State private var image: UIImage?

    var body: some View {
        Color.clear
            .overlay {
                if let image {
                    Image(uiImage: image).resizable().scaledToFill()
                } else {
                    GeometryReader { box in
                        ZStack {
                            LinearGradient.audio
                            Image(systemName: "music.note").font(.system(size: box.size.width * 0.38)).foregroundStyle(.white.opacity(0.9))
                        }
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
            .accessibilityHidden(true)
            .task(id: track?.id) {
                image = nil
                guard let track else { return }
                let cover = await artwork.cover(track)
                if !Task.isCancelled { image = cover }
            }
    }
}

/// A page of songs that belong together.
enum MusicCollection: Hashable {
    case favourites, playlist(UUID), album(String), artist(String)
}

struct MusicView: View {
    private enum Page: CaseIterable { case songs, downloaded, favourites, playlists, albums, artists }

    @EnvironmentObject private var library: MusicLibrary
    @State private var page = Page.songs
    @State private var searching = false
    @State private var query = ""
    @State private var showsEqualizer = false
    @State private var path: [MusicCollection] = []
    @FocusState private var typing: Bool

    var body: some View {
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                header
                if !library.hasFullAccess && !searching { AccessBanner() }
                if searching, !query.trimmingCharacters(in: .whitespaces).isEmpty {
                    let found = MusicGrouping.search(library.all, query)
                    SongList(songs: found, showsHeader: false, emptyIcon: "magnifyingglass", emptyText: L("music_no_results"))
                } else {
                    pages
                    if library.tracks == nil { ProgressView().frame(maxHeight: .infinity) } else { content }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .pageBackground()
            .withMiniPlayer()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: MusicCollection.self) { CollectionPage(collection: $0) }
        }
        .sheet(isPresented: $showsEqualizer) { EqualizerView().withModel() }
    }

    private var header: some View {
        HStack(spacing: 4) {
            if searching {
                HStack {
                    Image(systemName: "magnifyingglass").foregroundStyle(Color.muted)
                    TextField(L("music_search_hint"), text: $query).text(.body).focused($typing).autocorrectionDisabled().submitLabel(.search)
                }
                .padding(.horizontal, 14).frame(minHeight: 46)
                .background(Color.field, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                icon("xmark", L("music_close_search")) { searching = false; query = "" }
            } else {
                Text(L("music")).text(.headline).foregroundStyle(Color.ink).accessibilityAddTraits(.isHeader)
                Spacer()
                icon("magnifyingglass", L("music_search")) { searching = true; typing = true }
                icon("slider.vertical.3", L("equalizer")) { showsEqualizer = true }
            }
        }
        .padding(.leading, 20).padding(.trailing, 10).padding(.top, 8)
    }

    private func icon(_ name: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: name).font(.system(size: 18, weight: .medium)).foregroundStyle(Color.ink).frame(width: 44, height: 44) }
            .accessibilityLabel(label)
    }

    private var pages: some View {
        ScrollViewReader { scroll in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Page.allCases, id: \.self) { value in
                        Chip(title: name(value), selected: value == page) {
                            page = value
                            withAnimation { scroll.scrollTo(value, anchor: .center) }
                        }
                        .id(value)
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 8)
            }
        }
    }

    private func name(_ page: Page) -> String {
        switch page {
        case .songs: return L("music_songs")
        case .downloaded: return L("music_downloaded")
        case .favourites: return L("music_favourites")
        case .playlists: return L("music_playlists")
        case .albums: return L("music_albums")
        case .artists: return L("music_artists")
        }
    }

    @ViewBuilder private var content: some View {
        switch page {
        case .songs: SongList(songs: library.all, emptyIcon: "music.note.list", emptyText: L("music_empty_songs"))
        case .downloaded: SongList(songs: library.downloaded, emptyIcon: "arrow.down.to.line", emptyText: L("music_empty_downloaded"))
        case .favourites: SongList(songs: library.favouriteTracks, emptyIcon: "heart", emptyText: L("music_empty_favourites"))
        case .playlists: PlaylistList()
        case .albums: AlbumGrid(albums: MusicGrouping.albums(library.all))
        case .artists: ArtistList(artists: MusicGrouping.artists(library.all))
        }
    }
}

private struct AccessBanner: View {
    @EnvironmentObject private var library: MusicLibrary

    var body: some View {
        HStack {
            Text(L("music_access_body")).text(.small).foregroundStyle(Color.ink).frame(maxWidth: .infinity, alignment: .leading)
            Button(L("music_access_allow")) { library.requestAccess() }.text(.label)
        }
        .padding(14)
        .background(Color.tint, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .padding(.horizontal, 16).padding(.top, 8)
    }
}

struct SongList: View {
    let songs: [Track]
    var showsHeader = true
    var playlist: Playlist?
    let emptyIcon: String
    let emptyText: String

    var body: some View {
        ScrollView {
            if songs.isEmpty {
                EmptyState(icon: emptyIcon, message: emptyText)
            } else {
                LazyVStack(spacing: 0) {
                    if showsHeader { PlayShuffle(songs: songs) }
                    ForEach(songs) { song in TrackRow(track: song, songs: songs, playlist: playlist) }
                }
                .padding(.bottom, 16)
            }
        }
        .scrollDismissesKeyboard(.immediately)
    }
}

private struct PlayShuffle: View {
    let songs: [Track]
    @EnvironmentObject private var model: AppModel

    var body: some View {
        HStack(spacing: 8) {
            Text(Lp("music_song_count", songs.count)).text(.label).foregroundStyle(Color.muted).frame(maxWidth: .infinity, alignment: .leading)
            button(L("music_shuffle"), "shuffle", Color.tint, Color.brandPurple) { model.player.play(songs, shuffled: true) }
            button(L("music_play"), "play.fill", Color.brandPurple, Color.white) { model.player.play(songs) }
        }
        .padding(.horizontal, 16).padding(.vertical, 8)
    }

    private func button(_ title: String, _ icon: String, _ background: Color, _ color: Color, action: @escaping () -> Void) -> some View {
        Button {
            action()
            model.screen = .nowPlaying
        } label: {
            Label(title, systemImage: icon).text(.label).lineLimit(1).foregroundStyle(color)
                .padding(.horizontal, 16).frame(minHeight: 40).background(background, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

func subtitle(_ track: Track) -> String {
    [track.artist ?? L("music_unknown_artist"), track.durationMs > 0 ? formatDuration(ms: track.durationMs) : nil].compactMap { $0 }.joined(separator: " · ")
}

private struct TrackRow: View {
    let track: Track
    let songs: [Track]
    let playlist: Playlist?
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var library: MusicLibrary
    @EnvironmentObject private var player: MusicPlayer
    @State private var addingToPlaylist = false

    var body: some View {
        let current = player.current?.id == track.id
        HStack(spacing: 4) {
            Button {
                player.play(songs, startAt: songs.firstIndex(of: track) ?? 0)
                model.screen = .nowPlaying
            } label: {
                HStack(spacing: 14) {
                    TrackArtwork(track: track).frame(width: 52, height: 52)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title).text(.body, weight: current ? 700 : 500).foregroundStyle(current ? Color.brandPurple : Color.ink).lineLimit(1)
                        Text(subtitle(track)).text(.small).foregroundStyle(Color.muted).lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            menu
        }
        .padding(.leading, 16).padding(.trailing, 8).padding(.vertical, 6)
        .sheet(isPresented: $addingToPlaylist) { PlaylistPicker(track: track).withModel() }
    }

    private var menu: some View {
        Menu {
            Button { player.playNext(track) } label: { Label(L("music_play_next"), systemImage: "text.line.first.and.arrowtriangle.forward") }
            Button { player.addToQueue(track) } label: { Label(L("music_add_to_queue"), systemImage: "text.append") }
            Button { addingToPlaylist = true } label: { Label(L("music_add_to_playlist"), systemImage: "text.badge.plus") }
            let favourite = library.isFavourite(track)
            Button { library.toggleFavourite(track) } label: {
                Label(favourite ? L("music_unfavourite") : L("music_favourite_add"), systemImage: favourite ? "heart.slash" : "heart")
            }
            if let path = track.filePath {
                ShareLink(item: AppFolders.url(path)) { Label(L("share"), systemImage: "square.and.arrow.up") }
            }
            if let playlist {
                Button(role: .destructive) { library.remove(track, from: playlist) } label: {
                    Label(L("music_remove_from_playlist"), systemImage: "minus.circle")
                }
            }
        } label: {
            Image(systemName: "ellipsis").foregroundStyle(Color.muted).frame(width: 40, height: 44).contentShape(Rectangle())
        }
        .accessibilityLabel(L("music_song_options", track.title))
    }
}

// MARK: Playlists

private struct CollectionRow<Art: View>: View {
    let title: String
    var subtitle: String?
    @ViewBuilder let art: Art

    var body: some View {
        HStack(spacing: 14) {
            art.frame(width: 56, height: 56)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).text(.body, weight: 500).foregroundStyle(Color.ink).lineLimit(1)
                if let subtitle { Text(subtitle).text(.small).foregroundStyle(Color.muted).lineLimit(1) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.leading, 16).padding(.trailing, 8).padding(.vertical, 8)
        .contentShape(Rectangle())
    }
}

private struct IconTile<Background: ShapeStyle>: View {
    let icon: String
    let background: Background
    let color: Color

    var body: some View {
        RoundedRectangle(cornerRadius: 12, style: .continuous).fill(background)
            .overlay(Image(systemName: icon).font(.system(size: 22)).foregroundStyle(color))
    }
}

/// Up to four covers in a square, like a playlist on a shelf.
private struct PlaylistArt: View {
    let songs: [Track]

    var body: some View {
        if songs.count < 4 {
            TrackArtwork(track: songs.first)
        } else {
            VStack(spacing: 0) {
                HStack(spacing: 0) { TrackArtwork(track: songs[0], radius: 0); TrackArtwork(track: songs[1], radius: 0) }
                HStack(spacing: 0) { TrackArtwork(track: songs[2], radius: 0); TrackArtwork(track: songs[3], radius: 0) }
            }
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }
}

private struct PlaylistList: View {
    @EnvironmentObject private var library: MusicLibrary
    @State private var naming = false

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                Button { naming = true } label: {
                    CollectionRow(title: L("music_new_playlist")) { IconTile(icon: "text.badge.plus", background: Color.tint, color: .brandPurple) }
                }
                NavigationLink(value: MusicCollection.favourites) {
                    CollectionRow(title: L("music_favourites"), subtitle: Lp("music_song_count", library.favouriteTracks.count)) {
                        IconTile(icon: "heart.fill", background: LinearGradient.brand, color: .white)
                    }
                }
                ForEach(library.playlists) { playlist in
                    let songs = library.songs(of: playlist)
                    HStack(spacing: 0) {
                        NavigationLink(value: MusicCollection.playlist(playlist.id)) {
                            CollectionRow(title: playlist.name, subtitle: Lp("music_song_count", songs.count)) { PlaylistArt(songs: songs) }
                        }
                        PlaylistMenu(playlist: playlist).padding(.trailing, 8)
                    }
                }
            }
            .buttonStyle(.plain)
            .padding(.bottom, 16)
        }
        .namesPlaylist(L("music_new_playlist"), isPresented: $naming) { library.createPlaylist($0) }
    }
}

private struct PlaylistMenu: View {
    let playlist: Playlist
    var onDeleted: () -> Void = {}
    @EnvironmentObject private var library: MusicLibrary
    @State private var renaming = false
    @State private var deleting = false

    var body: some View {
        Menu {
            Button { renaming = true } label: { Label(L("music_rename_playlist"), systemImage: "pencil") }
            Button(role: .destructive) { deleting = true } label: { Label(L("music_delete_playlist"), systemImage: "trash") }
        } label: {
            Image(systemName: "ellipsis").foregroundStyle(Color.muted).frame(width: 40, height: 44).contentShape(Rectangle())
        }
        .accessibilityLabel(L("music_playlist_options"))
        .namesPlaylist(L("music_rename_playlist"), isPresented: $renaming, current: playlist.name) { library.rename(playlist, to: $0) }
        .alert(L("music_delete_playlist_title", playlist.name), isPresented: $deleting) {
            Button(L("delete"), role: .destructive) {
                onDeleted()
                library.delete(playlist)
            }
            Button(L("cancel"), role: .cancel) {}
        } message: { Text(L("music_delete_playlist_body")) }
    }
}

private struct PlaylistNaming: ViewModifier {
    let title: String
    @Binding var isPresented: Bool
    let current: String
    let done: (String) -> Void
    @State private var name = ""

    func body(content: Content) -> some View {
        content
            .alert(title, isPresented: $isPresented) {
                TextField(L("music_playlist_name"), text: $name)
                Button(L("music_save")) {
                    let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !trimmed.isEmpty { done(trimmed) }
                }
                Button(L("cancel"), role: .cancel) {}
            }
            .onChange(of: isPresented) { if $0 { name = current } }
    }
}

extension View {
    /// Asks for a playlist's name.
    func namesPlaylist(_ title: String, isPresented: Binding<Bool>, current: String = "", done: @escaping (String) -> Void) -> some View {
        modifier(PlaylistNaming(title: title, isPresented: isPresented, current: current, done: done))
    }
}

/// Which playlist a song goes into.
struct PlaylistPicker: View {
    let track: Track
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var library: MusicLibrary
    @Environment(\.dismiss) private var dismiss
    @State private var naming = false

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 0) {
                    Button { naming = true } label: {
                        CollectionRow(title: L("music_new_playlist")) { IconTile(icon: "plus", background: Color.tint, color: .brandPurple) }
                    }
                    ForEach(library.playlists) { playlist in
                        let isIn = playlist.trackIds.contains(track.id)
                        Button {
                            finish(library.add(track, to: playlist) ? L("music_added_to_playlist", playlist.name) : L("music_already_in_playlist", playlist.name))
                        } label: {
                            CollectionRow(title: playlist.name, subtitle: isIn ? L("music_in_playlist") : Lp("music_song_count", playlist.trackIds.count)) {
                                PlaylistArt(songs: library.songs(of: playlist))
                            }
                        }
                    }
                }
                .buttonStyle(.plain)
            }
            .pageBackground()
            .navigationTitle(L("music_add_to_playlist"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("cancel")) { dismiss() } } }
        }
        .namesPlaylist(L("music_new_playlist"), isPresented: $naming) { name in
            library.createPlaylist(name, with: [track])
            finish(L("music_added_to_playlist", name))
        }
        .presentationDetents([.medium, .large])
    }

    private func finish(_ message: String) {
        dismiss()
        model.tell(message)
    }
}

// MARK: Albums, artists and pages

private struct AlbumGrid: View {
    let albums: [Album]

    var body: some View {
        ScrollView {
            if albums.isEmpty { EmptyState(icon: "square.stack", message: L("music_empty_albums")) }
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 14)], spacing: 18) {
                ForEach(albums) { album in
                    NavigationLink(value: MusicCollection.album(album.title)) {
                        VStack(alignment: .leading, spacing: 2) {
                            TrackArtwork(track: album.tracks.first, radius: 16).aspectRatio(1, contentMode: .fit).padding(.bottom, 6)
                            Text(album.title).text(.label).foregroundStyle(Color.ink).lineLimit(1)
                            Text(album.artist ?? Lp("music_song_count", album.tracks.count)).text(.small).foregroundStyle(Color.muted).lineLimit(1)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(16)
        }
    }
}

private struct ArtistList: View {
    let artists: [Artist]

    var body: some View {
        ScrollView {
            if artists.isEmpty { EmptyState(icon: "music.mic", message: L("music_empty_artists")) }
            LazyVStack(spacing: 0) {
                ForEach(artists) { artist in
                    NavigationLink(value: MusicCollection.artist(artist.name)) {
                        CollectionRow(title: artist.name, subtitle: "\(Lp("music_song_count", artist.tracks.count)) · \(Lp("music_album_count", artist.albumCount))") {
                            TrackArtwork(track: artist.tracks.first, radius: 28)
                        }
                    }
                }
            }
            .buttonStyle(.plain)
        }
    }
}

private struct CollectionPage: View {
    let collection: MusicCollection
    @EnvironmentObject private var library: MusicLibrary
    @Environment(\.dismiss) private var dismiss

    private var playlist: Playlist? {
        guard case .playlist(let id) = collection else { return nil }
        return library.playlists.first { $0.id == id }
    }

    private var songs: [Track] {
        switch collection {
        case .favourites: return library.favouriteTracks
        case .playlist: return playlist.map(library.songs) ?? []
        case .album(let title): return MusicGrouping.albums(library.all).first { $0.title == title }?.tracks ?? []
        case .artist(let name): return MusicGrouping.artists(library.all).first { $0.name == name }?.tracks ?? []
        }
    }

    private var title: String {
        switch collection {
        case .favourites: return L("music_favourites")
        case .playlist: return playlist?.name ?? ""
        case .album(let name), .artist(let name): return name
        }
    }

    var body: some View {
        SongList(
            songs: songs, playlist: playlist, emptyIcon: collection == .favourites ? "heart" : "music.note.list",
            emptyText: collection == .favourites ? L("music_empty_favourites") : L("music_empty_playlist")
        )
        .pageBackground()
        .withMiniPlayer()
        .navigationTitle(title)
        .toolbar(.visible, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                if let playlist { PlaylistMenu(playlist: playlist) { dismiss() } }
            }
        }
    }
}
