import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.5: something that grows. Kept in step with android/core/src/test/.../GardenTest.kt.
final class GardenTests: XCTestCase {
    func testANewPlantEveryFiftyWords() {
        XCTAssertEqual(0, Garden.level(totalWords: 49, stored: 0))
        XCTAssertEqual(1, Garden.level(totalWords: 50, stored: 0))
        XCTAssertEqual(7, Garden.level(totalWords: 399, stored: 0))
        XCTAssertEqual(["plant_daisy", "plant_tulip", "plant_bush"], Garden.plantList(3))
        XCTAssertEqual(30, Garden.plantList(30).count)
        XCTAssertTrue(Garden.plantList(0).isEmpty)
    }

    func testNeverShrinksOrGoesBackwards() {
        // Fewer words than before (records cleared, say) keeps the highest level reached.
        XCTAssertEqual(12, Garden.level(totalWords: 100, stored: 12))
        // Over every word count, the level, the friend's size and what it wears only ever go up.
        var level = 0, size = 0, wears = 0
        for words in stride(from: 0, through: 3000, by: 10) {
            let l = Garden.level(totalWords: words, stored: level)
            XCTAssertGreaterThanOrEqual(l, level)
            XCTAssertGreaterThanOrEqual(Garden.size(l), size)
            XCTAssertTrue(Garden.wearing(l).count >= wears || Garden.wearing(l).contains("crown"))
            XCTAssertTrue((0.45...1).contains(Garden.scale(l)))
            level = l; size = Garden.size(l); wears = Garden.wearing(l).count
        }
        XCTAssertEqual(Garden.maxSize, Garden.size(level))
        XCTAssertEqual(["bow", "glasses", "crown"], Garden.wearing(level))
        XCTAssertEqual(["bow", "glasses", "cap"], Garden.wearing(14))
    }

    func testWelcomeBackAfterAWeekAway() {
        XCTAssertFalse(Garden.welcomeBack(lastActiveDay: nil, today: "2026-12-08"))
        XCTAssertFalse(Garden.welcomeBack(lastActiveDay: "2026-12-02", today: "2026-12-08"))
        XCTAssertTrue(Garden.welcomeBack(lastActiveDay: "2026-12-01", today: "2026-12-08"))
        XCTAssertTrue(Garden.welcomeBack(lastActiveDay: "2026-10-01", today: "2026-12-08"))
        let w = Garden.welcome("Alfie Smith")
        XCTAssertTrue(w.hasPrefix("Welcome back, Alfie!"))
        // Never mentions the days missed.
        for line in [w, Garden.welcomeSpoken] {
            let l = line.lowercased().replacingOccurrences(of: "missed you", with: "")
            XCTAssertFalse(l.contains("day") || l.contains("week"), line)
        }
    }

    func testFriendAndNewPlants() {
        XCTAssertEqual("hedgehog", Garden.friend("fox"))
        XCTAssertEqual("rabbit", Garden.friend("hedgehog"))
        XCTAssertEqual(0, Garden.newSince(nil, 5))
        XCTAssertEqual(2, Garden.newSince(3, 5))
        XCTAssertEqual(0, Garden.newSince(9, 5))
    }
}
