import PullClipCore
import UserNotifications

/// Tells the user when downloads finish or fail while PullClip isn't on screen: one notice per
/// post, and a Retry button when trying again can help.
@MainActor
final class DownloadNotifier: NSObject, UNUserNotificationCenterDelegate {
    var onRetry: (([Int64]) -> Void)?
    var onOpen: (() -> Void)?
    private let center = UNUserNotificationCenter.current()

    func start() {
        center.delegate = self
        let retry = UNNotificationAction(identifier: "retry", title: L("retry"))
        center.setNotificationCategories([UNNotificationCategory(identifier: "failed", actions: [retry], intentIdentifiers: [])])
    }

    /// Asked at the first download, when it makes sense.
    func askPermission() {
        center.requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    func ended(_ download: Download, in store: DownloadStore) {
        guard let batch = download.batchId else {
            let failure = download.status == .failed ? download.note ?? .unexpected : nil
            return show(
                id: "d\(download.id)", title: download.title, body: failure?.userMessage ?? L("download_complete"),
                retry: failure?.canRetry == true ? [download.id] : []
            )
        }
        let files = store.batch(batch)
        if files.contains(where: \.isUnfinished) { return }
        let post = DownloadPost(id: batch, downloads: files)
        let failed = files.filter { $0.status == .failed }
        let saved = post.completedCount
        let body: String
        if failed.isEmpty {
            body = post.allImages ? Lp("post_photos_saved", saved) : Lp("post_files_saved", saved)
        } else {
            body = Lp("post_some_saved", saved, files.count) + ". " + (failed[0].note ?? .unexpected).userMessage
        }
        show(id: "p\(batch)", title: post.title, body: body, retry: failed.filter { $0.note?.canRetry != false }.map(\.id))
    }

    private func show(id: String, title: String, body: String, retry: [Int64]) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        if !retry.isEmpty {
            content.categoryIdentifier = "failed"
            content.userInfo = ["retry": retry.map(NSNumber.init(value:))]
        }
        center.add(UNNotificationRequest(identifier: id, content: content, trigger: nil))
    }

    // Nothing is shown while PullClip is on screen: the list says it already.
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions { [] }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let ids = (response.notification.request.content.userInfo["retry"] as? [NSNumber])?.map(\.int64Value) ?? []
        let retry = response.actionIdentifier == "retry"
        await MainActor.run { if retry { onRetry?(ids) } else { onOpen?() } }
    }
}
