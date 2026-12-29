import AVFoundation
import Network
import UIKit

/// A small web server for the tests, on this Mac only: HEAD, GET and byte ranges.
final class MediaServer: @unchecked Sendable {
    struct File { var body: Data, type: String }

    private let listener: NWListener
    private let queue = DispatchQueue(label: "media-server")
    private var files: [String: File] = [:]
    /// Paths answered with this status, that many times.
    private var failures: [String: (status: Int, times: Int)] = [:]
    /// "GET /a.mp4 bytes=0-99", in order.
    private(set) var requests: [String] = []

    init() throws {
        let options = NWParameters.tcp
        options.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any)
        listener = try NWListener(using: options)
        let ready = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { if case .ready = $0 { ready.signal() } }
        listener.newConnectionHandler = { [weak self] connection in
            guard let self else { return }
            connection.start(queue: self.queue)
            self.read(connection, Data())
        }
        listener.start(queue: queue)
        _ = ready.wait(timeout: .now() + 10)
    }

    deinit { listener.cancel() }

    func add(_ path: String, _ body: Data, type: String) -> String {
        queue.sync { files[path] = File(body: body, type: type) }
        return "http://127.0.0.1:\(listener.port!.rawValue)\(path)"
    }

    func fail(_ path: String, status: Int, times: Int) { queue.sync { failures[path] = (status, times) } }
    var log: [String] { queue.sync { requests } }

    private func read(_ connection: NWConnection, _ earlier: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, done, error in
            guard let self, let data, error == nil else { return connection.cancel() }
            let head = earlier + data
            if let end = head.range(of: Data("\r\n\r\n".utf8)) {
                self.answer(connection, String(decoding: head[..<end.lowerBound], as: UTF8.self))
            } else if done { connection.cancel() } else { self.read(connection, head) }
        }
    }

    private func answer(_ connection: NWConnection, _ head: String) {
        let lines = head.components(separatedBy: "\r\n")
        let words = lines[0].split(separator: " ").map(String.init)
        let method = words[0], path = words.count > 1 ? words[1] : "/"
        let range = lines.first { $0.lowercased().hasPrefix("range:") }.map { $0.dropFirst(6).trimmingCharacters(in: .whitespaces) }
        requests.append([method, path, range].compactMap { $0 }.joined(separator: " "))

        var status = "200 OK", fields = ["Connection: close", "Accept-Ranges: bytes"], body = Data()
        if let failure = failures[path], failure.times > 0, method == "GET" {
            failures[path]!.times -= 1
            status = "\(failure.status) Error"
        } else if let file = files[path] {
            fields.append("Content-Type: \(file.type)")
            body = file.body
            if let range, let dash = range.firstIndex(of: "-"), let equals = range.firstIndex(of: "=") {
                let from = Int(range[range.index(after: equals)..<dash]) ?? 0
                let to = min(Int(range[range.index(after: dash)...]) ?? Int.max, body.count - 1)
                status = "206 Partial Content"
                fields.append("Content-Range: bytes \(from)-\(to)/\(body.count)")
                body = body.subdata(in: from..<(to + 1))
            }
        } else { status = "404 Not Found" }
        fields.append("Content-Length: \(body.count)")
        var answer = Data("HTTP/1.1 \(status)\r\n\(fields.joined(separator: "\r\n"))\r\n\r\n".utf8)
        if method != "HEAD" { answer += body }
        connection.send(content: answer, completion: .contentProcessed { _ in connection.cancel() })
    }
}

/// Small real media files.
enum TestMedia {
    static func folder() -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try! FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    /// A chord, as AAC in an M4A.
    static func sound(_ file: URL, seconds: Double = 3) throws {
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44100, AVNumberOfChannelsKey: 2]
        let output = try AVAudioFile(forWriting: file, settings: settings)
        // A second of it, again and again: working out every sample of a long one takes minutes.
        let frames = AVAudioFrameCount(44100)
        let buffer = AVAudioPCMBuffer(pcmFormat: output.processingFormat, frameCapacity: frames)!
        buffer.frameLength = frames
        for channel in 0..<2 {
            for frame in 0..<Int(frames) {
                let turn: Double = 2 * Double.pi * Double(frame) / 44100
                let low: Double = sin(turn * 220), middle: Double = sin(turn * 277.2), high: Double = sin(turn * 329.6)
                buffer.floatChannelData![channel][frame] = Float((low + middle + high) * 0.1)
            }
        }
        for _ in 0..<Int(seconds) { try output.write(from: buffer) }
    }

    /// A moving picture without sound.
    static func video(_ file: URL, seconds: Double = 3, size: CGSize = CGSize(width: 640, height: 360)) async throws {
        let writer = try AVAssetWriter(outputURL: file, fileType: .mp4)
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: size.width, AVVideoHeightKey: size.height,
        ])
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: size.width, kCVPixelBufferHeightKey as String: size.height,
        ])
        writer.add(input)
        writer.startWriting()
        writer.startSession(atSourceTime: .zero)
        for frame in 0..<Int(seconds * 15) {
            while !input.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 5_000_000) }
            var buffer: CVPixelBuffer?
            CVPixelBufferPoolCreatePixelBuffer(nil, adaptor.pixelBufferPool!, &buffer)
            CVPixelBufferLockBaseAddress(buffer!, [])
            let context = CGContext(
                data: CVPixelBufferGetBaseAddress(buffer!), width: Int(size.width), height: Int(size.height), bitsPerComponent: 8,
                bytesPerRow: CVPixelBufferGetBytesPerRow(buffer!), space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
            )!
            draw(context, size, at: Double(frame) / (seconds * 15))
            CVPixelBufferUnlockBaseAddress(buffer!, [])
            adaptor.append(buffer!, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: 15))
        }
        input.markAsFinished()
        await writer.finishWriting()
        if let error = writer.error { throw error }
    }

    static func picture(hue: Double = 0.1) -> Data {
        let size = CGSize(width: 900, height: 1200)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.8) { draw($0.cgContext, size, at: hue) }
    }

    /// Hills under a sun.
    private static func draw(_ context: CGContext, _ size: CGSize, at time: Double) {
        func fill(_ hue: Double, _ brightness: Double) {
            context.setFillColor(UIColor(hue: hue.truncatingRemainder(dividingBy: 1), saturation: 0.55, brightness: brightness, alpha: 1).cgColor)
        }
        fill(0.55 + time * 0.3, 0.9)
        context.fill(CGRect(origin: .zero, size: size))
        fill(0.12, 1)
        context.fillEllipse(in: CGRect(x: size.width * (0.1 + 0.6 * time), y: size.height * 0.4, width: size.width / 5, height: size.width / 5))
        for hill in 0..<3 {
            fill(0.35 + time * 0.3, 0.6 - 0.15 * Double(hill))
            let left: Double = size.width * (Double(hill) * 0.4 - 0.3)
            context.fillEllipse(in: CGRect(x: left, y: -size.height * 0.3, width: size.width * 0.8, height: size.height * 0.6))
        }
    }
}
