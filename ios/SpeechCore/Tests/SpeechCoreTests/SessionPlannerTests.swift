import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 1.5: the session planner. Same checks as android/core's SessionPlannerTest.kt.

private let planDay: Int64 = 86_400_000

private func planTrial(_ id: String, _ session: String, _ at: Int64, _ source: TrialSource = .game) -> Trial {
    Trial(id: id, sessionId: session, profileId: "p1", targetId: "t1", itemId: nil, customItemId: nil, itemText: "cat", soundId: "k",
          position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: .correct, completedBy: .adultScore,
          presentedAt: at, completedAt: at, tzOffsetMin: 0, gameId: "ladder", source: source)
}

/// A repeatable generator for the "Surprise me" test.
private struct Seeded: RandomNumberGenerator {
    var state: UInt64
    mutating func next() -> UInt64 {
        state &+= 0x9E3779B97F4A7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9
        z = (z ^ (z >> 27)) &* 0x94D049BB133111EB
        return z ^ (z >> 31)
    }
}

final class SessionPlannerTests: XCTestCase {
    /// Check it works: the picker shows each child's last session date and how many words they practised in it.
    func testLastSessionIsTheLatestWithItsWordCount() {
        let base = Dates.dayNumber("2026-12-01") * planDay
        let trials = [
            planTrial("a", "s1", base), planTrial("b", "s1", base + 1000),
            planTrial("c", "s2", base + 2 * planDay), planTrial("d", "s2", base + 2 * planDay + 1000), planTrial("e", "s2", base + 2 * planDay + 2000),
            planTrial("f", "chk", base + 3 * planDay, .newWordsCheck),
        ]
        XCTAssertEqual(SessionPlanner.LastSession(day: "2026-12-03", words: 3), SessionPlanner.lastSession(trials))
        XCTAssertNil(SessionPlanner.lastSession([]))
    }

    func testDescribesTheLastSessionInPlainWords() {
        XCTAssertEqual("No sessions yet", SessionPlanner.describe(nil, today: "2026-12-07"))
        XCTAssertEqual("Last session today · 24 words", SessionPlanner.describe(.init(day: "2026-12-07", words: 24), today: "2026-12-07"))
        XCTAssertEqual("Last session yesterday · 1 word", SessionPlanner.describe(.init(day: "2026-12-06", words: 1), today: "2026-12-07"))
        XCTAssertEqual("Last session 3 Dec (4 days ago) · 18 words", SessionPlanner.describe(.init(day: "2026-12-03", words: 18), today: "2026-12-07"))
        XCTAssertEqual("Last session 30 Dec 2025 (342 days ago) · 5 words", SessionPlanner.describe(.init(day: "2025-12-30", words: 5), today: "2026-12-07"))
    }

    /// Check it works: up to four children, in the order picked.
    func testUpToFourChildrenInTheOrderPicked() {
        var s: [String] = []
        for id in ["a", "b", "c", "d", "e"] { s = SessionPlanner.toggle(s, id) }
        XCTAssertEqual(["a", "b", "c", "d"], s)
        s = SessionPlanner.toggle(s, "b")
        XCTAssertEqual(["a", "c", "d"], s)
        XCTAssertEqual(["a", "c", "d", "e"], SessionPlanner.toggle(s, "e"))
    }

    /// Check it works: "Surprise me" always lands on a real game; a chosen game is kept.
    func testSurpriseMePicksARealGame() {
        var r = Seeded(state: 7)
        let picked = Set((1...60).map { _ in SessionPlanner.pickGame(SavedSession.surprise, using: &r) })
        XCTAssertTrue(picked.allSatisfy { Games.ids.contains($0) }, "always a real game")
        XCTAssertGreaterThan(picked.count, 3, "varied")
        XCTAssertEqual("pairs", SessionPlanner.pickGame("pairs", using: &r))
        XCTAssertTrue(Games.ids.contains(SessionPlanner.pickGame("not-a-game", using: &r)))
    }

    /// Check it works: a saved session skips children who can no longer play, and never has more than four.
    func testPlayersSkipChildrenWhoCannotPlay() {
        XCTAssertEqual(["b", "d"], SessionPlanner.players(["a", "b", "b", "c", "d"]) { ["b", "d"].contains($0) })
        XCTAssertEqual(4, SessionPlanner.players(["a", "b", "c", "d", "e"]) { _ in true }.count)
        XCTAssertTrue(SessionPlanner.players(["a"]) { _ in false }.isEmpty)
    }

    func testSavedSessionNamesAreTidied() {
        XCTAssertEqual("Tuesday Group A", SessionPlanner.cleanName("  Tuesday   Group A "))
        XCTAssertNil(SessionPlanner.cleanName("   "))
        XCTAssertEqual(SavedSession.maxName, SessionPlanner.cleanName(String(repeating: "x", count: 80))?.count)
    }
}
