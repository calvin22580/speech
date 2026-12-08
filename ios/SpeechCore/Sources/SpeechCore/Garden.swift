import Foundation

/// Something that grows (Update Brief 4, 2.5): each child's garden, reached from the map. A new plant grows for every
/// 50 words practised (in the app or away from the screen), and the garden friend gets bigger and gains things to wear.
/// The garden only ever grows: the highest level reached is kept on the profile (growth_level), so it never shrinks,
/// wilts or goes backwards, whatever happens to the practice records and however long the gap.
///
/// A child coming back after a week or more away is welcomed by name, with no mention of the days missed.
/// Mirrors Garden.kt.
public enum Garden {
    /// The garden's place on the map: one more stop at the end of the road, after the games.
    public static let place = "garden"
    public static let name = "My garden"
    public static let wordsPerPlant = 50
    /// Days away before the "welcome back".
    public static let awayDays = 7
    /// The friend grows one size every few plants, up to `maxSize`.
    public static let plantsPerSize = 3
    public static let maxSize = 8

    /// Plant pictures, in the order they grow (then round again).
    public static let plants = [
        "plant_daisy", "plant_tulip", "plant_bush", "plant_rose", "plant_corn", "plant_mushroom",
        "plant_thistle", "plant_cabbage", "plant_tulip", "plant_lettuce", "plant_daisy", "plant_tree",
    ]
    public static let seed = "plant_seed"

    /// Things the friend wears, and the number of plants that brings each one. Later ones are added, never swapped out.
    public static let wears: [(Int, String)] = [(4, "bow"), (8, "glasses"), (14, "cap"), (24, "crown")]

    /// Said by Pip (recorded voice). The welcome on screen also has the child's name.
    public static let look = "Look at your garden! It grows when you practise."
    public static let grown = "Your garden has grown!"
    public static let empty = "Practise some words to grow your first flower!"
    public static let welcomeSpoken = "Welcome back! Your garden missed you. Let's grow it some more."

    public static func welcome(_ name: String) -> String {
        let first = name.split(whereSeparator: { $0 == " " || $0 == "\t" || $0 == "\n" }).first.map(String.init) ?? name
        return "Welcome back, \(first)! Your garden missed you, let's grow it some more."
    }

    /// Plants grown: one per 50 words, never less than the highest already reached.
    public static func level(totalWords: Int, stored: Int) -> Int { max(max(stored, 0), max(totalWords, 0) / wordsPerPlant) }

    /// The garden's plants in the order they grew.
    public static func plantList(_ level: Int) -> [String] { (0..<max(level, 0)).map { plants[$0 % plants.count] } }

    /// The friend's size step, 0 to `maxSize`.
    public static func size(_ level: Int) -> Int { min(max(level, 0) / plantsPerSize, maxSize) }

    /// How big the friend is drawn, as a share of the largest: from a little under half to full size.
    public static func scale(_ level: Int) -> Double { 0.45 + 0.55 * Double(size(level)) / Double(maxSize) }

    /// What the friend wears (dress-up item ids). A crown takes the cap's place on the head; nothing is ever taken away otherwise.
    public static func wearing(_ level: Int) -> [String] {
        let got = wears.filter { level >= $0.0 }.map(\.1)
        return got.contains("crown") ? got.filter { $0 != "cap" } : got
    }

    /// The garden friend: a hedgehog, or a rabbit when the child's own friend is the hedgehog.
    public static func friend(_ avatarId: String) -> String { avatarId == "hedgehog" ? "rabbit" : "hedgehog" }

    /// Plants new since the garden was last looked at (they grow in with a little pop).
    public static func newSince(_ seen: Int?, _ level: Int) -> Int {
        guard let seen else { return 0 }
        return max(level - seen, 0)
    }

    /// True when the child is back after `awayDays` or more days since they were last here.
    public static func welcomeBack(lastActiveDay: String?, today: String) -> Bool {
        guard let last = lastActiveDay else { return false }
        return Dates.dayNumber(today) - Dates.dayNumber(last) >= Int64(awayDays)
    }

    /// Settings key: the garden level the child last saw.
    public static func seenKey(_ profileId: String) -> String { "garden_seen:" + profileId }
}
