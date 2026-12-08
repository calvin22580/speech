import Foundation

/// Codes that travel between devices as a QR code or as text to type in (Update Brief 4, 1.1). Everything is packed into
/// bits, written in Crockford base32 (digits and capital letters without I, L, O and U, so a code is easy to read out and
/// type) and checked with a CRC, so a mistyped code is refused rather than misread. Kept in step with
/// android/core/Codes.kt: the same bits, so a code made on one app reads the same on the other.
///
/// - `SP2-…` a therapist's setup code (`SetupCode` version 2).
/// - `SPR-…` a progress summary for the therapist (`ProgressSummary`).
/// - `SP1-…` the older home programme code (`HomeProgramme`), still read.
public enum Codes {
    public static let setupPrefix = "SP2"
    public static let summaryPrefix = "SPR"
    private static let alphabet = Array("0123456789ABCDEFGHJKMNPQRSTVWXYZ")

    /// Sounds by number. Append only, so a code made today reads the same in every later version. Others are spelled out.
    public static let sounds = ["k", "g", "t", "d", "f", "v", "s", "z", "sh", "ch", "j", "l", "r", "th", "dh", "p", "b", "m", "n", "ng", "h", "w", "y", "zh", "sclusters"]
    private static let escape = 31
    private static let epoch = Dates.dayNumber("2020-01-01")

    struct CodeError: Error {}

    /// What a scanned or typed code turned out to be.
    public enum Read: Equatable {
        case setup(SetupCode)
        case summary(ProgressSummary)
    }

    /// Reads any code, however it was pasted (spaces, dashes, line breaks, small letters, words around it). Nil if none.
    public static func read(_ text: String) -> Read? {
        if let b = payload(text, setupPrefix), let c = decodeSetup(b) { return .setup(c) }
        if let b = payload(text, summaryPrefix), let s = decodeSummary(b) { return .summary(s) }
        if let p = HomeProgramme.decode(text) { return .setup(SetupCode.fromHomeProgramme(p)) }
        return nil
    }

    static func isDay(_ s: String) -> Bool { s.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil }

