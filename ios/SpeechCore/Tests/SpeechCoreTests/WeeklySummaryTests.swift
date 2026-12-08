import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 1.4: the weekly summary for parents. Same checks as android/core's WeeklySummaryTest.kt.

private let dayMs: Int64 = 86_400_000

private func at(_ day: String, _ i: Int = 0) -> Int64 { Dates.dayNumber(day) * dayMs + 3_600_000 + Int64(i) }

private func trial(_ id: String, _ target: String, _ day: String, _ result: TrialResult, _ source: TrialSource = .game, _ i: Int = 0) -> Trial {
    Trial(id: id, sessionId: "s-\(day)-\(target)-\(source)", profileId: "p1", targetId: target, itemId: nil, customItemId: nil, itemText: "cat",
          soundId: "k", position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: result, completedBy: .adultScore,
          presentedAt: at(day, i), completedAt: at(day, i), tzOffsetMin: 0, gameId: "ladder", source: source)
}

private func many(_ prefix: String, _ target: String, _ day: String, _ correct: Int, _ notYet: Int, _ source: TrialSource = .game) -> [Trial] {
    (0..<correct).map { trial("\(prefix)-c\($0)", target, day, .correct, source, $0) } + (0..<notYet).map { trial("\(prefix)-n\($0)", target, day, .notYet, source, 100 + $0) }
}

final class WeeklySummaryTests: XCTestCase {
    private let k = Target(id: "tk", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0)
    private let s = Target(id: "ts", profileId: "p1", soundId: "s", position: .final, level: .words, startedAt: 0)

    private func build(_ targets: [Target], _ trials: [Trial], checks: [NewWordsCheckResult] = [], games: [String] = [], goalDays: Set<String> = [],
                       stars: Int = 0, name: String = "Alfie", idea: String? = nil) -> WeeklySummary.Summary {
        WeeklySummary.build(pack, nickname: name, targets: targets, trials: trials, checks: checks, finishedGames: games, goalDays: goalDays,
                            starsNow: stars, toDay: "2026-12-06", idea: idea)
    }

    /// Check it works: shown on the chosen day (default Sunday), until opened or put away, then the next week's.
    func testAppearsOnTheChosenDayUntilSeen() {
        XCTAssertEqual(6, WeeklySummary.weekday("2026-12-06"))
        XCTAssertEqual(0, WeeklySummary.weekday("2026-12-07"))
        XCTAssertEqual("2026-12-06", WeeklySummary.periodEnd("2026-12-06", summaryDay: 6))
        XCTAssertEqual("2026-12-06", WeeklySummary.periodEnd("2026-12-12", summaryDay: 6))
        XCTAssertEqual("2026-12-13", WeeklySummary.periodEnd("2026-12-13", summaryDay: 6))
        XCTAssertEqual("2026-12-09", WeeklySummary.periodEnd("2026-12-12", summaryDay: 2))
        XCTAssertEqual("2026-12-06", WeeklySummary.due("2026-12-08", summaryDay: 6, seen: nil, firstPractice: "2026-11-30"))
        XCTAssertNil(WeeklySummary.due("2026-12-08", summaryDay: 6, seen: "2026-12-06", firstPractice: "2026-11-30"))
        XCTAssertEqual("2026-12-13", WeeklySummary.due("2026-12-13", summaryDay: 6, seen: "2026-12-06", firstPractice: "2026-11-30"))
        XCTAssertNil(WeeklySummary.due("2026-12-08", summaryDay: 6, seen: nil, firstPractice: nil))
        XCTAssertNil(WeeklySummary.due("2026-12-08", summaryDay: 6, seen: nil, firstPractice: "2026-12-07"))
    }

    /// Check it works: words and days practised this week include practice away from the screen.
    func testCountsWordsAndDaysIncludingAwayFromTheScreen() {
        let trials = many("a", "tk", "2026-12-01", 3, 1) + many("b", "tk", "2026-12-06", 2, 0, .awayFromScreen) + many("old", "tk", "2026-11-28", 5, 5)
        let sum = build([k], trials, stars: 100, name: "Alfie Smith")
        XCTAssertEqual("Alfie", sum.child)
        XCTAssertEqual("2026-11-30", sum.fromDay)
        XCTAssertEqual(6, sum.words)
        XCTAssertEqual(2, sum.days)
        XCTAssertEqual(6, sum.rewards.stars)
    }

    /// Check it works: "/k/ at the start of words: 45% → 62%", from in-app scored practice only.
    func testEachSoundComparesThisWeekWithLastWeek() {
        let trials = many("last", "tk", "2026-11-25", 9, 11) + many("now", "tk", "2026-12-02", 13, 8) + many("away", "tk", "2026-12-03", 0, 10, .awayFromScreen)
        let sum = build([k, s], trials)
        XCTAssertEqual(1, sum.targets.count)
        let t = sum.targets[0]
        XCTAssertEqual("/k/ at the start of words", t.name)
        XCTAssertEqual("45%", t.last)
        XCTAssertEqual("62%", t.now)
        XCTAssertFalse(t.down)
        let lines = WeeklySummary.lines(sum).map(\.text)
        XCTAssertTrue(lines.contains("Last week 45% → this week 62%"))
        XCTAssertFalse(lines.contains(WeeklySummary.downNote))
    }

