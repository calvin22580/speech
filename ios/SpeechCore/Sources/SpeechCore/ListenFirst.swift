import Foundation

/// Listen first (Update Brief 4, 2.8). For a target with "Listen first" switched on, before a talking game starts, the
/// bird says 10 to 15 words with the target sound while their pictures float slowly past. The child just listens: nothing
/// is scored or recorded. It takes about 30 seconds and a grown-up can skip it.
///
/// The words come from content/listen_first.csv (lists for the SLT lead to edit). A target with no list uses its own
/// practice words. It is not repeated for the same child within `againAfterMs`, so "Again" goes straight back in.
/// Mirrors ListenFirst.kt.
public enum ListenFirst {
    /// At most this many words, however many targets have it on.
    public static let maxWords = 15
    /// Words taken from a target's practice words when it has no list.
    public static let practiceWords = 12
    /// Time for each word: 12 words take about 30 seconds.
    public static let wordMs: Int64 = 2500
    /// Not again for the same child within this time (so it comes once a sitting, not before every "Again").
    public static let againAfterMs: Int64 = 20 * 60_000

    /// Said by the bird (recorded voice) before and after the words.
    public static let intro = "Let's listen first."
    public static let outro = "Now it's your turn!"

    /// Settings key: when the child last heard listen first (ms).
    public static func heardKey(_ profileId: String) -> String { "listen_heard:" + profileId }

    /// True when listen first is due: never heard, or heard more than `againAfterMs` ago.
    public static func due(heardAt: Int64?, now: Int64) -> Bool {
        guard let heardAt else { return true }
        return now - heardAt >= againAfterMs || now < heardAt
    }

    /// The list for a target from the content file (empty when it has none).
    public static func listFor(_ pack: ContentPack, _ target: Target) -> [PackItem] {
        guard let list = pack.listenFirst.first(where: { $0.sound == target.soundId && $0.position == target.position.rawValue }) else { return [] }
        return list.items.compactMap { pack.itemById[$0] }
    }

    /// The words to say for the `targets` that have listen first switched on: each one's list (or, with no list, some of
    /// its own practice words), taken in turn, no word twice, up to `maxWords`. Empty when none has it on.
    public static func words(_ pack: ContentPack, engine: PracticeEngine, targets: [Target], ageBand: AgeBand?, rng: Rng = Rng()) -> [PackItem] {
        var random = rng
        let lists: [[PackItem]] = targets.filter { $0.active && $0.listenFirst }.map { t in
            let listed = listFor(pack, t)
            return listed.isEmpty ? Array(engine.itemsFor(t, ageBand: ageBand).shuffled(using: &random).prefix(practiceWords)) : listed
        }
        var out: [PackItem] = []
        var seen = Set<String>()
        var k = 0
        while out.count < maxWords && lists.contains(where: { k < $0.count }) {
            for l in lists where k < l.count && out.count < maxWords {
                if seen.insert(l[k].id).inserted { out.append(l[k]) }
            }
            k += 1
        }
        return out
    }
}
