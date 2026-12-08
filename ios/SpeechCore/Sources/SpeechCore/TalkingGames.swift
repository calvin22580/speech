import Foundation

/// Talking games (Update Brief 4, 2.7): games that move from saying single words to using them. They use the usual
/// practice prompt, scoring and turn-taking, and are never offered in Listening mode (they are not in ListeningRules.games).
public enum TalkingGames {
    /// Busy picture: find pictures hidden in a big scene and say a sentence about each one.
    public static let busy = "busy"

    /// All talking games, in the order they join the map.
    public static let ids = [busy]

    /// Pictures hidden in each busy picture: 8 for 4–5 year olds, 10 for older children (the brief asks for 8 to 12).
    public static func busyCount(_ ageBand: AgeBand?, places: Int) -> Int { min(ageBand == .older ? 10 : 8, places) }

    /// The scene for a round: the park, the kitchen and the beach in turn. Nil when the content pack has none.
    public static func scene(_ pack: ContentPack, round: Int) -> BusyScene? {
        let all = pack.busyScenes
        if all.isEmpty { return nil }
        return all[((round % all.count) + all.count) % all.count]
    }

    /// Which hiding places get a picture this round: `n` different ones, picked at random. The rest stay empty.
    public static func hidingPlaces(_ scene: BusyScene, n: Int, rng: Rng = Rng()) -> [Int] {
        var random = rng
        return Array(Array(scene.spots.indices).shuffled(using: &random).prefix(n))
    }

    /// The word bank's article for a picture ("a", "an", "some" or "none"), or "the" for a grown-up's own word.
    public static func article(_ pack: ContentPack, _ item: PracticeItem) -> String? {
        if let id = item.itemId { return pack.itemById[id]?.article }
        return item.customItemId != nil ? "the" : nil
    }

    /// The sentence the child says about a picture they found: "I found a cat". Only for single words: at the phrase and
    /// sentence levels the word is already in a phrase, and a sound on its own has no word. Words without an article
    /// ("tennis") are said on their own, as usual. The trial still records the word itself, so reports don't change.
    public static func foundSentence(_ item: PracticeItem, article: String?) -> String? {
        if item.isSoundCard || item.level != .words { return nil }
        switch article {
        case "a", "an", "some", "the": return "I found \(article!) \(item.word)"
        default: return nil
        }
    }

    /// "#RRGGBB" or "#RRGGBBAA" as 0xAARRGGBB. Anything unreadable is see-through.
    public static func argb(_ hex: String) -> UInt32 {
        let h = hex.hasPrefix("#") ? String(hex.dropFirst()) : hex
        guard h.count == 6 || h.count == 8, let v = UInt32(h, radix: 16) else { return 0 }
        return h.count == 6 ? 0xFF00_0000 | v : ((v & 0xFF) << 24) | (v >> 8)
    }
}
