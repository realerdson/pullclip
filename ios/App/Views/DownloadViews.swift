import PullClipCore
import SwiftUI

/// A line of a downloads list: one file's card, or one card for all the files of a post.
struct DownloadItemCard: View {
    let item: DownloadListItem

    var body: some View {
        switch item {
        case .single(let download): DownloadCard(download: download)
        case .post(let post): PostCard(post: post)
        }
    }
}

struct DownloadCard: View {
    let download: Download
    @EnvironmentObject private var model: AppModel

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            CardTop(title: download.title, source: download.sourceName, files: [download]) {
                MediaThumbnail(download: download)
            } details: {
                FileTypeBadge(type: download.fileType, audio: download.kind == .audio)
                Label(size, systemImage: "internaldrive").labelStyle(DetailLabel())
            }
            status
        }
        .card()
        .contentShape(Rectangle())
        .onTapGesture { if download.isReady { model.open(download) } }
        .accessibilityElement(children: .contain)
    }

    private var size: String {
        // Nothing received yet is "0 B", not the "—" that formatBytes uses for an unknown size.
        let done = download.downloadedBytes > 0 ? formatBytes(download.downloadedBytes) : "0 B"
        if !download.isUnfinished { return formatBytes(download.totalBytes) }
        return download.sizeKnown ? "\(done) / \(formatBytes(download.totalBytes))" : done
    }

    @ViewBuilder private var status: some View {
        switch download.status {
        case .queued, .running, .paused:
            let paused = download.status == .paused
            ProgressLine(value: paused ? download.progress ?? 0 : download.progress, paused: paused, text: progressText) {
                paused ? model.engine.resume(download.id) : model.engine.pause(download.id)
            }
        case .completed:
            StatusLine(
                icon: "checkmark.circle.fill", color: .success, text: L("download_complete"),
                button: download.kind == .video || download.kind == .audio ? L("play") : L("open")
            ) { model.open(download) }
        case .failed, .cancelled:
            StatusLine(
                icon: "exclamationmark.circle", color: .danger,
                text: download.status == .cancelled ? L("cancelled") : download.note?.userMessage ?? L("download_failed"), button: L("retry")
            ) { model.engine.retry(download.id) }
        }
    }

    private var progressText: String {
        if download.status == .paused { return L("paused") }
        if download.status == .queued { return download.note?.userMessage ?? L("queued") }
        return download.progress.map { L("percent", Int($0 * 100)) } ?? L("downloading")
    }
}

/// The files of a post (a TikTok photo post, an Instagram carousel) as one card: their progress
/// together, and actions that apply to all of them. Tapping it shows each file.
struct PostCard: View {
    let post: DownloadPost
    @EnvironmentObject private var model: AppModel
    @State private var expanded = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            CardTop(title: post.title, source: post.sourceName, files: post.downloads) {
                MediaThumbnail(download: post.cover).overlay(alignment: .topTrailing) { MediaThumbnail.tag("\(post.count)") }
            } details: {
                FileTypeBadge(type: types, audio: post.downloads.allSatisfy { $0.kind == .audio })
                Label(count, systemImage: "square.stack").labelStyle(DetailLabel())
            }
            status
            if expanded {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 4), spacing: 6) {
                    ForEach(post.downloads) { PostFile(file: $0) }
                }
                .transition(.opacity)
            }
        }
        .card()
        .contentShape(Rectangle())
        .onTapGesture(perform: toggle)
        .accessibilityElement(children: .contain)
    }

    private func toggle() { withAnimation(.easeOut(duration: 0.2)) { expanded.toggle() } }

    /// A carousel can mix them: "JPG, MP4".
    private var types: String {
        var seen: [String] = []
        for download in post.downloads where !seen.contains(download.fileType) { seen.append(download.fileType) }
        return seen.prefix(2).joined(separator: ", ")
    }

    private var count: String {
        let files = post.allImages ? Lp("post_photos", post.count) : Lp("post_files", post.count)
        return post.downloadedBytes > 0 ? "\(files) · \(formatBytes(post.downloadedBytes))" : files
    }

    @ViewBuilder private var status: some View {
        if post.isUnfinished {
            let paused = !post.isActive
            ProgressLine(value: post.progress, paused: paused, text: paused ? L("paused") : L("post_progress", post.completedCount, post.count)) {
                for download in post.downloads {
                    if paused, download.status == .paused { model.engine.resume(download.id) }
                    if !paused, download.isActive { model.engine.pause(download.id) }
                }
            }
        } else if post.isCompleted {
            StatusLine(
                icon: "checkmark.circle.fill", color: .success, text: L("download_complete"),
                button: expanded ? L("post_hide") : L("post_show"), action: toggle
            )
        } else {
            StatusLine(icon: "exclamationmark.circle", color: .danger, text: Lp("post_failed", post.failed.count, post.count), button: L("retry")) {
                post.failed.forEach { model.engine.retry($0.id) }
            }
        }
    }
}

