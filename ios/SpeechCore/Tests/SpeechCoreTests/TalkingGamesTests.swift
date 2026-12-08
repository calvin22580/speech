import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.7: talking games. Kept in step with android/core/src/test/.../TalkingGamesTest.kt.
final class TalkingGamesTests: XCTestCase {
    private func item(_ word: String, level: Level = .words, itemId: String? = "x", custom: String? = nil, card: Bool = false) -> PracticeItem {
        PracticeItem(itemId: itemId, customItemId: custom, targetId: "t1", soundId: "k", position: .initial, level: level,
                     promptMode: .listenAndCopy, word: word, display: word, image: "img:x", isSoundCard: card)
    }

    func testTalkingGamesAreGamesButNeverListeningGames() {
        for id in TalkingGames.ids {
            XCTAssertTrue(Games.ids.contains(id), id)
            XCTAssertNotNil(Games.names[id], id)
            XCTAssertFalse(ListeningRules.games.contains(id), "\(id) must not be offered in Listening mode")
        }
        XCTAssertEqual("Busy Picture", Games.name(TalkingGames.busy))
        XCTAssertEqual("What's in the Box?", Games.name(TalkingGames.box))
        XCTAssertEqual("Describe and Find", Games.name(TalkingGames.describe))
        // The "First, then" board doesn't put a full stop after a question mark.
        XCTAssertEqual("First, What's in the Box? Then, stars.", FirstThen.spoken(Games.name(TalkingGames.box), .stars))
    }

    func testWhatsInTheBoxGuessesAndOpens() {
        XCTAssertEqual(2, TalkingGames.boxChoices(.young))
        XCTAssertEqual(2, TalkingGames.boxChoices(nil))
        XCTAssertEqual(3, TalkingGames.boxChoices(.older))
        XCTAssertEqual("Is it a cat?", TalkingGames.guessSentence(item("cat"), article: "a"))
        XCTAssertEqual("Is it an apple?", TalkingGames.guessSentence(item("apple"), article: "an"))
        XCTAssertNil(TalkingGames.guessSentence(item("tennis"), article: "none"))
        XCTAssertNil(TalkingGames.guessSentence(item("red cat", level: .twoWord), article: "a"))
        // The box opens the same way whatever was guessed: no right or wrong.
        XCTAssertEqual("It's a cat!", TalkingGames.revealLine(item("cat"), article: "a"))
        XCTAssertEqual("It's some peas!", TalkingGames.revealLine(item("peas", level: .carrier), article: "some"))
        XCTAssertEqual("It's tennis!", TalkingGames.revealLine(item("tennis"), article: "none"))
        XCTAssertEqual("k", TalkingGames.revealLine(item("k", level: .isolation, itemId: nil, card: true), article: nil))
        let cat = item("cat", itemId: "w1")
        let choices = TalkingGames.distinctChoices([cat, cat, item("kite", itemId: "w2")])
        XCTAssertEqual(["w1", "w2"], choices.map(\.itemId))
    }

    func testDescribeAndFindTakesTwoAndSwaps() {
        XCTAssertEqual(4, TalkingGames.describeChoices)
        // Two players: a child on their own gets a grown-up joining in; other games are unchanged.
        XCTAssertTrue(TalkingGames.needsPartner(TalkingGames.describe, seats: 1))
        XCTAssertFalse(TalkingGames.needsPartner(TalkingGames.describe, seats: 2))
        XCTAssertFalse(TalkingGames.needsPartner(TalkingGames.box, seats: 1))
        // The next player finds the picture, so with two they swap, and with more everyone has a go at both.
        XCTAssertEqual(1, TalkingGames.finder(0, players: 2))
        XCTAssertEqual(0, TalkingGames.finder(1, players: 2))
        XCTAssertEqual([1, 2, 0], (0...2).map { TalkingGames.finder($0, players: 3) })
        XCTAssertEqual(0, TalkingGames.finder(0, players: 1))
        XCTAssertEqual(3, TalkingGames.clues.count)
        XCTAssertEqual("It's a cat!", TalkingGames.describeSentence(item("cat"), article: "a"))
        XCTAssertNil(TalkingGames.describeSentence(item("tennis"), article: "none"))
        XCTAssertNil(TalkingGames.describeSentence(item("red cat", level: .twoWord), article: "a"))
        XCTAssertNil(TalkingGames.describeSentence(item("k", level: .isolation, itemId: nil, card: true), article: nil))
    }

