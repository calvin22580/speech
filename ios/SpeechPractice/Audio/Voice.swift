import AVFoundation
import Foundation

enum Effect { case tap, pop, cheer }

/**
 Spoken prompts and sound effects (UX-01, spec 9.4). Until the voice actor's recordings exist, words are spoken by the
 device's British English voice. The audio session uses .playback so the app is heard even with the silent switch on.
 */
final class Voice: NSObject, AVSpeechSynthesizerDelegate {
    private let synth = AVSpeechSynthesizer()
    private var onDone: (() -> Void)?
    private var current: AVSpeechUtterance?
    private var fallback: DispatchWorkItem?
    private var players: [Effect: AVAudioPlayer] = [:]
    var voiceVolume: Double = 1
    var effectsVolume: Double = 0.7

    override init() {
        super.init()
        synth.delegate = self
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio, options: [.duckOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        players[.tap] = Voice.player(Voice.tone([(880, 0.06)]))
        players[.pop] = Voice.player(Voice.tone([(660, 0.05), (990, 0.08)]))
        players[.cheer] = Voice.player(Voice.tone([(523, 0.12), (659, 0.12), (784, 0.12), (1047, 0.25)]))
    }

    private lazy var voice: AVSpeechSynthesisVoice? = {
        let gb = AVSpeechSynthesisVoice.speechVoices().filter { $0.language == "en-GB" }
        return gb.first(where: { $0.quality == .enhanced }) ?? gb.first ?? AVSpeechSynthesisVoice(language: "en-GB")
    }()

    /// Speaks `text`, then calls `onDone` (on the main thread). A new call interrupts the previous one.
    func speak(_ text: String, onDone: (() -> Void)? = nil) {
        stop()
        self.onDone = onDone
        let u = AVSpeechUtterance(string: text)
        u.voice = voice
        u.rate = AVSpeechUtteranceDefaultSpeechRate * 0.85
        u.volume = Float(voiceVolume)
        current = u
        synth.speak(u)
        // If no voice is installed or speech fails silently, carry on anyway.
        let work = DispatchWorkItem { [weak self] in self?.finish() }
        fallback = work
        DispatchQueue.main.asyncAfter(deadline: .now() + max(2.5, Double(text.count) * 0.12), execute: work)
    }

    func stop() {
        fallback?.cancel()
        fallback = nil
        onDone = nil
        if synth.isSpeaking { synth.stopSpeaking(at: .immediate) }
    }

    private func finish() {
        fallback?.cancel()
        fallback = nil
        let cb = onDone
        onDone = nil
        cb?()
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { if utterance === self.current { self.finish() } }
    }

    func effect(_ e: Effect) {
        guard let p = players[e] else { return }
        p.volume = Float(effectsVolume)
        p.currentTime = 0
        p.play()
    }

    // Placeholder effects: short synthesised tones, replaced by designed sounds before release.
    private static func player(_ data: Data) -> AVAudioPlayer? {
        let p = try? AVAudioPlayer(data: data)
        p?.prepareToPlay()
        return p
    }

    private static func tone(_ notes: [(Double, Double)]) -> Data {
        let rate = 22_050.0
        var samples: [Int16] = []
        for (freq, secs) in notes {
            let n = Int(rate * secs)
            for i in 0..<n {
                let t = Double(i) / rate
                let env = min(1, Double(i) / 200) * min(1, Double(n - i) / 400)
                samples.append(Int16(sin(2 * .pi * freq * t) * env * 9000))
            }
        }
        var d = Data()
        func u32(_ v: UInt32) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 4)) }
        func u16(_ v: UInt16) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 2)) }
        let byteCount = UInt32(samples.count * 2)
        d.append(contentsOf: Array("RIFF".utf8)); u32(36 + byteCount); d.append(contentsOf: Array("WAVE".utf8))
        d.append(contentsOf: Array("fmt ".utf8)); u32(16); u16(1); u16(1); u32(UInt32(rate)); u32(UInt32(rate) * 2); u16(2); u16(16)
        d.append(contentsOf: Array("data".utf8)); u32(byteCount)
        for s in samples { u16(UInt16(bitPattern: s)) }
        return d
    }
}
