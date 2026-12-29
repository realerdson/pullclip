import PullClipCore
import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var settings: AppSettings
    @EnvironmentObject private var artwork: ArtworkStore
    @Environment(\.dismiss) private var dismiss
    @State private var version: String?
    @State private var versionLoaded = false
    @State private var updating = false
    @State private var updateMessage: String?

    var body: some View {
        NavigationStack {
            Form {
                section(L("settings_appearance_title"), L("settings_appearance_body")) {
                    Picker(L("settings_appearance_title"), selection: $settings.theme) {
                        Text(L("theme_system")).tag(ThemeMode.system)
                        Text(L("theme_light")).tag(ThemeMode.light)
                        Text(L("theme_dark")).tag(ThemeMode.dark)
                    }
                    .pickerStyle(.segmented).labelsHidden()
                }
                section(L("settings_quality_title"), L("settings_high_quality_body")) {
                    toggle(L("settings_high_quality"), $settings.options.highQuality)
                }
                section(L("settings_audio_format_title"), L("settings_audio_format_body")) {
                    Picker(L("settings_audio_format_title"), selection: $settings.options.mp3) {
                        Text(verbatim: "M4A").tag(false)
                        Text(verbatim: "MP3").tag(true)
                    }
                    .pickerStyle(.segmented).labelsHidden()
                }
                section(L("settings_photos_title"), L("settings_photos_body")) { toggle(L("settings_photos"), $settings.addToPhotos) }
                section(L("settings_music_title"), L("settings_online_covers_body")) {
                    toggle(L("settings_online_covers"), $settings.onlineCovers)
                        .onChange(of: settings.onlineCovers) { if $0 { artwork.forgetMisses() } }
                }
                section(L("settings_extractor_title"), L("settings_extractor_body")) {
                    Text(versionText).text(.body).foregroundStyle(Color.ink).accessibilityIdentifier("extractor")
                    Button(action: update) {
                        HStack {
                            Text(L("settings_update")).text(.body, weight: 600)
                            Spacer()
                            if updating { ProgressView() }
                        }
                    }
                    .disabled(updating || version == nil)
                    if let updateMessage { Text(updateMessage).text(.small).foregroundStyle(Color.muted) }
                }
                Section {} footer: {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(L("settings_privacy"))
                        Text(L("settings_app_version", Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""))
                    }
                    .text(.small).foregroundStyle(Color.muted)
                }
            }
            .scrollContentBackground(.hidden)
            .pageBackground()
            .navigationTitle(L("settings"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("done")) { dismiss() } } }
        }
        .task {
            version = await Extractor.shared.currentVersion()
            versionLoaded = true
        }
    }

    private func section<Content: View>(_ title: String, _ footer: String, @ViewBuilder content: () -> Content) -> some View {
        Section {
            content().listRowBackground(Color.card)
        } header: {
            Text(title).text(.small, weight: 600).foregroundStyle(Color.muted).textCase(nil)
        } footer: {
            Text(footer).text(.small).foregroundStyle(Color.muted)
        }
    }

    private func toggle(_ title: String, _ value: Binding<Bool>) -> some View {
        Toggle(isOn: value) { Text(title).text(.body).foregroundStyle(Color.ink) }
    }

    private var versionText: String {
        if let version { return L("settings_version", version) }
        return versionLoaded ? L("settings_version_unavailable") : L("settings_version_loading")
    }

    private func update() {
        updating = true
        updateMessage = nil
        Task {
            do {
                let result = try await Extractor.shared.update()
                version = result.version
                updateMessage = result.changed ? L("settings_updated", result.version) : L("settings_up_to_date", result.version)
            } catch {
                updateMessage = L("settings_update_failed")
            }
            updating = false
        }
    }
}
