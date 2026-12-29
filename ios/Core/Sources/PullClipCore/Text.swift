import Foundation

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
    /// The part before the first `mark`; the whole text when it isn't there.
    func before(_ mark: Character) -> String { firstIndex(of: mark).map { String(self[..<$0]) } ?? self }
    /// The part after the first `mark`; empty when it isn't there.
    func after(_ mark: Character) -> String { firstIndex(of: mark).map { String(self[index(after: $0)...]) } ?? "" }
    /// The part after the last `mark`; empty when it isn't there.
    func afterLast(_ mark: Character) -> String { lastIndex(of: mark).map { String(self[index(after: $0)...]) } ?? "" }
    func beforeLast(_ mark: Character) -> String { lastIndex(of: mark).map { String(self[..<$0]) } ?? self }
    func replacing(pattern: String, with replacement: String) -> String {
        replacingOccurrences(of: pattern, with: replacement, options: .regularExpression)
    }
    func containsAny(_ parts: String...) -> Bool { parts.contains { contains($0) } }
}

/// "1.4 MB" style sizes (1024-based), or "—" for unknown.
public func formatBytes(_ bytes: Int64, locale: Locale = .current) -> String {
    if bytes <= 0 { return "—" }
    let units = ["B", "KB", "MB", "GB"]
    var value = Double(bytes)
    var unit = 0
    while value >= 1024 && unit < units.count - 1 {
        value /= 1024
        unit += 1
    }
    return unit == 0 ? "\(bytes) B" : String(format: "%.1f", locale: locale, value) + " " + units[unit]
}

/// "3:07", or "1:02:03" from an hour on.
public func formatDuration(ms: Int64) -> String {
    let total = max(ms, 0) / 1000
    func two(_ n: Int64) -> String { n < 10 ? "0\(n)" : "\(n)" }
    let (hours, minutes, seconds) = (total / 3600, total % 3600 / 60, total % 60)
    return hours > 0 ? "\(hours):\(two(minutes)):\(two(seconds))" : "\(minutes):\(two(seconds))"
}

/// Whether `count` takes the singular in the app's languages: French and Portuguese count 0 as
/// singular too; English, Spanish and Swahili only 1.
public func isSingular(_ count: Int, language: String) -> Bool {
    let code = language.lowercased().prefix(2)
    return count == 1 || (count == 0 && (code == "fr" || code == "pt"))
}

/// Compares versions: "v1.2.0" > "1.1.9", "1.10" > "1.9", "1.2.0" > "1.2.0-beta", and yt-dlp's
/// "2026.12.12". Text that isn't a version is never newer.
public enum AppVersions {
    public static func isNewer(_ candidate: String, than current: String) -> Bool {
        guard let a = parse(candidate) else { return false }
        guard let b = parse(current) else { return true }
        for i in 0..<max(a.numbers.count, b.numbers.count) {
            let x = i < a.numbers.count ? a.numbers[i] : 0
            let y = i < b.numbers.count ? b.numbers[i] : 0
            if x != y { return x > y }
        }
        return !a.preRelease && b.preRelease
    }

    private static func parse(_ text: String) -> (numbers: [Int], preRelease: Bool)? {
        var core = text.trimmed
        if core.lowercased().hasPrefix("v") { core.removeFirst() }
        core = core.before("+")
        var numbers: [Int] = []
        for part in core.before("-").split(separator: ".", omittingEmptySubsequences: false) {
            guard let number = Int(part) else { return nil }
            numbers.append(number)
        }
        return numbers.isEmpty ? nil : (numbers, core.contains("-"))
    }
}