    private static func trimmed(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// A child's (or the therapist's draft's) active sounds and settings as a setup code. Hidden words stay on the device.
    public static func setupFrom(_ targets: [Target], settings: ProfileSettings, listening: ListeningPlan?, note: String = "",
                                 therapistName: String = "", reviewDate: String? = nil) -> SetupCode {
        SetupCode(
            targets: targets.filter { $0.active }.prefix(Target.maxActive).map {
                SetupTarget(soundId: $0.soundId, position: $0.position, level: $0.level, mode: $0.promptMode, syllables: $0.syllables,
                            excludedSounds: $0.excludedSounds, carrierStemId: $0.carrierStemId, weight: $0.weight, listenFirst: $0.listenFirst)
            },
            listening: listening.flatMap { $0.ready ? SetupListening(sounds: $0.sounds, places: $0.places, choices: $0.choices) : nil },
            trialsPerGame: settings.trialsPerGame, repetitions: settings.repetitions, dailyGoal: settings.dailyGoal, scoringButtons: settings.scoringButtons,
            note: String(trimmed(note).prefix(SetupCode.maxNote)), therapistName: String(trimmed(therapistName).prefix(SetupCode.maxName)),
            reviewDate: reviewDate.flatMap { isDay($0) ? $0 : nil }
        )
    }

    // MARK: setup code (version 2)

    public static func encodeSetup(_ c: SetupCode) -> String {
        var w = BitWriter()
        w.bits(2, 4)
        w.bits((min(max(c.trialsPerGame, 10), 50) - 10) / 5, 4)
        w.bits(min(max(c.repetitions, 1), 5) - 1, 3)
        w.bits(min(max(c.dailyGoal, 20), 200), 8)
        w.flag(c.scoringButtons == .two)
        w.bits(c.daysPerWeek.map { min(max($0, 1), 7) } ?? 0, 3)
        let targets = Array(c.targets.prefix(Target.maxActive))
        w.bits(targets.count, 3)
        for t in targets {
            sound(&w, t.soundId)
            w.bits(Position.allCases.firstIndex(of: t.position)!, 2)
            w.bits(Level.allCases.firstIndex(of: t.level)!, 3)
            w.flag(t.mode == .sayItYourself)
            w.bits(t.syllables.filter { (1...4).contains($0) }.reduce(0) { $0 | (1 << ($1 - 1)) }, 4)
            let excluded = Array(t.excludedSounds.sorted().prefix(15))
            w.bits(excluded.count, 4)
            for e in excluded { sound(&w, e) }
            w.flag(t.carrierStemId != nil)
            if let stem = t.carrierStemId { str(&w, stem, 4) }
            w.flag(t.weight >= 2)
            w.flag(t.listenFirst)
        }
        w.flag(c.listening != nil)
        if let l = c.listening {
            let sounds = Array(l.sounds.prefix(ListeningRules.maxSounds))
            w.bits(sounds.count, 3)
            for s in sounds { sound(&w, s) }
            var mask = 0
            for (i, p) in ListeningRules.places.enumerated() where l.places.contains(p) { mask |= 1 << i }
            w.bits(mask, 4)
            w.bits(min(max(l.choices, 2), 5), 3)
        }
        let review = c.reviewDate.flatMap { isDay($0) ? Int(min(max(Dates.dayNumber($0) - epoch, 0), 65535)) : nil }
        w.flag(review != nil)
        if let r = review { w.bits(r, 16) }
        str(&w, trimmed(c.therapistName), 6)
        str(&w, trimmed(c.note), 10)
        return text(setupPrefix, w.bytes())
    }

    public static func decodeSetup(_ bytes: [UInt8]) -> SetupCode? {
        do {
            var r = BitReader(bytes)
            guard try r.bits(4) == 2 else { return nil }
            let trials = try 10 + 5 * r.bits(4)
            let reps = try r.bits(3) + 1
            let goal = try r.bits(8)
            let two = try r.flag()
            let days = try r.bits(3)
            var targets: [SetupTarget] = []
            let targetCount = try r.bits(3)
            for _ in 0..<targetCount {
                let s = try sound(&r)
                let posIndex = try r.bits(2)
                let levelIndex = try r.bits(3)
                let mode: PromptMode = try r.flag() ? .sayItYourself : .listenAndCopy
                let mask = try r.bits(4)
                var excluded = Set<String>()
                let excludedCount = try r.bits(4)
                for _ in 0..<excludedCount { excluded.insert(try sound(&r)) }
                let stem = try r.flag() ? str(&r, 4) : nil
                let weight = try r.flag() ? 2 : 1
                let listenFirst = try r.flag()
                if posIndex < Position.allCases.count, levelIndex < Level.allCases.count {
                    targets.append(SetupTarget(soundId: s, position: Position.allCases[posIndex], level: Level.allCases[levelIndex], mode: mode,
                                               syllables: Set((1...4).filter { mask & (1 << ($0 - 1)) != 0 }), excludedSounds: excluded,
                                               carrierStemId: stem, weight: weight, listenFirst: listenFirst))
                }
            }
            var listening: SetupListening?
            if try r.flag() {
                var sounds: [String] = []
                let soundCount = try r.bits(3)
                for _ in 0..<soundCount { sounds.append(try sound(&r)) }
                let mask = try r.bits(4)
                var places = Set(ListeningRules.places.enumerated().filter { mask & (1 << $0.offset) != 0 }.map { $0.element })
                if places.isEmpty { places = ["initial"] }
                let choices = try min(max(r.bits(3), 2), 5)
                if sounds.count >= ListeningRules.minSounds { listening = SetupListening(sounds: sounds, places: places, choices: choices) }
            }
            let review = try r.flag() ? Dates.civil(epoch + Int64(r.bits(16))) : nil
            let name = try str(&r, 6)
            let note = try str(&r, 10)
            // Anything after this was added by a newer version of the app and is left out.
            if targets.isEmpty && listening == nil { return nil }
            var s = ProfileSettings()
            s.trialsPerGame = trials; s.repetitions = reps; s.dailyGoal = goal
            s = s.clamped()
            return SetupCode(v: 2, targets: targets, listening: listening, trialsPerGame: s.trialsPerGame, repetitions: s.repetitions,
                             dailyGoal: s.dailyGoal, scoringButtons: two ? .two : .three, daysPerWeek: (1...7).contains(days) ? days : nil,
                             note: note, therapistName: name, reviewDate: review)
        } catch {
            return nil
        }
    }

    // MARK: progress summary

    public static func encodeSummary(_ s: ProgressSummary) -> String {
        var w = BitWriter()
        w.bits(1, 4)
        w.bits(day(s.fromDay), 16)
        w.bits(day(s.toDay), 16)
        let rows = Array(s.rows.prefix(15))
        w.bits(rows.count, 4)
        for row in rows {
            sound(&w, row.soundId)
            w.bits(Position.allCases.firstIndex(of: row.position)!, 2)
            w.bits(Level.allCases.firstIndex(of: row.level)!, 3)
            for n in [row.trials, row.scored, row.correct, row.withHelp, row.notYet] { w.bits(min(max(n, 0), 16383), 14) }
            w.bits(min(max(row.sessions, 0), 1023), 10)
            w.bits(min(max(row.days, 0), 511), 9)
            w.flag(row.check != nil)
            if let c = row.check {
                w.bits(day(c.day), 16)
                w.bits(min(max(c.correct, 0), 15), 4)
                w.bits(min(max(c.scored, 0), 15), 4)
            }
        }
        return text(summaryPrefix, w.bytes())
    }

    public static func decodeSummary(_ bytes: [UInt8]) -> ProgressSummary? {
        do {
            var r = BitReader(bytes)
            guard try r.bits(4) == 1 else { return nil }
            let from = try Dates.civil(epoch + Int64(r.bits(16)))
            let to = try Dates.civil(epoch + Int64(r.bits(16)))
            var rows: [ProgressSummary.Row] = []
            let rowCount = try r.bits(4)
            for _ in 0..<rowCount {
                let s = try sound(&r)
                let posIndex = try r.bits(2)
                let levelIndex = try r.bits(3)
                guard posIndex < Position.allCases.count, levelIndex < Level.allCases.count else { return nil }
                var n: [Int] = []
                for _ in 0..<5 { n.append(try r.bits(14)) }
                let sessions = try r.bits(10)
                let days = try r.bits(9)
                var check: ProgressSummary.CheckLine?
                if try r.flag() {
                    let day = try Dates.civil(epoch + Int64(r.bits(16)))
                    let correct = try r.bits(4)
                    let scored = try r.bits(4)
                    check = ProgressSummary.CheckLine(day: day, correct: correct, scored: scored)
                }
                rows.append(ProgressSummary.Row(soundId: s, position: Position.allCases[posIndex], level: Level.allCases[levelIndex], trials: n[0], scored: n[1],
                                                correct: n[2], withHelp: n[3], notYet: n[4], sessions: sessions, days: days, check: check))
            }
            return ProgressSummary(fromDay: from, toDay: to, rows: rows)
        } catch {
            return nil
        }
    }

    // MARK: text form

    /// "SP2-ABCD-EFGH-…": the payload, its CRC, in base32, in groups of four.
    private static func text(_ prefix: String, _ payload: [UInt8]) -> String {
        let crc = crc16(payload)
        let all = Array(base32(payload + [UInt8(crc >> 8), UInt8(crc & 0xFF)]))
        var groups: [String] = []
        var i = 0
        while i < all.count { groups.append(String(all[i..<min(i + 4, all.count)])); i += 4 }
        return prefix + "-" + groups.joined(separator: "-")
    }

    private static func isRunChar(_ c: Character) -> Bool { c.isLetter || c.isNumber || c == "-" || c == " " }

    /// The checked payload after `prefix`, or nil when there is no such code or its check fails.
    public static func payload(_ text: String, _ prefix: String) -> [UInt8]? {
        let up = Array(text.uppercased().map { $0.isWhitespace ? " " : $0 })
        let pre = Array(prefix)
        func find(_ from: Int) -> Int? {
            guard pre.count <= up.count, from <= up.count - pre.count else { return nil }
            for i in from...(up.count - pre.count) where Array(up[i..<(i + pre.count)]) == pre { return i }
            return nil
        }
        var start = find(0)
        while let s = start {
            // The code runs on while it is letters, digits, dashes or spaces; words after a space are dropped one by one until the check passes.
            var end = s + pre.count
            while end < up.count && isRunChar(up[end]) { end += 1 }
            var run = String(up[(s + pre.count)..<end]).trimmingCharacters(in: .whitespaces)
            while true {
                if let b = checked(run) { return b }
                guard let cut = run.lastIndex(of: " ") else { break }
                run = String(run[..<cut]).trimmingCharacters(in: .whitespaces)
            }
            start = find(s + 1)
        }
        return nil
    }

    private static func checked(_ run: String) -> [UInt8]? {
        let chars: [Character] = run.filter { $0 != "-" && $0 != " " }.map { c in
            switch c { case "O": return "0"; case "I", "L": return "1"; default: return c }
        }
        if chars.isEmpty || chars.contains(where: { !alphabet.contains($0) }) { return nil }
        let bytes = unbase32(chars)
        if bytes.count < 3 { return nil }
        let payload = Array(bytes[0..<(bytes.count - 2)])
        let crc = (Int(bytes[bytes.count - 2]) << 8) | Int(bytes[bytes.count - 1])
        return crc16(payload) == crc ? payload : nil
    }

    public static func base32(_ bytes: [UInt8]) -> String {
        var out: [Character] = []
        var buffer = 0, bits = 0
        for b in bytes {
            buffer = (buffer << 8) | Int(b); bits += 8
            while bits >= 5 { out.append(alphabet[(buffer >> (bits - 5)) & 31]); bits -= 5 }
            buffer &= (1 << bits) - 1
        }
        if bits > 0 { out.append(alphabet[(buffer << (5 - bits)) & 31]) }
        return String(out)
    }

    private static func unbase32(_ s: [Character]) -> [UInt8] {
        var out: [UInt8] = []
        var buffer = 0, bits = 0
        for ch in s {
            buffer = (buffer << 5) | (alphabet.firstIndex(of: ch) ?? 0); bits += 5
            if bits >= 8 { out.append(UInt8((buffer >> (bits - 8)) & 0xFF)); bits -= 8 }
            buffer &= (1 << bits) - 1
        }
        return out
    }

    /// CRC-16/CCITT-FALSE.
    public static func crc16(_ bytes: [UInt8]) -> Int {
        var crc = 0xFFFF
        for b in bytes {
            crc ^= Int(b) << 8
            for _ in 0..<8 { crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) & 0xFFFF : (crc << 1) & 0xFFFF }
        }
        return crc
    }

