import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 3.1: group impact report. Kept in step with android/core/src/test/.../ImpactReportTest.kt.
private let minMs: Int64 = 60_000
private let dayMs: Int64 = 86_400_000

/// Noon UTC on a day.
private func at(_ day: String) -> Int64 { Dates.dayNumber(day) * dayMs + 12 * 60 * minMs }

private func t(_ id: String, _ session: String, _ day: String, _ result: TrialResult, _ offsetMin: Int64 = 0, source: TrialSource = .game) -> Trial {
    Trial(id: id, sessionId: session, profileId: "p1", targetId: "t1", itemId: nil, customItemId: nil, itemText: "cat", soundId: "k",
          position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: result, completedBy: .adultScore,
          presentedAt: at(day) + offsetMin * minMs, completedAt: at(day) + offsetMin * minMs + 20_000, tzOffsetMin: 0, gameId: "ladder", source: source)
}

/// A scored session on `day`: `correct` Correct then `other` Not yet, a minute apart.
private func session(_ id: String, _ day: String, _ correct: Int, _ other: Int) -> [Trial] {
    (0..<correct).map { t("\(id)-c\($0)", id, day, .correct, Int64($0)) } + (0..<other).map { t("\(id)-n\($0)", id, day, .notYet, Int64(correct + $0)) }
}

private func check(_ id: String, _ target: String, _ day: String, _ result: TrialResult) -> NewWordsCheckResult {
    NewWordsCheckResult(id: id, profileId: "p1", targetId: target, soundId: "k", position: .initial, word: "cot", result: result, completedAt: at(day), tzOffsetMin: 0)
}

final class ImpactReportTests: XCTestCase {
    private let autumn = ImpactReport.Period(name: "This term", fromDay: "2026-09-01", toDay: "2026-12-08")

    func testTermsFollowTheSchoolYear() {
        XCTAssertEqual(ImpactReport.Period(name: "This term", fromDay: "2026-09-01", toDay: "2026-12-08"), ImpactReport.thisTerm("2026-12-08"))
        XCTAssertEqual(ImpactReport.Period(name: "Last term", fromDay: "2026-04-01", toDay: "2026-08-31"), ImpactReport.lastTerm("2026-12-08"))
        XCTAssertEqual(ImpactReport.Period(name: "This term", fromDay: "2027-01-01", toDay: "2027-02-10"), ImpactReport.thisTerm("2027-02-10"))
        XCTAssertEqual(ImpactReport.Period(name: "Last term", fromDay: "2026-09-01", toDay: "2026-12-31"), ImpactReport.lastTerm("2027-02-10"))
        XCTAssertEqual(ImpactReport.Period(name: "Last term", fromDay: "2027-01-01", toDay: "2027-03-31"), ImpactReport.lastTerm("2027-05-05"))
        XCTAssertEqual(ImpactReport.Period(name: "This school year", fromDay: "2026-09-01", toDay: "2027-05-05"), ImpactReport.schoolYear("2027-05-05"))
        XCTAssertEqual("2027-09-01", ImpactReport.schoolYear("2027-09-01").fromDay)
    }

    func testAccuracyComparesTheFirstAndLastThreeScoredSessions() throws {
        var trials = session("s1", "2026-09-07", 2, 8) + session("s2", "2026-09-08", 3, 7) + session("s3", "2026-09-09", 4, 6)
        trials += session("s4", "2026-10-01", 5, 5) + session("s5", "2026-10-02", 6, 4) + session("s6", "2026-10-03", 7, 3)
        trials += session("s7", "2026-10-04", 8, 2)
        // An unscored game doesn't count as a scored session.
        trials.append(t("u1", "u", "2026-10-05", .unscored))
        let a = ImpactReport.accuracy(trials)
        XCTAssertEqual(7, a.scoredSessions)
        XCTAssertEqual(3, a.compared)
        XCTAssertEqual(30, try XCTUnwrap(a.start), accuracy: 0.001)
        XCTAssertEqual(70, try XCTUnwrap(a.end), accuracy: 0.001)
        // Fewer than 6: half at each end, never overlapping; under 2: no figure.
        let four = ImpactReport.accuracy(session("a", "2026-09-07", 1, 9) + session("b", "2026-09-08", 2, 8) + session("c", "2026-09-09", 3, 7) + session("d", "2026-09-10", 4, 6))
        XCTAssertEqual(2, four.compared)
        XCTAssertEqual(15, try XCTUnwrap(four.start), accuracy: 0.001)
        XCTAssertEqual(35, try XCTUnwrap(four.end), accuracy: 0.001)
        let one = ImpactReport.accuracy(session("a", "2026-09-07", 5, 5))
        XCTAssertEqual(0, one.compared)
        XCTAssertNil(one.start)
    }

    func testMinutesCountTimeOnPracticeWordsUpToAnHourAGame() {
        // 10 words a minute apart: from the first shown to the last finished is 9 minutes 20 seconds.
        XCTAssertEqual(9, ImpactReport.minutes(session("a", "2026-09-07", 5, 5)))
        let leftOpen = [t("x1", "x", "2026-09-07", .correct, 0), t("x2", "x", "2026-09-07", .correct, 300)]
        XCTAssertEqual(60, ImpactReport.minutes(leftOpen))
        XCTAssertEqual(0, ImpactReport.minutes([]))
    }

