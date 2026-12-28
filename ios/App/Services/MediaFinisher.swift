import AVFoundation
import PullClipCore

/// Turns what was fetched into the file to save: joins picture and sound into an MP4, takes the
/// sound out of a video as M4A, or converts it to MP3. Only MP3 is encoded again.
enum MediaFinisher {
    static func finish(_ parts: [URL], options: DownloadOptions, in folder: URL) async throws -> URL {
        var tracks: [(part: URL, picture: AVAssetTrack?, sound: AVAssetTrack?)] = []
        // A track doesn't keep its file open by itself.
        let assets = parts.map { AVURLAsset(url: $0) }
        defer { withExtendedLifetime(assets) {} }
        for (part, asset) in zip(parts, assets) {
            let picture = try? await asset.loadTracks(withMediaType: .video).first
            let sound = try? await asset.loadTracks(withMediaType: .audio).first
            tracks.append((part, picture, sound))
        }
        let sound = tracks.compactMap(\.sound).first
        if options.audioOnly {
            guard let sound else {
                // Sound iPhones can't read (WebM, MPEG-TS), or none at all.
                throw DownloadError.extractFailed(parts.isEmpty ? .noFile : .unsupported, detail: "no readable sound")
            }
            if options.mp3 { return try await convertToMP3(sound, to: folder.appendingPathComponent("joined.mp3")) }
            // Already a sound file.
            if parts.count == 1, tracks[0].picture == nil { return parts[0] }
            return try await join([sound], to: folder.appendingPathComponent("joined.m4a"), type: .m4a)
        }
        // One ready file, whatever it is: joining has nothing to add.
        if parts.count == 1 {
            if tracks[0].picture == nil && isTransportStream(parts[0]) {
                throw DownloadError.extractFailed(.unsupported, detail: "MPEG-TS")
            }
            return parts[0]
        }
        guard let picture = tracks.compactMap(\.picture).first else {
            throw DownloadError.extractFailed(.unsupported, detail: "no readable picture")
        }
        return try await join([picture, sound].compactMap { $0 }, to: folder.appendingPathComponent("joined.mp4"), type: .mp4)
    }

    /// Copies the tracks into one file without re-encoding.
    private static func join(_ tracks: [AVAssetTrack], to output: URL, type: AVFileType) async throws -> URL {
        let composition = AVMutableComposition()
        do {
            for track in tracks {
                guard let copy = composition.addMutableTrack(withMediaType: track.mediaType, preferredTrackID: kCMPersistentTrackID_Invalid)
                else { throw DownloadError.extractFailed(.unsupported, detail: "track") }
                let (range, transform) = try await track.load(.timeRange, .preferredTransform)
                try copy.insertTimeRange(range, of: track, at: .zero)
                if track.mediaType == .video { copy.preferredTransform = transform }
            }
        } catch {
            throw DownloadError.extractFailed(.unsupported, detail: "couldn't read a part")
        }
        // The sound alone can't pass through to M4A in every case; this preset writes AAC then.
        for preset in type == .m4a ? [AVAssetExportPresetPassthrough, AVAssetExportPresetAppleM4A] : [AVAssetExportPresetPassthrough] {
            try? FileManager.default.removeItem(at: output)
            guard let export = AVAssetExportSession(asset: composition, presetName: preset) else { continue }
            export.outputURL = output
            export.outputFileType = type
            export.shouldOptimizeForNetworkUse = false
            await export.export()
            if export.status == .completed { return output }
            if Task.isCancelled { throw CancellationError() }
            if let error = export.error, isStorageFull(error) || (error as? AVError)?.code == .diskFull { throw DownloadError.storageFull }
        }
        throw DownloadError.extractFailed(.unsupported, detail: "couldn't join the parts")
    }

    /// LAME at 192 kbit/s, as on Android.
    private static func convertToMP3(_ track: AVAssetTrack, to output: URL) async throws -> URL {
        let formats = try await track.load(.formatDescriptions)
        let source = formats.first.flatMap { CMAudioFormatDescriptionGetStreamBasicDescription($0)?.pointee }
        // LAME takes one or two channels, and MP3 goes up to 48 kHz.
        let channels = min(max(Int(source?.mChannelsPerFrame ?? 2), 1), 2)
        let rates: [Double] = [48000, 44100, 32000, 24000, 22050, 16000]
        let rate = rates.contains(source?.mSampleRate ?? 0) ? source!.mSampleRate : 44100
        guard let asset = track.asset, let reader = try? AVAssetReader(asset: asset),
              let encoder = PCMP3Encoder(sampleRate: Int32(rate), channels: Int32(channels)) else {
            throw DownloadError.extractFailed(.unsupported, detail: "couldn't convert")
        }
        let sound = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: rate, AVNumberOfChannelsKey: channels,
            AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false,
        ])
        reader.add(sound)
        try? FileManager.default.removeItem(at: output)
        FileManager.default.createFile(atPath: output.path, contents: nil)
        let file = try FileHandle(forWritingTo: output)
        defer { try? file.close() }
        guard reader.startReading() else { throw DownloadError.extractFailed(.unsupported, detail: "couldn't read the sound") }
        while let sample = sound.copyNextSampleBuffer() {
            try Task.checkCancellation()
            guard let block = CMSampleBufferGetDataBuffer(sample) else { continue }
            let samples = try block.dataBytes()
            let mp3 = samples.withUnsafeBytes { raw in
                encoder.encode(raw.bindMemory(to: Int16.self).baseAddress!, frames: Int32(samples.count / (2 * channels)))
            }
            guard let mp3 else { throw DownloadError.extractFailed(.other, detail: "LAME failed") }
            try file.write(contentsOf: mp3)
        }
        guard reader.status == .completed, let rest = encoder.finish() else {
            throw DownloadError.extractFailed(.unsupported, detail: "couldn't read the sound")
        }
        try file.write(contentsOf: rest)
        return output
    }

    /// Some sites' streams come as MPEG-TS, which iPhones only play over the network.
    private static func isTransportStream(_ file: URL) -> Bool {
        guard let handle = try? FileHandle(forReadingFrom: file), let head = try? handle.read(upToCount: 189), head.count == 189 else { return false }
        return head[head.startIndex] == 0x47 && head[head.startIndex + 188] == 0x47
    }

    static func durationMs(_ file: URL) async -> Int64? {
        guard let duration = try? await AVURLAsset(url: file).load(.duration), duration.isNumeric, duration.seconds > 0 else { return nil }
        return Int64(duration.seconds * 1000)
    }
}