/// A finished one opens, a failed one is tried again.
private struct PostFile: View {
    let file: Download
    @EnvironmentObject private var model: AppModel

    var body: some View {
        Button {
            if file.isReady { model.open(file) } else if !file.isUnfinished { model.engine.retry(file.id) }
        } label: {
            MediaThumbnail(download: file).aspectRatio(1, contentMode: .fit)
                .overlay {
                    if file.status != .completed {
                        ZStack {
                            RoundedRectangle(cornerRadius: 10).fill(.black.opacity(0.45))
                            if file.isActive { ProgressView().tint(.white) }
                            else { Image(systemName: file.status == .paused ? "pause.fill" : "arrow.clockwise").foregroundStyle(.white) }
                        }
                    }
                }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(file.title)
    }
}

// MARK: Pieces of a card

private struct DetailLabel: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) {
            configuration.icon.font(.system(size: 11))
            configuration.title.text(.small).lineLimit(1).minimumScaleFactor(0.8)
        }
        .foregroundStyle(Color.muted)
    }
}

private struct CardTop<Thumbnail: View, Details: View>: View {
    let title: String
    let source: String
    let files: [Download]
    @ViewBuilder let thumbnail: Thumbnail
    @ViewBuilder let details: Details

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            thumbnail.frame(width: 96, height: 68)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).text(.label).foregroundStyle(Color.ink).lineLimit(2)
                Text(L("from_host", source)).text(.small).foregroundStyle(Color.muted).lineLimit(1)
                HStack(spacing: 8) { details }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            DownloadMenu(files: files)
        }
    }
}

private struct ProgressLine: View {
    /// Nil: under way, but how far isn't known.
    let value: Double?
    let paused: Bool
    let text: String
    let toggle: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            ProgressBar(value: value, color: paused ? .outline : .brandPurple)
            Text(text).text(.small, weight: 500).monospacedDigit().foregroundStyle(Color.muted).lineLimit(2)
            Button(action: toggle) {
                Image(systemName: paused ? "play.fill" : "pause.fill").font(.system(size: 14)).foregroundStyle(Color.brandPurple)
                    .frame(width: 36, height: 36).background(Color.tint, in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(paused ? L("resume") : L("pause"))
        }
    }
}

private struct ProgressBar: View {
    let value: Double?
    let color: Color

    var body: some View {
        GeometryReader { box in
            ZStack(alignment: .leading) {
                Capsule().fill(Color.field)
                if let value {
                    Capsule().fill(color).frame(width: max(box.size.width * value, value > 0 ? 6 : 0))
                } else {
                    TimelineView(.animation) { time in
                        let at = time.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.4) / 1.4
                        Capsule().fill(color).frame(width: box.size.width * 0.35).offset(x: box.size.width * (at * 1.35 - 0.35))
                    }
                }
            }
            .clipShape(Capsule())
        }
        .frame(height: 6)
        .accessibilityHidden(true)
    }
}

private struct StatusLine: View {
    let icon: String
    let color: Color
    let text: String
    let button: String
    let action: () -> Void

    var body: some View {
        HStack(spacing: 6) {
            Image(systemName: icon).font(.system(size: 15)).foregroundStyle(color).accessibilityHidden(true)
            Text(text).text(.small).foregroundStyle(Color.muted).frame(maxWidth: .infinity, alignment: .leading)
            OutlineButton(title: button, action: action)
        }
    }
}