    func testTheChildSaysASentenceAboutWhatTheyFound() {
        XCTAssertEqual("I found a cat", TalkingGames.foundSentence(item("cat"), article: "a"))
        XCTAssertEqual("I found an apple", TalkingGames.foundSentence(item("apple"), article: "an"))
        XCTAssertEqual("I found some peas", TalkingGames.foundSentence(item("peas"), article: "some"))
        XCTAssertEqual("I found the kite", TalkingGames.foundSentence(item("kite", itemId: nil, custom: "c1"), article: "the"))
        // No article ("tennis"), a phrase or sentence level, or a sound on its own: said as usual.
        XCTAssertNil(TalkingGames.foundSentence(item("tennis"), article: "none"))
        XCTAssertNil(TalkingGames.foundSentence(item("red cat", level: .twoWord), article: "a"))
        XCTAssertNil(TalkingGames.foundSentence(item("I can see a cat", level: .carrier), article: "a"))
        XCTAssertNil(TalkingGames.foundSentence(item("The cat sat.", level: .sentence), article: "a"))
        XCTAssertNil(TalkingGames.foundSentence(item("k", level: .isolation, itemId: nil, card: true), article: nil))
    }

    func testArticlesComeFromTheWordBank() {
        let word = pack.items.first { $0.article == "an" }!
        XCTAssertEqual("an", TalkingGames.article(pack, item(word.text, itemId: word.id)))
        XCTAssertEqual("the", TalkingGames.article(pack, item("kite", itemId: nil, custom: "c1")))
        XCTAssertNil(TalkingGames.article(pack, item("k", itemId: nil, card: true)))
    }

    func testThreeScenesEachWithTwelveHidingPlaces() throws {
        let scenes = pack.busyScenes
        XCTAssertEqual(["park", "kitchen", "beach"], scenes.map(\.id))
        for s in scenes {
            XCTAssertEqual(12, s.spots.count, s.id)
            XCTAssertGreaterThan(s.width, 100, s.id)
            XCTAssertFalse(s.back.isEmpty, s.id)
            for sp in s.spots {
                XCTAssertFalse(sp.cover.isEmpty, "\(s.id): every picture is partly hidden")
                XCTAssertTrue((0...s.width).contains(sp.x) && (0...100).contains(sp.y), s.id)
            }
            for sh in s.back + s.spots.flatMap(\.cover) { XCTAssertTrue(["rect", "oval", "poly", "line", "grad"].contains(sh.kind), sh.kind) }
        }
        // Rounds go park, kitchen, beach, then the park again.
        XCTAssertEqual("park", TalkingGames.scene(pack, round: 0)?.id)
        XCTAssertEqual("beach", TalkingGames.scene(pack, round: 2)?.id)
        XCTAssertEqual("park", TalkingGames.scene(pack, round: 3)?.id)
        // A pack made before busy pictures has none.
        var raw = try XCTUnwrap(JSONSerialization.jsonObject(with: packData) as? [String: Any])
        raw.removeValue(forKey: "busyScenes")
        let old = try ContentPack.load(JSONSerialization.data(withJSONObject: raw))
        XCTAssertNil(TalkingGames.scene(old, round: 0))
    }

    func testEightToTwelvePicturesInDifferentPlaces() {
        XCTAssertEqual(8, TalkingGames.busyCount(.young, places: 12))
        XCTAssertEqual(8, TalkingGames.busyCount(nil, places: 12))
        XCTAssertEqual(10, TalkingGames.busyCount(.older, places: 12))
        let scene = TalkingGames.scene(pack, round: 0)!
        for seed in 0..<20 {
            let places = TalkingGames.hidingPlaces(scene, n: 10, rng: Rng(seed: UInt64(seed)))
            XCTAssertEqual(10, places.count)
            XCTAssertEqual(10, Set(places).count)
            XCTAssertTrue(places.allSatisfy { scene.spots.indices.contains($0) })
        }
    }

    func testColoursAreRead() {
        XCTAssertEqual(0xFF86_CC66, TalkingGames.argb("#86CC66"))
        XCTAssertEqual(0x703B_3F45, TalkingGames.argb("#3B3F4570"))
        XCTAssertEqual(0, TalkingGames.argb("blue"))
        let first = pack.busyScenes.first!.back.first!
        XCTAssertEqual("grad", first.kind)
        XCTAssertNotEqual(0, first.colour2)
    }
}
