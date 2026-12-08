import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 3.5: the "No therapist yet" path, built switched off. Same checks as android/core's NoTherapistTest.kt.

final class NoTherapistTests: XCTestCase {
    private lazy var engine = PracticeEngine(pack: pack)
    private let alfie = Profile(id: "p1", nickname: "Alfie ", avatarId: "a1", createdAt: 0, updatedAt: 0)

    override func tearDown() {
        AdultText.use(nil)
        super.tearDown()
    }

    func testShipsSwitchedOffWithTheNotice() throws {
        let c = try XCTUnwrap(pack.noTherapist)
        XCTAssertFalse(c.enabled, "built switched off")
        XCTAssertFalse(NoTherapist.on(pack, trySetting: nil))
        XCTAssertTrue(NoTherapist.on(pack, trySetting: "on"), "the smoke test can switch it on")
        XCTAssertEqual(c.notice, "This app is for practice. If you're worried about your child's speech, speak to your GP, health visitor or school, "
                       + "or contact your local speech and language therapy service.")
        XCTAssertEqual(c.question, "Has a speech and language therapist given you targets?")
        XCTAssertFalse(c.about.isEmpty)
    }

    func testOlderPacksHaveNoPath() throws {
        let text = String(decoding: packData, as: UTF8.self).replacingOccurrences(of: "\"noTherapist\"", with: "\"noTherapistLater\"")
        let old = try ContentPack.load(Data(text.utf8))
        XCTAssertFalse(NoTherapist.on(old, trySetting: "on"))
    }

    func testWordingNamesTheChild() {
        XCTAssertEqual(NoTherapist.text(pack.noTherapist!.pick, name: alfie.nickname), "Which sound have you noticed Alfie finds hard?")
    }

    func testStartsAtTheGentlePlaceOrTheNearestOneTheSoundHas() {
        let g = GentleStart()
        var atEnd = GentleStart()
        atEnd.position = .final
        XCTAssertEqual(NoTherapist.position(pack.soundById["k"]!, g), .initial)
        // "ng" is never at the start of English words: the end comes next.
        XCTAssertEqual(NoTherapist.position(pack.soundById["ng"]!, g), .final)
        XCTAssertEqual(NoTherapist.position(pack.soundById["sclusters"]!, atEnd), .initial)
        XCTAssertEqual(NoTherapist.position(pack.soundById["k"]!, atEnd), .final)
    }

    func testFirstTargetUsesTheGentleSettings() {
        let t = NoTherapist.target(pack, engine: engine, profile: alfie, soundId: "k", id: "t1", now: 1000)
        XCTAssertEqual(t.profileId, "p1")
        XCTAssertEqual(t.soundId, "k")
        XCTAssertEqual(t.position, .initial)
        XCTAssertEqual(t.level, .words)
        XCTAssertEqual(t.promptMode, .listenAndCopy)
        XCTAssertEqual(t.syllables, [1, 2])
        XCTAssertTrue(t.active)
        XCTAssertEqual(t.startedAt, 1000)
        XCTAssertGreaterThanOrEqual(engine.itemsFor(t, ageBand: nil).count, NoTherapist.minWords)
    }

    func testShortWordsFallBackToEveryLengthWhenTooFewFit() {
        let t = NoTherapist.target(pack, engine: engine, profile: alfie, soundId: "y", id: "t1", now: 0)
        XCTAssertEqual(t.syllables, [], "too few short words: every length is used")
    }

    func testSettingsChangeOnlyWordsPerGameAndDailyGoal() {
        var before = ProfileSettings()
        before.trialsPerGame = 30; before.dailyGoal = 100; before.calmMode = true; before.repetitions = 3
        let after = NoTherapist.settings(before, GentleStart())
        XCTAssertEqual(after.trialsPerGame, 10)
        XCTAssertEqual(after.dailyGoal, 30)
        var expected = before
        expected.trialsPerGame = 10; expected.dailyGoal = 30
        XCTAssertEqual(after, expected)
        // Out-of-range values from a file are kept within the app's limits.
        var tiny = GentleStart()
        tiny.trialsPerGame = 3; tiny.dailyGoal = 5
        XCTAssertEqual(NoTherapist.settings(before, tiny).trialsPerGame, 10)
    }

    func testSummaryAndHistory() {
        let t = NoTherapist.target(pack, engine: engine, profile: alfie, soundId: "k", id: "t1", now: 0)
        XCTAssertEqual(NoTherapist.summary(pack, name: alfie.nickname, target: t),
                       "Alfie will start with short single words with /k/ at the start of words, copying each word after Pip. Each game has 10 words.")
        let h = NoTherapist.history(pack, profileId: "p1", targetId: "t1", id: "h1", now: 5, tzOffsetMin: 60)
        XCTAssertEqual(h.description, "First sound picked in the getting-started guide, before any therapist targets")
        XCTAssertEqual(h.origin, .manual)
        XCTAssertEqual(h.targetId, "t1")
        XCTAssertEqual(h.tzOffsetMin, 60)
    }

    func testGuideWordingIsTranslatedWhenAvailable() {
        AdultText.use(AdultText.Language(code: "xx", name: "Testish", english: "Test", reviewed: true, strings: [pack.noTherapist!.pick: "Quel son pour {name} ?"]))
        XCTAssertEqual(NoTherapist.text(pack.noTherapist!.pick, name: "Alfie"), "Quel son pour Alfie ?")
    }
}
