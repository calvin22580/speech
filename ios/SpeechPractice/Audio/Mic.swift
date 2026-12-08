import AVFoundation
import SpeechCore

/// The microphone, used for two optional things a grown-up can switch on for a child: noticing that the child has said
/// something (voice trigger), and letting the child record themselves and listen back. The app never judges or keeps the
/// speech: sound is held in temporary files only while a word is on screen and is deleted straight afterwards.
final class Mic: NSObject, ObservableObject, AVAudioPlayerDelegate {
    enum State { case idle, listening, recording, playing }
    @Published private(set) var state = State.idle
    /// True while the sound coming in is above the room's background level (drives the little microphone on screen).
    @Published private(set) var loud = false
    /// True while there is a recording of this word to listen back to.
    @Published private(set) var hasTake = false

    private var recorder: AVAudioRecorder?
    private var player: AVAudioPlayer?
    private var timer: Timer?
    private let gate = VoiceGate()
    private var elapsedMs = 0
    private var onDone: (() -> Void)?
    private let url = FileManager.default.temporaryDirectory.appendingPathComponent("say-it.caf")
    /// The child's own recording of the word on screen.
    private let takeUrl = FileManager.default.temporaryDirectory.appendingPathComponent("my-go.caf")
    private static var sessionReady = false
    /// Set while a phone call, Siri or an alarm has paused the voice trigger, so it can start listening again afterwards.
    private var resumeListening: (() -> Void)?

    override init() {
        super.init()
        NotificationCenter.default.addObserver(self, selector: #selector(interrupted(_:)), name: AVAudioSession.interruptionNotification, object: nil)
    }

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

    private func start(_ newState: State, to file: URL, _ done: @escaping () -> Void) -> Bool {
        stop()
        resumeListening = nil
        guard Mic.allowed else { return false }
        Mic.prepareSession()
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 22_050, AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16]
        guard let r = try? AVAudioRecorder(url: file, settings: settings) else { return false }
        r.isMeteringEnabled = true
        guard r.record(forDuration: 31) else { return false }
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
    func listen(onHeard: @escaping () -> Void) -> Bool { start(.listening, to: url, onHeard) }

    /// Press to start: records the child until `stopRecording` (or half a minute, whichever comes first).
    @discardableResult
    func startRecording() -> Bool {
        stop()
        try? FileManager.default.removeItem(at: takeUrl)
        hasTake = false
        return start(.recording, to: takeUrl) {}
    }

    /// Press to stop. The recording is kept to listen back to until the word is finished.
    func stopRecording() {
        guard state == .recording else { return }
        stop()
    }

    /// Plays the child's recording. It can be played as many times as they like.
    func playTake(then: (() -> Void)? = nil) {
        stop()
        guard hasTake, let p = try? AVAudioPlayer(contentsOf: takeUrl) else { then?(); return }
        p.delegate = self
        p.volume = 1
        player = p
        onDone = then
        state = .playing
        if !p.play() { finish() }
    }

    private func tick() {
        guard let r = recorder else { return }
        r.updateMeters()
        elapsedMs += 50
        let finished = gate.feed(Double(r.averagePower(forChannel: 0)), ms: 50)
        if loud != gate.loud { loud = gate.loud }
        switch state {
        case .listening:
            if finished { let done = onDone; stop(); done?() }
        case .recording:
            if elapsedMs >= 30_000 { stop() }
        default: break
        }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) { finish() }

    /// A phone call, Siri or an alarm takes the microphone and speaker. Recording stops (what was recorded so far is
    /// kept), listening back counts as finished, and the voice trigger starts listening again once the interruption ends.
    @objc private func interrupted(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        DispatchQueue.main.async {
            switch type {
            case .began:
                switch self.state {
                case .listening:
                    self.resumeListening = self.onDone
                    self.stop()
                case .recording:
                    self.stop()
                case .playing:
                    self.finish()
                case .idle:
                    break
                }
            case .ended:
                if let resume = self.resumeListening {
                    self.resumeListening = nil
                    try? AVAudioSession.sharedInstance().setActive(true)
                    self.listen(onHeard: resume)
                }
            @unknown default:
                break
            }
        }
    }

    private func finish() {
        let done = onDone
        stop()
        done?()
    }

    /// Stops listening, recording or playing. A finished recording is kept.
    func stop() {
        let wasRecording = state == .recording
        timer?.invalidate(); timer = nil
        recorder?.stop(); recorder = nil
        player?.delegate = nil
        player?.stop(); player = nil
        onDone = nil
        try? FileManager.default.removeItem(at: url)
        if wasRecording { hasTake = FileManager.default.fileExists(atPath: takeUrl.path) }
        if state != .idle { state = .idle }
        if loud { loud = false }
    }

    /// Stops everything and deletes whatever was recorded.
    func cancel() {
        resumeListening = nil
        stop()
        try? FileManager.default.removeItem(at: takeUrl)
        if hasTake { hasTake = false }
    }

    deinit {
        timer?.invalidate()
        recorder?.stop()
        try? FileManager.default.removeItem(at: url)
        try? FileManager.default.removeItem(at: takeUrl)
    }
}
