import Foundation

// Records added in Update Brief 4 (data model step). Kept in step with android/core/Records.kt: the same fields, the
// same stored codes and the same JSON keys, so data and codes move between the two apps unchanged.

/// One word of a new words check (the untrained-word check). Stored in its own table, apart from practice trials, and
/// never counted in practice accuracy.
public struct NewWordsCheckResult: Identifiable, Equatable, Sendable {
    public var id: String
    public var profileId: String
    public var targetId: String
    public var soundId: String
    public var position: Position
    public var word: String
    public var result: TrialResult
    public var completedAt: Int64 // epoch ms, UTC
    public var tzOffsetMin: Int

    public init(id: String, profileId: String, targetId: String, soundId: String, position: Position, word: String, result: TrialResult,
                completedAt: Int64, tzOffsetMin: Int) {
        self.id = id; self.profileId = profileId; self.targetId = targetId; self.soundId = soundId; self.position = position
        self.word = word; self.result = result; self.completedAt = completedAt; self.tzOffsetMin = tzOffsetMin
    }

    public var localDay: String { Dates.localDay(completedAt, tzOffsetMin) }
}

/// Who changed a child's targets: an adult in the app, or a therapist's setup code.
public enum HistoryOrigin: String, CaseIterable, Codable, Sendable {
    case manual
    case setupCode = "setup_code"

    public static func parse(_ s: String?) -> HistoryOrigin { s.flatMap(HistoryOrigin.init(rawValue:)) ?? .manual }
}

/// One line in a child's target history, for example "Targets updated from setup code".
public struct TargetHistoryEntry: Identifiable, Equatable, Sendable {
    public var id: String
    public var profileId: String
    public var targetId: String?
    public var description: String
    public var origin: HistoryOrigin
    public var at: Int64 // epoch ms, UTC
    public var tzOffsetMin: Int

    public init(id: String, profileId: String, targetId: String?, description: String, origin: HistoryOrigin, at: Int64, tzOffsetMin: Int) {
        self.id = id; self.profileId = profileId; self.targetId = targetId; self.description = description; self.origin = origin
        self.at = at; self.tzOffsetMin = tzOffsetMin
    }

    public var localDay: String { Dates.localDay(at, tzOffsetMin) }
}

/// A pinned "Notes for the next adult" entry. Dismissed notes are archived, never deleted, so they stay in the history.
public struct HandoverNote: Identifiable, Equatable, Sendable {
    public static let maxText = 300

    public var id: String
    public var profileId: String
    public var text: String
    /// The adult's icon or name, as they chose to sign it.
    public var author: String
    public var at: Int64
    public var tzOffsetMin: Int
    public var archivedAt: Int64?

    public init(id: String, profileId: String, text: String, author: String, at: Int64, tzOffsetMin: Int, archivedAt: Int64? = nil) {
        self.id = id; self.profileId = profileId; self.text = text; self.author = author; self.at = at; self.tzOffsetMin = tzOffsetMin
        self.archivedAt = archivedAt
    }
}

/// A planned group session, saved by name for one-tap reuse.
public struct SavedSession: Identifiable, Equatable, Sendable {
    public static let surprise = "surprise"
    public static let maxChildren = 4
    public static let maxName = 40

    public var id: String
    public var name: String
    public var childIds: [String]
    /// A game id, or `surprise` for "Surprise me".
    public var gameId: String

    public init(id: String, name: String, childIds: [String], gameId: String) {
        self.id = id; self.name = name; self.childIds = childIds; self.gameId = gameId
    }
}

/// When to suggest the next level: at least `threshold`% Correct in each of the last `sessions` sessions, each with `minTrials` or more trials.
public struct NextStepRule: Equatable, Sendable {
    public var threshold = 80
    public var sessions = 3
    public var minTrials = 20

    public init(threshold: Int = 80, sessions: Int = 3, minTrials: Int = 20) {
        self.threshold = threshold; self.sessions = sessions; self.minTrials = minTrials
    }

    public func encode() -> String { "\(threshold)/\(sessions)/\(minTrials)" }

    public static func decode(_ s: String?) -> NextStepRule {
        let p = (s ?? "").split(separator: "/", omittingEmptySubsequences: false).map { Int($0.trimmingCharacters(in: .whitespaces)) }
        guard p.count == 3, let a = p[0], let b = p[1], let c = p[2] else { return NextStepRule() }
        return NextStepRule(threshold: min(max(a, 50), 100), sessions: min(max(b, 1), 10), minTrials: min(max(c, 1), 100))
    }
}