    // MARK: pieces

    private static func day(_ s: String) -> Int { isDay(s) ? Int(min(max(Dates.dayNumber(s) - epoch, 0), 65535)) : 0 }

    private static func sound(_ w: inout BitWriter, _ id: String) {
        if let i = sounds.firstIndex(of: id), i < escape { w.bits(i, 5) } else { w.bits(escape, 5); str(&w, id, 4) }
    }

    /// A sound number this version doesn't know (added later) reads as "?n", which no pack has, so it is left out when applied.
    private static func sound(_ r: inout BitReader) throws -> String {
        let i = try r.bits(5)
        if i == escape { return try str(&r, 4) }
        return i < sounds.count ? sounds[i] : "?\(i)"
    }

    /// UTF-8 text with its length in bytes first; cut at a character boundary if it is too long.
    private static func str(_ w: inout BitWriter, _ s: String, _ lengthBits: Int) {
        var bytes = Array(s.utf8)
        let maxLen = (1 << lengthBits) - 1
        if bytes.count > maxLen {
            var cut = maxLen
            while cut > 0 && (bytes[cut] & 0xC0) == 0x80 { cut -= 1 }
            bytes = Array(bytes[0..<cut])
        }
        w.bits(bytes.count, lengthBits)
        for b in bytes { w.bits(Int(b), 8) }
    }

