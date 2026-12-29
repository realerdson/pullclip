import UIKit
import UniformTypeIdentifiers

/// "PullClip" in other apps' Share menu: hands the shared link to the app and opens it.
final class ShareViewController: UIViewController {
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        Task { @MainActor in
            if let shared = await sharedText() {
                var link = URLComponents()
                link.scheme = "pullclip"
                link.host = "download"
                link.queryItems = [URLQueryItem(name: "url", value: shared)]
                if let url = link.url { openApp(url) }
            }
            extensionContext?.completeRequest(returningItems: nil)
        }
    }

    /// The link, or the text around it: the app finds the link in it.
    private func sharedText() async -> String? {
        let providers = (extensionContext?.inputItems as? [NSExtensionItem] ?? []).flatMap { $0.attachments ?? [] }
        for type in [UTType.url, .plainText] {
            for provider in providers where provider.hasItemConformingToTypeIdentifier(type.identifier) {
                let item = try? await provider.loadItem(forTypeIdentifier: type.identifier)
                if let url = item as? URL { return url.absoluteString }
                if let text = item as? String { return text }
                if let data = item as? Data { return String(data: data, encoding: .utf8) }
            }
        }
        return nil
    }

    /// Extensions have no call of their own for opening their app, but the application object is
    /// up the responder chain.
    private func openApp(_ url: URL) {
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication {
                application.open(url, options: [:], completionHandler: nil)
                return
            }
            responder = current.next
        }
    }
}
