import Foundation

/// The session planner for schools (Update Brief 4, 1.5): a grown-up picks up to four children and a game (or "Surprise
/// me") and the game starts straight away with each child's own sounds. Kept in step with android/core/SessionPlanner.kt.
public enum SessionPlanner {
    public static let maxChildren = SavedSession.maxChildren

    /// A child's latest practice session, shown on the picker so the grown-up can see who is due.
    public struct LastSession: Equatable, Sendable {
        public let day: String
        public let words: Int
        public init(day: String, words: Int) { self.day = day; self.words = words }
    }

    /// The latest session in a child's trials: its day and how many words were practised in it. Nil if none.
    public static func lastSession(_ trials: [Trial]) -> LastSession? {
        let groups = Dictionary(grouping: trials.filter { $0.source != .newWordsCheck }, by: { $0.sessionId })
        guard let latest = groups.max(by: { a, b in
            (a.value.map(\.completedAt).max() ?? 0) < (b.value.map(\.completedAt).max() ?? 0)
        }), let end = latest.value.max(by: { $0.completedAt < $1.completedAt }) else { return nil }
        return LastSession(day: end.localDay, words: latest.value.count)
    }

    /// "Last session today · 24 words", "Last session 3 Dec (4 days ago) · 18 words", or "No sessions yet".
    public static func describe(_ last: LastSession?, today: String) -> String {
        guard let last else { return "No sessions yet" }
        let days = Int(Dates.dayNumber(today) - Dates.dayNumber(last.day))
        let whenText: String
        if days <= 0 {
            whenText = "today"
        } else if days == 1 {
            whenText = "yesterday"
        } else {
            let d = SetupText.date(last.day)
            let short = last.day.prefix(4) == today.prefix(4) ? String(d[..<(d.lastIndex(of: " ") ?? d.endIndex)]) : d
            whenText = short + " (\(days) days ago)"
        }
        return "Last session \(whenText) · \(last.words) word\(last.words == 1 ? "" : "s")"
    }

    /// Tapping a child adds them (up to four) or takes them out. The first child picked leads the game.
    public static func toggle(_ selected: [String], _ id: String) -> [String] {
        if selected.contains(id) { return selected.filter { $0 != id } }
        if selected.count >= maxChildren { return selected }
        return selected + [id]
    }

    /// The game to play: the one chosen, or any game for "Surprise me" (or a game this version doesn't have).
    public static func pickGame(_ gameId: String) -> String {
        var g = SystemRandomNumberGenerator()
        return pickGame(gameId, using: &g)
    }

    public static func pickGame<R: RandomNumberGenerator>(_ gameId: String, using random: inout R) -> String {
        if gameId != SavedSession.surprise && Games.ids.contains(gameId) { return gameId }
        return Games.ids[Int(random.next(upperBound: UInt64(Games.ids.count)))]
    }

    /// Who plays, in order: the chosen children who can still practise (still on the device, not archived, with sounds
    /// chosen), at most four. The first leads the game; the rest take turns with them. Empty if nobody can play.
    public static func players(_ childIds: [String], canPlay: (String) -> Bool) -> [String] {
        var seen = Set<String>()
        return Array(childIds.filter { seen.insert($0).inserted && canPlay($0) }.prefix(maxChildren))
    }

    /// A saved session's name, tidied. Nil if there is nothing left to call it.
    public static func cleanName(_ name: String) -> String? {
        let words = name.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        let cut = String(words.prefix(SavedSession.maxName))
        return cut.isEmpty ? nil : cut
    }
}