    private static func str(_ r: inout BitReader, _ lengthBits: Int) throws -> String {
        let n = try r.bits(lengthBits)
        var bytes: [UInt8] = []
        for _ in 0..<n { bytes.append(UInt8(try r.bits(8))) }
        return String(decoding: bytes, as: UTF8.self)
    }

    struct BitWriter {
        private var out: [UInt8] = []
        private var cur = 0
        private var n = 0
        mutating func bits(_ value: Int, _ count: Int) {
            guard count > 0 else { return }
            for i in stride(from: count - 1, through: 0, by: -1) {
                cur = (cur << 1) | ((value >> i) & 1); n += 1
                if n == 8 { out.append(UInt8(cur)); cur = 0; n = 0 }
            }
        }
        mutating func flag(_ b: Bool) { bits(b ? 1 : 0, 1) }
        mutating func bytes() -> [UInt8] { while n != 0 { bits(0, 1) }; return out }
    }

    struct BitReader {
        private let data: [UInt8]
        private var pos = 0
        init(_ data: [UInt8]) { self.data = data }
        mutating func bits(_ count: Int) throws -> Int {
            var v = 0
            for _ in 0..<count {
                guard pos < data.count * 8 else { throw CodeError() }
                v = (v << 1) | ((Int(data[pos / 8]) >> (7 - pos % 8)) & 1); pos += 1
            }
            return v
        }
        mutating func flag() throws -> Bool { try bits(1) == 1 }
    }
}

