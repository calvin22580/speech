import Foundation

/// Child self-check (Update Brief 4, 2.3). With "Child checks their own word" on, after the child records a word and hears
/// it back, Pip asks "Did that sound right?" and the child taps thumbs up or "Try again" (an ear). Either way the child
/// gets a star. Then the grown-up scores as usual, and the child's answer is kept with the trial. Kept in step with
/// android/core's ChildSelfCheck.kt.
public enum ChildSelfCheck {
    public static let question = "Did that sound right?"
    public static let yes = "Yes"
    public static let tryAgain = "Try again"
    public static let note = "When the child checks their own word, they listen back to their recording and tap thumbs up or try again before the adult scores. "
        + "Agreement compares the two: thumbs up with Correct, try again with Not yet. Words scored With help are left out."

    /// Whether the child and the grown-up agreed about one word: thumbs up with Correct, try again with Not yet. Nil when
    /// there is nothing to compare: no self-check, not scored, or With help (said with the grown-up's help, so neither
    /// answer is clearly right).
    public static func agrees(_ t: Trial) -> Bool? {
        if t.selfCheck == .none { return nil }
        switch t.result {
        case .correct: return t.selfCheck == .thumbsUp
        case .notYet: return t.selfCheck == .tryAgain
        default: return nil
        }
    }

    public struct Agreement: Equatable, Sendable {
        public let compared: Int
        public let agreed: Int
        public var pct: Double? { Stats.pct(agreed, compared) }
        /// "Child agreed with adult: 75%".
        public var line: String { "Child agreed with adult: \(Stats.whole(pct))" }
        public var detail: String { "\(agreed) of \(compared) \(compared == 1 ? "word" : "words") checked by both" }
    }

    /// Agreement over `trials`, or nil when no word was checked by both the child and the grown-up.
    public static func agreement<C: Collection>(_ trials: C) -> Agreement? where C.Element == Trial {
        let a = trials.compactMap { agrees($0) }
        return a.isEmpty ? nil : Agreement(compared: a.count, agreed: a.filter { $0 }.count)
    }

    /// True when any trial has the child's own check, so reports show the section (and nothing changes otherwise).
    public static func any(_ trials: [Trial]) -> Bool { trials.contains { $0.selfCheck != .none } }

    /// Talking turns only, for a child with the setting on and Record and listen back working.
    public static func on(_ settings: ProfileSettings, recordOn: Bool, listening: Bool) -> Bool { settings.childSelfCheck && recordOn && !listening }
}
