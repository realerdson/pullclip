import Foundation
import PullClipCore

/// The list of downloads, newest first, kept in a file. The screens watch it.
@MainActor
final class DownloadStore: ObservableObject {
    @Published private(set) var downloads: [Download]
    private let file = JSONFile<[Download]>("downloads.json")
    private var saving: Task<Void, Never>?

    init() { downloads = file.load() ?? [] }

    var items: [DownloadListItem] { downloads.groupedIntoPosts() }

    subscript(id: Int64) -> Download? { downloads.first { $0.id == id } }

    func insert(_ files: [ResolvedMedia]) -> [Int64] {
        let first = (downloads.map(\.id).max() ?? 0) + 1
        let now = Date()
        let new = files.enumerated().map { index, media in
            Download(id: first + Int64(index), media: media, createdAt: now, batchId: files.count > 1 ? first : nil)
        }
        downloads.insert(contentsOf: new.reversed(), at: 0)
        save()
        return new.map(\.id)
    }

    /// Changes a download. Progress alone is saved a little later, not at every step.
    func update(_ id: Int64, progressOnly: Bool = false, _ change: (inout Download) -> Void) {
        guard let index = downloads.firstIndex(where: { $0.id == id }) else { return }
        var download = downloads[index]
        change(&download)
        guard download != downloads[index] else { return }
        downloads[index] = download
        if progressOnly { saveSoon() } else { save() }
    }

    func remove(_ id: Int64) {
        downloads.removeAll { $0.id == id }
        save()
    }

    func batch(_ id: Int64) -> [Download] { downloads.filter { $0.batchId == id }.sorted { $0.id < $1.id } }

    func findExisting(_ urls: [String], audioOnly: Bool) -> Download? {
        downloads.first { d in
            guard urls.contains(d.sourceUrl) || urls.contains(d.originUrl ?? d.sourceUrl) else { return false }
            guard d.status != .failed && d.status != .cancelled else { return false }
            // A post's sound and its video are different downloads; a direct file is one.
            guard d.originUrl == nil || d.options.audioOnly == audioOnly else { return false }
            // A finished one only counts while its file is still there (not deleted in Files).
            return d.status != .completed || d.filePath.map { FileManager.default.fileExists(atPath: AppFolders.url($0).path) } ?? false
        }
    }

    private func save() {
        saving?.cancel()
        saving = nil
        file.save(downloads)
    }

    private func saveSoon() {
        guard saving == nil else { return }
        saving = Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            if !Task.isCancelled { save() }
        }
    }
}
