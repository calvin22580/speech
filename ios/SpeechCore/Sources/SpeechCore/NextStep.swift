import Foundation

/// "Ready for the next step?" hints (Update Brief 4, 2.1). A card on the grown-ups' home screen when a child may be ready
/// to move a sound up a level. The grown-up always decides: the app never changes a level by itself, and the card is
/// never shown to a child. Kept in step with android/core's NextStep.kt.
///
/// The rule (editable in Settings, starting values from content/next_step.json): threshold% or more Correct (With help
/// does not count) in each of the last `sessions` sessions at the target's current level, each with at least `minTrials`
/// scored turns. Only games count: away from the screen logs and the new words check are left out. A session with fewer
/// scored turns for this sound than the minimum is left out (it neither counts for nor against), because a game shared
/// between several sounds gives each sound fewer turns.
public enum NextStep {
    /// Setting holding when "Not yet" was pressed (epoch ms). Only sessions after it count, so the card returns once enough new sessions qualify.
    public static func notYetKey(_ targetId: String) -> String { "nextstep_notyet:\(targetId)" }

    /// Setting holding the day "Remind me later" was pressed. The card stays away for the rest of that day.
    public static func laterKey(_ targetId: String) -> String { "nextstep_later:\(targetId)" }

    /// The rule on this device: the grown-up's own setting once they have changed it, otherwise the content file's.
    public static func rule(_ pack: ContentPack, stored: String?) -> NextStepRule {
        guard let stored, !stored.trimmingCharacters(in: .whitespaces).isEmpty else { return pack.nextStep?.rule ?? NextStepRule() }
        return NextStepRule.decode(stored)
    }

    /// How a level is written on the card.
    public static func levelName(_ pack: ContentPack, _ l: Level) -> String {
        if let n = pack.nextStep?.levelNames[l], !n.trimmingCharacters(in: .whitespaces).isEmpty { return n }
        return ReportHtml.levelName(l)
    }

    /// The level to suggest after the target's current one, or nil (the top level, or a level the file leaves out).
    public static func nextLevel(_ pack: ContentPack, _ t: Target) -> Level? {
        guard let next = pack.nextStep?.nextLevel[t.level] else { return nil }
        // Blends (sp, bl…) are never practised on their own.
        if next == .isolation && pack.soundById[t.soundId]?.isCluster == true { return nil }
        return next
    }

    /// One session's scored turns for a target at its current level. `at` is when the session's first turn ended.
    public struct SessionScore: Equatable, Sendable {
        public let sessionId: String
        public let at: Int64
        public let counts: Stats.Counts

        public func qualifies(_ rule: NextStepRule) -> Bool { counts.scored >= rule.minTrials && (counts.pctCorrect ?? 0) >= Double(rule.threshold) }
    }

    /// Sessions in games for `t` at its current level, oldest first.
    public static func sessions(_ t: Target, _ trials: [Trial]) -> [SessionScore] {
        let mine = trials.filter { $0.targetId == t.id && $0.level == t.level && $0.source == .game && $0.result.isScored }
        return Dictionary(grouping: mine, by: \.sessionId)
            .map { id, g in SessionScore(sessionId: id, at: g.map(\.completedAt).min()!, counts: Stats.counts(g)) }
            .sorted { $0.at != $1.at ? $0.at < $1.at : $0.sessionId < $1.sessionId }
    }

    /// True when the rule is met. Only sessions after `after` count (after "Not yet", that many new sessions must qualify).
    public static func met(_ t: Target, _ trials: [Trial], _ rule: NextStepRule, after: Int64? = nil) -> Bool {
        let full = sessions(t, trials).filter { s in (after.map { s.at > $0 } ?? true) && s.counts.scored >= rule.minTrials }
        return full.count >= rule.sessions && full.suffix(rule.sessions).allSatisfy { $0.qualifies(rule) }
    }

    public struct Hint: Equatable, Sendable {
        public let target: Target
        public let next: Level
        public let text: String
        public let move: String
        public let notYet: String
        public let later: String
    }

    /// Fills {key} places in one pass, the same as the Kotlin regex: a value is never filled in again, and an unknown place stays.
    static func fill(_ s: String, _ values: [String: String]) -> String {
        var out = ""
        var rest = Substring(s)
        while let open = rest.firstIndex(of: "{") {
            out += rest[..<open]
            let after = rest[rest.index(after: open)...]
            if let close = after.firstIndex(of: "}") {
                let key = String(after[..<close])
                if !key.isEmpty, key.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "_") }), let v = values[key] {
                    out += v
                    rest = after[after.index(after: close)...]
                    continue
                }
            }
            out += "{"
            rest = after
        }
        return out + rest
    }

    /// The card for one target, or nil when none is due: the target must be in use (not paused or achieved), have a level
    /// to move to, meet the rule, and not be put off by "Not yet" (`notYetAt`) or "Remind me later" (`laterDay`).
    public static func hint(_ pack: ContentPack, nickname: String, target t: Target, trials: [Trial], rule: NextStepRule,
                            notYetAt: Int64?, laterDay: String?, today: String) -> Hint? {
        guard let c = pack.nextStep else { return nil }
        if !t.active || t.status != .active || ListeningRules.isListening(t.id) { return nil }
        guard let next = nextLevel(pack, t) else { return nil }
        if let laterDay, laterDay >= today { return nil }
        if !met(t, trials, rule, after: notYetAt) { return nil }
        let values = [
            "name": nickname.trimmingCharacters(in: .whitespaces),
            "level": levelName(pack, t.level),
            "next": levelName(pack, next),
            "sound": WeeklySummary.targetName(pack, t),
            "threshold": "\(rule.threshold)",
            "lastSessions": rule.sessions == 1 ? "last session" : "last \(rule.sessions) sessions",
        ]
        return Hint(target: t, next: next, text: fill(c.card, values), move: fill(c.move, values), notYet: fill(c.notYet, values), later: fill(c.later, values))
    }

    /// The line kept in the child's target history when a grown-up moves the sound up from the card.
    public static func historyText(_ pack: ContentPack, _ t: Target, _ next: Level) -> String {
        "\(WeeklySummary.targetName(pack, t)): moved from \(levelName(pack, t.level)) to \(levelName(pack, next)) (Ready for the next step?)"
    }

    /// Plain words for the rule, for Settings.
    public static func ruleText(_ rule: NextStepRule) -> String {
        let sessions = rule.sessions == 1 ? "their last session" : "each of their last \(rule.sessions) sessions"
        return "A card appears on the grown-ups' home screen when a child scores \(rule.threshold)% Correct or more (With help does not count) in "
            + "\(sessions) at one level, with at least \(rule.minTrials) scored turns each time. You always decide; the app never changes a level by itself."
    }
}
