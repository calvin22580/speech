import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.3: the child checks their own word. Same checks as android/core's ChildSelfCheckTest.kt.

private func t(_ id: String, _ result: TrialResult, _ check: SelfCheck, target: String = "tk", i: Int64 = 0) -> Trial {
    Trial(id: id, sessionId: "s1", profileId: "p1", targetId: target, itemId: nil, customItemId: nil, itemText: "cat", soundId: "k",
          position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: result, completedBy: .adultScore,
          presentedAt: 1_765_000_000_000 + i, completedAt: 1_765_000_000_000 + i, tzOffsetMin: 0, gameId: "ladder", selfCheck: check)
}

final class ChildSelfCheckTests: XCTestCase {
    private let k = Target(id: "tk", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0)
    private let s = Target(id: "ts", profileId: "p1", soundId: "s", position: .final, level: .words, startedAt: 0)

    /// Check it works: the setting is off by default, and only works with Record and listen back, in talking games.
    func testOffByDefaultAndOnlyWithRecording() {
        XCTAssertFalse(ProfileSettings().childSelfCheck)
        var on = ProfileSettings(); on.childSelfCheck = true
        XCTAssertTrue(ChildSelfCheck.on(on, recordOn: true, listening: false))
        XCTAssertFalse(ChildSelfCheck.on(on, recordOn: false, listening: false), "needs Record and listen back")
        XCTAssertFalse(ChildSelfCheck.on(on, recordOn: true, listening: true), "not in listening games")
        XCTAssertFalse(ChildSelfCheck.on(ProfileSettings(), recordOn: true, listening: false))
    }

    /// Check it works: the child's answer is stored with the trial the grown-up scores.
    func testAnswerIsStoredWithTheTrial() {
        var settings = ProfileSettings(); settings.trialsPerGame = 4; settings.childSelfCheck = true
        let p = Profile(id: "p1", nickname: "Alfie", avatarId: "fox", settings: settings, createdAt: 0, updatedAt: 0)
        let session = Session(id: "s1", gameId: "ladder", themeId: "jungle", startedAt: 0, scored: true, scoringMode: .three,
                              appVersion: "1", contentVersion: pack.version, players: ["p1"])
        let sink = MemorySink()
        var n = 0
        let r = SessionRunner(session: session, seats: [Seat(profile: p, sequencer: PracticeEngine(pack: pack).sequencer([k], ageBand: nil, custom: [], rng: Rng(seed: 1)))],
                              sink: sink, newId: { n += 1; return "t\(n)" })
        _ = r.currentOrNext()
        _ = r.complete(.correct, by: .adultScore, modelPlayed: true, presentedAt: 0, selfCheck: .thumbsUp)
        _ = r.currentOrNext()
        _ = r.complete(.withHelp, by: .adultScore, modelPlayed: true, presentedAt: 0, selfCheck: .tryAgain)
        _ = r.currentOrNext()
        _ = r.complete(.correct, by: .adultScore, modelPlayed: true, presentedAt: 0)
        XCTAssertEqual([SelfCheck.thumbsUp, .tryAgain, .none], sink.all.map(\.selfCheck))
        XCTAssertEqual([TrialResult.correct, .withHelp, .correct], sink.all.map(\.result), "the grown-up's score is kept as given")
    }

    /// Thumbs up agrees with Correct, try again with Not yet; With help and words without a check are left out.
    func testAgreementComparesTheChildWithTheGrownUp() {
        XCTAssertEqual(true, ChildSelfCheck.agrees(t("a", .correct, .thumbsUp)))
        XCTAssertEqual(false, ChildSelfCheck.agrees(t("b", .notYet, .thumbsUp)))
        XCTAssertEqual(true, ChildSelfCheck.agrees(t("c", .notYet, .tryAgain)))
        XCTAssertEqual(false, ChildSelfCheck.agrees(t("d", .correct, .tryAgain)))
        XCTAssertNil(ChildSelfCheck.agrees(t("e", .withHelp, .thumbsUp)))
        XCTAssertNil(ChildSelfCheck.agrees(t("f", .correct, .none)))
        XCTAssertNil(ChildSelfCheck.agrees(t("g", .unscored, .thumbsUp)), "independent play has no grown-up score")
    }