    func testNewWordsChecksCompareSoundsCheckedMoreThanOnce() throws {
        let checks = (0..<10).map { check("a\($0)", "t1", "2026-09-10", $0 < 4 ? .correct : .notYet) }
            + (0..<10).map { check("b\($0)", "t1", "2026-11-10", $0 < 7 ? .correct : .notYet) }
            // Checked once only: left out of the comparison.
            + (0..<10).map { check("c\($0)", "t2", "2026-10-10", .correct) }
        let both = ImpactReport.checks(checks)
        XCTAssertEqual(40, try XCTUnwrap(both.start), accuracy: 0.001)
        XCTAssertEqual(70, try XCTUnwrap(both.end), accuracy: 0.001)
        let once = ImpactReport.checks(checks.filter { $0.targetId == "t2" })
        XCTAssertEqual(100, try XCTUnwrap(once.start), accuracy: 0.001)
        XCTAssertNil(once.end)
        let none = ImpactReport.checks([])
        XCTAssertNil(none.start)
        XCTAssertNil(none.end)
    }

    func testAGroupReportHasASummaryAndARowPerChild() throws {
        let alfie = ImpactReport.Child(
            name: "Alfie",
            trials: session("s1", "2026-09-07", 2, 8) + session("s2", "2026-10-01", 8, 2) + session("old", "2026-07-01", 10, 0),
            away: [t("w1", "away", "2026-10-02", .correct, source: .awayFromScreen)],
            achieved: [ImpactReport.Achieved(label: "/k/ at the start of words", day: "2026-11-20"), ImpactReport.Achieved(label: "/f/, start", day: "2026-06-01")]
        )
        let bea = ImpactReport.Child(name: "Bea", trials: session("b1", "2026-09-08", 5, 5))
        let r = ImpactReport.build(group: "Year 1 Robins", period: autumn, children: [alfie, bea])
        XCTAssertEqual(2, r.children)
        let a = r.rows[0]
        // The July game is outside the dates.
        XCTAssertEqual(2, a.sessions)
        XCTAssertEqual(20, a.words)
        XCTAssertEqual(1, a.awayWords)
        XCTAssertEqual(1, a.compared)
        XCTAssertEqual(60, try XCTUnwrap(a.change), accuracy: 0.001)
        XCTAssertEqual(["/k/ at the start of words"], a.achieved)
        XCTAssertNil(r.rows[1].change)
        XCTAssertEqual(30, r.words)
        XCTAssertEqual(60, try XCTUnwrap(r.averageChange), accuracy: 0.001)
        XCTAssertEqual(1, r.withChange)
        XCTAssertEqual(1, r.achieved)

        let lines = Dictionary(uniqueKeysWithValues: ImpactReport.summary(r))
        XCTAssertEqual("2", lines["Children"])
        XCTAssertEqual("30 in the app, plus 1 away from the screen", lines["Words practised"])
        XCTAssertEqual("+60 percentage points on average, from the first to the last 3 scored sessions (1 of 2 children had enough scored sessions)", lines["Change in practice accuracy"])
        XCTAssertEqual("No child had a new words check more than once in these dates", lines["New words check"])

        let html = ImpactReport.html(r, appName: "Speech Practice", createdDay: "2026-12-08")
        XCTAssertTrue(html.contains("group impact report"))
        XCTAssertTrue(html.contains("1 Sep 2026 to 8 Dec 2026"))
        XCTAssertTrue(html.contains("page-break-before"))
        XCTAssertTrue(html.contains(ReportHtml.disclaimer))
        // Plain practice wording only: nothing that reads as a diagnosis or a test result.
        let plain = html.replacingOccurrences(of: ImpactReport.about, with: "").lowercased()
        for word in ["diagnos", "disorder", "delay", "impair", "passed", "failed"] { XCTAssertFalse(plain.contains(word), word) }

        let csv = ImpactReport.csv(r).trimmingCharacters(in: .newlines).components(separatedBy: "\n")
        XCTAssertEqual(4, csv.count)
        XCTAssertTrue(csv[0].hasPrefix("\u{FEFF}group,from_date,to_date,child,sessions,practice_minutes"))
        XCTAssertEqual("Year 1 Robins,2026-09-01,2026-12-08,Alfie,2,19,20,1,2,1,20.0,80.0,60.0,,,/k/ at the start of words", csv[1])
        XCTAssertTrue(csv[3].hasPrefix("Year 1 Robins,2026-09-01,2026-12-08,All 2 children,3,"))
    }

    func testChangesAreShownInPercentagePoints() {
        XCTAssertEqual("+12", ImpactReport.points(11.6))
        XCTAssertEqual("\u{2212}5", ImpactReport.points(-5.2))
        XCTAssertEqual("0", ImpactReport.points(0.3))
        XCTAssertEqual("–", ImpactReport.points(nil))
        XCTAssertEqual("45% \u{2192} 62%", ImpactReport.fromTo(45, 62))
        XCTAssertEqual("45%", ImpactReport.fromTo(45, nil))
        XCTAssertEqual("–", ImpactReport.fromTo(nil, nil))
        XCTAssertEqual("4,210", ImpactReport.thousands(4210))
        XCTAssertEqual("1,234,567", ImpactReport.thousands(1_234_567))
        XCTAssertEqual("999", ImpactReport.thousands(999))
    }
}
