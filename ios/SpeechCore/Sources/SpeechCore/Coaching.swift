import Foundation

/// Coaching cards for the grown-up (Update Brief 4, 1.3). Kept in step with android/core/Coaching.kt.
///
/// Each sound's card comes from content/coaching_cards.csv. Any part a sound leaves blank takes the default card's text,
/// and a sound with no card of its own gets the default card on its own (marked `general`).
public enum Coaching {
    public static let defaultId = "default"

    /// A card ready to show: every part filled in.
    public struct Card: Equatable, Sendable {
        public let soundId: String
        public let howMade: String
        public let cues: [String]
        public let respond: String
        public let scoring: String
        /// The side-view mouth picture, or nil until it is supplied.
        public let mouth: String?
        /// True while the wording still waits for the speech and language therapy lead's approval.
        public let draft: Bool
        /// True when the sound has no card of its own and these are the general tips.
        public let general: Bool
    }

    /// The card for a sound, or nil when the content has no coaching cards at all.
    public static func card(_ pack: ContentPack, soundId: String) -> Card? { card(pack.coachingCards, soundId: soundId) }

    /// The card for a sound from a list of cards (the content's own, or a test's).
    public static func card(_ cards: [CoachingCard], soundId: String) -> Card? {
        let d = cards.first { $0.sound == defaultId }
        let c = cards.first { $0.sound == soundId && soundId != defaultId }
        if d == nil && c == nil { return nil }
        func pick(_ own: String?, _ fallback: String?) -> String {
            if let own, !own.trimmingCharacters(in: .whitespaces).isEmpty { return own }
            return fallback ?? ""
        }
        func blank(_ s: String) -> Bool { s.trimmingCharacters(in: .whitespaces).isEmpty }
        let usesDefault = c.map { blank($0.howMade) || $0.cues.isEmpty || blank($0.respond) || blank($0.scoring) } ?? true
        let ownCues = c?.cues ?? []
        return Card(
            soundId: soundId,
            howMade: pick(c?.howMade, d?.howMade),
            cues: ownCues.isEmpty ? (d?.cues ?? []) : ownCues,
            respond: pick(c?.respond, d?.respond),
            scoring: pick(c?.scoring, d?.scoring),
            mouth: c?.mouth,
            draft: c?.status == "placeholder" || (usesDefault && d?.status == "placeholder"),
            general: c == nil
        )
    }

    /// Sounds listed under Settings, Help for adults: every sound that can be practised, in the content's order.
    public static func listed(_ pack: ContentPack) -> [SoundDef] { pack.coachingCards.isEmpty ? [] : pack.targetableSounds }

    /// Whether to open a sound's card by itself, just before the grown-up scores that sound for the first time: only
    /// when automatic cards are on, the card has not been shown for that sound before, and there is a card to show.
    public static func showAutomatically(_ pack: ContentPack, soundId: String, automaticOn: Bool, alreadyShown: Bool) -> Bool {
        automaticOn && !alreadyShown && card(pack, soundId: soundId) != nil
    }
}