/// Device-wide grown-up settings, kept as keys in the device settings table. Missing keys read as the defaults, so a
/// device that has never seen them behaves as before.
public struct AdultSettings: Equatable, Sendable {
    public static let allDays: Set<Int> = [0, 1, 2, 3, 4, 5, 6]
    public static let reminderTimeKey = "adult_reminder_time" // "16:30"
    public static let reminderDaysKey = "adult_reminder_days" // "0,1,2,3,4"
    public static let summaryDayKey = "adult_summary_day" // "6"
    public static let seasonalKey = "adult_seasonal" // "off", or absent for on
    public static let usageSharingKey = "adult_usage_sharing" // "on", or absent for off
    public static let languageKey = "adult_language" // "en"
    public static let nextStepKey = "adult_next_step" // "80/3/20"
    /// The reminder before this update stored only an hour. It is read as that hour, every day.
    public static let legacyReminderHourKey = "reminder_hour"
    public static let keys = [reminderTimeKey, reminderDaysKey, summaryDayKey, seasonalKey, usageSharingKey, languageKey, nextStepKey]

    /// Daily reminder time in minutes after midnight, or nil when reminders are off.
    public var reminderMinutes: Int?
    /// Days the reminder may show, 0 = Monday … 6 = Sunday.
    public var reminderDays: Set<Int> = AdultSettings.allDays
    /// Day the weekly summary appears on the adult home screen, 0 = Monday … 6 = Sunday.
    public var weeklySummaryDay = 6
    public var seasonalDecorations = true
    public var usageSharing = false
    /// Language of the grown-ups' screens (children's content stays English).
    public var adultLanguage = "en"
    public var nextStep = NextStepRule()

    public init(reminderMinutes: Int? = nil, reminderDays: Set<Int> = AdultSettings.allDays, weeklySummaryDay: Int = 6, seasonalDecorations: Bool = true,
                usageSharing: Bool = false, adultLanguage: String = "en", nextStep: NextStepRule = NextStepRule()) {
        self.reminderMinutes = reminderMinutes; self.reminderDays = reminderDays; self.weeklySummaryDay = weeklySummaryDay
        self.seasonalDecorations = seasonalDecorations; self.usageSharing = usageSharing; self.adultLanguage = adultLanguage; self.nextStep = nextStep
    }

    /// The values to store. A nil value means the key is removed (the default applies).
    public func toMap() -> [String: String?] {
        let time: String? = reminderMinutes.map { m in
            let c = min(max(m, 0), 1439)
            return (c < 600 ? "0" : "") + "\(c / 60):" + (c % 60 < 10 ? "0" : "") + "\(c % 60)"
        }
        return [
            AdultSettings.reminderTimeKey: time,
            AdultSettings.reminderDaysKey: reminderDays.filter { (0...6).contains($0) }.sorted().map(String.init).joined(separator: ","),
            AdultSettings.summaryDayKey: String(min(max(weeklySummaryDay, 0), 6)),
            AdultSettings.seasonalKey: seasonalDecorations ? nil : "off",
            AdultSettings.usageSharingKey: usageSharing ? "on" : nil,
            AdultSettings.languageKey: adultLanguage.trimmingCharacters(in: .whitespaces).isEmpty ? "en" : adultLanguage,
            AdultSettings.nextStepKey: nextStep.encode(),
        ]
    }

    public static func parseTime(_ s: String?) -> Int? {
        guard let s else { return nil }
        let p = s.split(separator: ":", omittingEmptySubsequences: false)
        guard p.count >= 2, let h = Int(p[0]), let m = Int(p[1]), (0...23).contains(h), (0...59).contains(m) else { return nil }
        return h * 60 + m
    }

    public static func fromMap(_ get: (String) -> String?) -> AdultSettings {
        let d = AdultSettings()
        let days = get(reminderDaysKey).map { Set($0.split(separator: ",").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }.filter { (0...6).contains($0) }) }
        let legacy = get(legacyReminderHourKey).flatMap { Int($0) }.flatMap { (0...23).contains($0) ? $0 * 60 : nil }
        let summary = get(summaryDayKey).flatMap { Int($0) }.flatMap { (0...6).contains($0) ? $0 : nil }
        let language = get(languageKey).flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
        return AdultSettings(
            reminderMinutes: parseTime(get(reminderTimeKey)) ?? legacy,
            reminderDays: (days?.isEmpty ?? true) ? d.reminderDays : days!,
            weeklySummaryDay: summary ?? d.weeklySummaryDay,
            seasonalDecorations: get(seasonalKey) != "off",
            usageSharing: get(usageSharingKey) == "on",
            adultLanguage: language ?? d.adultLanguage,
            nextStep: NextStepRule.decode(get(nextStepKey))
        )
    }
}

