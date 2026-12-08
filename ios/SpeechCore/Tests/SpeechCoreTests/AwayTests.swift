import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.2: practice away from the screen. Same checks as android/core's AwayTest.kt.

private func awayTarget(_ id: String, _ sound: String, _ position: Position = .initial, _ level: Level = .words) -> Target {
    Target(id: id, profileId: "p1", soundId: sound, position: position, level: level, startedAt: 0)
}

private func item(_ text: String, _ article: String = "a", _ category: String = "food") -> PackItem {
    PackItem(id: "i_\(text)", text: text, article: article, ipa: "", targets: ["k-i"], sounds: ["k"], syllables: 1, ageBand: "4-5",
             category: category, image: "", sentence: nil, accentFlag: nil, status: "approved", plural: nil)
}

final class AwayTests: XCTestCase {
    private let engine = PracticeEngine(pack: pack)
    private func words(_ t: Target) -> [PackItem] {
        var w = t
        w.level = .words
        return engine.itemsFor(w, ageBand: nil)
    }

    func testPackHasRoomsAndRoutinesFromTheContentFile() throws {
        let a = try XCTUnwrap(pack.away)
        XCTAssertEqual(["kitchen", "bathroom", "garden", "toybox"], a.rooms.map(\.id))
        XCTAssertEqual(["bath", "car", "meal", "bedtime"], a.routines.map(\.id))
        for r in a.routines { XCTAssertTrue((2...3).contains(r.sentences.count), "\(r.id) has 2 or 3 sentences") }
        XCTAssertEqual("placeholder", a.status)
    }

    /// Check it works: "Find 5 things in the kitchen that start with k", built from the child's own words, grouped by room.
    func testWordHuntsComeFromTheChildsWordsGroupedByRoom() throws {
        let k = awayTarget("t1", "k")
        var r = Rng(seed: 1)
        let hunts = AwayFromScreen.wordHunts(pack, [k], words: words, using: &r)
        XCTAssertFalse(hunts.isEmpty)
        let own = Set(words(k).map(\.id))
        for h in hunts {
            XCTAssertTrue((AwayFromScreen.minHunt...AwayFromScreen.huntSize).contains(h.ideas.count))
            XCTAssertTrue(h.ideas.allSatisfy { own.contains($0.id) }, "only the child's own words")
            XCTAssertTrue(h.ideas.allSatisfy(h.room.match.matches), "every idea belongs in the \(h.room.name)")
        }
        let kitchen = try XCTUnwrap(hunts.first { $0.room.id == "kitchen" })
        XCTAssertEqual("Find \(kitchen.count) things in the kitchen that start with “k”.", AwayFromScreen.huntText(pack, kitchen))
        XCTAssertFalse(kitchen.ideas.contains { $0.text.lowercased() == "volcano" })
    }

    func testHuntWordingFollowsWhereTheSoundIs() throws {
        let room = try XCTUnwrap(pack.away?.rooms.first)
        let ideas = [item("cake"), item("cookie")]
        func text(_ p: Position) -> String { AwayFromScreen.huntText(pack, AwayFromScreen.WordHunt(target: awayTarget("t", "k", p), room: room, ideas: ideas)) }
        XCTAssertEqual("Find 2 things in the kitchen that start with “k”.", text(.initial))
        XCTAssertEqual("Find 2 things in the kitchen that have “k” in the middle.", text(.medial))
        XCTAssertEqual("Find 2 things in the kitchen that end with “k”.", text(.final))
    }

    /// Single sounds, listening targets, achieved or paused targets get no activities.
    func testOnlyCurrentTalkingTargetsWithWordsAreUsed() {
        var paused = awayTarget("c", "t"); paused.active = false
        var achieved = awayTarget("d", "f"); achieved.status = .achieved
        let ts = [awayTarget("a", "k"), awayTarget("b", "s", .initial, .isolation), paused, achieved]
        XCTAssertEqual(["a"], AwayFromScreen.usableTargets(ts).map(\.id))
        var r = Rng(seed: 1)
        let rest = Array(ts.dropFirst())
        XCTAssertTrue(AwayFromScreen.wordHunts(pack, rest, words: words, using: &r).isEmpty)
        XCTAssertTrue(AwayFromScreen.routineCards(pack, rest, words: words, using: &r).isEmpty)
        XCTAssertTrue(AwayFromScreen.fridgeWords(rest, words: words, using: &r).isEmpty)
    }

