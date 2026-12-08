import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.9: low-stimulation mode and the "First, then" board. Kept in step with
// android/core/src/test/.../CalmModeTest.kt.
final class CalmModeTests: XCTestCase {
    func testEffectsQuieterVoiceUnchanged() {
        var s = ProfileSettings()
        s.effectsVolume = 0.8
        s.voiceVolume = 0.9
        XCTAssertEqual(0.8, CalmMode.effectsVolume(s), accuracy: 0.001)
        s.calmMode = true
        XCTAssertEqual(0.4, CalmMode.effectsVolume(s), accuracy: 0.001)
        XCTAssertEqual(0.9, CalmMode.voiceVolume(s), accuracy: 0.001)
        XCTAssertTrue((0.3...0.9).contains(CalmMode.saturation))
    }

    func testFirstThenOffByDefault() {
        XCTAssertFalse(ProfileSettings().firstThen)
        XCTAssertFalse(ProfileSettings().calmMode)
        // Settings saved before this update still load, with the board off.
        let old = try! JSONDecoder().decode(ProfileSettings.self, from: Data(#"{"calmMode":true}"#.utf8))
        XCTAssertTrue(old.calmMode)
        XCTAssertFalse(old.firstThen)
    }

    func testBoardShowsTheStickerTheGameWillGive() {
        let rules = RewardRules(pack: pack)
        var s = RewardState(profileId: "p1")
        let today = "2026-12-08"
        for _ in 0..<RewardRules.stickersPerDay {
            XCTAssertEqual(.sticker, FirstThen.prize(s, today: today))
            let next = FirstThen.nextSticker(pack, s, today: today)
            XCTAssertNotNil(next)
            let r = rules.applyGame(s, trialsCompleted: 10, finished: true, todayTrials: 10, dailyGoal: 200, today: today)
            XCTAssertEqual(next, r.sticker)
            XCTAssertEqual(.sticker, FirstThen.got(r.sticker))
            s = r.state
        }
        // Today's stickers are used up: stars only, and the board says so.
        XCTAssertEqual(.stars, FirstThen.prize(s, today: today))
        XCTAssertNil(FirstThen.nextSticker(pack, s, today: today))
        let r = rules.applyGame(s, trialsCompleted: 10, finished: true, todayTrials: 20, dailyGoal: 200, today: today)
        XCTAssertNil(r.sticker)
        XCTAssertEqual(.stars, FirstThen.got(r.sticker))
        // A new day brings stickers back.
        XCTAssertEqual(.sticker, FirstThen.prize(r.state, today: "2026-12-09"))
        XCTAssertEqual(rules.applyGame(r.state, trialsCompleted: 5, finished: true, todayTrials: 5, dailyGoal: 200, today: "2026-12-09").sticker,
                       FirstThen.nextSticker(pack, r.state, today: "2026-12-09"))
    }

    func testWording() {
        XCTAssertEqual("First, Rocket Builder. Then, a sticker.", FirstThen.spoken("Rocket Builder", .sticker))
        XCTAssertEqual("First, Rocket Builder. Then, stars.", FirstThen.spoken("Rocket Builder", .stars))
        XCTAssertEqual("Sticker", FirstThen.name(.sticker))
    }
}
