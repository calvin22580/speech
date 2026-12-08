import Foundation

/// Progress and report figures (spec 6.5). Everything is a sum over trials.
public enum Stats {
    public struct Counts: Equatable, Sendable {
        public var total = 0, correct = 0, withHelp = 0, notYet = 0, skipped = 0, unscored = 0
        public init() {}
        /// RPT-02: scored trials = Correct + With help + Not yet.
        public var scored: Int { correct + withHelp + notYet }
        public var pctCorrect: Double? { pct(correct, scored) }
        public var pctWithHelp: Double? { pct(withHelp, scored) }
        public var pctNotYet: Double? { pct(notYet, scored) }
    }

    /// Exact percentage, or nil when nothing was scored.
    public static func pct(_ n: Int, _ d: Int) -> Double? { d == 0 ? nil : Double(n) * 100 / Double(d) }

    /// Rounds half up from the shortest decimal form of the number (same as Kotlin's BigDecimal.valueOf).
    static func roundHalfUp(_ p: Double, places: Int) -> String {
        var value = Decimal(string: "\(p)", locale: Locale(identifier: "en_US_POSIX")) ?? Decimal(p)
        var out = Decimal()
        NSDecimalRound(&out, &value, places, .plain)
        let n = NSDecimalNumber(decimal: out)
        let f = NumberFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.minimumFractionDigits = places
        f.maximumFractionDigits = places
        f.minimumIntegerDigits = 1
        f.usesGroupingSeparator = false
        return f.string(from: n) ?? "\(n)"
    }

    /// Whole numbers on screen and in PDFs (half up).
    public static func whole(_ p: Double?) -> String { p.map { roundHalfUp($0, places: 0) + "%" } ?? "–" }

    /// One decimal place in CSV (half up). Empty when nothing was scored.
    public static func oneDp(_ p: Double?) -> String { p.map { roundHalfUp($0, places: 1) } ?? "" }

    public static func counts<C: Collection>(_ trials: C) -> Counts where C.Element == Trial {
        var c = Counts()
        c.total = trials.count
        for t in trials {
            switch t.result {
            case .correct: c.correct += 1
            case .withHelp: c.withHelp += 1
            case .notYet: c.notYet += 1
            case .skipped: c.skipped += 1
            case .unscored: c.unscored += 1
            }
        }
        return c
    }

    public struct Filter: Equatable {
        public var fromDay: String? // inclusive, local yyyy-mm-dd
        public var toDay: String?
        public var targetIds: Set<String>?
        public var gameId: String?
        public var scoredOnly = false
        public init(fromDay: String? = nil, toDay: String? = nil, targetIds: Set<String>? = nil, gameId: String? = nil, scoredOnly: Bool = false) {
            self.fromDay = fromDay; self.toDay = toDay; self.targetIds = targetIds; self.gameId = gameId; self.scoredOnly = scoredOnly
        }
    }

    public static func filter(_ trials: [Trial], _ f: Filter) -> [Trial] {
        trials.filter { t in
            let d = t.localDay
            return (f.fromDay.map { d >= $0 } ?? true) && (f.toDay.map { d <= $0 } ?? true) &&
                (f.targetIds.map { $0.contains(t.targetId) } ?? true) && (f.gameId.map { t.gameId == $0 } ?? true) &&
                (!f.scoredOnly || t.result.isScored)
        }
    }

    public struct Point: Equatable {
        public let label: String
        public let counts: Counts
    }

    /// RPT-01: accuracy over time, by session or by practice day; points with nothing scored are left out.
    public static func series(_ trials: [Trial], bySession: Bool) -> [Point] {
        let groups: [[Trial]]
        if bySession {
            groups = Dictionary(grouping: trials, by: { $0.sessionId }).values
                .sorted { ($0.map(\.completedAt).min() ?? 0) < ($1.map(\.completedAt).min() ?? 0) }
        } else {
            let byDay = Dictionary(grouping: trials, by: { $0.localDay })
            groups = byDay.keys.sorted().compactMap { byDay[$0] }
        }
        return groups.map { g in Point(label: g[0].localDay, counts: counts(g)) }.filter { $0.counts.scored > 0 }
    }

    /// Practice days (distinct local days with any trial).
    public static func practiceDays<C: Collection>(_ trials: C) -> Int where C.Element == Trial { Set(trials.map { $0.localDay }).count }

    public static func sessions<C: Collection>(_ trials: C) -> Int where C.Element == Trial { Set(trials.map { $0.sessionId }).count }

    /// RPT-04: trials per day, independent (unscored) and scored (incl. skipped in a scored session).
    public struct Volume: Equatable {
        public let day: String
        public let independent: Int
        public let scored: Int
        public var total: Int { independent + scored }
    }

