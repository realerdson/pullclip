import Foundation
import PullClipCore

/// Where things are kept. Finished files are in Documents, which the Files app shows as
/// On My iPhone → PullClip; everything else is out of sight.
enum AppFolders {
    static let documents = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    static let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
    static let support: URL = made(FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0])
    /// Unfinished downloads, a folder each.
    static let work: URL = notBackedUp(made(support.appendingPathComponent("work")))
    static let music = "Music"

    static func workFolder(_ id: Int64) -> URL { made(work.appendingPathComponent(String(id))) }

    static func deleteWork(_ id: Int64) {
        try? FileManager.default.removeItem(at: work.appendingPathComponent(String(id)))
    }

    /// A finished file's place now: iOS moves the app's folders when it is updated.
    static func url(_ path: String) -> URL { documents.appendingPathComponent(path) }

    @discardableResult
    static func made(_ folder: URL) -> URL {
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder
    }

    static func notBackedUp(_ folder: URL) -> URL {
        var url = folder
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? url.setResourceValues(values)
        return folder
    }

    /// Moves `file` into the folder for its kind, under `name` or "name (2)"… Returns its path in Documents.
    static func publish(_ file: URL, name: String, kind: MediaKind) throws -> String {
        let folder: String
        switch kind {
        case .video: folder = "Videos"
        case .audio: folder = music
        case .image: folder = "Photos"
        case .other: folder = "Files"
        }
        made(documents.appendingPathComponent(folder))
        let ext = (name as NSString).pathExtension
        var base = (name as NSString).deletingPathExtension
        // File names hold 255 bytes, and an emoji takes several.
        while base.utf8.count > 200 { base.removeLast() }
        var number = 1
        while true {
            let numbered = number == 1 ? base : "\(base) (\(number))"
            let path = "\(folder)/\(numbered)" + (ext.isEmpty ? "" : ".\(ext)")
            if !FileManager.default.fileExists(atPath: url(path).path) {
                try FileManager.default.moveItem(at: file, to: url(path))
                return path
            }
            number += 1
        }
    }

    static func availableBytes() -> Int64 {
        let values = try? documents.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return values?.volumeAvailableCapacityForImportantUsage ?? -1
    }

    static func size(_ file: URL) -> Int64 {
        ((try? FileManager.default.attributesOfItem(atPath: file.path))?[.size] as? NSNumber)?.int64Value ?? 0
    }
}

/// Whether an error means the phone's storage is full.
func isStorageFull(_ error: Error) -> Bool {
    if case DownloadError.storageFull = error { return true }
    let e = error as NSError
    if e.domain == NSPOSIXErrorDomain && e.code == Int(ENOSPC) { return true }
    if e.domain == NSCocoaErrorDomain && e.code == NSFileWriteOutOfSpaceError { return true }
    return (e.userInfo[NSUnderlyingErrorKey] as? Error).map(isStorageFull) ?? false
}

/// A list kept in a JSON file.
struct JSONFile<Value: Codable> {
    let url: URL

    init(_ name: String) { url = AppFolders.support.appendingPathComponent(name) }

    func load() -> Value? { (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode(Value.self, from: $0) } }

    func save(_ value: Value) {
        // Readable while the phone is locked: downloads finish then too.
        try? JSONEncoder().encode(value).write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
}
