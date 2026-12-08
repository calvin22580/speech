import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 3.6: anonymous usage counts and feedback. Same checks as android/core's UsageTest.kt.

private let msDay: Int64 = 86_400_000
private func ms(_ day: String, _ hour: Int, _ minute: Int = 0) -> Int64 { Dates.dayNumber(day) * msDay + Int64(hour) * 3_600_000 + Int64(minute) * 60_000 }

final class UsageTests: XCTestCase {
    func testFeaturesAreCountedAsTheyOpen() {
        XCTAssertEqual(Usage.count(nil, "away"), "away=1")
        XCTAssertEqual(Usage.count("progress=1;away=1", "away"), "away=2;progress=1")
        XCTAssertEqual(Usage.count("progress=1", "not_a_feature"), "progress=1", "only listed features are counted")
        XCTAssertEqual(Usage.decode("away=2;progress=1;broken"), ["away": 2, "progress": 1])
        XCTAssertEqual(Usage.encode(["away": 0]), "")
        XCTAssertEqual(Usage.featuresKey("2026-11-30"), "usage_features:2026-11-30")
    }

    func testAWeekOfCounts() {
        let sessions = [
            Usage.SessionTime(gameId: "ladder", startedAt: ms("2026-11-30", 16), endedAt: ms("2026-11-30", 16, 9)),
            Usage.SessionTime(gameId: "ladder", startedAt: ms("2026-12-02", 16), endedAt: ms("2026-12-02", 16, 4)),
            Usage.SessionTime(gameId: "balloon", startedAt: ms("2026-12-02", 17), endedAt: ms("2026-12-02", 19)), // left open: counts 60 minutes
            Usage.SessionTime(gameId: "pairs", startedAt: ms("2026-12-06", 9), endedAt: nil), // never ended: a session, no minutes
            Usage.SessionTime(gameId: "away", startedAt: ms("2026-12-03", 12), endedAt: ms("2026-12-03", 12)),
            Usage.SessionTime(gameId: "ladder", startedAt: ms("2026-11-29", 23, 30), endedAt: ms("2026-11-29", 23, 40)), // Sunday before in UTC...
            Usage.SessionTime(gameId: "ladder", startedAt: ms("2026-12-07", 0, 30), endedAt: ms("2026-12-07", 0, 40)), // ...and the Monday after
        ]
        let w = Usage.week("2026-11-30", sessions: sessions, tzOffsetMin: 0, features: ["weekly_summary": 2, "away": 1], switches: [])
        XCTAssertEqual(w.toDay, "2026-12-06")
        XCTAssertEqual(w.sessions, 4)
        XCTAssertEqual(w.days, 3)
        XCTAssertEqual(w.minutes, 73)
        XCTAssertEqual(w.awayLogs, 1)
        XCTAssertEqual(w.games, [Usage.Pair("ladder", 2), Usage.Pair("balloon", 1), Usage.Pair("pairs", 1)])
        XCTAssertEqual(w.features, [Usage.Pair("weekly_summary", 2), Usage.Pair("away", 1)], "listed in the features' order")
        // One hour ahead (UK summer time), the late Sunday session falls on Monday and the Monday one stays out.
        XCTAssertEqual(Usage.week("2026-11-30", sessions: sessions, tzOffsetMin: 60, features: [:], switches: []).sessions, 5)
        let window = Usage.window("2026-11-30")
        XCTAssertEqual(window.from, Dates.dayNumber("2026-11-29") * msDay)
        XCTAssertEqual(window.to, Dates.dayNumber("2026-12-08") * msDay)
    }

