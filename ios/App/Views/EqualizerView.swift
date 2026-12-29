import PullClipCore
import SwiftUI

struct EqualizerView: View {
    @EnvironmentObject private var player: MusicPlayer
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    Toggle(isOn: $player.sound.enabled) { Text(L("equalizer")).text(.rowTitle).foregroundStyle(Color.ink) }.card()
                    Group {
                        presets
                        bands
                        bass
                    }
                    .disabled(!player.sound.enabled)
                    .opacity(player.sound.enabled ? 1 : 0.45)
                }
                .padding(16)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
            }
            .pageBackground()
            .navigationTitle(L("equalizer"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L("equalizer_reset")) { player.sound = SoundSettings() } }
                ToolbarItem(placement: .confirmationAction) { Button(L("done")) { dismiss() } }
            }
        }
    }

    private var presets: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if player.sound.preset == nil { Chip(title: L("equalizer_custom"), selected: true) {} }
                ForEach(SoundSettings.presets, id: \.name) { preset in
                    Chip(title: preset.name, selected: preset.name == player.sound.preset) { player.sound.gains = preset.gains }
                }
            }
        }
    }

    private var bands: some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(SoundSettings.frequencies.indices, id: \.self) { band in
                VStack(spacing: 8) {
                    Text(String(format: "%+.0f", player.sound.gains[band])).text(.small, weight: 500).monospacedDigit()
                    BandSlider(value: $player.sound.gains[band], label: L("equalizer_band", name(band)))
                    Text(name(band)).text(.small)
                }
                .foregroundStyle(Color.muted)
                .frame(maxWidth: .infinity)
            }
        }
        .card()
    }

    private func name(_ band: Int) -> String {
        let hertz = SoundSettings.frequencies[band]
        return hertz >= 1000 ? "\((Double(hertz) / 1000).formatted(.number.precision(.fractionLength(0...1)))) kHz" : "\(Int(hertz)) Hz"
    }

    private var bass: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(L("equalizer_bass")).text(.rowTitle).foregroundStyle(Color.ink)
            Text(L("equalizer_bass_body")).text(.small).foregroundStyle(Color.muted)
            Slider(value: $player.sound.bass, in: 0...1).accessibilityLabel(L("equalizer_bass"))
        }
        .card()
    }
}

/// An upright slider, from -12 to +12 dB.
private struct BandSlider: View {
    @Binding var value: Float
    let label: String
    private let range = SoundSettings.maxGain

    var body: some View {
        GeometryReader { box in
            let height = box.size.height - 24
            let at = CGFloat(1 - (value + range) / (2 * range)) * height
            ZStack(alignment: .top) {
                Capsule().fill(Color.field).frame(width: 6)
                Capsule().fill(LinearGradient.brand).frame(width: 6, height: box.size.height - at - 12).offset(y: at + 12)
                Circle().fill(Color.card).overlay(Circle().strokeBorder(Color.brandPurple, lineWidth: 3)).frame(width: 24, height: 24).offset(y: at)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).onChanged { drag in
                let part = min(max((drag.location.y - 12) / height, 0), 1)
                value = (Float(1 - part) * 2 * range - range).rounded()
            })
        }
        .frame(height: 180)
        .accessibilityElement()
        .accessibilityLabel(label)
        .accessibilityValue(String(format: "%+.0f dB", value))
        .accessibilityAdjustableAction { value = min(max(value + ($0 == .increment ? 1 : -1), -range), range) }
    }
}
