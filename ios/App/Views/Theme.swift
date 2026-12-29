import CoreText
import PullClipCore
import SwiftUI

extension Color {
    /// 0xRRGGBB for light and for dark mode.
    init(light: UInt32, dark: UInt32) {
        self.init(uiColor: UIColor { UIColor(rgb: $0.userInterfaceStyle == .dark ? dark : light) })
    }

    static let brandPurple = Color(light: 0x7E22CE, dark: 0xA855F7)
    static let brandPink = Color(light: 0xEC4899, dark: 0xF472B6)
    static let page = Color(light: 0xFAF8FC, dark: 0x12071F)
    static let card = Color(light: 0xFFFFFF, dark: 0x1A0B2E)
    static let field = Color(light: 0xF1ECF7, dark: 0x291642)
    static let ink = Color(light: 0x1A1026, dark: 0xF4EEFA)
    static let muted = Color(light: 0x6B5B7B, dark: 0xB5A6C6)
    static let outline = Color(light: 0xD6CCE2, dark: 0x4A3463)
    static let hairline = Color(light: 0xE7E0EF, dark: 0x33214A)
    static let tint = Color(light: 0xF3E8FF, dark: 0x3B1A5C)
    static let success = Color(light: 0x16A34A, dark: 0x4ADE80)
    static let danger = Color(light: 0xDC2626, dark: 0xF87171)
}

extension UIColor {
    convenience init(rgb: UInt32) {
        self.init(red: CGFloat(rgb >> 16 & 255) / 255, green: CGFloat(rgb >> 8 & 255) / 255, blue: CGFloat(rgb & 255) / 255, alpha: 1)
    }
}

extension LinearGradient {
    static let brand = gradient(0x7E22CE, 0xEC4899)
    static let audio = gradient(0xEC4899, 0xA855F7)

    private static func gradient(_ from: UInt32, _ to: UInt32) -> LinearGradient {
        LinearGradient(colors: [Color(uiColor: UIColor(rgb: from)), Color(uiColor: UIColor(rgb: to))], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
}

/// DM Sans, the Android app's typeface, at the text size the user chose in iOS.
enum DMSans {
    static func font(_ size: CGFloat, _ weight: CGFloat) -> UIFont {
        let axes: [Int: CGFloat] = [0x7767_6874: weight, 0x6F70_737A: min(max(size, 9), 40)] // "wght", "opsz"
        let variations = UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String)
        return UIFont(descriptor: UIFontDescriptor(fontAttributes: [.name: "DMSans-9ptRegular", variations: axes]), size: size)
    }
}

private struct DMSansModifier: ViewModifier {
    let size: CGFloat
    let weight: CGFloat
    @Environment(\.dynamicTypeSize) private var typeSize

    func body(content: Content) -> some View {
        let traits = UITraitCollection(preferredContentSizeCategory: UIContentSizeCategory(typeSize))
        let scaled = UIFontMetrics(forTextStyle: .body).scaledValue(for: size, compatibleWith: traits)
        content.font(Font(DMSans.font(scaled, weight)))
    }
}

enum TextStyle {
    case headline, title, section, rowTitle, body, label, small, tiny

    var size: CGFloat {
        switch self {
        case .headline: return 28
        case .title: return 22
        case .section: return 18
        case .rowTitle, .body: return 16
        case .label: return 14
        case .small: return 13
        case .tiny: return 11
        }
    }

    var weight: CGFloat {
        switch self {
        case .headline, .title, .section: return 700
        case .rowTitle, .label, .tiny: return 600
        case .body, .small: return 400
        }
    }
}

extension View {
    func text(_ style: TextStyle, weight: CGFloat? = nil) -> some View {
        modifier(DMSansModifier(size: style.size, weight: weight ?? style.weight))
    }

    /// White card with a hairline border: the app's basic container.
    func card(padding: CGFloat = 14) -> some View {
        self.padding(padding)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Color.hairline))
            .shadow(color: .black.opacity(0.04), radius: 2, y: 1)
    }

    func pageBackground() -> some View { background(Color.page.ignoresSafeArea()) }
}