/// What can be done with a file, or with all the files of a post.
struct DownloadMenu: View {
    let files: [Download]
    var color = Color.muted
    var onDeleted: () -> Void = {}
    @EnvironmentObject private var model: AppModel
    @State private var deleting = false

    var body: some View {
        Menu {
            let ready = files.filter(\.isReady)
            let stopped = files.filter { $0.status == .failed || $0.status == .cancelled }
            if files.contains(where: \.isActive) {
                Button { files.filter(\.isActive).forEach { model.engine.pause($0.id) } } label: { Label(L("pause"), systemImage: "pause") }
            }
            if files.contains(where: { $0.status == .paused }) {
                Button { files.filter { $0.status == .paused }.forEach { model.engine.resume($0.id) } } label: { Label(L("resume"), systemImage: "play") }
            }
            if files.contains(where: \.isUnfinished) {
                Button { files.filter(\.isUnfinished).forEach { model.engine.cancel($0.id) } } label: { Label(L("cancel"), systemImage: "xmark") }
            }
            if !ready.isEmpty {
                ShareLink(items: ready.compactMap(\.filePath).map(AppFolders.url)) { Label(L("share"), systemImage: "square.and.arrow.up") }
            }
            if ready.contains(where: PhotoSaver.canSave) {
                Button { model.saveToPhotos(ready) } label: { Label(L("save_to_photos"), systemImage: "photo.badge.plus") }
            }
            if !stopped.isEmpty {
                Button { stopped.forEach { model.engine.retry($0.id) } } label: { Label(L("retry"), systemImage: "arrow.clockwise") }
            }
            Button(role: .destructive) { deleting = true } label: { Label(L("delete"), systemImage: "trash") }
        } label: {
            Image(systemName: "ellipsis").rotationEffect(.degrees(90)).foregroundStyle(color).frame(width: 32, height: 36).contentShape(Rectangle())
        }
        .accessibilityLabel(L("more_options"))
        .alert(L("delete_title"), isPresented: $deleting) {
            Button(L("delete"), role: .destructive) {
                model.delete(files)
                onDeleted()
            }
            Button(L("cancel"), role: .cancel) {}
        } message: { Text(L("delete_body")) }
    }
}

// MARK: The list

struct DownloadsView: View {
    private enum Filter: CaseIterable { case all, video, audio, other }

    @EnvironmentObject private var store: DownloadStore
    @State private var filter = Filter.all

    var body: some View {
        NavigationStack {
            let items = self.items
            ScrollView {
                LazyVStack(spacing: 12) {
                    if store.downloads.isEmpty {
                        EmptyState(icon: "arrow.down.to.line", title: L("empty_downloads_title"), message: L("empty_downloads_body"))
                    } else {
                        filters
                        if items.isEmpty { EmptyState(icon: "line.3.horizontal.decrease", title: L("empty_filter_title"), message: L("empty_filter_body")) }
                        ForEach(items) { DownloadItemCard(item: $0) }
                    }
                }
                .padding(.horizontal, 20).padding(.vertical, 8)
                .frame(maxWidth: 700)
                .frame(maxWidth: .infinity)
            }
            .pageBackground()
            .navigationTitle(L("downloads"))
            .withMiniPlayer()
        }
    }

    private var items: [DownloadListItem] {
        store.items.filter { item in
            item.downloads.contains { d in
                switch filter {
                case .all: return true
                case .video: return d.kind == .video
                case .audio: return d.kind == .audio
                case .other: return d.kind == .image || d.kind == .other
                }
            }
        }
    }

    private var filters: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Filter.allCases, id: \.self) { value in
                    Chip(title: name(value), selected: value == filter) { filter = value }
                }
            }
        }
    }

    private func name(_ filter: Filter) -> String {
        switch filter {
        case .all: return L("filter_all")
        case .video: return L("filter_video")
        case .audio: return L("filter_audio")
        case .other: return L("filter_other")
        }
    }
}

struct Chip: View {
    let title: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title).text(.label).foregroundStyle(selected ? Color.brandPurple : Color.muted)
                .padding(.horizontal, 14).frame(minHeight: 36)
                .background(selected ? Color.tint : Color.card, in: Capsule())
                .overlay(Capsule().strokeBorder(selected ? Color.clear : Color.hairline))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