    /// Check it works: "Child agreed with adult: X%" for each target.
    func testAgreementFigure() throws {
        let trials = [t("1", .correct, .thumbsUp), t("2", .correct, .thumbsUp), t("3", .notYet, .tryAgain), t("4", .notYet, .thumbsUp),
                      t("5", .withHelp, .tryAgain), t("6", .correct, .none)]
        let a = try XCTUnwrap(ChildSelfCheck.agreement(trials))
        XCTAssertEqual(ChildSelfCheck.Agreement(compared: 4, agreed: 3), a)
        XCTAssertEqual("Child agreed with adult: 75%", a.line)
        XCTAssertEqual("3 of 4 words checked by both", a.detail)
        XCTAssertNil(ChildSelfCheck.agreement([t("x", .correct, .none)]))
        XCTAssertEqual("1 of 1 word checked by both", ChildSelfCheck.agreement(trials.prefix(1))?.detail)
    }

    /// The child's answer changes no practice figure: accuracy comes from the grown-up's scores only.
    func testPracticeAccuracyIsUnchanged() {
        let with = [t("1", .correct, .tryAgain), t("2", .notYet, .thumbsUp)]
        let without = with.map { tr -> Trial in var c = tr; c.selfCheck = .none; return c }
        XCTAssertEqual(Stats.counts(without), Stats.counts(with))
    }

    /// Check it works: the report shows agreement per target, and reports without self-checks are exactly as before.
    func testReportShowsAgreementPerTarget() {
        let plain = [t("1", .correct, .none), t("2", .notYet, .none, target: "ts")]
        let before = ReportHtml.build(appName: "App", child: "Alfie", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                      targets: [k, s], trials: plain, sessions: [])
        XCTAssertFalse(before.contains("Child's own check"))
        let checked = [t("1", .correct, .thumbsUp), t("2", .notYet, .thumbsUp), t("3", .notYet, .tryAgain, target: "ts")]
        let html = ReportHtml.build(appName: "App", child: "Alfie", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                    targets: [k, s], trials: checked, sessions: [])
        XCTAssertTrue(html.contains("<h2>Child's own check</h2>"))
        XCTAssertTrue(html.contains("<th>Child agreed with adult</th>"))
        XCTAssertTrue(html.contains("\(ReportHtml.targetLabel(pack, k))</td><td>2</td><td>50%</td>"), "k: 1 of 2")
        XCTAssertTrue(html.contains("\(ReportHtml.targetLabel(pack, s))</td><td>1</td><td>100%</td>"), "s: 1 of 1")
        let withHelpOnly = ReportHtml.build(appName: "App", child: "Alfie", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                            targets: [k], trials: [t("1", .withHelp, .thumbsUp)], sessions: [])
        XCTAssertTrue(withHelpOnly.contains("No words were checked by both"))
    }

    /// The CSV of the child's checks is a file of its own; the trials file is unchanged.
    func testCsvOfTheChildsChecks() {
        let trials = [t("1", .correct, .thumbsUp), t("2", .withHelp, .tryAgain, i: 1), t("3", .correct, .none, i: 2)]
        let csv = Csv.selfChecks(child: "Alfie", trials: trials).replacingOccurrences(of: "\u{FEFF}", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines).components(separatedBy: "\n")
        XCTAssertEqual("trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,child_check,adult_result,agreed", csv[0])
        XCTAssertEqual(3, csv.count, "header and the two checked words")
        XCTAssertTrue(csv[1].hasPrefix("1,s1,Alfie,") && csv[1].hasSuffix(",cat,thumbs_up,correct,yes"), csv[1])
        XCTAssertTrue(csv[2].hasSuffix(",cat,try_again,with_help,"), csv[2])
        XCTAssertFalse(Csv.trials(child: "Alfie", trials: trials, sessions: [:], appVersion: "1").contains("thumbs_up"))
    }
}
