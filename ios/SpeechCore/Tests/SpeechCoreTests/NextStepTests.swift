import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.1: "Ready for the next step?" hints. Same checks as android/core's NextStepTest.kt.

/// One session of `correct` Correct, `help` With help and `notYet` Not yet turns, ending at hour `n` of a fixed day.
private func session(_ n: Int, _ correct: Int, help: Int = 0, notYet: Int = 0, target: String = "tk", level: Level = .words,
                     source: TrialSource = .game, unscored: Int = 0) -> [Trial] {
    let results: [TrialResult] = Array(repeating: .correct, count: correct) + Array(repeating: .withHelp, count: help)
        + Array(repeating: .notYet, count: notYet) + Array(repeating: .unscored, count: unscored)
    let start: Int64 = 1_765_000_000_000 + Int64(n) * 3_600_000
    return results.enumerated().map { i, r in
        Trial(id: "t\(n)-\(i)", sessionId: "s\(n)", profileId: "p1", targetId: target, itemId: nil, customItemId: nil, itemText: "cat",
              soundId: "k", position: .initial, level: level, promptMode: .listenAndCopy, modelPlayed: true, result: r, completedBy: .adultScore,
              presentedAt: start + Int64(i), completedAt: start + Int64(i), tzOffsetMin: 0, gameId: "ladder", source: source)
    }
}

final class NextStepTests: XCTestCase {
    private let k = Target(id: "tk", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0)
    private let rule = NextStepRule()

    private func hint(_ trials: [Trial], _ t: Target? = nil, rule r: NextStepRule? = nil, notYetAt: Int64? = nil, laterDay: String? = nil,
                      today: String = "2026-12-07") -> NextStep.Hint? {
        NextStep.hint(pack, nickname: "Alfie", target: t ?? k, trials: trials, rule: r ?? rule, notYetAt: notYetAt, laterDay: laterDay, today: today)
    }

    /// Check it works: the default rule is 80% Correct in each of the last 3 sessions, at least 20 scored turns in each.
    func testDefaultRuleComesFromTheContentFile() {
        XCTAssertEqual(NextStepRule(threshold: 80, sessions: 3, minTrials: 20), pack.nextStep?.rule)
        XCTAssertEqual(NextStepRule(threshold: 80, sessions: 3, minTrials: 20), NextStep.rule(pack, stored: nil))
        XCTAssertEqual(NextStepRule(threshold: 90, sessions: 2, minTrials: 10), NextStep.rule(pack, stored: "90/2/10"), "the grown-up's own setting wins")
        XCTAssertEqual(NextStepRule(), NextStep.rule(pack, stored: "nonsense"))
    }

    func testShowsTheCardWhenTheLastThreeSessionsQualify() throws {
        let trials = session(1, 16, notYet: 4) + session(2, 17, help: 1, notYet: 2) + session(3, 20)
        let h = try XCTUnwrap(hint(trials))
        XCTAssertEqual(.carrier, h.next, "the brief's example: single words, then carrier phrases")
        XCTAssertEqual("Alfie has scored 80% or more at single words for /k/ at the start of words in the last 3 sessions. "
                       + "You or Alfie's therapist may want to try carrier phrases next.", h.text)
        XCTAssertEqual("Move to carrier phrases", h.move)
        XCTAssertEqual("Not yet", h.notYet)
        XCTAssertEqual("Remind me later", h.later)
    }

    /// Check it works: With help does not count as Correct.
    func testWithHelpDoesNotCount() {
        let trials = session(1, 20) + session(2, 20) + session(3, 15, help: 5)
        XCTAssertNil(hint(trials), "15 of 20 Correct is 75%, even though the other 5 were With help")
        XCTAssertNil(hint(trials + session(4, 20) + session(5, 20)), "the weaker session is still one of the last 3")
        XCTAssertNotNil(hint(trials + session(4, 20) + session(5, 20) + session(6, 20)), "three more good sessions move it out")
    }

    func testNeedsEnoughSessionsAtTheCurrentLevel() {
        XCTAssertNil(hint(session(1, 20) + session(2, 20)), "only 2 sessions")
        XCTAssertNil(hint(session(1, 20, level: .isolation) + session(2, 20) + session(3, 20)), "a session at another level does not count")
        XCTAssertNil(hint(session(1, 20, source: .awayFromScreen) + session(2, 20) + session(3, 20)), "practice away from the screen does not count")
        XCTAssertNil(hint(session(1, 20, target: "ts") + session(2, 20) + session(3, 20)), "another sound's session does not count")
    }

