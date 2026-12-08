import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 1.2: the new words check. Same checks as android/core's NewWordsCheckTest.kt.

private let day: Int64 = 86_400_000

private func nwcTarget(_ id: String, _ sound: String, _ pos: Position, _ level: Level = .words) -> Target {
    Target(id: id, profileId: "p1", soundId: sound, position: pos, level: level, startedAt: 0)
}

private func nwcTrial(_ id: String, _ session: String, _ target: String, _ at: Int64, _ r: TrialResult = .correct) -> Trial {
    Trial(id: id, sessionId: session, profileId: "p1", targetId: target, itemId: nil, customItemId: nil, itemText: "cat", soundId: "k",
          position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: r, completedBy: .adultScore,
          presentedAt: at, completedAt: at, tzOffsetMin: 0, gameId: "ladder")
}

private func nwcCheck(_ id: String, _ target: String, _ word: String, _ r: TrialResult, _ at: Int64) -> NewWordsCheckResult {
    NewWordsCheckResult(id: id, profileId: "p1", targetId: target, soundId: "k", position: .initial, word: word, result: r,
                        completedAt: at, tzOffsetMin: 0)
}

private func wordList(_ s: String) -> [String] {
    s.lowercased().split(whereSeparator: { !($0.isLetter || $0 == "'") }).map(String.init)
}

final class NewWordsCheckTests: XCTestCase {
    func testPackHasCheckListsKeptApartFromPractice() {
        XCTAssertGreaterThanOrEqual(pack.checkWords.count, 100, "check words load from the pack")
        let practice = Set(pack.items.map { $0.text.lowercased() })
        for c in pack.checkWords { XCTAssertFalse(practice.contains(c.text.lowercased()), "\(c.text) is also a practice word") }
        XCTAssertTrue(NewWordsCheck.available(pack, nwcTarget("t1", "k", .initial)))
    }

    /// Check it works: check words never appear in any game, carrier phrase, two-word phrase or listening activity.
    func testCheckWordsNeverReachPractice() {
        let engine = PracticeEngine(pack: pack)
        let checkTexts = Set(pack.checkWords.map { $0.text.lowercased() })
        let phraseWords = Set((pack.carrierStems.map { $0.text } + pack.describingWords.map { $0.text } + (pack.actionWords ?? []).map { $0.text })
            .flatMap(wordList))
        for w in checkTexts { XCTAssertFalse(phraseWords.contains(w), "\(w) is in a carrier or two-word phrase") }
        for s in pack.targetableSounds {
            for pos in s.positionList {
                for level in Level.allCases {
                    let t = nwcTarget("t-\(s.id)-\(pos.rawValue)-\(level.rawValue)", s.id, pos, level)
                    let items = engine.itemsFor(t, ageBand: nil, includeHidden: true)
                    for i in items {
                        XCTAssertFalse(checkTexts.contains(i.text.lowercased()), "\(i.text) reached \(t.id)")
                        XCTAssertFalse(wordList(i.sentence ?? "").contains(where: { checkTexts.contains($0) }), "\(i.sentence ?? "") uses a check word")
                    }
                    if items.isEmpty { continue }
                    let seq = engine.sequencer([t], ageBand: nil, custom: [], rng: Rng(seed: 3))
                    for _ in 0..<30 { XCTAssertFalse(checkTexts.contains(seq.next().word.lowercased())) }
                }
            }
        }
        // Listening games draw their words through the same engine.
        for i in engine.itemsFor(nwcTarget("listen:k:initial", "k", .initial), ageBand: nil) {
            XCTAssertFalse(checkTexts.contains(i.text.lowercased()))
        }
    }

