import Foundation
import PullClipCore

/// A text in the phone's language. The keys are the Android app's (scripts/make_strings.py).
func L(_ key: String, _ arguments: CVarArg...) -> String { localized(key, arguments) }

/// A text that depends on a number, which is its first argument.
func Lp(_ key: String, _ count: Int, _ more: CVarArg...) -> String {
    let language = Bundle.main.preferredLocalizations.first ?? "en"
    return localized(key + (isSingular(count, language: language) ? ".one" : ".other"), [count] + more)
}

private func localized(_ key: String, _ arguments: [CVarArg]) -> String {
    let format = Bundle.main.localizedString(forKey: key, value: nil, table: nil)
    return arguments.isEmpty ? format.replacingOccurrences(of: "%%", with: "%") : String(format: format, locale: .current, arguments: arguments)
}

extension Error {
    /// What to tell the user when a download couldn't start.
    var userMessage: String {
        switch self as? DownloadError {
        case .invalidLink: return L("error_invalid_link")
        case .extractFailed(let reason, _): return reason.userMessage
        case .notMedia(let type): return L("error_not_media", type)
        case .unreachable: return L("error_unreachable")
        case .http(let status): return L("error_http", status)
        case .alreadyDownloading: return L("error_already_downloading")
        case .alreadyDownloaded: return L("error_already_downloaded")
        case .notEnoughSpace(let needed, let available): return L("error_not_enough_space", formatBytes(needed), formatBytes(available))
        case .storageFull: return L("note_storage_full")
        case nil: return L("error_start_failed")
        }
    }
}

extension DownloadNote {
    /// Why a download is waiting or failed.
    var userMessage: String {
        switch self {
        case .serverBusy: return L("note_server_busy")
        case .connectionLost: return L("note_connection_lost")
        case .waitingToResume: return L("note_waiting_to_resume")
        case .storageFull: return L("note_storage_full")
        case .noData: return L("note_no_data")
        case .networkFailed: return L("note_network_failed")
        case .unexpected: return L("note_unexpected")
        case .extract(let reason): return reason.userMessage
        case .http(let status): return L("error_http", status)
        }
    }
}

extension ExtractFailure {
    var userMessage: String {
        switch self {
        case .loginRequired: return L("extract_login")
        case .privatePost: return L("extract_private")
        case .ageRestricted: return L("extract_age")
        case .region: return L("extract_region")
        case .unavailable: return L("extract_unavailable")
        case .rateLimited: return L("extract_rate_limited")
        case .noFile: return L("extract_no_file")
        case .unsupported: return L("extract_unsupported")
        case .other: return L("extract_other")
        }
    }
}
