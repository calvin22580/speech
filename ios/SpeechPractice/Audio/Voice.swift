import AVFoundation
import Foundation
import UIKit

enum Effect: String, CaseIterable { case tap, pop, cheer, step, flip, ding, coin, munch, whoosh, slide, climb, sparkle, match, sticker, rattle }

/**
 Spoken prompts and sound effects (UX-01, spec 9.4). Words, sentences and instructions are pre-recorded in one British
 voice and shipped in the bundle (media/audio, looked up by the exact text). Anything without a recording, such as a
 child's name or an adult's custom word, falls back to the device's British English voice.
 The audio session uses .playback so the app is heard even with the silent switch on.
 */
final class Voice: NSObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    private let synth = AVSpeechSynthesizer()
    private var onDone: (() -> Void)?
    private var current: AVSpeechUtterance?
    private var fallback: DispatchWorkItem?
    private var effects: [Effect: AVAudioPlayer] = [:]
    private var manifest: [String: String] = [:]
    private var clip: AVAudioPlayer?
    private var queue: [URL] = []
    private var token = 0
    var voiceVolume: Double = 1
    var effectsVolume: Double = 0.7

    override init() {
        super.init()
        synth.delegate = self
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.duckOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        if let u = Media.shared.url("audio", "manifest.json"), let d = try? Data(contentsOf: u),
           let m = try? JSONDecoder().decode([String: String].self, from: d) {
            manifest = m
        }
        for e in Effect.allCases {
            if let u = Media.shared.url("sfx", e.rawValue + ".wav"), let p = try? AVAudioPlayer(contentsOf: u) {
                p.prepareToPlay()
                effects[e] = p
            }
        }
    }

    private lazy var voice: AVSpeechSynthesisVoice? = {
        let gb = AVSpeechSynthesisVoice.speechVoices().filter { $0.language == "en-GB" }
        // Only used for text with no recording. A woman's voice is preferred, to sit beside the recorded one, and the
        // best quality the device has installed.
        let women = gb.filter { $0.gender == .female }
        let pool = women.isEmpty ? gb : women
        return pool.first(where: { $0.quality == .premium }) ?? pool.first(where: { $0.quality == .enhanced }) ?? pool.first
            ?? AVSpeechSynthesisVoice(language: "en-GB")
    }()

    private func file(_ text: String) -> URL? {
        let key = text.trimmingCharacters(in: .whitespaces)
        if let f = manifest[key] ?? manifest[key.replacingOccurrences(of: "'", with: "’")] ?? manifest[key.replacingOccurrences(of: "’", with: "'")] {
            return Media.shared.url("audio", f)
        }
        return nil
    }

    /// A word recorded on its own, said at the end of a sentence ("cat!" in "It's a cat!", "cat?" in "Is it a cat?").
    private func fileWithoutStop(_ text: String) -> URL? {
        let bare = text.trimmingCharacters(in: CharacterSet(charactersIn: ".!? "))
        return bare == text ? nil : file(bare)
    }

    /// Recorded clips that together say `text`: the whole line, or a recorded opener ("I can see a") plus a recorded word.
    private func recorded(_ text: String) -> [URL]? {
        if let u = file(text) { return [u] }
        var idx = text.startIndex
        while let space = text[idx...].firstIndex(of: " ") {
            let left = String(text[..<space]), right = String(text[text.index(after: space)...])
            if let a = file(left), let b = file(right) ?? fileWithoutStop(right) { return [a, b] }
            idx = text.index(after: space)
        }
        return nil
    }

    /// True if `text` has a recording (used to decide whether a line can be spoken without the device voice).
    func hasRecording(_ text: String) -> Bool { recorded(text) != nil }

    /// Speaks `text`, then calls `onDone` (on the main thread). A new call interrupts the previous one.
    func speak(_ text: String, onDone: (() -> Void)? = nil) { speak(lines: [text], onDone: onDone) }

    /// Says one speech sound on its own, as the pure sound said once ("k", not "kay"), from its recording. Until a sound
    /// has been recorded the device voice says `fallback`.
    func speakSound(_ soundId: String, fallback: String, onDone: (() -> Void)? = nil) {
        let key = "sound:" + soundId
        speak(hasRecording(key) ? key : fallback, onDone: onDone)
    }

    /// Speaks several lines one after another.
    func speak(lines: [String], onDone: (() -> Void)? = nil) {
        stop()
        self.onDone = onDone
        var urls: [URL] = []
        for l in lines {
            guard let r = recorded(l) else { urls = []; break }
            urls += r
        }
        if !urls.isEmpty {
            queue = urls
            token += 1
            playNext()
            return
        }
        let text = lines.joined(separator: " ")
        let u = AVSpeechUtterance(string: text)
        u.voice = voice
        u.rate = AVSpeechUtteranceDefaultSpeechRate * 0.88
        u.pitchMultiplier = 1.08
        u.volume = Float(voiceVolume)
        current = u
        synth.speak(u)
        // If no voice is installed or speech fails silently, carry on anyway.
        let work = DispatchWorkItem { [weak self] in self?.finish() }
        fallback = work
        DispatchQueue.main.asyncAfter(deadline: .now() + max(2.5, Double(text.count) * 0.12), execute: work)
    }

    private func playNext() {
        guard !queue.isEmpty else { finish(); return }
        let url = queue.removeFirst()
        guard let p = try? AVAudioPlayer(contentsOf: url) else { playNext(); return }
        p.delegate = self
        p.volume = Float(voiceVolume)
        clip = p
        if !p.play() { playNext() }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        DispatchQueue.main.async { if player === self.clip { self.playNext() } }
    }

    func stop() {
        fallback?.cancel()
        fallback = nil
        onDone = nil
        queue = []
        clip?.stop()
        clip = nil
        if synth.isSpeaking { synth.stopSpeaking(at: .immediate) }
    }

    private func finish() {
        fallback?.cancel()
        fallback = nil
        clip = nil
        let cb = onDone
        onDone = nil
        cb?()
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { if utterance === self.current { self.finish() } }
    }

    func effect(_ e: Effect) {
        guard let p = effects[e] else { return }
        p.volume = Float(effectsVolume)
        p.currentTime = 0
        p.play()
    }
}

/// Light touch feedback for taps and rewards. Does nothing on devices without a haptic engine.
enum Haptics {
    static func tap() { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
    static func thud() { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
    static func success() { UINotificationFeedbackGenerator().notificationOccurred(.success) }
}