    func testOwnWordsThatMatchACheckWordAreLeftOut() {
        let engine = PracticeEngine(pack: pack)
        let word = NewWordsCheck.words(pack, nwcTarget("t1", "k", .initial))[0].text
        let custom = [
            CustomItem(id: "c1", profileId: "p1", text: word.capitalized, soundId: "k", position: .initial, image: "🙂"),
            CustomItem(id: "c2", profileId: "p1", text: "kazoo-thing", soundId: "k", position: .initial, image: "🙂"),
        ]
        XCTAssertEqual(engine.customFor(nwcTarget("t1", "k", .initial), custom: custom).map { $0.id }, ["c2"])
    }

    func testPackRefusesACheckWordThatIsAlsoAPracticeWord() {
        let text = String(data: packData, encoding: .utf8)!
        let bad = text.replacingOccurrences(of: "\"text\": \"\(pack.checkWords[0].text)\"", with: "\"text\": \"\(pack.items[0].text)\"")
        XCTAssertNotEqual(bad, text)
        XCTAssertThrowsError(try ContentPack.load(bad.data(using: .utf8)!))
    }

    func testWordsAreForTheTargetsSoundAndPositionOnly() {
        let list = NewWordsCheck.words(pack, nwcTarget("t1", "s", .final))
        XCTAssertTrue(!list.isEmpty && list.count <= NewWordsCheck.maxWords)
        for w in list { XCTAssertTrue(w.targetSet.contains(SoundTarget("s", .final))) }
        XCTAssertTrue(NewWordsCheck.words(pack, nwcTarget("listen:s:final", "s", .final)).isEmpty, "never for listening")
    }

    func testOfferedAfterFivePracticeSessionsAndAgainAfterFiveMore() {
        let t = nwcTarget("t1", "k", .initial)
        let trials = (1...4).map { nwcTrial("x\($0)", "s\($0)", "t1", Int64($0) * day) }
        XCTAssertFalse(NewWordsCheck.due(pack, t, trials: trials, checks: [], skippedAt: nil), "4 sessions is not enough")
        let five = trials + [nwcTrial("x5", "s5", "t1", 5 * day), nwcTrial("x5b", "s5", "t1", 5 * day + 1000)]
        XCTAssertTrue(NewWordsCheck.due(pack, t, trials: five, checks: [], skippedAt: nil))
        XCTAssertFalse(NewWordsCheck.due(pack, t, trials: trials + [nwcTrial("o1", "s9", "t2", 6 * day)], checks: [], skippedAt: nil))
        let checks = [nwcCheck("c1", "t1", "cookie", .correct, 5 * day + 5000)]
        XCTAssertFalse(NewWordsCheck.due(pack, t, trials: five, checks: checks, skippedAt: nil))
        XCTAssertFalse(NewWordsCheck.due(pack, t, trials: five, checks: [], skippedAt: 5 * day + 5000))
        let later = five + (6...10).map { nwcTrial("y\($0)", "s\($0)", "t1", Int64($0) * day) }
        XCTAssertTrue(NewWordsCheck.due(pack, t, trials: later, checks: checks, skippedAt: nil))
        var achieved = t; achieved.status = .achieved
        XCTAssertFalse(NewWordsCheck.due(pack, achieved, trials: later, checks: checks, skippedAt: nil))
        var paused = t; paused.active = false
        XCTAssertFalse(NewWordsCheck.due(pack, paused, trials: later, checks: checks, skippedAt: nil))
    }

    func testRunsGroupOneTargetsWordsByDay() {
        let checks = [
            nwcCheck("a", "t1", "cookie", .correct, 10 * day), nwcCheck("b", "t1", "comet", .notYet, 10 * day + 60_000),
            nwcCheck("c", "t1", "cub", .withHelp, 10 * day + 120_000), nwcCheck("d", "t1", "cookie", .correct, 20 * day),
            nwcCheck("e", "t2", "sun", .correct, 10 * day),
        ]
        let runs = NewWordsCheck.runs(checks)
        XCTAssertEqual(runs.count, 3)
        let first = runs.first { $0.targetId == "t1" }!
        XCTAssertEqual(first.counts.scored, 3)
        XCTAssertEqual(NewWordsCheck.line(first), "1 of 3 correct (33%)")
    }

