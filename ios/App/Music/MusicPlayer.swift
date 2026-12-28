import AVFoundation
import MediaPlayer
import PullClipCore

/// Plays songs, also in the background, with controls on the lock screen and from headphones.
/// Built on AVAudioEngine, because the equalizer needs the sound on its way out.
@MainActor
final class MusicPlayer: ObservableObject {
    @Published private(set) var queue = PlayQueue()
    @Published private(set) var isPlaying = false
    @Published private(set) var duration: Double = 0
    @Published var sound: SoundSettings { didSet { applySound(); soundFile.save(sound) } }

    private let artwork: ArtworkStore
    private let soundFile = JSONFile<SoundSettings>("sound.json")
    private let engine = AVAudioEngine()
    private let node = AVAudioPlayerNode()
    /// The equalizer's bands, then the bass boost.
    private let equalizer = AVAudioUnitEQ(numberOfBands: SoundSettings.frequencies.count + 1)
    private var file: AVAudioFile?
    /// Where in the file the node was told to start, in frames.
    private var startFrame: AVAudioFramePosition = 0
    /// Goes up with every start or stop: the end of an earlier one must not skip a song.
    private var run = 0
    private var pausedByInterruption = false
    private var endedWhilePaused = false
    private var connected = false
    private var format: AVAudioFormat?
    private var observers: [NSObjectProtocol] = []

    var current: Track? { queue.current }

    init(artwork: ArtworkStore) {
        self.artwork = artwork
        sound = soundFile.load() ?? SoundSettings()
    }

    // MARK: What the user can do

    func play(_ tracks: [Track], startAt index: Int = 0, shuffled: Bool = false) {
        queue.play(tracks, startAt: index, shuffled: shuffled)
        load(andPlay: true)
    }

    func togglePlayPause() { isPlaying ? pause() : resume() }

    func next() { queue.advance(automatic: false) ? load(andPlay: true) : seek(to: duration) }

    /// Back to the start of the song, or in its first seconds to the one before.
    func previous() {
        if position > 3 { return seek(to: 0) }
        queue.goBack()
        load(andPlay: true)
    }

    func skip(to index: Int) {
        queue.skip(to: index)
        load(andPlay: true)
    }

    func toggleShuffle() { queue.setShuffle(!queue.shuffle) }
    func cycleRepeat() { queue.repeatMode = queue.repeatMode.next }

    func playNext(_ track: Track) { add { $0.playNext(track) } }
    func addToQueue(_ track: Track) { add { $0.append(track) } }

    private func add(_ change: (inout PlayQueue) -> Void) {
        let wasEmpty = queue.current == nil
        change(&queue)
        if wasEmpty { load(andPlay: true) }
    }

    func remove(at index: Int) {
        guard queue.remove(at: index) else { return }
        queue.current == nil ? stop() : load(andPlay: isPlaying)
    }

    func moveInQueue(from: Int, to: Int) { queue.move(from: from, to: to) }

