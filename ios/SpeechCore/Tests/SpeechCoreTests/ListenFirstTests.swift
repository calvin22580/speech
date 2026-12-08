import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.8: listen first. Kept in step with android/core/src/test/.../ListenFirstTest.kt.
private func lt(_ id: String, _ sound: String, _ pos: Position, on: Bool = true) -> Target {
    Target(id: id, profileId: "p1", soundId: sound, position: pos, level: .words, startedAt: 0, listenFirst: on)
}

final class ListenFirstTests: XCTestCase {
    /// Every consonant sound and cluster has a list of 10 to 15. Vowels, and three-sound clusters (too few words yet), have
    /// none: listen first uses some of the child's own practice words for them (see testATargetWithNoListUsesItsPracticeWords).
    func testEveryPractisedSoundHasAListOfTenToFifteen() {
        for s in pack.targetableSounds {
            for pos in s.positions {
                let position = Position(rawValue: pos)!
                let list = ListenFirst.listFor(pack, lt("t", s.id, position))
                if list.isEmpty && (s.isVowel || s.id == "s3clusters") { continue }
                XCTAssertTrue((10...15).contains(list.count), "\(s.id) \(pos) has \(list.count)")
                let target = SoundTarget(s.id, position)
                for item in list {
                    XCTAssertTrue(item.targetSet.contains(target), "\(item.text) for \(s.id) \(pos)")
                    XCTAssertFalse(pack.isCheckWord(item.text), item.text)
                }
                XCTAssertEqual(list.count, Set(list.map(\.id)).count)
            }
        }
    }

    func testOffByDefaultAndOnlyForTargetsSwitchedOn() {
        let engine = PracticeEngine(pack: pack)
        XCTAssertFalse(Target(id: "t", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0).listenFirst)
        XCTAssertTrue(ListenFirst.words(pack, engine: engine, targets: [lt("k", "k", .initial, on: false)], ageBand: nil).isEmpty)
        XCTAssertTrue(ListenFirst.words(pack, engine: engine, targets: [], ageBand: nil).isEmpty)
        let k = lt("k", "k", .initial)
        XCTAssertEqual(ListenFirst.listFor(pack, k).map(\.id),
                       ListenFirst.words(pack, engine: engine, targets: [k, lt("s", "s", .initial, on: false)], ageBand: nil).map(\.id))
        // A target that has ended is left out.
        var ended = k
        ended.active = false
        XCTAssertTrue(ListenFirst.words(pack, engine: engine, targets: [ended], ageBand: nil).isEmpty)
    }

    func testTwoTargetsShareUpToFifteenWords() {
        let engine = PracticeEngine(pack: pack)
        let k = lt("k", "k", .initial)
        let s = lt("s", "s", .final)
        let words = ListenFirst.words(pack, engine: engine, targets: [k, s], ageBand: nil)
        XCTAssertEqual(ListenFirst.maxWords, words.count)
        XCTAssertEqual(words.count, Set(words.map(\.id)).count)
        let kWords = Set(ListenFirst.listFor(pack, k).map(\.id))
        let sWords = Set(ListenFirst.listFor(pack, s).map(\.id))
        XCTAssertTrue(words.filter { kWords.contains($0.id) }.count >= 7 && words.filter { sWords.contains($0.id) }.count >= 7)
        XCTAssertTrue(words.allSatisfy { kWords.contains($0.id) || sWords.contains($0.id) })
    }

    func testATargetWithNoListUsesItsPracticeWords() throws {
        var json = try JSONSerialization.jsonObject(with: packData) as! [String: Any]
        json.removeValue(forKey: "listenFirst")
        let noLists = try ContentPack.load(try JSONSerialization.data(withJSONObject: json))
        let engine = PracticeEngine(pack: noLists)
        var k = lt("k", "k", .initial)
        k.excludedSounds = ["t"]
        let words = ListenFirst.words(noLists, engine: engine, targets: [k], ageBand: nil, rng: Rng(seed: 3))
        XCTAssertEqual(ListenFirst.practiceWords, words.count)
        let allowed = Set(engine.itemsFor(k, ageBand: nil).map(\.id))
        XCTAssertTrue(words.allSatisfy { allowed.contains($0.id) })
    }

    func testOnceASittingNotBeforeEveryAgain() {
        let now: Int64 = 10_000_000_000
        XCTAssertTrue(ListenFirst.due(heardAt: nil, now: now))
        XCTAssertFalse(ListenFirst.due(heardAt: now - 5 * 60_000, now: now))
        XCTAssertTrue(ListenFirst.due(heardAt: now - 25 * 60_000, now: now))
        XCTAssertTrue(ListenFirst.due(heardAt: now + 60_000, now: now)) // a clock moved back never blocks it
        XCTAssertTrue((25_000...35_000).contains(ListenFirst.wordMs * 12)) // about 30 seconds
    }
}