    func testSettingsSwitchedOn() {
        var calm = ProfileSettings()
        calm.calmMode = true
        calm.recordPlayback = true
        var calmOnly = ProfileSettings()
        calmOnly.calmMode = true
        let profiles = [
            Profile(id: "a", nickname: "Alfie", avatarId: "fox", settings: calm, createdAt: 0, updatedAt: 0, theme: "space"),
            Profile(id: "b", nickname: "Bea", avatarId: "owl", settings: calmOnly, createdAt: 0, updatedAt: 0),
            Profile(id: "c", nickname: "Cal", avatarId: "owl", settings: calm, createdAt: 0, updatedAt: 0, archivedAt: 5),
        ]
        let targets = [Target(id: "t1", profileId: "a", soundId: "k", position: .initial, level: .words, startedAt: 0, listenFirst: true),
                       Target(id: "t2", profileId: "c", soundId: "k", position: .initial, level: .words, startedAt: 0, listenFirst: true)]
        XCTAssertEqual(
            Usage.switches(profiles: profiles, targets: targets, reminder: true, seasonalOff: false, pin: false, coachingAutomatic: false, language: "Polish"),
            [Usage.Pair("Calm mode", 2), Usage.Pair("Record and listen back", 1), Usage.Pair("Favourite theme", 1), Usage.Pair("Listen first", 1),
             Usage.Pair("Daily practice reminder", 0), Usage.Pair("Grown-ups' screens in Polish", 0)]
        )
    }

    func testOfferedOnceAWeekOnlyWhenSharing() {
        XCTAssertNil(Usage.due(today: "2026-12-08", shareOn: false) { _ in nil })
        XCTAssertEqual(Usage.due(today: "2026-12-08", shareOn: true) { _ in nil }, "2026-11-30")
        XCTAssertEqual(Usage.due(today: "2026-12-06", shareOn: true) { _ in nil }, "2026-11-23", "on a Sunday, last week is the one before")
        XCTAssertEqual(Usage.due(today: "2026-12-07", shareOn: true) { _ in nil }, "2026-11-30")
        XCTAssertEqual(Usage.due(today: "2026-12-13", shareOn: true) { _ in nil }, "2026-11-30")
        XCTAssertNil(Usage.due(today: "2026-12-08", shareOn: true) { $0 == "usage_offered:2026-11-30" ? "sent" : nil })
    }

    func testTheTextSentIsExactlyThis() {
        let w = Usage.Week(fromDay: "2026-11-30", toDay: "2026-12-06", sessions: 4, days: 3, minutes: 73, awayLogs: 1,
                           games: [Usage.Pair("ladder", 2), Usage.Pair("balloon", 1)], features: [Usage.Pair("weekly_summary", 2)],
                           switches: [Usage.Pair("Calm mode", 1), Usage.Pair("Listen first", 2), Usage.Pair("Adult PIN", 0)])
        let expected = """
            Speech Practice: anonymous usage counts
            Week: 30 Nov 2026 to 6 Dec 2026
            App: 1.0.0, Android

            Sessions: 4
            Days used: 3
            Minutes: 73
            Practice logged away from the screen: 1

            Games played (sessions):
            - Snakes and Ladders: 2
            - Balloon Pop: 1

            Features opened:
            - Weekly summary: 2

            Switched on:
            - Calm mode: 1 child
            - Listen first: 2 children
            - Adult PIN

            No names, words, scores, recordings or device details are included.
            """
        let names = ["ladder": "Snakes and Ladders", "balloon": "Balloon Pop"]
        XCTAssertEqual(Usage.text(w, appVersion: "1.0.0", platform: "Android") { names[$0] ?? $0 }, expected)
        let empty = Usage.text(Usage.week("2026-11-30", sessions: [], tzOffsetMin: 0, features: [:], switches: []), appVersion: "1.0.0", platform: "iPhone") { $0 }
        XCTAssertFalse(empty.contains("Games played") || empty.contains("Features opened") || empty.contains("Switched on"))
    }

    func testFeedbackMessage() {
        XCTAssertEqual(Usage.feedback(rating: 4, message: "  Lovely app. \n", appVersion: "1.0.0", platform: "Android"),
                       "Speech Practice feedback\nRating: 4 out of 5\nApp: 1.0.0, Android\n\nLovely app.")
        XCTAssertEqual(Usage.feedback(rating: nil, message: String(repeating: "x", count: 2000), appVersion: "1.0.0", platform: "iPad"),
                       "Speech Practice feedback\nApp: 1.0.0, iPad\n\n" + String(repeating: "x", count: Usage.maxFeedback))
    }
}
