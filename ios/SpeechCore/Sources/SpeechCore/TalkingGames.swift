import Foundation

/// Talking games (Update Brief 4, 2.7): games that move from saying single words to using them. They use the usual
/// practice prompt, scoring and turn-taking, and are never offered in Listening mode (they are not in ListeningRules.games).
public enum TalkingGames {
    /// Busy picture: find pictures hidden in a big scene and say a sentence about each one.
    public static let busy = "busy"

    /// What's in the box?: a box shakes, the child guesses what is inside from 2 or 3 pictures by saying the word, then it opens.
    public static let box = "box"

    /// Describe and find (2 players): one player looks at a secret picture and describes it without saying its name, the
    /// next player finds it among 4 pictures, then they swap. Each go belongs to the describer, so only a child's own goes
    /// are scored; a grown-up's goes are not logged, as in every game.
    public static let describe = "describe"

    /// All talking games, in the order they join the map.
    public static let ids = [busy, box, describe]

    private static let articles: Set<String> = ["a", "an", "some", "the"]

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
    public static func foundSentence(_ item: PracticeItem, article: String?) -> String? { withArticle(item, article).map { "I found " + $0 } }

    /// The guess the child says in What's in the box?: "Is it a cat?". Single words only, like `foundSentence`.
    public static func guessSentence(_ item: PracticeItem, article: String?) -> String? { withArticle(item, article).map { "Is it \($0)?" } }

    /// "a cat" for a single word with an article; nil when the word is said as usual.
    private static func withArticle(_ item: PracticeItem, _ article: String?) -> String? {
        guard !item.isSoundCard, item.level == .words, let a = article, articles.contains(a) else { return nil }
        return a + " " + item.word
    }

    /// Pictures to choose between in What's in the box?: 2 for 4–5 year olds, 3 for older children.
    public static func boxChoices(_ ageBand: AgeBand?) -> Int { ageBand == .older ? 3 : 2 }

    /// The choices with no word twice (a list with only one word gives one choice).
    public static func distinctChoices(_ items: [PracticeItem]) -> [PracticeItem] {
        var seen = Set<String>()
        return items.filter { seen.insert($0.identity).inserted }
    }

    /// What the bird says when the box opens, whatever was guessed: "It's a cat!" ("It's tennis!" when there's no article).
    public static func revealLine(_ item: PracticeItem, article: String?) -> String {
        if item.isSoundCard { return item.display }
        if let a = article, articles.contains(a) { return "It's \(a) \(item.word)!" }
        return "It's \(item.word)!"
    }

    /// Pictures to find the secret one among in Describe and find.
    public static let describeChoices = 4

    /// Describe and find needs two players: a child who starts it alone gets a grown-up joining in.
    public static func needsPartner(_ gameId: String, seats: Int) -> Bool { gameId == describe && seats < 2 }

    /// Who finds the describer's picture: the next player along, so everyone describes and everyone finds.
    public static func finder(_ describer: Int, players: Int) -> Int { players < 2 ? describer : ((describer + 1) % players + players) % players }

    /// Questions that help a describer get going. The bird asks one when it is tapped.
    public static let clues = ["What colour is it?", "Where do you find it?", "What does it do?"]

    /// What the describer says once their picture is found: "It's a cat!". Single words only, like `foundSentence`.
    public static func describeSentence(_ item: PracticeItem, article: String?) -> String? { withArticle(item, article).map { "It's \($0)!" } }

    /// "#RRGGBB" or "#RRGGBBAA" as 0xAARRGGBB. Anything unreadable is see-through.
    public static func argb(_ hex: String) -> UInt32 {
        let h = hex.hasPrefix("#") ? String(hex.dropFirst()) : hex
        guard h.count == 6 || h.count == 8, let v = UInt32(h, radix: 16) else { return 0 }
        return h.count == 6 ? 0xFF00_0000 | v : ((v & 0xFF) << 24) | (v >> 8)
    }
}