    /// Check it works: each routine gets the child's words and 2 or 3 sentences, each with a word in it.
    func testRoutineCardsHaveWordsAndSentences() throws {
        var r = Rng(seed: 3)
        let cards = AwayFromScreen.routineCards(pack, [awayTarget("t1", "k")], words: words, using: &r)
        XCTAssertEqual(["bath", "car", "meal", "bedtime"], cards.map(\.routine.id))
        for c in cards {
            XCTAssertTrue((1...AwayFromScreen.routineWords).contains(c.words.count))
            XCTAssertEqual(c.routine.sentences.count, c.sentences.count)
            for s in c.sentences {
                XCTAssertFalse(s.contains("{"), s)
                XCTAssertTrue(c.words.contains { s.contains($0.text) }, "\(s) uses one of the card's words")
            }
        }
        let meal = try XCTUnwrap(cards.first { $0.routine.id == "meal" })
        XCTAssertTrue(meal.words.contains(where: meal.routine.match.matches), "mealtime words come first")
    }

    func testSentencesUseTheRightLittleWord() {
        XCTAssertEqual("I spy a cake!", AwayFromScreen.say("I spy {a word}!", item("cake")))
        XCTAssertEqual("I spy an egg!", AwayFromScreen.say("I spy {a word}!", item("egg", "an")))
        XCTAssertEqual("Would you like some peas?", AwayFromScreen.say("Would you like {a word}?", item("peas", "some")))
        XCTAssertEqual("Some peas are here.", AwayFromScreen.say("{A word} are here.", item("peas", "some")))
        XCTAssertEqual("Night night, cat!", AwayFromScreen.say("Night night, {word}!", item("cat")))
        XCTAssertEqual("Once upon a time there was Kate.", AwayFromScreen.say("Once upon a time there was {a word}.", item("Kate", "")))
    }

    /// Check it works: the fridge sheet holds this week's words from every target, with no repeats, and a tick box per day.
    func testFridgeSheetTakesWordsFromEachTargetInTurn() {
        let ts = [awayTarget("t1", "k"), awayTarget("t2", "s")]
        var r = Rng(seed: 5)
        let fw = AwayFromScreen.fridgeWords(ts, words: words, using: &r)
        XCTAssertEqual(AwayFromScreen.fridgeMax, fw.count)
        XCTAssertEqual(fw.count, Set(fw.map(\.id)).count)
        let kWords = Set(words(ts[0]).map(\.id)), sWords = Set(words(ts[1]).map(\.id))
        XCTAssertTrue(fw.filter { kWords.contains($0.id) }.count >= 5 && fw.filter { sWords.contains($0.id) }.count >= 5, "both targets share the sheet")

        let colour = AwayFromScreen.fridgeHtml(appName: "Speech Practice", child: "Alfie", pack: pack, targets: ts, words: fw, colour: true, weekOf: "2026-12-07") { _ in "data:image/png;base64,AAAA" }
        XCTAssertTrue(colour.contains("Alfie"))
        XCTAssertTrue(colour.contains(fw[0].text))
        XCTAssertEqual(fw.count * 7, colour.components(separatedBy: "class=box").count - 1, "a tick box for each day")
        XCTAssertTrue(colour.contains("not an assessment"))
        let bw = AwayFromScreen.fridgeHtml(appName: "Speech Practice", child: "Alfie", pack: pack, targets: ts, words: fw, colour: false, weekOf: "2026-12-07") { _ in nil }
        XCTAssertFalse(bw.contains("<img"), "no picture without one")
        XCTAssertTrue(bw.contains("colour"))
    }

    /// Check it works: "Log it" saves one trial per word, with the totals entered, tagged away from the screen.
    func testLogItSavesTrialsTaggedAwayFromScreen() {
        let t = awayTarget("t1", "k")
        var n = 0
        let log = AwayFromScreen.Log(words: 10, correct: 5, withHelp: 2, notYet: 1)
        XCTAssertTrue(log.valid)
        let trials = AwayFromScreen.trials(log, activity: "Word hunt: kitchen", target: t, sessionId: "s1", now: 1_000_000, tzOffsetMin: 60) { n += 1; return "x\(n)" }
        XCTAssertEqual(10, trials.count)
        XCTAssertTrue(trials.allSatisfy { $0.source == .awayFromScreen && $0.gameId == AwayFromScreen.gameId && $0.targetId == "t1" })
        let c = Stats.counts(trials)
        XCTAssertEqual([5, 2, 1, 2], [c.correct, c.withHelp, c.notYet, c.unscored])
        XCTAssertEqual(10, Set(trials.map(\.id)).count)
        let s = AwayFromScreen.session(id: "s1", profileId: "p1", now: 1_000_000, log: log, scoring: .three, appVersion: "1.0", contentVersion: "c1")
        XCTAssertTrue(s.scored)
        XCTAssertEqual("Away from the screen", Games.name(s.gameId))
        XCTAssertFalse(AwayFromScreen.session(id: "s2", profileId: "p1", now: 0, log: .init(words: 4), scoring: .three, appVersion: "1.0", contentVersion: "c1").scored)
    }