/// A summary of a child's practice for the therapist, small enough for a QR code on the report (Update Brief 4, 1.1).
/// It carries figures only: no name, no words, no notes.
public struct ProgressSummary: Equatable, Sendable {
    public var fromDay: String
    public var toDay: String
    public var rows: [Row]

    public init(fromDay: String, toDay: String, rows: [Row]) { self.fromDay = fromDay; self.toDay = toDay; self.rows = rows }

    public struct Row: Equatable, Sendable {
        public var soundId: String
        public var position: Position
        public var level: Level
        public var trials: Int, scored: Int, correct: Int, withHelp: Int, notYet: Int
        public var sessions: Int, days: Int
        public var check: CheckLine?

        public init(soundId: String, position: Position, level: Level, trials: Int, scored: Int, correct: Int, withHelp: Int, notYet: Int,
                    sessions: Int, days: Int, check: CheckLine?) {
            self.soundId = soundId; self.position = position; self.level = level; self.trials = trials; self.scored = scored
            self.correct = correct; self.withHelp = withHelp; self.notYet = notYet; self.sessions = sessions; self.days = days; self.check = check
        }

        public var counts: Stats.Counts {
            var c = Stats.Counts()
            c.total = trials; c.correct = correct; c.withHelp = withHelp; c.notYet = notYet; c.unscored = trials - scored
            return c
        }
    }

    /// The latest new words check in the period.
    public struct CheckLine: Equatable, Sendable {
        public var day: String, correct: Int, scored: Int
        public init(day: String, correct: Int, scored: Int) { self.day = day; self.correct = correct; self.scored = scored }
    }

    /// One line for each target, each figure on its own line under it (readable on a phone).
    public func lines(_ pack: ContentPack) -> [String] {
        var out = ["Practice from \(fromDay) to \(toDay)"]
        if rows.isEmpty { out.append("No practice in this period.") }
        for r in rows {
            let c = r.counts
            out.append("")
            out.append(ReportHtml.targetLabel(pack, Target(id: "", profileId: "", soundId: r.soundId, position: r.position, level: r.level, startedAt: 0)))
            out.append("\(r.trials) words practised, \(r.scored) scored, in \(r.sessions) sessions on \(r.days) days")
            if r.scored > 0 {
                out.append("Correct: \(Stats.whole(c.pctCorrect))")
                out.append("With help: \(Stats.whole(c.pctWithHelp))")
                out.append("Not yet: \(Stats.whole(c.pctNotYet))")
            }
            if let ch = r.check { out.append("New words check (\(ch.day)): \(ch.correct) of \(ch.scored) correct") }
        }
        return out
    }

    /// Figures for each talking target with practice or a check in the period, in the order given.
    public static func build(targets: [Target], trials: [Trial], checks: [NewWordsCheckResult], from: String, to: String) -> ProgressSummary {
        let inRange = trials.filter { $0.localDay >= from && $0.localDay <= to && $0.source != .newWordsCheck }
        let checkRuns = NewWordsCheck.runs(checks.filter { $0.localDay >= from && $0.localDay <= to })
        let rows: [Row] = targets.filter { !ListeningRules.isListening($0.id) }.compactMap { t in
            let tt = inRange.filter { $0.targetId == t.id }
            let run = checkRuns.last { $0.targetId == t.id }
            if tt.isEmpty && run == nil { return nil }
            let c = Stats.counts(tt)
            return Row(soundId: t.soundId, position: t.position, level: t.level, trials: c.total, scored: c.scored, correct: c.correct,
                       withHelp: c.withHelp, notYet: c.notYet, sessions: Stats.sessions(tt), days: Stats.practiceDays(tt),
                       check: run.map { CheckLine(day: $0.day, correct: $0.counts.correct, scored: $0.counts.scored) })
        }
        return ProgressSummary(fromDay: from, toDay: to, rows: rows)
    }
}