    func testChartPositionsSitBetweenSessions() {
        let days = ["2026-12-01", "2026-12-03", "2026-12-05"]
        XCTAssertEqual(NewWordsCheck.chartX(days, "2026-11-30"), 0)
        XCTAssertEqual(NewWordsCheck.chartX(days, "2026-12-02"), 0.5)
        XCTAssertEqual(NewWordsCheck.chartX(days, "2026-12-03"), 1.5)
        XCTAssertEqual(NewWordsCheck.chartX(days, "2026-12-09"), 2)
        XCTAssertEqual(NewWordsCheck.chartX(["2026-12-01"], "2026-12-09"), 0)
    }

    /// Check it works: a report clearly separates practice accuracy from check accuracy.
    func testReportKeepsCheckResultsApartFromPracticeAccuracy() {
        let t = nwcTarget("t1", "k", .initial)
        let trials = [nwcTrial("x1", "s1", "t1", day, .correct), nwcTrial("x2", "s1", "t1", day + 1, .notYet)]
        let checks = [
            nwcCheck("c1", "t1", "cookie", .notYet, 2 * day), nwcCheck("c2", "t1", "comet", .notYet, 2 * day + 1),
            nwcCheck("c3", "t1", "cub", .notYet, 2 * day + 2), nwcCheck("c4", "t1", "cuff", .correct, 2 * day + 3),
        ]
        let session = Session(id: "s1", gameId: "ladder", themeId: "jungle", startedAt: day, scored: true, scoringMode: .three,
                              appVersion: "1", contentVersion: "1", players: ["p1"])
        let plain = ReportHtml.build(appName: "App", child: "Amira", from: "1970-01-01", to: "1970-01-10", created: "1970-01-10", pack: pack,
                                     targets: [t], trials: trials, sessions: [session])
        let withChecks = ReportHtml.build(appName: "App", child: "Amira", from: "1970-01-01", to: "1970-01-10", created: "1970-01-10", pack: pack,
                                          targets: [t], trials: trials, sessions: [session], checks: checks)
        XCTAssertTrue(plain.contains("<td>50%</td>") && withChecks.contains("<td>50%</td>"))
        XCTAssertFalse(plain.contains("New words check"), "reports without checks are unchanged")
        let section = withChecks.components(separatedBy: "<h2>New words check</h2>")[1]
        XCTAssertTrue(section.contains("<td>4</td><td>1</td><td>0</td><td>3</td><td>25%</td>"))
        XCTAssertTrue(section.contains("kept separate from practice accuracy"))
        XCTAssertEqual(withChecks.components(separatedBy: "<h2>Accuracy over time</h2>")[0], plain.components(separatedBy: "<h2>Accuracy over time</h2>")[0])
        XCTAssertTrue(withChecks.contains("New words check, % Correct (dotted)"))
        let csv = Csv.trials(child: "Amira", trials: trials, sessions: ["s1": session], appVersion: "1")
        XCTAssertFalse(csv.contains("cookie"))
        let checkCsv = Csv.newWordsChecks(child: "Amira", checks: checks)
        let lines = checkCsv.trimmingCharacters(in: .whitespacesAndNewlines).components(separatedBy: "\n")
        XCTAssertEqual(lines.count, 5)
        XCTAssertTrue(lines[1].hasSuffix(",k,initial,cookie,not_yet"))
    }

    func testChartWithoutChecksIsUnchanged() {
        var c = Stats.Counts()
        c.total = 2; c.correct = 1; c.withHelp = 1
        let pts = [Stats.Point(label: "2026-12-01", counts: c), Stats.Point(label: "2026-12-02", counts: c)]
        XCTAssertEqual(ReportHtml.lineChart(pts), ReportHtml.lineChart(pts, checks: []))
        XCTAssertFalse(ReportHtml.lineChart(pts).contains("polygon"))
        XCTAssertTrue(ReportHtml.lineChart(pts, checks: [(0.5, 40)]).contains("polygon"))
    }
}