    func testLogsThatDoNotAddUpAreRefused() {
        XCTAssertFalse(AwayFromScreen.Log(words: 0).valid)
        XCTAssertFalse(AwayFromScreen.Log(words: 3, correct: 3, notYet: 1).valid)
        XCTAssertFalse(AwayFromScreen.Log(words: AwayFromScreen.maxLogWords + 1).valid)
        XCTAssertFalse(AwayFromScreen.Log(words: 5, correct: -1).valid)
        XCTAssertTrue(AwayFromScreen.trials(.init(words: 0), activity: "x", target: awayTarget("t", "k"), sessionId: "s", now: 0, tzOffsetMin: 0) { "id" }.isEmpty)
    }

    /// Check it works: reports show each logged activity once, newest first, apart from in-app practice figures.
    func testReportsListLoggedActivitiesSeparately() {
        let t = awayTarget("t1", "k")
        var n = 0
        let day: Int64 = 86_400_000
        let base = Dates.dayNumber("2026-12-05") * day
        let a = AwayFromScreen.trials(.init(words: 6, correct: 4, withHelp: 1, notYet: 1), activity: "Routine: Bath time", target: t, sessionId: "s1", now: base, tzOffsetMin: 0) { n += 1; return "a\(n)" }
        let b = AwayFromScreen.trials(.init(words: 3), activity: "Fridge sheet", target: t, sessionId: "s2", now: base + day, tzOffsetMin: 0) { n += 1; return "b\(n)" }
        let logs = AwayFromScreen.logs(a + b)
        XCTAssertEqual(["2026-12-06", "2026-12-05"], logs.map(\.day))
        XCTAssertEqual(["Fridge sheet", "Routine: Bath time"], logs.map(\.activity))
        XCTAssertEqual(6, logs[1].counts.total)
        XCTAssertEqual(4, logs[1].counts.correct)

        let html = ReportHtml.build(appName: "App", child: "Alfie", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                    targets: [t], trials: [], sessions: [], away: a + b)
        XCTAssertTrue(html.contains("Practice away from the screen"))
        XCTAssertTrue(html.contains("Routine: Bath time"))
        let without = ReportHtml.build(appName: "App", child: "Alfie", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                       targets: [t], trials: [], sessions: [])
        XCTAssertFalse(without.contains("away from the screen"), "the report is unchanged when nothing was logged")

        let csv = Csv.trials(child: "Alfie", trials: a, sessions: [:], appVersion: "1.0")
        let rows = csv.components(separatedBy: "\n").dropFirst().filter { !$0.isEmpty }
        XCTAssertTrue(rows.allSatisfy { $0.contains("Away from the screen") })
    }

    func testLastSessionOnThePlannerIgnoresAwayPractice() {
        var n = 0
        let away = AwayFromScreen.trials(.init(words: 5), activity: "Fridge sheet", target: awayTarget("t1", "k"), sessionId: "s1", now: 1000, tzOffsetMin: 0) { n += 1; return "a\(n)" }
        XCTAssertNil(SessionPlanner.lastSession(away))
    }

    /// The colour-in sheet's pictures: edges become dark lines, flat colour becomes white.
    func testOutlineTurnsEdgesIntoDarkLines() {
        let w = 24, h = 24
        let red: UInt32 = 0xFFE5_352B, clear: UInt32 = 0
        let px = (0..<(w * h)).map { i -> UInt32 in let x = i % w, y = i / w; return (6...17).contains(x) && (6...17).contains(y) ? red : clear }
        let out = Outline.trace(px, width: w, height: h)
        func grey(_ x: Int, _ y: Int) -> UInt32 { out[y * w + x] & 0xFF }
        XCTAssertTrue(out.allSatisfy { $0 >> 24 == 0xFF && ($0 & 0xFF) == (($0 >> 8) & 0xFF) }, "opaque grey")
        XCTAssertEqual(255, grey(1, 1), "empty background stays white")
        XCTAssertEqual(255, grey(12, 12), "flat colour inside becomes white to colour in")
        XCTAssertTrue(grey(6, 12) < 100, "the edge is a dark line")
        XCTAssertTrue(grey(17, 12) < 100)
    }
}
