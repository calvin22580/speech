import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.4: a world that changes. Kept in step with android/core/src/test/.../WorldTest.kt.
final class WorldTests: XCTestCase {
    func testSeasonsFollowTheDate() {
        XCTAssertEqual(World.winter, World.season("2027-01-15"))
        XCTAssertEqual(World.winter, World.season("2027-02-28"))
        XCTAssertEqual(World.spring, World.season("2027-03-01"))
        XCTAssertEqual(World.spring, World.season("2027-05-31"))
        XCTAssertEqual(World.summer, World.season("2027-06-01"))
        XCTAssertEqual(World.summer, World.season("2027-08-31"))
        XCTAssertEqual(World.autumn, World.season("2027-09-01"))
        XCTAssertEqual(World.autumn, World.season("2027-11-30"))
        XCTAssertEqual(World.winter, World.season("2026-12-08"))
        XCTAssertTrue(World.christmas("2026-12-01"))
        XCTAssertTrue(World.christmas("2026-12-31"))
        XCTAssertFalse(World.christmas("2027-01-01"))
        XCTAssertFalse(World.christmas("2026-11-30"))
    }

    func testEverySeasonHasPicturesAndChristmasIsDifferent() {
        let days = ["2027-01-10", "2027-04-10", "2027-07-10", "2027-10-10", "2026-12-10"]
        let looks = days.map { World.look(pack, day: $0, on: true)! }
        for l in looks {
            XCTAssertFalse(l.pictures(0).isEmpty, l.season)
            XCTAssertFalse(l.pictures(1).isEmpty, l.season)
            XCTAssertFalse(l.pictures(2).isEmpty, l.season)
            XCTAssertEqual(l.land, l.pictures(4)) // world 4 is the water world again
        }
        XCTAssertEqual(4, Set(looks.prefix(4).map(\.land)).count)
        let xmas = looks[4]
        XCTAssertEqual(World.winter, xmas.season)
        XCTAssertTrue(xmas.christmas)
        XCTAssertNotEqual(looks[0].land, xmas.land)
        XCTAssertFalse(looks[0].christmas)
    }

    func testSwitchedOffShowsNothing() throws {
        XCTAssertNil(World.look(pack, day: "2026-12-10", on: false))
        // A pack from before this step has no pictures but still knows the season.
        var json = try JSONSerialization.jsonObject(with: packData) as! [String: Any]
        json.removeValue(forKey: "world")
        let old = try ContentPack.load(try JSONSerialization.data(withJSONObject: json))
        let look = World.look(old, day: "2027-07-10", on: true)!
        XCTAssertEqual(World.summer, look.season)
        XCTAssertTrue(look.land.isEmpty && look.space.isEmpty)
        XCTAssertNil(World.visitor(old, day: "2027-07-10", avatarId: nil))
    }

    func testANewVisitorEachWeekFromAtLeastTwelve() {
        let visitors = pack.world!.visitors
        XCTAssertGreaterThanOrEqual(visitors.count, 12)
        XCTAssertEqual(visitors.count, Set(visitors.map(\.id)).count)
        // 2026-12-07 is a Monday: the same visitor all week, a different one the next Monday.
        let monday = "2026-12-07"
        let week = Set((0...6).map { World.visitor(pack, day: Dates.addDays(monday, $0), avatarId: nil)!.id })
        XCTAssertEqual(1, week.count)
        XCTAssertNotEqual(World.visitor(pack, day: "2026-12-13", avatarId: nil), World.visitor(pack, day: "2026-12-14", avatarId: nil))
        // Over as many weeks as there are visitors, every visitor comes once.
        let turns = visitors.indices.map { World.visitor(pack, day: Dates.addDays(monday, $0 * 7), avatarId: nil)!.id }
        XCTAssertEqual(Set(visitors.map(\.id)), Set(turns))
    }

    func testTheChildsOwnFriendDoesNotVisit() {
        let v = World.visitor(pack, day: "2026-12-08", avatarId: nil)!
        let instead = World.visitor(pack, day: "2026-12-08", avatarId: v.id)!
        XCTAssertNotEqual(v.id, instead.id)
        XCTAssertEqual(v, World.visitor(pack, day: "2026-12-08", avatarId: "someone-else"))
    }

    func testVisitorsLookAtHomeInEveryWorld() {
        let hedgehog = VisitorDef(id: "hedgehog", home: "land", says: "")
        let whale = VisitorDef(id: "whale", home: "water", says: "")
        let robot = VisitorDef(id: "robot", home: "space", says: "")
        XCTAssertEqual([World.plain, World.ring, World.bubble], (0...2).map { World.dress(hedgehog, world: $0) })
        XCTAssertEqual([World.pond, World.swim, World.bubble], (0...2).map { World.dress(whale, world: $0) })
        XCTAssertEqual([World.plain, World.ring, World.plain], (0...2).map { World.dress(robot, world: $0) })
        for v in pack.world!.visitors {
            XCTAssertTrue(["land", "water", "space"].contains(v.home) && v.says.contains("Hello"), v.id)
        }
    }

    func testTheVisitorAlwaysHasASpotAndSharesTheRest() {
        let heights: [Double] = [0.3, 0.68, 0.4, 0.72, 0.27, 0.6, 0.36, 0.7, 0.31, 0.64]
        // A phone held upright (lots of room) and sideways (little room), with the 9 games and the garden.
        for (w, h, d) in [(1452.0, 624.0, 133.0), (1452.0, 500.0, 165.0)] {
            let places = (0..<10).map { i in (w * Double(i + 1) / 11, h * heights[i]) }
            let s = World.scenery(w: w, h: h, places: places, d: d, size: d * 0.42, visitor: true,
                                  theme: ["deco_a", "deco_b"], season: ["season_a", "season_b", "season_c", "season_d"])
            XCTAssertNotNil(s.visitor)
            XCTAssertTrue(s.pictures.contains { $0.name.hasPrefix("deco_") }, "theme at \(h)")
            XCTAssertTrue(s.pictures.contains { $0.name.hasPrefix("season_") }, "season at \(h)")
            XCTAssertLessThanOrEqual(s.pictures.filter { $0.name.hasPrefix("deco_") }.count, World.themePictures)
            XCTAssertLessThanOrEqual(s.pictures.filter { $0.name.hasPrefix("season_") }.count, World.seasonPictures)
            let all = s.pictures.map { ($0.x, $0.y) } + [s.visitor!]
            for (x, y) in all {
                for (px, py) in places { XCTAssertGreaterThanOrEqual(hypot(x - px, y - py), d * 0.62, "clear of the places") }
            }
        }
        let none = World.scenery(w: 1452, h: 624, places: [(100, 200)], d: 133, size: 56, visitor: false, theme: [], season: [])
        XCTAssertNil(none.visitor)
        XCTAssertTrue(none.pictures.isEmpty)
    }
}
