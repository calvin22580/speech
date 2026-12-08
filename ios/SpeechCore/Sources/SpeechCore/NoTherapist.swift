import Foundation

/// The "No therapist yet" path (Update Brief 4, 3.5), built switched off. When a child is added, the grown-up is asked
/// whether a speech and language therapist has given them targets. "Yes" leads to a setup code or choosing the sounds as
/// before. "Not yet" leads to a short guide: what the app is for, one sound the grown-up has noticed the child finds hard,
/// and a gentle start. The notice ("This app is for practice…") is on every screen of the guide. Nothing here tests,
/// screens or compares a child's speech. Wording and settings come from content/no_therapist.json.
/// Kept in step with android/core's NoTherapist.kt.
public struct GentleStart: Equatable, Sendable {
    public var level: Level = .words
    public var position: Position = .initial
    public var promptMode: PromptMode = .listenAndCopy
    /// Word lengths to start with. Every length is used when fewer than `NoTherapist.minWords` words fit.
    public var syllables: Set<Int> = [1, 2]
    public var trialsPerGame = 10
    public var dailyGoal = 30

    public init() {}
}

public struct NoTherapistContent: Decodable, Equatable, Sendable {
    /// False: the path is switched off and adding a child works as before.
    public let enabled: Bool
    public let status: String
    public let question: String
    public let yes: String
    public let notYet: String
    public let yesHelp: String
    public let title: String
    public let about: [String]
    public let pick: String
    public let pickHelp: String
    public let summary: String
    public let start: String
    public let notice: String
    public let history: String
    public let gentle: GentleStart

    enum CodingKeys: String, CodingKey {
        case enabled, status, question, yes, notYet, yesHelp, title, about, pick, pickHelp, summary, start, notice, history, gentle
    }

    private struct RawGentle: Decodable {
        let level: String?
        let position: String?
        let promptMode: String?
        let syllables: [Int]?
        let trialsPerGame: Int?
        let dailyGoal: Int?
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? false
        status = try c.decode(String.self, forKey: .status)
        question = try c.decode(String.self, forKey: .question)
        yes = try c.decode(String.self, forKey: .yes)
        notYet = try c.decode(String.self, forKey: .notYet)
        yesHelp = try c.decode(String.self, forKey: .yesHelp)
        title = try c.decode(String.self, forKey: .title)
        about = try c.decodeIfPresent([String].self, forKey: .about) ?? []
        pick = try c.decode(String.self, forKey: .pick)
        pickHelp = try c.decode(String.self, forKey: .pickHelp)
        summary = try c.decode(String.self, forKey: .summary)
        start = try c.decode(String.self, forKey: .start)
        notice = try c.decode(String.self, forKey: .notice)
        history = try c.decode(String.self, forKey: .history)
        // Values a newer pack may add are skipped, so an older app still reads it.
        var g = GentleStart()
        if let r = try c.decodeIfPresent(RawGentle.self, forKey: .gentle) {
            if let v = r.level.flatMap(Level.init(rawValue:)) { g.level = v }
            if let v = r.position.flatMap(Position.init(rawValue:)) { g.position = v }
            if let v = r.promptMode.flatMap(PromptMode.init(rawValue:)) { g.promptMode = v }
            g.syllables = Set((r.syllables ?? []).filter { (1...4).contains($0) })
            if let v = r.trialsPerGame { g.trialsPerGame = v }
            if let v = r.dailyGoal { g.dailyGoal = v }
        }
        gentle = g
    }
}

public enum NoTherapist {
    /// Device setting that switches the path on while the content file has it off. Only the smoke test writes it.
    public static let trySetting = "try_no_therapist"

    /// Fewer words than this at the gentle word lengths, and every length is used instead.
    public static let minWords = 5

    /// True when the question and guide are shown: switched on in the content file (or by `trySetting`).
    public static func on(_ pack: ContentPack, trySetting: String?) -> Bool {
        guard let c = pack.noTherapist else { return false }
        return c.enabled || trySetting == "on"
    }

    /// Wording from the file in the grown-ups' language, with the child's first name filled in.
    public static func text(_ template: String, name: String) -> String {
        AdultText.f(template, [("name", name.trimmingCharacters(in: .whitespaces))])
    }

    /// Where in words to start: the gentle place if the sound has it, otherwise the end, then the start, then the middle.
    public static func position(_ sound: SoundDef, _ gentle: GentleStart) -> Position {
        if sound.isCluster { return .initial }
        let list = sound.positionList
        return [gentle.position, .final, .initial, .medial].first { list.contains($0) } ?? .initial
    }

    /// The first target for a child started on the guide, with the gentle settings.
    public static func target(_ pack: ContentPack, engine: PracticeEngine, profile: Profile, soundId: String, id: String, now: Int64) -> Target {
        let g = pack.noTherapist?.gentle ?? GentleStart()
        guard let sound = pack.soundById[soundId] else {
            return Target(id: id, profileId: profile.id, soundId: soundId, position: g.position, level: g.level, promptMode: g.promptMode, startedAt: now)
        }
        // Blends are never practised on their own.
        let level: Level = sound.isCluster && g.level == .isolation ? .words : g.level
        var t = Target(id: id, profileId: profile.id, soundId: soundId, position: position(sound, g), level: level,
                       promptMode: g.promptMode, syllables: g.syllables, startedAt: now)
        if t.level != .isolation && !t.syllables.isEmpty && engine.itemsFor(t, ageBand: profile.ageBand).count < minWords {
            t.syllables = []
        }
        return t
    }

    /// The child's settings with the gentle words per game and daily goal. Everything else stays as it is.
    public static func settings(_ current: ProfileSettings, _ gentle: GentleStart) -> ProfileSettings {
        var s = current
        s.trialsPerGame = gentle.trialsPerGame
        s.dailyGoal = gentle.dailyGoal
        return s.clamped()
    }

    /// "Alfie will start with short single words with /k/ at the start of words…" for the sound picked.
    public static func summary(_ pack: ContentPack, name: String, target: Target) -> String {
        guard let c = pack.noTherapist else { return "" }
        return AdultText.f(c.summary, [("name", name.trimmingCharacters(in: .whitespaces)), ("target", WeeklySummary.targetName(pack, target)),
                                       ("trials", c.gentle.trialsPerGame)])
    }

    /// The line added to the child's history, so a therapist can see later how the first sound was chosen.
    public static func history(_ pack: ContentPack, profileId: String, targetId: String, id: String, now: Int64, tzOffsetMin: Int) -> TargetHistoryEntry {
        let text = pack.noTherapist.map(\.history).flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
            ?? "First sound picked in the getting-started guide"
        return TargetHistoryEntry(id: id, profileId: profileId, targetId: targetId, description: text, origin: .manual, at: now, tzOffsetMin: tzOffsetMin)
    }
}
