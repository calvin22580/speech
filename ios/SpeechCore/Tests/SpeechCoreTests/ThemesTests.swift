import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.6: the theme picker. Kept in step with android/core/src/test/.../ThemesTest.kt.
final class ThemesTests: XCTestCase {
    func testSixThemesEachWithPicturesAndItems() {
        let all = Themes.all(pack)
        XCTAssertEqual(Themes.ids, all.map(\.id))
        for theme in all {
            XCTAssertGreaterThanOrEqual(theme.decorations.count, 2, theme.id)
            XCTAssertTrue(Themes.picture(theme)!.hasPrefix("deco_"), theme.id)
            XCTAssertGreaterThanOrEqual(pack.avatarItems.filter { $0.theme == theme.id }.count, 1, theme.id)
            XCTAssertGreaterThanOrEqual(Themes.itemIds(pack, theme.id).count, 10, theme.id)
        }
        XCTAssertEqual("None", Themes.name(pack, nil))
        XCTAssertTrue(Themes.itemIds(pack, nil).isEmpty)
    }

    func testThemedWordsComeFirstAndNoWordIsAdded() {
        // /k/ at the start of words has vehicle words (car, kite, coach…) and plenty of others.
        let k = target("k", "k", .initial)
        let engine = PracticeEngine(pack: pack)
        let fav = Themes.itemIds(pack, "vehicles")
        let pool = Set(engine.itemsFor(k, ageBand: nil).map(\.id))
        let themed = pool.filter { fav.contains($0) }
        XCTAssertGreaterThanOrEqual(themed.count, 2, "test needs vehicle words for /k/")
        XCTAssertGreaterThan(pool.count, themed.count)
        let plain = engine.sequencer([k], ageBand: nil, custom: [], rng: Rng(seed: 4))
        let withTheme = engine.sequencer([k], ageBand: nil, custom: [], rng: Rng(seed: 4), theme: "vehicles")
        XCTAssertEqual(plain.poolSize, withTheme.poolSize)
        let deck = (0..<pool.count).map { _ in withTheme.next().itemId! }
        // The first draws are all the theme's words, then the rest; the deck is the same words as without a theme.
        XCTAssertTrue(deck.prefix(themed.count).allSatisfy { fav.contains($0) }, "\(deck)")
        XCTAssertEqual(pool, Set(deck))
        XCTAssertEqual(pool, Set((0..<pool.count).map { _ in plain.next().itemId! }))
    }

    func testThemeKeepsLeftOutSounds() {
        // Words with a left-out sound stay out, themed or not.
        let k = target("k", "k", .initial, excluded: ["r"])
        let engine = PracticeEngine(pack: pack)
        for id in Themes.ids {
            let seq = engine.sequencer([k], ageBand: nil, custom: [], rng: Rng(seed: 1), theme: id)
            let words = Set((0..<seq.poolSize).map { _ in seq.next().itemId! })
            XCTAssertEqual(Set(engine.itemsFor(k, ageBand: nil).map(\.id)), words, id)
            XCTAssertTrue(words.allSatisfy { !(pack.itemById[$0]!.sounds.contains("r")) }, id)
        }
    }

    func testDressUpOffersTheThemesItemsFirst() {
        let stars = 1000
        let everyday = pack.avatarItems.filter { $0.theme == nil }
        XCTAssertEqual(everyday, RewardRules(pack: pack).unlockedItems(stars))
        let football = Themes.dressUp(pack, stars: stars, theme: "football", wearing: nil)
        XCTAssertTrue(football.prefix(2).allSatisfy { $0.theme == "football" })
        XCTAssertFalse(football.contains { $0.theme != nil && $0.theme != "football" })
        XCTAssertEqual(everyday, football.filter { $0.theme == nil })
        XCTAssertEqual(everyday, Themes.dressUp(pack, stars: stars, theme: nil, wearing: nil))
        // An item from an earlier theme that is still being worn stays in the row, first, so it can be taken off.
        let dino = pack.avatarItems.first { $0.theme == "dinosaurs" }!
        XCTAssertEqual(dino, Themes.dressUp(pack, stars: stars, theme: "football", wearing: dino.emoji).first)
        // Theme items still need their stars.
        XCTAssertTrue(Themes.dressUp(pack, stars: 0, theme: "space", wearing: nil).isEmpty)
    }

    func testThemeItemsAreWornInTheRightPlace() {
        let goggles = pack.avatarItems.first { $0.id == "t_goggles" }!
        let medal = pack.avatarItems.first { $0.id == "t_medal" }!
        let star = pack.avatarItems.first { $0.id == "t_star" }!
        let glasses = AvatarFit.spot(avatarId: "fox", item: "glasses")
        XCTAssertEqual(glasses.y, AvatarFit.spot(avatarId: "fox", item: goggles.emoji).y)
        XCTAssertGreaterThan(AvatarFit.spot(avatarId: "fox", item: medal.emoji).y, 0.7)
        XCTAssertGreaterThan(AvatarFit.spot(avatarId: "fox", item: star.emoji).x, 0.6)
    }

    func testMapScenerySitsClearOfPlacesAndRoad() {
        // A phone held sideways and a tablet: places as the map lays them out.
        for (w, h, d) in [(1320.0, 500.0, 150.0), (1800.0, 1100.0, 200.0)] {
            let heights = [0.3, 0.68, 0.4, 0.72, 0.27, 0.6, 0.36, 0.7, 0.31]
            let places = heights.enumerated().map { (w * (Double($0.offset) + 1) / 10, h * $0.element) }
            let size = d * 0.42
            let spots = MapDecor.spots(w: w, h: h, places: places, d: d, size: size, count: 6)
            XCTAssertGreaterThanOrEqual(spots.count, 3, "only \(spots.count) spots on \(w) x \(h)")
            let again = MapDecor.spots(w: w, h: h, places: places, d: d, size: size, count: 6)
            XCTAssertEqual(spots.map(\.0), again.map(\.0))
            XCTAssertEqual(spots.map(\.1), again.map(\.1))
            for (x, y) in spots {
                XCTAssertTrue(x - size / 2 >= 0 && x + size / 2 <= w && y - size / 2 >= 0 && y + size / 2 <= h)
                XCTAssertTrue(places.allSatisfy { hypot($0.0 - x, $0.1 - y) >= d * 0.62 + size / 2 - 0.01 })
            }
        }
    }
}