/// One production target inside a setup code: everything the therapist set on the Sounds – Production screen.
public struct SetupTarget: Equatable, Sendable {
    public var soundId: String
    public var position: Position
    public var level: Level
    public var mode: PromptMode
    /// Word lengths ticked (1, 2, 3, 4 = four or more). Empty = the starting ticks for the child's age.
    public var syllables: Set<Int>
    public var excludedSounds: Set<String>
    /// One fixed carrier phrase ("Same"), or nil for "Mixed".
    public var carrierStemId: String?
    public var weight: Int
    public var listenFirst: Bool

    public init(soundId: String, position: Position, level: Level, mode: PromptMode = .listenAndCopy, syllables: Set<Int> = [],
                excludedSounds: Set<String> = [], carrierStemId: String? = nil, weight: Int = 1, listenFirst: Bool = false) {
        self.soundId = soundId; self.position = position; self.level = level; self.mode = mode; self.syllables = syllables
        self.excludedSounds = excludedSounds; self.carrierStemId = carrierStemId; self.weight = weight; self.listenFirst = listenFirst
    }
}

/// The listening part of a setup code: sounds to compare, where in the word, and how many choices.
public struct SetupListening: Equatable, Sendable {
    public var sounds: [String]
    public var places: Set<String>
    public var choices: Int
    public init(sounds: [String], places: Set<String>, choices: Int) { self.sounds = sounds; self.places = places; self.choices = choices }
}

/// What a therapist's setup code carries. It never holds a child's name or anything about the child, only what to
/// practise. `v` is the schema version: 1 is the older home programme code (SP1-), 2 is this one. A newer app must keep
/// reading every older version.
public struct SetupCode: Equatable, Sendable {
    public static let version = 2
    public static let maxNote = 300
    public static let maxName = 30

    public var v: Int
    public var targets: [SetupTarget]
    public var listening: SetupListening?
    public var trialsPerGame: Int
    public var repetitions: Int
    public var dailyGoal: Int
    public var scoringButtons: ScoringMode
    /// Practice days a week, from older home programme codes.
    public var daysPerWeek: Int?
    public var note: String
    public var therapistName: String
    /// yyyy-mm-dd, or nil.
    public var reviewDate: String?

    public init(v: Int = SetupCode.version, targets: [SetupTarget], listening: SetupListening? = nil, trialsPerGame: Int = 20, repetitions: Int = 1,
                dailyGoal: Int = 60, scoringButtons: ScoringMode = .three, daysPerWeek: Int? = nil, note: String = "", therapistName: String = "",
                reviewDate: String? = nil) {
        self.v = v; self.targets = targets; self.listening = listening; self.trialsPerGame = trialsPerGame; self.repetitions = repetitions
        self.dailyGoal = dailyGoal; self.scoringButtons = scoringButtons; self.daysPerWeek = daysPerWeek; self.note = note
        self.therapistName = therapistName; self.reviewDate = reviewDate
    }

    /// Compact JSON with short keys, so the QR code stays small. Keys are sorted, so the same code always gives the same text.
    public func toJson() -> String {
        var m: [String: Any] = ["v": v]
        m["t"] = targets.prefix(Target.maxActive).map { t -> [String: Any] in
            var r: [String: Any] = ["s": t.soundId, "p": t.position.rawValue, "l": t.level.rawValue, "m": t.mode.rawValue]
            if !t.syllables.isEmpty { r["y"] = t.syllables.sorted() }
            if !t.excludedSounds.isEmpty { r["x"] = t.excludedSounds.sorted() }
            if let c = t.carrierStemId { r["c"] = c }
            if t.weight != 1 { r["w"] = t.weight }
            if t.listenFirst { r["f"] = true }
            return r
        }
        if let l = listening { m["ls"] = ["s": l.sounds, "p": l.places.sorted(), "n": l.choices] as [String: Any] }
        m["tp"] = trialsPerGame; m["r"] = repetitions; m["g"] = dailyGoal; m["b"] = scoringButtons.rawValue
        if let d = daysPerWeek { m["d"] = d }
        let n = note.trimmingCharacters(in: .whitespacesAndNewlines)
        if !n.isEmpty { m["n"] = String(n.prefix(SetupCode.maxNote)) }
        let th = therapistName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !th.isEmpty { m["th"] = String(th.prefix(SetupCode.maxName)) }
        if let rv = reviewDate { m["rv"] = rv }
        guard let data = try? JSONSerialization.data(withJSONObject: m, options: [.sortedKeys, .withoutEscapingSlashes]) else { return "{}" }
        return String(decoding: data, as: UTF8.self)
    }

