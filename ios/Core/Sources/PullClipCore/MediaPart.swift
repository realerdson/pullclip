import Foundation

/// One file the app's own downloader fetches for a download: the file itself, or its picture or
/// its sound when a site keeps them apart.
public struct MediaPart: Equatable, Sendable {
    public var url: String
    /// What the site wants with the request (user agent, cookies…). Kept in memory only.
    public var headers: [String: String]
    /// -1 when unknown.
    public var size: Int64
    /// The site slows down requests for more than this at once (YouTube, about tenfold), so the
    /// part is fetched in pieces of this size.
    public var chunkSize: Int64?

    public init(url: String, headers: [String: String] = [:], size: Int64 = -1, chunkSize: Int64? = nil) {
        self.url = url
        self.headers = headers
        self.size = size
        self.chunkSize = chunkSize
    }
}

/// How a download is cut into requests. It is saved next to the pieces, so after a pause or a
/// restart the finished ones are kept. It holds no links: those expire, and are found again.
public struct FetchPlan: Codable, Equatable, Sendable {
    public struct Part: Codable, Equatable, Sendable {
        public var size: Int64
        public var chunkSize: Int64?
    }

    public struct Piece: Equatable, Hashable, Sendable {
        public let part: Int
        public let index: Int
        /// The `Range` header; nil for a whole file.
        public let range: String?
        /// Bytes this piece must have; -1 when unknown.
        public let size: Int64
        public var fileName: String { "part\(part).\(index)" }
    }

    public var parts: [Part]

    public init(_ parts: [MediaPart]) {
        self.parts = parts.map { Part(size: $0.size, chunkSize: $0.size > 0 ? $0.chunkSize : nil) }
    }

    public var pieces: [Piece] {
        parts.enumerated().flatMap { number, part -> [Piece] in
            guard let chunk = part.chunkSize, chunk > 0, part.size > 0 else {
                return [Piece(part: number, index: 0, range: nil, size: part.size)]
            }
            return stride(from: 0, to: part.size, by: Int64.Stride(chunk)).enumerated().map { index, start in
                let end = min(start + chunk, part.size) - 1
                return Piece(part: number, index: index, range: "bytes=\(start)-\(end)", size: end - start + 1)
            }
        }
    }

    /// -1 unless every part says its size.
    public var totalBytes: Int64 { parts.contains { $0.size <= 0 } ? -1 : parts.reduce(0) { $0 + $1.size } }
}
