import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 1.3: coaching cards for grown-ups. Same checks as android/core's CoachingTest.kt.

final class CoachingTests: XCTestCase {
    /// Check it works: one card per sound that can be practised, each with how it is made and two or three cues.
    func testEveryPractisedSoundHasItsOwnCard() throws {
        let sounds = Coaching.listed(pack)
        XCTAssertFalse(sounds.isEmpty)
        for s in sounds {
            let c = try XCTUnwrap(Coaching.card(pack, soundId: s.id), s.id)
            XCTAssertFalse(c.general, "\(s.id) has a card of its own")
            XCTAssertFalse(c.howMade.isEmpty, "\(s.id) says how the sound is made")
            XCTAssertTrue((2...3).contains(c.cues.count), "\(s.id) has two or three cues")
            XCTAssertTrue(!c.respond.isEmpty && !c.scoring.isEmpty, "\(s.id) says how to respond and how to score")
        }
    }

    /// Check it works: the cards stay placeholders, clearly marked, until the SLT lead approves them.
    func testPlaceholderWordingIsMarkedAsDraft() throws {
        let k = try XCTUnwrap(Coaching.card(pack, soundId: "k"))
        XCTAssertTrue(k.draft)
        XCTAssertTrue(k.cues.contains { $0.lowercased().contains("back") }, "the k card has the brief's example cue")
    }

    func testBlankPartsTakeTheDefaultCardsWording() throws {
        let d = try XCTUnwrap(pack.coachingCards.first { $0.sound == Coaching.defaultId })
        let k = try XCTUnwrap(Coaching.card(pack, soundId: "k"))
        XCTAssertEqual(d.respond, k.respond)
        XCTAssertEqual(d.scoring, k.scoring)
        XCTAssertTrue(k.respond.contains("Don't say \"no\""), "respond says not to say no or wrong")
    }

    func testASoundWithoutACardGetsTheGeneralTips() throws {
        let trimmed = pack.coachingCards.filter { $0.sound != "r" }
        let r = try XCTUnwrap(Coaching.card(trimmed, soundId: "r"))
        XCTAssertTrue(r.general)
        XCTAssertNil(r.mouth)
        XCTAssertEqual(trimmed.first { $0.sound == Coaching.defaultId }?.cues, r.cues)
    }

    func testNoCardsMeansNoHelpButton() {
        XCTAssertNil(Coaching.card([], soundId: "k"))
    }

    /// Check it works: shown by itself the first time only, and never once "Don't show again" is pressed.
    func testShownAutomaticallyOnlyTheFirstTime() {
        XCTAssertTrue(Coaching.showAutomatically(pack, soundId: "k", automaticOn: true, alreadyShown: false))
        XCTAssertFalse(Coaching.showAutomatically(pack, soundId: "k", automaticOn: true, alreadyShown: true))
        XCTAssertFalse(Coaching.showAutomatically(pack, soundId: "k", automaticOn: false, alreadyShown: false))
    }

    func testPackRefusesBrokenCards() {
        let text = String(decoding: packData, as: UTF8.self)
        let noDefault = text.replacingOccurrences(of: "\"sound\": \"default\"", with: "\"sound\": \"zz\"")
        XCTAssertNotEqual(noDefault, text)
        XCTAssertThrowsError(try ContentPack.load(Data(noDefault.utf8)))
        let twice = text.replacingOccurrences(of: "\"sound\": \"g\"", with: "\"sound\": \"k\"")
        XCTAssertNotEqual(twice, text)
        XCTAssertThrowsError(try ContentPack.load(Data(twice.utf8)))
    }
}