    /// Reads any version. Unknown keys are ignored and missing ones take their defaults. Nil if it is not a setup code.
    public static func fromJson(_ text: String) -> SetupCode? {
        guard let obj = try? JSONSerialization.jsonObject(with: Data(text.utf8)), let m = obj as? [String: Any] else { return nil }
        func num(_ map: [String: Any], _ k: String) -> Int? {
            guard let n = map[k] as? NSNumber, CFGetTypeID(n) != CFBooleanGetTypeID() else { return nil }
            return n.intValue
        }
        func bool(_ map: [String: Any], _ k: String) -> Bool? {
            guard let n = map[k] as? NSNumber, CFGetTypeID(n) == CFBooleanGetTypeID() else { return nil }
            return n.boolValue
        }
        func strs(_ x: Any?) -> [String] { (x as? [Any])?.compactMap { $0 as? String } ?? [] }
        guard let v = num(m, "v"), v >= 1 else { return nil }
        let targets: [SetupTarget] = ((m["t"] as? [Any]) ?? []).compactMap { row in
            guard let t = row as? [String: Any], let sound = t["s"] as? String,
                  let position = (t["p"] as? String).flatMap(Position.init(rawValue:)),
                  let level = (t["l"] as? String).flatMap(Level.init(rawValue:)) else { return nil }
            let syllables = ((t["y"] as? [Any]) ?? []).compactMap { ($0 as? NSNumber)?.intValue }.filter { (1...4).contains($0) }
            return SetupTarget(soundId: sound, position: position, level: level,
                               mode: (t["m"] as? String).flatMap(PromptMode.init(rawValue:)) ?? .listenAndCopy,
                               syllables: Set(syllables), excludedSounds: Set(strs(t["x"])), carrierStemId: t["c"] as? String,
                               weight: min(max(num(t, "w") ?? 1, 1), 2), listenFirst: bool(t, "f") ?? false)
        }
        let listening: SetupListening? = (m["ls"] as? [String: Any]).flatMap { l in
            let sounds = Array(strs(l["s"]).prefix(ListeningRules.maxSounds))
            var places = Set(strs(l["p"]).filter { ListeningRules.places.contains($0) })
            if places.isEmpty { places = ["initial"] }
            let r = SetupListening(sounds: sounds, places: places, choices: min(max(num(l, "n") ?? 2, 2), 5))
            return r.sounds.count >= ListeningRules.minSounds ? r : nil
        }
        let kept = Array(targets.prefix(Target.maxActive))
        if kept.isEmpty && listening == nil { return nil }
        var s = ProfileSettings()
        s.trialsPerGame = num(m, "tp") ?? 20; s.repetitions = num(m, "r") ?? 1; s.dailyGoal = num(m, "g") ?? 60
        s = s.clamped()
        let review = (m["rv"] as? String).flatMap { $0.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil ? $0 : nil }
        return SetupCode(v: v, targets: kept, listening: listening, trialsPerGame: s.trialsPerGame, repetitions: s.repetitions, dailyGoal: s.dailyGoal,
                         scoringButtons: (m["b"] as? String).flatMap(ScoringMode.init(rawValue:)) ?? .three,
                         daysPerWeek: num(m, "d").map { min(max($0, 1), 7) },
                         note: String(((m["n"] as? String) ?? "").prefix(maxNote)), therapistName: String(((m["th"] as? String) ?? "").prefix(maxName)),
                         reviewDate: review)
    }

    /// An older home programme code (version 1) read as a setup code.
    public static func fromHomeProgramme(_ p: HomeProgramme) -> SetupCode {
        SetupCode(v: 1, targets: p.targets.map { SetupTarget(soundId: $0.soundId, position: $0.position, level: $0.level, mode: $0.mode) },
                  trialsPerGame: p.trialsPerGame, repetitions: p.repetitions, daysPerWeek: p.daysPerWeek, note: p.note)
    }
}