    /// Check it works: a drop is described kindly, never as worse.
    func testADropSaysAccuracyVaries() {
        let sum = build([k], many("last", "tk", "2026-11-25", 8, 2) + many("now", "tk", "2026-12-02", 5, 5))
        XCTAssertTrue(sum.targets[0].down)
        let text = WeeklySummary.lines(sum).map(\.text).joined(separator: "\n")
        XCTAssertTrue(text.contains("Last week 80% → this week 50%"))
        XCTAssertTrue(text.contains("Accuracy varies from week to week; keep practising."))
        for bad in ["worse", "fell", "dropped", "fail", "poor", "assessment of"] { XCTAssertFalse(text.lowercased().contains(bad), bad) }
    }

    func testOnlyOneWeekScored() {
        XCTAssertTrue(WeeklySummary.lines(build([k], many("n", "tk", "2026-12-02", 3, 1))).contains { $0.text == "This week 75%" })
        XCTAssertTrue(WeeklySummary.lines(build([k], many("l", "tk", "2026-11-25", 1, 1))).contains { $0.text == "Last week 50%. No scored practice this week." })
    }

    /// Check it works: the latest new words check result, if any.
    func testShowsTheLatestNewWordsCheck() throws {
        func r(_ id: String, _ day: String, _ res: TrialResult) -> NewWordsCheckResult {
            NewWordsCheckResult(id: id, profileId: "p1", targetId: "tk", soundId: "k", position: .initial, word: "kite\(id)", result: res, completedAt: at(day), tzOffsetMin: 0)
        }
        let checks = [r("1", "2026-11-20", .notYet), r("2", "2026-12-03", .correct), r("3", "2026-12-03", .correct), r("4", "2026-12-03", .notYet), r("5", "2026-12-09", .correct)]
        let sum = build([k], [], checks: checks)
        let c = try XCTUnwrap(sum.check)
        XCTAssertEqual("2026-12-03", c.day)
        XCTAssertEqual(2, c.counts.correct)
        XCTAssertTrue(WeeklySummary.lines(sum).contains { $0.text == "3 Dec 2026: 2 of 3 words Correct (67%)" })
        XCTAssertNil(build([k], []).check)
    }

    /// Check it works: vehicles, stickers and dress-up items earned that week.
    func testRewardsEarnedThatWeek() throws {
        let before = many("old", "tk", "2026-11-20", 190, 0)
        let week = many("w", "tk", "2026-12-02", 15, 0)
        let later = many("later", "tk", "2026-12-08", 5, 0)
        let games = ["2026-12-01", "2026-12-01", "2026-12-01", "2026-12-01", "2026-12-04", "2026-11-29"]
        let threshold = try XCTUnwrap(pack.avatarItems.map(\.stars).filter { $0 > 0 }.min())
        let sum = build([k], before + week + later, games: games, goalDays: ["2026-12-02", "2026-11-01"], stars: threshold + 2 + later.count)
        XCTAssertEqual([VehicleRules.names[0]], sum.rewards.vehicles)
        XCTAssertEqual(5, sum.rewards.stickers)
        XCTAssertEqual(15, sum.rewards.stars)
        XCTAssertTrue(sum.rewards.items.contains { $0.stars == threshold })
        let text = WeeklySummary.lines(sum).map(\.text)
        XCTAssertTrue(text.contains("🚗 New vehicle: \(VehicleRules.names[0])"))
        XCTAssertTrue(text.contains("🌟 5 stickers"))
    }

    func testAQuietWeekIsStillFriendly() {
        let lines = WeeklySummary.lines(build([k], []))
        XCTAssertEqual(.title, lines[0].style)
        XCTAssertEqual("Alfie's week", lines[0].text)
        XCTAssertEqual("30 Nov to 6 Dec 2026", lines[1].text)
        XCTAssertTrue(lines.contains { $0.text.hasPrefix("No practice this week. A few minutes together") })
        XCTAssertTrue(lines.last?.text.contains("not an assessment") ?? false)
        XCTAssertEqual("29 Dec 2025 to 4 Jan 2026", WeeklySummary.dates("2025-12-29", "2026-01-04"))
    }

    /// Check it works: one suggested activity away from the screen.
    func testSuggestsOneAwayFromTheScreenActivity() throws {
        let engine = PracticeEngine(pack: pack)
        var r = Rng(seed: 4)
        let idea = try XCTUnwrap(WeeklySummary.idea(pack, [k], words: { engine.itemsFor($0, ageBand: nil) }, using: &r))
        XCTAssertTrue(idea.hasPrefix("Find ") || idea.contains("try saying"), idea)
        var single = k
        single.level = .isolation
        XCTAssertNil(WeeklySummary.idea(pack, [single], words: { engine.itemsFor($0, ageBand: nil) }, using: &r))
        XCTAssertTrue(WeeklySummary.lines(build([k], [], idea: idea)).contains { $0.text == idea })
    }

    func testPdfHasEveryLineAndTheFirstNameOnly() {
        let sum = build([k], many("n", "tk", "2026-12-02", 3, 1), name: "Alfie Smith", idea: "Find 5 things")
        let html = WeeklySummary.html(appName: "Speech Practice", WeeklySummary.lines(sum))
        XCTAssertTrue(html.contains("Alfie's week"))
        XCTAssertFalse(html.contains("Smith"))
        XCTAssertTrue(html.contains("This week 75%"))
        XCTAssertTrue(html.contains("class=title"))
    }
}
