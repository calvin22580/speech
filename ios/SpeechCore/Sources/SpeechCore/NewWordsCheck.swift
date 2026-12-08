import Foundation

/// The new words check (Update Brief 4, 1.2): a short check, scored by an adult, with words that have the target sound but
/// that the child never practises in the app. Results live in their own table and never count towards practice accuracy.
/// Kept in step with android/core/NewWordsCheck.kt.
public enum NewWordsCheck {
    /// The grown-ups' home screen offers a check after this many practice sessions on a target since the last check or skip.
    public static let sessionsBetween = 5

    /// A list needs at least this many words before the check is offered for it.
    public static let minWords = 5
    public static let maxWords = 10

    /// Device setting that remembers when the adult last skipped the offer for a target (epoch ms).
    public static func skipKey(_ targetId: String) -> String { "nwc_skip_\(targetId)" }

    /// Check words for a talking target's sound and position, at most `maxWords`. Listening targets have none.
    public static func words(_ pack: ContentPack, _ target: Target) -> [CheckWord] {
        if ListeningRules.isListening(target.id) { return [] }
        let wanted = SoundTarget(target.soundId, target.position)
        return Array(pack.checkWords.filter { $0.status != "retired" && $0.targetSet.contains(wanted) }.prefix(maxWords))
    }

    public static func available(_ pack: ContentPack, _ target: Target) -> Bool { words(pack, target).count >= minWords }

    /// Practice sessions with this target that ended after `sinceMs`.
    public static func sessionsSince(_ trials: [Trial], targetId: String, sinceMs: Int64) -> Int {
        Set(trials.filter { $0.targetId == targetId && $0.completedAt > sinceMs && $0.source != .newWordsCheck }.map { $0.sessionId }).count
    }

    public static func lastCheckAt(_ checks: [NewWordsCheckResult], targetId: String) -> Int64? {
        checks.filter { $0.targetId == targetId }.map { $0.completedAt }.max()
    }

    /// True when the grown-ups' home screen should offer a check for this target.
    public static func due(_ pack: ContentPack, _ target: Target, trials: [Trial], checks: [NewWordsCheckResult], skippedAt: Int64?) -> Bool {
        if !target.active || target.status != .active || !available(pack, target) { return false }
        let since = max(lastCheckAt(checks, targetId: target.id) ?? 0, skippedAt ?? 0)
        return sessionsSince(trials, targetId: target.id, sinceMs: since) >= sessionsBetween
    }

    public static func counts<C: Collection>(_ checks: C) -> Stats.Counts where C.Element == NewWordsCheckResult {
        var c = Stats.Counts()
        c.total = checks.count
        for r in checks {
            switch r.result {
            case .correct: c.correct += 1
            case .withHelp: c.withHelp += 1
            case .notYet: c.notYet += 1
            case .skipped: c.skipped += 1
            case .unscored: c.unscored += 1
            }
        }
        return c
    }

    /// One sitting: every word scored for one target on one local day.
    public struct Run: Equatable {
        public let targetId: String
        public let day: String
        public let counts: Stats.Counts
        public let words: [NewWordsCheckResult]
    }

    public static func runs(_ checks: [NewWordsCheckResult]) -> [Run] {
        var order: [String] = []
        var groups: [String: [NewWordsCheckResult]] = [:]
        for c in checks {
            let key = c.targetId + "\u{1}" + c.localDay
            if groups[key] == nil { order.append(key) }
            groups[key, default: []].append(c)
        }
        let runs = order.map { key -> Run in
            let v = groups[key]!.sorted { $0.completedAt < $1.completedAt }
            return Run(targetId: v[0].targetId, day: v[0].localDay, counts: counts(v), words: v)
        }
        return runs.sorted { a, b in a.day != b.day ? a.day < b.day : a.words[0].completedAt < b.words[0].completedAt }
    }

    /// "6 of 10 correct (60%)": the plain line shown for a run.
    public static func line(_ run: Run) -> String {
        "\(run.counts.correct) of \(run.counts.scored) correct (\(Stats.whole(run.counts.pctCorrect)))"
    }

    /// Where a run sits on a chart with one point per practice session (`sessionDays`, oldest first): between the last
    /// session on or before its day and the next one. Index units, so 0 is the first session.
    public static func chartX(_ sessionDays: [String], _ day: String) -> Double {
        let n = sessionDays.count
        if n <= 1 { return 0 }
        let k = sessionDays.filter { $0 <= day }.count
        if k == 0 { return 0 }
        if k >= n { return Double(n - 1) }
        return Double(k) - 0.5
    }

    /// Chart points (x in session index units, y = % Correct) for one target's runs. Runs with nothing scored are left out.
    public static func chartPoints(_ sessionDays: [String], _ runs: [Run]) -> [(Double, Double)] {
        runs.compactMap { r in r.counts.pctCorrect.map { (chartX(sessionDays, r.day), $0) } }
    }
}
