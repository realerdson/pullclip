import Photos
import PullClipCore

/// Adds finished videos and pictures to the Photos library.
enum PhotoSaver {
    static func canSave(_ download: Download) -> Bool { download.isReady && (download.kind == .video || download.kind == .image) }

    static func save(_ download: Download) async -> Bool {
        guard canSave(download), let path = download.filePath else { return false }
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else { return false }
        let url = AppFolders.url(path)
        let type: PHAssetResourceType = download.kind == .video ? .video : .photo
        do {
            try await PHPhotoLibrary.shared().performChanges {
                PHAssetCreationRequest.forAsset().addResource(with: type, fileURL: url, options: nil)
            }
            return true
        } catch {
            return false // e.g. a WebM video, which Photos doesn't take
        }
    }
}