    func stop() {
        run += 1
        noting?.cancel()
        node.stop()
        engine.stop()
        file = nil
        isPlaying = false
        duration = 0
        queue.clear()
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    /// A deleted download must not stay in the queue.
    func forget(_ id: String) {
        while let index = queue.tracks.firstIndex(where: { $0.id == id }) { remove(at: index) }
    }

    /// Whether the player can read this file; iOS has no decoder for WebM or OGG sound.
    static func canPlay(_ file: URL) -> Bool { (try? AVAudioFile(forReading: file)) != nil }

    // MARK: Position, in seconds

    var position: Double {
        guard let file else { return 0 }
        let rate = file.processingFormat.sampleRate
        var frames = startFrame
        if let time = node.lastRenderTime, let played = node.playerTime(forNodeTime: time) { frames += max(played.sampleTime, 0) }
        else { frames = pausedFrame ?? startFrame }
        return min(Double(frames) / rate, duration)
    }

    /// The node forgets its position when the engine stops, so it is noted twice a second.
    private var pausedFrame: AVAudioFramePosition?
    private var noting: Task<Void, Never>?

    private func notePosition() {
        noting?.cancel()
        noting = Task { [weak self] in
            while !Task.isCancelled, let self, self.isPlaying, let file = self.file {
                self.pausedFrame = AVAudioFramePosition(self.position * file.processingFormat.sampleRate)
                try? await Task.sleep(nanoseconds: 500_000_000)
            }
        }
    }

    func seek(to seconds: Double) {
        guard let file else { return }
        startFrame = AVAudioFramePosition(min(max(seconds, 0), duration) * file.processingFormat.sampleRate)
        pausedFrame = startFrame
        schedule()
        if isPlaying { node.play() }
        showNowPlaying()
    }

    // MARK: The engine

    private func load(andPlay play: Bool, skipped: Int = 0) {
        guard let track = queue.current else { return stop() }
        run += 1
        node.stop()
        noting?.cancel()
        do {
            let url = track.filePath.map(AppFolders.url) ?? URL(string: track.id)
            guard let url else { throw URLError(.badURL) }
            let new = try AVAudioFile(forReading: url)
            connect(new.processingFormat)
            file = new
            duration = Double(new.length) / new.processingFormat.sampleRate
            startFrame = 0
            pausedFrame = 0
            schedule()
            if play { resume() } else { showNowPlaying() }
            showCover(of: track)
        } catch {
            // A file that is gone or can't be read: on to the next, but not round for ever.
            file = nil
            guard skipped < queue.tracks.count, queue.repeatMode != .one, queue.advance(automatic: true) else {
                isPlaying = false
                duration = 0
                return
            }
            load(andPlay: play, skipped: skipped + 1)
        }
    }

    private func connect(_ format: AVAudioFormat) {
        if !connected {
            connected = true
            engine.attach(node)
            engine.attach(equalizer)
            applySound()
            listen()
        }
        guard format != self.format else { return }
        self.format = format
        engine.stop()
        engine.connect(node, to: equalizer, format: format)
        engine.connect(equalizer, to: engine.mainMixerNode, format: format)
    }

    /// Hands the node the rest of the file from `startFrame`.
    private func schedule() {
        guard let file else { return }
        run += 1
        endedWhilePaused = false
        let current = run
        node.stop()
        let left = file.length - startFrame
        guard left > 0 else {
            Task { if self.run == current { self.ended() } }
            return
        }
        node.scheduleSegment(file, startingFrame: startFrame, frameCount: AVAudioFrameCount(left), at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            Task { @MainActor in if let self, self.run == current { self.ended() } }
        }
    }

    private func ended() {
        // Paused in its last moment: the next song waits for Play.
        guard isPlaying else { return endedWhilePaused = true }
        if queue.advance(automatic: true) { return load(andPlay: true) }
        // The queue is over: ready to play its last song again.
        isPlaying = false
        startFrame = 0
        pausedFrame = 0
        schedule()
        showNowPlaying()
    }

    private func resume() {
        guard file != nil else { return load(andPlay: true) }
        if endedWhilePaused {
            if queue.advance(automatic: true) { return load(andPlay: true) }
            startFrame = 0
            pausedFrame = 0
            schedule()
        }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default)
            try session.setActive(true)
            if !engine.isRunning {
                try engine.start()
                // Whatever the node had was lost with the engine.
                startFrame = pausedFrame ?? startFrame
                schedule()
            }
            node.play()
            isPlaying = true
            notePosition()
        } catch {
            isPlaying = false
        }
        showNowPlaying()
    }

    func pause() {
        guard let file, isPlaying else { return }
        pausedFrame = AVAudioFramePosition(position * file.processingFormat.sampleRate)
        node.pause()
        isPlaying = false
        showNowPlaying()
    }

    private func applySound() {
        for (band, (frequency, gain)) in zip(equalizer.bands, zip(SoundSettings.frequencies, sound.gains)) {
            band.filterType = .parametric
            band.frequency = frequency
            band.bandwidth = 1.6
            band.gain = sound.enabled ? gain : 0
            band.bypass = false
        }
        let bass = equalizer.bands[SoundSettings.frequencies.count]
        bass.filterType = .lowShelf
        bass.frequency = 110
        bass.gain = sound.bassGain
        bass.bypass = false
        // Room for what is added, or loud songs would crackle.
        let most = max(sound.enabled ? sound.gains.max() ?? 0 : 0, sound.bassGain, 0)
        equalizer.globalGain = -most * 0.6
    }

    // MARK: The system

    private func listen() {
        let center = NotificationCenter.default
        func on(_ name: Notification.Name, _ object: Any? = nil, _ action: @escaping @MainActor (MusicPlayer, [AnyHashable: Any]) -> Void) {
            observers.append(center.addObserver(forName: name, object: object, queue: .main) { [weak self] note in
                let info = note.userInfo ?? [:]
                MainActor.assumeIsolated { if let self { action(self, info) } }
            })
        }
        on(AVAudioSession.interruptionNotification) { player, info in
            let began = info[AVAudioSessionInterruptionTypeKey] as? UInt == AVAudioSession.InterruptionType.began.rawValue
            if began {
                player.pausedByInterruption = player.isPlaying
                if player.isPlaying { player.pause() }
            } else if player.pausedByInterruption {
                player.pausedByInterruption = false
                let options = AVAudioSession.InterruptionOptions(rawValue: info[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
                if options.contains(.shouldResume) { player.resume() }
            }
        }
        // Headphones unplugged: the room shouldn't hear it.
        on(AVAudioSession.routeChangeNotification) { player, info in
            let reason = info[AVAudioSessionRouteChangeReasonKey] as? UInt
            if reason == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue, player.isPlaying { player.pause() }
        }
        // Another output (headphones, a speaker) stops the engine: go on where it was.
        on(.AVAudioEngineConfigurationChange, engine) { player, _ in
            guard player.file != nil else { return }
            player.startFrame = player.pausedFrame ?? player.startFrame
            player.schedule()
            if player.isPlaying { player.resume() }
        }

        let remote = MPRemoteCommandCenter.shared()
        func command(_ command: MPRemoteCommand, _ action: @escaping @MainActor (MusicPlayer, MPRemoteCommandEvent) -> Void) {
            command.addTarget { [weak self] event in
                MainActor.assumeIsolated { if let self { action(self, event) } }
                return .success
            }
        }
        command(remote.playCommand) { player, _ in player.resume() }
        command(remote.pauseCommand) { player, _ in player.pause() }
        command(remote.togglePlayPauseCommand) { player, _ in player.togglePlayPause() }
        command(remote.nextTrackCommand) { player, _ in player.next() }
        command(remote.previousTrackCommand) { player, _ in player.previous() }
        command(remote.changePlaybackPositionCommand) { player, event in
            if let event = event as? MPChangePlaybackPositionCommandEvent { player.seek(to: event.positionTime) }
        }
    }

    private func showNowPlaying() {
        guard let track = queue.current else { return }
        let center = MPNowPlayingInfoCenter.default()
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.title, MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position, MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
        ]
        info[MPMediaItemPropertyArtist] = track.artist
        info[MPMediaItemPropertyAlbumTitle] = track.album
        if center.nowPlayingInfo?[MPMediaItemPropertyTitle] as? String == track.title {
            info[MPMediaItemPropertyArtwork] = center.nowPlayingInfo?[MPMediaItemPropertyArtwork]
        }
        center.nowPlayingInfo = info
    }

    private func showCover(of track: Track) {
        Task {
            guard let image = await artwork.cover(track), queue.current == track else { return }
            MPNowPlayingInfoCenter.default().nowPlayingInfo?[MPMediaItemPropertyArtwork] = Self.nowPlayingArtwork(image)
        }
    }

    /// iOS asks for the picture on a queue of its own, so this can't belong to the main actor.
    private nonisolated static func nowPlayingArtwork(_ image: UIImage) -> MPMediaItemArtwork {
        MPMediaItemArtwork(boundsSize: image.size) { _ in image }
    }
}