    public static func volumeByDay(_ trials: [Trial], from: String, to: String) -> [Volume] {
        let byDay = Dictionary(grouping: trials, by: { $0.localDay })
        var out: [Volume] = []
        var d = from
        var guardCount = 0
        while d <= to && guardCount < 4000 {
            let t = byDay[d] ?? []
            out.append(Volume(day: d, independent: t.filter { $0.result == .unscored }.count, scored: t.filter { $0.result != .unscored }.count))
            d = Dates.addDays(d, 1)
            guardCount += 1
        }
        return out
    }

    public static func volumeByWeek(_ trials: [Trial]) -> [Volume] {
        let byWeek = Dictionary(grouping: trials, by: { Dates.weekStart($0.localDay) })
        return byWeek.keys.sorted().map { w in
            let t = byWeek[w] ?? []
            return Volume(day: w, independent: t.filter { $0.result == .unscored }.count, scored: t.filter { $0.result != .unscored }.count)
        }
    }

    /// Listening games: one row for each sound and place, with how many were heard and how many were right first time
    /// (correct) or needed another listen (not yet).
    public struct ListeningRow: Equatable {
        public let soundId: String
        public let place: String
        public let counts: Counts
    }

    public static func listening(_ trials: [Trial]) -> [ListeningRow] {
        var groups: [String: [Trial]] = [:]
        for t in trials where ListeningRules.parts(t.targetId) != nil { groups[t.targetId, default: []].append(t) }
        return groups.compactMap { id, t -> ListeningRow? in
            guard let p = ListeningRules.parts(id) else { return nil }
            return ListeningRow(soundId: p.sound, place: p.place, counts: counts(t))
        }
        .sorted { a, b in
            if a.soundId != b.soundId { return a.soundId < b.soundId }
            return (ListeningRules.places.firstIndex(of: a.place) ?? 0) < (ListeningRules.places.firstIndex(of: b.place) ?? 0)
        }
    }

    /// Sound Tower: practice at levels other than the target's own, one row for each target and level. These never
    /// count in the target's own scores.
    public struct LevelRow: Equatable {
        public let targetId: String
        public let soundId: String
        public let position: Position
        public let level: Level
        public let counts: Counts
    }

    public static func otherLevels(_ trials: [Trial]) -> [LevelRow] {
        var groups: [String: [Trial]] = [:]
        for t in trials where TowerRules.levelOf(t.targetId) != nil { groups[t.targetId, default: []].append(t) }
        let order = Level.allCases
        return groups.compactMap { id, t -> LevelRow? in
            guard let level = TowerRules.levelOf(id) else { return nil }
            return LevelRow(targetId: TowerRules.baseTargetId(id), soundId: t[0].soundId, position: t[0].position, level: level, counts: counts(t))
        }
        .sorted { a, b in
            if a.soundId != b.soundId { return a.soundId < b.soundId }
            if a.position != b.position { return (Position.allCases.firstIndex(of: a.position) ?? 0) < (Position.allCases.firstIndex(of: b.position) ?? 0) }
            return (order.firstIndex(of: a.level) ?? 0) < (order.firstIndex(of: b.level) ?? 0)
        }
    }

    /// RPT-05: per item once it has 3 or more scored trials, hardest first.
    public struct WordRow: Equatable {
        public let item: String
        public let counts: Counts
    }

    public static func wordLevel(_ trials: [Trial], minScored: Int = 3) -> [WordRow] {
        // Talking only: a listening answer says nothing about how the word was said.
        let groups = Dictionary(grouping: trials.filter { $0.result.isScored && !ListeningRules.isListening($0.targetId) }, by: { $0.itemId ?? $0.customItemId ?? $0.itemText })
        return groups.values.map { WordRow(item: $0[0].itemText, counts: counts($0)) }
            .filter { $0.counts.scored >= minScored }
            .sorted { a, b in
                let pa = a.counts.pctCorrect ?? 0, pb = b.counts.pctCorrect ?? 0
                return pa != pb ? pa < pb : a.item < b.item
            }
    }

    /// RPT-06 review flag (information only): the last `sessionsInRow` scored sessions each had at least
    /// `minTrials` scored trials and Correct at or above `threshold`%.
    public static func readyForReview(_ trials: [Trial], threshold: Int = 80, sessionsInRow: Int = 3, minTrials: Int = 10) -> Bool {
        let sessions = Dictionary(grouping: trials.filter { $0.result.isScored }, by: { $0.sessionId }).values
            .sorted { ($0.map(\.completedAt).min() ?? 0) < ($1.map(\.completedAt).min() ?? 0) }
        guard sessions.count >= sessionsInRow else { return false }
        return sessions.suffix(sessionsInRow).allSatisfy { g in
            let c = counts(g)
            return c.scored >= minTrials && (c.pctCorrect ?? 0) >= Double(threshold)
        }
    }

    /// Daily goal progress for one local day.
    public static func trialsOnDay(_ trials: [Trial], _ day: String) -> Int { trials.filter { $0.localDay == day }.count }
}