/// Applying a setup code to a child (Update Brief 4, 1.1). The code's sounds become the child's current sounds; nothing
/// is ever deleted. A sound the child already has at the same position and level carries on (with its history and its
/// hidden words); any other current sound is switched off and keeps its history; new ones start today.
public enum SetupApply {
    public struct Plan {
        /// Target rows to write: switched off, carried on or new. Every other target is left exactly as it is.
        public let save: [Target]
        /// Sounds in the code that this version of the app can't use (added in a later version).
        public let skipped: [SetupTarget]
        public let settings: ProfileSettings
        /// The new listening choices, or nil to leave the child's as they are (the code has none).
        public let listening: ListeningPlan?
        public var active: [Target] { save.filter { $0.active } }
    }

    public static func usable(_ pack: ContentPack, _ t: SetupTarget) -> Bool {
        guard let s = pack.soundById[t.soundId], s.targetable else { return false }
        return s.isCluster ? t.position == .initial && t.level != .isolation : s.positionList.contains(t.position)
    }

    public static func plan(_ pack: ContentPack, code: SetupCode, profileId: String, existing: [Target], settings: ProfileSettings,
                            listening: ListeningPlan, now: Int64, newId: () -> String) -> Plan {
        var seen = Set<String>()
        var wanted: [SetupTarget] = []
        for t in code.targets where usable(pack, t) {
            let key = t.soundId + "\u{1}" + t.position.rawValue
            if seen.insert(key).inserted { wanted.append(t) }
        }
        wanted = Array(wanted.prefix(Target.maxActive))
        var used = Set<String>()
        var save: [Target] = []
        for w in wanted {
            let match = existing
                .filter { $0.soundId == w.soundId && $0.position == w.position && $0.level == w.level && !used.contains($0.id) }
                .max { ($0.active ? 1 : 0, $0.startedAt) < ($1.active ? 1 : 0, $1.startedAt) }
            var t = match ?? Target(id: newId(), profileId: profileId, soundId: w.soundId, position: w.position, level: w.level, startedAt: now)
            used.insert(t.id)
            t.promptMode = w.mode; t.syllables = w.syllables; t.excludedSounds = w.excludedSounds; t.carrierStemId = w.carrierStemId
            t.weight = min(max(w.weight, 1), 2); t.listenFirst = w.listenFirst; t.active = true; t.endedAt = nil; t.status = .active
            save.append(t)
        }
        for t in existing where t.active && !used.contains(t.id) {
            var off = t
            off.active = false; off.endedAt = now
            save.append(off)
        }
        // Older home programme codes (version 1) don't carry a daily goal or scoring buttons, so those stay as they are.
        var s = settings
        s.trialsPerGame = code.trialsPerGame; s.repetitions = code.repetitions
        if code.v >= 2 { s.dailyGoal = code.dailyGoal; s.scoringButtons = code.scoringButtons }
        s = s.clamped()
        var l: ListeningPlan?
        if let c = code.listening {
            var sounds: [String] = []
            for id in c.sounds where !sounds.contains(id) {
                if let d = pack.soundById[id], d.targetable, !d.isCluster { sounds.append(id) }
            }
            sounds = Array(sounds.prefix(ListeningRules.maxSounds))
            var places = c.places.filter { ListeningRules.places.contains($0) }
            if places.isEmpty { places = ["initial"] }
            let plan = ListeningPlan(sounds: sounds, places: places, choices: min(max(c.choices, 2), 5), save: listening.save)
            l = plan.ready ? plan : nil
        }
        return Plan(save: save, skipped: code.targets.filter { !usable(pack, $0) }, settings: s, listening: l)
    }
}