    /// Check it works: a session needs at least 20 scored turns; shorter ones are left out, not counted against.
    func testShortSessionsAreLeftOut() {
        let trials = session(1, 20) + session(2, 20) + session(3, 10, notYet: 9, unscored: 5) + session(4, 20)
        XCTAssertTrue(NextStep.met(k, trials, rule), "session 3 has only 19 scored turns, so it is left out")
        XCTAssertNil(hint(session(1, 20) + session(2, 20) + session(3, 19)), "19 turns is not enough")
        XCTAssertNotNil(hint(session(1, 10) + session(2, 10) + session(3, 10), rule: NextStepRule(threshold: 80, sessions: 3, minTrials: 10)), "a lower minimum in Settings")
    }

    func testAWeakSessionAmongTheLastThreeStopsIt() {
        XCTAssertNil(hint(session(1, 20) + session(2, 15, notYet: 5) + session(3, 20)))
        XCTAssertNotNil(hint(session(1, 10, notYet: 10) + session(2, 20) + session(3, 20) + session(4, 20)), "older weak sessions don't matter")
    }

    /// Check it works: "Not yet" hides it until 3 more sessions qualify.
    func testNotYetWaitsForThreeNewSessions() {
        let before = session(1, 20) + session(2, 20) + session(3, 20)
        let pressed = before.map(\.completedAt).max()! + 1
        XCTAssertNil(hint(before, notYetAt: pressed))
        let two = before + session(10, 20) + session(11, 20)
        XCTAssertNil(hint(two, notYetAt: pressed), "only 2 new sessions")
        XCTAssertNotNil(hint(two + session(12, 18, notYet: 2), notYetAt: pressed), "3 new sessions qualify")
        XCTAssertNil(hint(two + session(12, 15, notYet: 5), notYetAt: pressed), "the third new session is below 80%")
    }

    /// Check it works: "Remind me later" puts it away for the rest of the day.
    func testRemindMeLaterWaitsForAnotherDay() {
        let trials = session(1, 20) + session(2, 20) + session(3, 20)
        XCTAssertNil(hint(trials, laterDay: "2026-12-07", today: "2026-12-07"))
        XCTAssertNotNil(hint(trials, laterDay: "2026-12-07", today: "2026-12-08"))
    }

    func testOnlyForSoundsInUseWithALevelToMoveTo() {
        let trials = session(1, 20) + session(2, 20) + session(3, 20)
        var paused = k; paused.active = false
        XCTAssertNil(hint(trials, paused), "paused")
        var achieved = k; achieved.status = .achieved
        XCTAssertNil(hint(trials, achieved), "achieved")
        var top = k; top.level = .sentence
        XCTAssertNil(hint(session(1, 20, level: .sentence) + session(2, 20, level: .sentence) + session(3, 20, level: .sentence), top), "nothing after sentences")
        var t = k
        t.level = .isolation; XCTAssertEqual(Level.words, NextStep.nextLevel(pack, t))
        t.level = .twoWord; XCTAssertEqual(Level.carrier, NextStep.nextLevel(pack, t))
        t.level = .carrier; XCTAssertEqual(Level.sentence, NextStep.nextLevel(pack, t))
    }

    /// Check it works: never "passed", "failed" or "assessment"; one session reads naturally.
    func testWordingStaysWithinAPracticeTool() throws {
        let h = try XCTUnwrap(hint(session(1, 20) + session(2, 20) + session(3, 20)))
        for w in ["pass", "fail", "assess", "diagnos"] { XCTAssertFalse(h.text.lowercased().contains(w), w) }
        let one = try XCTUnwrap(hint(session(1, 20), rule: NextStepRule(threshold: 80, sessions: 1, minTrials: 20)))
        XCTAssertTrue(one.text.contains("in the last session."), one.text)
        XCTAssertEqual("/k/ at the start of words: moved from single words to carrier phrases (Ready for the next step?)",
                       NextStep.historyText(pack, k, .carrier))
        XCTAssertTrue(NextStep.ruleText(rule).contains("80% Correct or more"))
    }

    func testFillMatchesKotlin() {
        XCTAssertEqual("Hi {Bob}! {x}", NextStep.fill("Hi {name}! {x}", ["name": "{Bob}"]), "a value is never filled in again; unknown places stay")
        XCTAssertEqual("{ a } {}", NextStep.fill("{ a } {}", [:]))
    }
}
