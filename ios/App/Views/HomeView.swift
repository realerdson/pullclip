import PullClipCore
import SwiftUI
import UniformTypeIdentifiers

struct HomeView: View {
    private enum Info: String, Identifiable { case howTo, faq; var id: String { rawValue } }

    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var settings: AppSettings
    @EnvironmentObject private var store: DownloadStore
    @Environment(\.scenePhase) private var phase
    @State private var info: Info?
    @State private var clipboardHasLink = false
    /// The clipboard's state the user said no to, or used.
    @AppStorage("clipboardSeen") private var clipboardSeen = 0
    @FocusState private var typing: Bool

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                header
                if clipboardHasLink && model.link.isEmpty { suggestion }
                linkField
                modeChoice
                HStack(spacing: 12) {
                    pasteButton
                    GradientButton(title: L("download"), icon: "arrow.down.to.line", loading: model.isSubmitting, action: submit)
                        .disabled(model.link.trimmingCharacters(in: .whitespaces).isEmpty || model.isSubmitting)
                        .accessibilityIdentifier("download")
                }
                section(L("quick_actions"))
                quickActions
                HStack(alignment: .firstTextBaseline) {
                    section(L("recent_downloads"))
                    if !store.downloads.isEmpty {
                        Button(L("see_all")) { model.tab = .downloads }.text(.label).lineLimit(1).fixedSize()
                    }
                }
                if store.downloads.isEmpty {
                    EmptyState(icon: "arrow.down.to.line", title: L("empty_recent_title"), message: L("empty_recent_body"))
                }
                ForEach(store.items.prefix(5)) { DownloadItemCard(item: $0) }
            }
            .padding(.horizontal, 20).padding(.vertical, 12)
            .frame(maxWidth: 700)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.immediately)
        .pageBackground()
        .withMiniPlayer()
        .sheet(item: $info) { info in
            InfoSheet(title: info == .howTo ? L("how_to_download") : L("faq"), entries: info == .howTo ? howTo : faq)
        }
        .task(id: phase) { if phase == .active { await lookAtClipboard() } }
        .onReceive(NotificationCenter.default.publisher(for: UIPasteboard.changedNotification)) { _ in Task { await lookAtClipboard() } }
    }

    private func submit() {
        typing = false
        model.submit(model.link)
    }

    private var header: some View {
        HStack(spacing: 12) {
            HStack(spacing: 12) {
                Image("LogoMark").resizable().scaledToFit().frame(width: 40, height: 40)
                Image("Wordmark").resizable().scaledToFit().frame(height: 26)
            }
            .accessibilityElement()
            .accessibilityLabel("PullClip")
            .accessibilityAddTraits(.isHeader)
            Spacer()
            Button { model.showSettings = true } label: {
                Image(systemName: "gearshape.fill").font(.system(size: 20)).foregroundStyle(Color.muted).frame(width: 44, height: 44)
            }
            .accessibilityLabel(L("settings"))
            .accessibilityIdentifier("settings")
        }
    }

    private func section(_ title: String) -> some View {
        Text(title).text(.section).foregroundStyle(Color.ink)
            .frame(maxWidth: .infinity, alignment: .leading).padding(.top, 6)
            .accessibilityAddTraits(.isHeader)
    }

    // MARK: Link

    private var linkField: some View {
        HStack(spacing: 10) {
            Image(systemName: "link").foregroundStyle(Color.muted).accessibilityHidden(true)
            TextField(L("link_placeholder"), text: $model.link)
                .text(.body)
                .focused($typing)
                .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                .submitLabel(.go)
                .onSubmit(submit)
                .accessibilityIdentifier("link")
            if !model.link.isEmpty {
                Button { model.link = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Color.muted).frame(width: 32, height: 44) }
                    .accessibilityLabel(L("clear"))
            }
        }
        .padding(.leading, 14).padding(.trailing, 8)
        .frame(minHeight: 54)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(typing ? Color.brandPurple : Color.hairline, lineWidth: typing ? 2 : 1))
        .onTapGesture { typing = true }
    }

    /// Video or just the sound: applies to links to sites (TikTok, YouTube…), not to direct files.
    private var modeChoice: some View {
        HStack(spacing: 4) {
            mode(L("mode_video"), "film", audioOnly: false)
            mode(L("mode_audio"), "music.note", audioOnly: true)
        }
        .padding(4)
        .background(Color.field, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private func mode(_ title: String, _ icon: String, audioOnly: Bool) -> some View {
        let selected = settings.options.audioOnly == audioOnly
        return Button { withAnimation(.easeOut(duration: 0.15)) { settings.options.audioOnly = audioOnly } } label: {
            Label(title, systemImage: icon).text(.label).lineLimit(1)
                .foregroundStyle(selected ? Color.brandPurple : Color.muted)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(selected ? Color.card : .clear, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    // MARK: Clipboard

    /// iOS's own button: tapping it is the user's consent, so no question follows.
    private var pasteButton: some View {
        PasteButton(supportedContentTypes: [.url, .plainText]) { providers in
            Task { @MainActor in paste(await Self.text(providers)) }
        }
        .labelStyle(.titleAndIcon)
        .buttonBorderShape(.roundedRectangle(radius: 14))
        .controlSize(.large)
        .tint(.brandPurple)
    }

    private static func text(_ providers: [NSItemProvider]) async -> String? {
        for provider in providers {
            if provider.canLoadObject(ofClass: URL.self) {
                let url: URL? = await withCheckedContinuation { done in _ = provider.loadObject(ofClass: URL.self) { url, _ in done.resume(returning: url) } }
                if let url { return url.absoluteString }
            }
            if provider.canLoadObject(ofClass: String.self) {
                let text: String? = await withCheckedContinuation { done in _ = provider.loadObject(ofClass: String.self) { text, _ in done.resume(returning: text) } }
                if let text { return text }
            }
        }
        return nil
    }

    private func paste(_ text: String?) {
        guard let link = LinkParser.extractUrl(text) else { return model.tell(L("clipboard_no_link")) }
        typing = false
        withAnimation { model.link = link }
        dismissSuggestion()
    }

    /// Asks iOS whether there is a link, without reading it (which would ask the user first).
    private func lookAtClipboard() async {
        let clipboard = UIPasteboard.general
        guard clipboard.changeCount != clipboardSeen else { return clipboardHasLink = false }
        let found = try? await clipboard.detectedPatterns(for: [\.probableWebURL])
        withAnimation { clipboardHasLink = clipboard.hasURLs || found?.isEmpty == false }
    }

    private func dismissSuggestion() {
        clipboardSeen = UIPasteboard.general.changeCount
        withAnimation { clipboardHasLink = false }
    }

    private var suggestion: some View {
        HStack(spacing: 10) {
            Image(systemName: "doc.on.clipboard").foregroundStyle(Color.brandPurple).accessibilityHidden(true)
            Text(L("clipboard_found")).text(.label).foregroundStyle(Color.ink).frame(maxWidth: .infinity, alignment: .leading)
            pasteButton.controlSize(.small).labelStyle(.titleOnly)
            Button(action: dismissSuggestion) { Image(systemName: "xmark").foregroundStyle(Color.muted).frame(width: 32, height: 32) }
                .accessibilityLabel(L("dismiss"))
        }
        .card(padding: 12)
        .transition(.opacity.combined(with: .move(edge: .top)))
    }

    // MARK: Quick actions

    private var quickActions: some View {
        Grid(horizontalSpacing: 12, verticalSpacing: 12) {
            GridRow {
                tile("arrow.down.circle.dotted", L("how_to_download")) { info = .howTo }
                tile("globe", L("open_browser")) { UIApplication.shared.open(URL(string: "https://www.google.com")!) }
            }
            GridRow {
                tile("play.rectangle.on.rectangle", L("saved_downloads")) { model.tab = .downloads }
                tile("questionmark.circle", L("faq")) { info = .faq }
            }
        }
    }

    private func tile(_ icon: String, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: icon).font(.system(size: 21)).foregroundStyle(Color.brandPink)
                Text(title).text(.label, weight: 500).foregroundStyle(Color.ink).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity, minHeight: 60, maxHeight: .infinity)
            .card(padding: 8)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var howTo: [(title: String, body: String)] {
        [(L("howto_1_title"), L("howto_1_body")), (L("howto_2_title"), L("howto_2_body")),
         (L("howto_3_title"), L("howto_3_body")), (L("howto_4_title"), L("howto_4_body"))]
    }

    private var faq: [(title: String, body: String)] {
        [(L("faq_1_q"), L("faq_1_a")), (L("faq_2_q"), L("faq_2_a")), (L("faq_3_q"), L("faq_3_a")), (L("faq_4_q"), L("faq_4_a"))]
    }
}