/// QR codes drawn for a PDF. The app makes the pattern (Core Image on iOS, ZXing on Android); this draws it.
public enum Qr {
    /// Black squares on white with a four-square quiet margin, `sizeMm` wide.
    public static func svg(_ modules: [[Bool]], sizeMm: Int) -> String {
        let n = modules.count
        let q = 4
        let total = n + 2 * q
        var d = ""
        for y in 0..<n { for x in 0..<n where x < modules[y].count && modules[y][x] { d += "M\(x + q) \(y + q)h1v1h-1z" } }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 \(total) \(total)\" width=\"\(sizeMm)mm\" height=\"\(sizeMm)mm\" shape-rendering=\"crispEdges\">" +
            "<rect width=\"\(total)\" height=\"\(total)\" fill=\"#fff\"/><path fill=\"#000\" d=\"\(d)\"/></svg>"
    }
}

/// Plain-English descriptions of a setup code, for the summary shown before it is applied and for the homework card.
public enum SetupText {
    public static func sound(_ pack: ContentPack, _ id: String) -> String { pack.soundById[id].map { "/\($0.ipa)/" } ?? id }

    public static func place(_ pos: Position) -> String {
        switch pos {
        case .initial: return "at the start of words"
        case .medial: return "in the middle of words"
        case .final: return "at the end of words"
        }
    }

    public static func mode(_ m: PromptMode) -> String { m == .listenAndCopy ? "listen and copy" : "say it yourself" }

    public static func lengths(_ s: Set<Int>) -> String {
        let l = s.filter { (1...4).contains($0) }.sorted()
        guard let first = l.first, let last = l.last else { return "word lengths to suit the child's age" }
        let contiguous = last - first == l.count - 1
        let top = last == 4 ? "4 or more" : "\(last)"
        if l.count == 1 { return first == 4 ? "4 or more syllables" : first == 1 ? "1 syllable" : "\(first) syllables" }
        if contiguous { return "\(first)–\(top) syllables".replacingOccurrences(of: "–4 or more", with: " or more") }
        return l.map { $0 == 4 ? "4 or more" : "\($0)" }.joined(separator: ", ") + " syllables"
    }

    /// "/k/ at the start of words, single words, 1–2 syllables, listen and copy, …". Unknown sounds say so.
    public static func target(_ pack: ContentPack, _ t: SetupTarget) -> String {
        guard let s = pack.soundById[t.soundId] else { return "A sound this version of the app doesn't have (\(t.soundId)). Update the app to use it." }
        var parts = [s.isCluster ? "/\(s.ipa)/" : "/\(s.ipa)/ \(place(t.position))", ReportHtml.levelName(t.level)]
        if t.level != .isolation { parts.append(lengths(t.syllables)) }
        parts.append(mode(t.mode))
        if !t.excludedSounds.isEmpty { parts.append("leaving out words with " + t.excludedSounds.sorted().map { sound(pack, $0) }.joined(separator: ", ")) }
        if t.level == .carrier {
            if let id = t.carrierStemId, let stem = pack.carrierStems.first(where: { $0.id == id }) { parts.append("the same phrase every time (\"\(stem.text)\")") }
            else { parts.append("mixed phrases") }
        }
        if t.weight >= 2 { parts.append("extra practice") }
        if t.listenFirst { parts.append("listen first") }
        return parts.joined(separator: ", ")
    }

    public static func listening(_ pack: ContentPack, _ l: SetupListening) -> String {
        "Listening: " + l.sounds.map { sound(pack, $0) }.joined(separator: ", ") + ", " +
            ListeningRules.places.filter { l.places.contains($0) }.map { ListeningRules.placeName($0).lowercased() }.joined(separator: ", ") + ", \(l.choices) choices"
    }

    public static func settings(_ c: SetupCode) -> String {
        [
            "\(c.trialsPerGame) words per game",
            c.repetitions == 1 ? "say each word once" : "say each word \(c.repetitions) times",
            "daily goal of \(c.dailyGoal) words",
            c.scoringButtons == .three ? "Correct / With help / Not yet buttons" : "Correct / Not yet buttons",
        ].joined(separator: ", ") + (c.daysPerWeek.map { ", \($0) days a week" } ?? "")
    }

    /// Every line of the summary, in order.
    public static func lines(_ pack: ContentPack, _ c: SetupCode) -> [String] {
        c.targets.map { target(pack, $0) } + (c.listening.map { [listening(pack, $0)] } ?? []) + [settings(c)]
    }

    private static let months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

    /// "2026-12-07" → "7 Dec 2026".
    public static func date(_ day: String) -> String {
        let p = day.split(separator: "-").compactMap { Int($0) }
        guard p.count == 3, (1...12).contains(p[1]) else { return day }
        return "\(p[2]) \(months[p[1] - 1]) \(p[0])"
    }

