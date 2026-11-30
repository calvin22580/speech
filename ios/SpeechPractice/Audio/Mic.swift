import AVFoundation
import SpeechCore

/// The microphone, used for two optional things a grown-up can switch on for a child: noticing that the child has said
/// something (voice trigger), and letting the child hear themselves back. The app never judges or keeps the speech:
/// sound is held in one temporary file only while a word is on screen and is deleted straight afterwards.
final class Mic: NSObject, ObservableObject, AVAudioPlayerDelegate {
    enum State { case idle, listening, recording, playing }
    @Published private(set) var state = State.idle
    /// True while the sound coming in is above the room's background level (drives the little microphone on screen).
    @Published private(set) var loud = false

    private var recorder: AVAudioRecorder?
    private var player: AVAudioPlayer?
    private var timer: Timer?
    private let gate = VoiceGate()
    private var elapsedMs = 0
    private var onDone: (() -> Void)?
    private let url = FileManager.default.temporaryDirectory.appendingPathComponent("say-it.caf")
    private static var sessionReady = false

    static var allowed: Bool { AVAudioSession.sharedInstance().recordPermission == .granted }

    /// Asks for the microphone the first time; afterwards answers straight away.
    static func ask(_ done: @escaping (Bool) -> Void) {
        AVAudioSession.sharedInstance().requestRecordPermission { ok in DispatchQueue.main.async { done(ok) } }
    }

    /// Playing and recording together, through the loudspeaker. Set once per game so sound does not hiccup between words.
    private static func prepareSession() {
        if sessionReady { return }
        let s = AVAudioSession.sharedInstance()
        try? s.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetooth])
        try? s.setActive(true)
        sessionReady = true
    }

    /// Back to ordinary playback when the game is over.
    static func restoreSession() {
        guard sessionReady else { return }
        sessionReady = false
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.duckOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    private func start(_ newState: State, _ done: @escaping () -> Void) -> Bool {
        cancel()
        guard Mic.allowed else { return false }
        Mic.prepareSession()
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 22_050, AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16]
        guard let r = try? AVAudioRecorder(url: url, settings: settings) else { return false }
        r.isMeteringEnabled = true
        guard r.record(forDuration: 20) else { return false }
        recorder = r
        gate.reset()
        elapsedMs = 0
        onDone = done
        state = newState
        let t = Timer(timeInterval: 0.05, repeats: true) { [weak self] _ in self?.tick() }
        RunLoop.main.add(t, forMode: .common)
        timer = t
        return true
    }

    /// Voice trigger: calls `onHeard` once someone has spoken and then paused. Keeps listening until then or until cancelled.
    @discardableResult
    func listen(onHeard: @escaping () -> Void) -> Bool { start(.listening, onHeard) }

    /// Record and play back: records one go at the word (it stops by itself after a pause), plays it back, then calls `then`.
    @discardableResult
    func record(then: @escaping () -> Void) -> Bool { start(.recording, then) }

    private func tick() {
        guard let r = recorder else { return }
        r.updateMeters()
        elapsedMs += 50
        let finished = gate.feed(Double(r.averagePower(forChannel: 0)), ms: 50)
        if loud != gate.loud { loud = gate.loud }
        switch state {
        case .listening:
            if finished { let done = onDone; cancel(); done?() }
        case .recording:
            // Stops after the word and a pause, after 6 seconds, or after 3 seconds if nothing has been said.
            if finished || elapsedMs >= 6000 || (!gate.heard && elapsedMs >= 3000) { playBack() }
        default: break
        }
    }

    private func playBack() {
        let heard = gate.heard
        timer?.invalidate(); timer = nil
        recorder?.stop(); recorder = nil
        loud = false
        guard heard, let p = try? AVAudioPlayer(contentsOf: url) else { finish(); return }
        p.delegate = self
        p.volume = 1
        player = p
        state = .playing
        if !p.play() { finish() }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) { finish() }

    private func finish() {
        let done = onDone
        cancel()
        done?()
    }

    /// Stops everything and deletes whatever was recorded.
    func cancel() {
        timer?.invalidate(); timer = nil
        recorder?.stop(); recorder = nil
        player?.delegate = nil
        player?.stop(); player = nil
        onDone = nil
        try? FileManager.default.removeItem(at: url)
        if state != .idle { state = .idle }
        if loud { loud = false }
    }

    deinit {
        timer?.invalidate()
        recorder?.stop()
        try? FileManager.default.removeItem(at: url)
    }
}
