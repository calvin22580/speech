import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.10: milestone certificates and "Mark this sound as achieved". Same checks as android/core's
// CertificatesTest.kt.

private let dayMs: Int64 = 86_400_000
private let start: Int64 = 1_764_547_200_000 // 1 Dec 2025 00:00 UTC

/// `n` words, one an hour from `fromHour`, in session `session`.
private func words(_ n: Int, _ session: String = "s", fromHour: Int = 0, source: TrialSource = .game, retry: Bool = false) -> [Trial] {
    (0..<n).map { i in
        let at = start + Int64(fromHour + i) * 3_600_000
        return Trial(id: "\(session)-\(fromHour)-\(i)", sessionId: session, profileId: "p1", targetId: "tk", itemId: nil, customItemId: nil, itemText: "cat",
                     soundId: "k", position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, isRetry: retry, result: .unscored,
                     completedBy: .childTap, presentedAt: at, completedAt: at, tzOffsetMin: 0, gameId: session.hasPrefix("cat") ? "caterpillar" : "ladder", source: source)
    }
}

private func session(_ id: String, _ game: String, _ end: String?, players: [String] = ["p1"]) -> Session {
    Session(id: id, gameId: game, themeId: game, startedAt: start, endedAt: start + 1, endReason: end, scored: false, scoringMode: .three,
            appVersion: "1", contentVersion: "1", players: players)
}

final class CertificatesTests: XCTestCase {
    private let k = Target(id: "tk", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0)

    /// Check it works: marking a sound as achieved moves it to the Achieved list and keeps its data.
    func testMarkAchievedKeepsTheSoundAndItsPractice() {
        let now = start + 3 * dayMs
        let a = Certificates.markAchieved(k, now: now)
        XCTAssertEqual(.achieved, a.status)
        XCTAssertEqual(now, a.achievedAt)
        XCTAssertFalse(a.active, "it no longer comes up in games")
        XCTAssertEqual(k.id, a.id, "the same target, so its practice stays with it")
        XCTAssertEqual(k.soundId, a.soundId); XCTAssertEqual(k.position, a.position); XCTAssertEqual(k.level, a.level)
        let back = Certificates.practiseAgain(a)
        XCTAssertEqual(.active, back.status)
        XCTAssertTrue(back.active)
        XCTAssertNil(back.achievedAt)
        XCTAssertEqual("/k/ at the start of words: marked as achieved", Certificates.achievedHistory(pack, k))
    }

    func testAchievedSoundsGetACertificate() throws {
        let a = Certificates.markAchieved(k, now: start + 6 * dayMs + 3_600_000)
        var other = k; other.id = "other"
        let certs = Certificates.achieved(pack, targets: [a, other], tzOffsetMin: 0)
        XCTAssertEqual(1, certs.count)
        let c = try XCTUnwrap(certs.first)
        XCTAssertEqual("ach:tk", c.id)
        XCTAssertEqual("2025-12-07", c.day)
        XCTAssertEqual("Achieved: /k/ at the start of words", c.label)
        XCTAssertEqual("Alfie has achieved /k/ at the start of words.", c.sentence("Alfie"))
    }

    /// One for each vehicle, dated the day of the word that unlocked it; practice away from the screen counts too.
    func testVehicleCertificates() {
        let trials = words(150) + words(60, "away", fromHour: 150, source: .awayFromScreen) + words(195, "s2", fromHour: 210)
        let certs = Certificates.vehicles(trials)
        XCTAssertEqual(2, certs.count, "405 words: two vehicles")
        XCTAssertEqual(["veh:1", "veh:2"], certs.map(\.id))
        XCTAssertEqual(Dates.localDay(start + 199 * 3_600_000, 0), certs[0].day, "the 200th word")
        XCTAssertEqual(Dates.localDay(start + 399 * 3_600_000, 0), certs[1].day, "the 400th word")
        XCTAssertEqual("Skateboard (400 words)", certs[1].label)
        XCTAssertEqual("Alfie has practised 400 words and unlocked the skateboard.", certs[1].sentence("Alfie"))
        XCTAssertEqual("v_skateboard", certs[1].picture)
        XCTAssertTrue(Certificates.vehicles(words(199)).isEmpty)
    }

    /// One for each caterpillar the child finished, with its length; a game left before the tail has none.
    func testCaterpillarCertificates() {
        let trials = words(52, "cat1") + words(3, "cat1", fromHour: 60, retry: true) + words(30, "cat2", fromHour: 100) + words(20, "cat3", fromHour: 200)
            + words(10, "lad", fromHour: 300)
        let sessions = [session("cat1", "caterpillar", "finished"), session("cat2", "caterpillar", "quit"),
                        session("cat3", "caterpillar", "finished", players: ["p1", "p2"]), session("lad", "ladder", "finished")]
        let certs = Certificates.caterpillars(sessions, trials: trials)
        XCTAssertEqual(["cat:cat1", "cat:cat3"], certs.map(\.id))
        XCTAssertEqual(52, certs[0].count, "retries are not extra parts")
        XCTAssertEqual("Alfie grew a caterpillar 52 parts long.", certs[0].sentence("Alfie"))
        XCTAssertEqual("Caterpillar, 52 parts long", certs[0].label)
        XCTAssertTrue(certs[1].together)
        XCTAssertEqual("Alfie helped grow a caterpillar, saying 20 words.", certs[1].sentence("Alfie"))
    }

    func testAllNewestFirst() {
        let a = Certificates.markAchieved(k, now: start + 30 * dayMs)
        let all = Certificates.all(pack, targets: [a], sessions: [session("cat1", "caterpillar", "finished")],
                                   trials: words(52, "cat1") + words(150, "s", fromHour: 60), away: [], tzOffsetMin: 0)
        XCTAssertEqual([Certificates.Kind.achieved, .vehicle, .caterpillar], all.map(\.kind))
    }

    /// Check it works: a certificate shows the first name, the character and the achievement, and nothing else about the child.
    func testCertificatePage() throws {
        let c = try XCTUnwrap(Certificates.vehicles(words(200)).first)
        let html = Certificates.html(appName: "Speech Practice", nickname: "Alfie Smith", c, character: "data:image/webp;base64,AAAA", characterEmoji: "🦊", prize: nil)
        XCTAssertTrue(html.contains("Well done, Alfie!"))
        XCTAssertFalse(html.contains("Smith"), "first name only")
        XCTAssertTrue(html.contains("<img class=char src=\"data:image/webp;base64,AAAA\">"), "the child's character")
        XCTAssertTrue(html.contains("🚗"), "a stand-in when the vehicle picture is not available")
        XCTAssertTrue(html.contains("Alfie has practised 200 words and unlocked the roller skates."))
        XCTAssertTrue(html.contains(Certificates.longDate(c.day)))
        XCTAssertTrue(html.contains("size: A4 landscape"))
        XCTAssertEqual("7 December 2026", Certificates.longDate("2026-12-07"))
        var cat = c; cat.kind = .caterpillar; cat.picture = Certificates.caterpillarPicture
        let withEmoji = Certificates.html(appName: "App", nickname: "Mia", cat, character: nil, characterEmoji: "🐼", prize: nil)
        XCTAssertTrue(withEmoji.contains("🐼") && withEmoji.contains("🐛"))
        for w in ["assess", "diagnos", "fail"] { XCTAssertFalse(html.lowercased().contains(w), w) }
    }
}