    /// One example word on the homework card: its picture (a data: URL) or, without one, its emoji.
    public struct CardWord: Equatable, Sendable {
        public let text: String, imageSrc: String?, emoji: String
        public init(text: String, imageSrc: String?, emoji: String) { self.text = text; self.imageSrc = imageSrc; self.emoji = emoji }
    }

    private static func h(_ s: String) -> String { ReportHtml.h(s) }

    private static func capitalised(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }

    /// The printable A4 "homework card": the QR code, the code to type, the sounds in plain English with example pictures, and the note.
    public static func homeworkCard(appName: String, pack: ContentPack, code c: SetupCode, codeText: String, qrSvg: String, examples: [[CardWord]]) -> String {
        var sb = """
        <!doctype html><html><head><meta charset="utf-8"><style>
        @page { size: A4; margin: 14mm; }
        body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 12pt; color: #000; }
        h1 { font-size: 22pt; margin: 0 0 6pt; } h2 { font-size: 15pt; margin: 14pt 0 4pt; }
        .top { width: 100%; border-collapse: collapse; } .top td { vertical-align: top; padding: 0; }
        .qr { width: 64mm; text-align: center; } .code { font-family: Menlo, "Roboto Mono", monospace; font-size: 9.5pt; word-break: break-all; margin-top: 3pt; }
        .target { border: 1.5px solid #000; border-radius: 6pt; padding: 8pt 10pt; margin: 8pt 0; page-break-inside: avoid; }
        .word { display: inline-block; width: 30mm; text-align: center; margin: 6pt 4pt 0 0; vertical-align: top; font-size: 11pt; }
        .word img { width: 26mm; height: 26mm; object-fit: contain; } .emoji { font-size: 44pt; height: 26mm; line-height: 26mm; }
        .note { border: 1.5px dashed #000; border-radius: 6pt; padding: 8pt 10pt; margin-top: 12pt; font-size: 13pt; page-break-inside: avoid; }
        .foot { font-size: 9.5pt; margin-top: 16pt; border-top: 1px solid #000; padding-top: 4pt; }
        </style></head><body>
        """
        sb += "<table class=top><tr><td><h1>Speech practice homework card</h1>"
        sb += "<p>To set up practice in \(h(appName)), open the grown-ups' area, choose your child, then <b>Scan or type a setup code</b>, and scan this QR code. If the camera can't be used, type the code under it instead.</p>"
        if !c.therapistName.trimmingCharacters(in: .whitespaces).isEmpty { sb += "<p><b>From:</b> \(h(c.therapistName))</p>" }
        if let r = c.reviewDate { sb += "<p><b>Review date:</b> \(h(date(r)))</p>" }
        sb += "</td><td class=qr>\(qrSvg)<div class=code>\(h(codeText))</div></td></tr></table>"
        sb += "<h2>What to practise</h2>"
        for (i, t) in c.targets.enumerated() {
            sb += "<div class=target><b>\(h(capitalised(target(pack, t))))</b>"
            let words = i < examples.count ? examples[i] : []
            if !words.isEmpty {
                sb += "<div>"
                for w in words {
                    sb += "<div class=word>"
                    if let src = w.imageSrc { sb += "<img src=\"\(h(src))\" alt=\"\">" } else { sb += "<div class=emoji>\(h(w.emoji))</div>" }
                    sb += "<div>\(h(w.text))</div></div>"
                }
                sb += "</div>"
            }
            sb += "</div>"
        }
        if let l = c.listening { sb += "<div class=target><b>\(h(listening(pack, l)))</b></div>" }
        sb += "<p><b>Settings:</b> \(h(capitalised(settings(c)))).</p>"
        if !c.note.trimmingCharacters(in: .whitespaces).isEmpty {
            let name = c.therapistName.trimmingCharacters(in: .whitespaces)
            sb += "<div class=note><b>A note from \(h(name.isEmpty ? "your therapist" : name)):</b><br>\(h(c.note).replacingOccurrences(of: "\n", with: "<br>"))</div>"
        }
        sb += "<div class=foot>This card holds no name or personal details. \(h(appName)) is a practice tool. It does not assess or diagnose speech.</div></body></html>"
        return sb
    }
}
