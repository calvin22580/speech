import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, step 1: the new records. Same checks as android/core's RecordsTest.kt.

/// A version 2 setup code as JSON, shared word for word with the Kotlin tests, so both apps must read it the same way.
let sharedSetupJson =
    #"{"v":2,"t":[{"s":"k","p":"initial","l":"words","m":"listen_and_copy","y":[1,2],"x":["g"],"f":true},"# +
    #"{"s":"s","p":"final","l":"carrier","m":"say_it_yourself","c":"see","w":2}],"# +
    #""ls":{"s":["k","t"],"p":["initial","final"],"n":2},"tp":15,"r":3,"g":80,"b":"two","# +
    #""n":"Practise 5 minutes after school","th":"Sam","rv":"2027-01-15","future":{"x":1}}"#

final class RecordsTests: XCTestCase {
    func testNewFieldsDefaultToHowThingsWereBefore() {
        let t = Target(id: "a", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0)
        XCTAssertEqual(t.status, .active)
        XCTAssertNil(t.achievedAt)
        XCTAssertFalse(t.listenFirst)
        let p = Profile(id: "p1", nickname: "Alfie", avatarId: "fox", createdAt: 0, updatedAt: 0)
        XCTAssertNil(p.theme)
        XCTAssertEqual(p.growthLevel, 0)
        XCTAssertFalse(p.settings.childSelfCheck)
        XCTAssertFalse(p.settings.calmMode)
        // Settings stored before this update (no childSelfCheck key) still load.
        let old = try! JSONDecoder().decode(ProfileSettings.self, from: Data(#"{"trialsPerGame":25,"recordPlayback":true}"#.utf8))
        XCTAssertEqual(old.trialsPerGame, 25)
        XCTAssertTrue(old.recordPlayback)
        XCTAssertFalse(old.childSelfCheck)
    }

    func testStoredCodesReadBackAndUnknownCodesFallBackSafely() {
        for s in TrialSource.allCases { XCTAssertEqual(TrialSource.parse(s.rawValue), s) }
        for s in SelfCheck.allCases { XCTAssertEqual(SelfCheck.parse(s.rawValue), s) }
        for s in TargetStatus.allCases { XCTAssertEqual(TargetStatus.parse(s.rawValue), s) }
        for s in HistoryOrigin.allCases { XCTAssertEqual(HistoryOrigin.parse(s.rawValue), s) }
        XCTAssertEqual(TrialSource.parse(nil), .game)
        XCTAssertEqual(TrialSource.parse("something_new"), .game)
        XCTAssertEqual(SelfCheck.parse(nil), SelfCheck.none)
        XCTAssertEqual(TargetStatus.parse(""), .active)
        XCTAssertEqual(HistoryOrigin.parse(nil), .manual)
        XCTAssertEqual(TrialSource.allCases.map(\.rawValue), ["game", "away_from_screen", "new_words_check"])
        XCTAssertEqual(SelfCheck.allCases.map(\.rawValue), ["none", "thumbs_up", "try_again"])
    }

    func testAdultSettingsDefaultsWhenNothingIsStored() {
        let a = AdultSettings.fromMap { _ in nil }
        XCTAssertEqual(a, AdultSettings())
        XCTAssertNil(a.reminderMinutes)
        XCTAssertEqual(a.weeklySummaryDay, 6) // Sunday
        XCTAssertTrue(a.seasonalDecorations)
        XCTAssertFalse(a.usageSharing) // off by default
        XCTAssertEqual(a.adultLanguage, "en")
        XCTAssertEqual(a.nextStep, NextStepRule(threshold: 80, sessions: 3, minTrials: 20))
    }

    func testAdultSettingsRoundTripThroughTheSettingsTable() {
        let a = AdultSettings(reminderMinutes: 16 * 60 + 30, reminderDays: [0, 1, 2, 3, 4], weeklySummaryDay: 4, seasonalDecorations: false,
                              usageSharing: true, adultLanguage: "pl", nextStep: NextStepRule(threshold: 85, sessions: 4, minTrials: 25))
        let stored = a.toMap()
        XCTAssertEqual(stored[AdultSettings.reminderTimeKey] ?? nil, "16:30")
        XCTAssertEqual(stored[AdultSettings.reminderDaysKey] ?? nil, "0,1,2,3,4")
        XCTAssertEqual(stored[AdultSettings.nextStepKey] ?? nil, "85/4/25")
        XCTAssertEqual(AdultSettings.fromMap { stored[$0] ?? nil }, a)
        XCTAssertEqual(AdultSettings(reminderMinutes: 7 * 60 + 5).toMap()[AdultSettings.reminderTimeKey] ?? nil, "07:05")
    }

    func testTheOlderReminderHourIsReadAsTheReminderTime() {
        let old = [AdultSettings.legacyReminderHourKey: "16"]
        XCTAssertEqual(AdultSettings.fromMap { old[$0] }.reminderMinutes, 16 * 60)
        let both = [AdultSettings.legacyReminderHourKey: "16", AdultSettings.reminderTimeKey: "08:15"]
        XCTAssertEqual(AdultSettings.fromMap { both[$0] }.reminderMinutes, 8 * 60 + 15)
    }

    func testBadStoredValuesFallBackToDefaults() {
        let bad = [AdultSettings.reminderTimeKey: "25:99", AdultSettings.reminderDaysKey: "9,x", AdultSettings.summaryDayKey: "8",
                   AdultSettings.nextStepKey: "abc", AdultSettings.languageKey: " "]
        XCTAssertEqual(AdultSettings.fromMap { bad[$0] }, AdultSettings())
        XCTAssertEqual(NextStepRule.decode("150/40/500"), NextStepRule(threshold: 100, sessions: 10, minTrials: 100))
    }

    func testSetupCodeRoundTripsEverySetting() {
        let code = SetupCode(
            targets: [
                SetupTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy, syllables: [1, 2], excludedSounds: ["g"], listenFirst: true),
                SetupTarget(soundId: "s", position: .final, level: .carrier, mode: .sayItYourself, carrierStemId: "see", weight: 2),
            ],
            listening: SetupListening(sounds: ["k", "t"], places: ["initial", "final"], choices: 2),
            trialsPerGame: 15, repetitions: 3, dailyGoal: 80, scoringButtons: .two,
            note: "Practise 5 minutes after school", therapistName: "Sam", reviewDate: "2027-01-15")
        XCTAssertEqual(SetupCode.fromJson(code.toJson()), code)
        XCTAssertTrue(code.toJson().contains(#""v":2"#))
    }

    func testTheSharedSetupCodeReadsTheSameOnBothApps() throws {
        let c = try XCTUnwrap(SetupCode.fromJson(sharedSetupJson))
        XCTAssertEqual(c.v, 2)
        XCTAssertEqual(c.targets.count, 2)
        XCTAssertEqual(c.targets[0], SetupTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy, syllables: [1, 2],
                                                 excludedSounds: ["g"], carrierStemId: nil, weight: 1, listenFirst: true))
        XCTAssertEqual(c.targets[1], SetupTarget(soundId: "s", position: .final, level: .carrier, mode: .sayItYourself, syllables: [],
                                                 excludedSounds: [], carrierStemId: "see", weight: 2, listenFirst: false))
        XCTAssertEqual(c.listening, SetupListening(sounds: ["k", "t"], places: ["initial", "final"], choices: 2))
        XCTAssertEqual(c.trialsPerGame, 15); XCTAssertEqual(c.repetitions, 3); XCTAssertEqual(c.dailyGoal, 80); XCTAssertEqual(c.scoringButtons, .two)
        XCTAssertNil(c.daysPerWeek)
        XCTAssertEqual(c.note, "Practise 5 minutes after school"); XCTAssertEqual(c.therapistName, "Sam"); XCTAssertEqual(c.reviewDate, "2027-01-15")
    }

    func testSetupCodeIgnoresWhatItDoesNotKnowAndRefusesWhatIsNotACode() throws {
        XCTAssertNil(SetupCode.fromJson("hello"))
        XCTAssertNil(SetupCode.fromJson(#"{"t":[]}"#)) // no version
        XCTAssertNil(SetupCode.fromJson(#"{"v":2,"t":[]}"#)) // nothing to practise
        // A later version with extra fields still gives what this app understands.
        let later = try XCTUnwrap(SetupCode.fromJson(#"{"v":7,"t":[{"s":"k","p":"initial","l":"words","new":"x"}],"tp":999,"extra":[1,2]}"#))
        XCTAssertEqual(later.v, 7)
        XCTAssertEqual(later.trialsPerGame, 50) // clamped to what the app allows
        XCTAssertEqual(later.targets.first?.mode, .listenAndCopy)
        // Note and name are cut to their limits; a review date that is not a date is dropped.
        let json = #"{"v":2,"t":[{"s":"k","p":"initial","l":"words"}],"n":""# + String(repeating: "a", count: 400) + #"","th":""# +
            String(repeating: "b", count: 50) + #"","rv":"soon"}"#
        let long = try XCTUnwrap(SetupCode.fromJson(json))
        XCTAssertEqual(long.note.count, SetupCode.maxNote)
        XCTAssertEqual(long.therapistName.count, SetupCode.maxName)
        XCTAssertNil(long.reviewDate)
    }

    func testAnOlderHomeProgrammeCodeStillReadsAsASetupCode() throws {
        // Made by the app before this update (version 1).
        let v1 = try XCTUnwrap(HomeProgramme.decode("SP1-djEKZGF5cz01CndvcmRzPTIwCnJlcHM9MQp0PWsvaW5pdGlhbC93b3Jkcy9saXN0ZW5fYW5kX2NvcHk."))
        let c = SetupCode.fromHomeProgramme(v1)
        XCTAssertEqual(c.v, 1)
        XCTAssertEqual(c.targets, [SetupTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy)])
        XCTAssertEqual(c.daysPerWeek, 5)
        XCTAssertEqual(c.trialsPerGame, 20)
    }

    func testRecordsKnowTheirLocalDay() {
        // 23:30 UTC on 6 Dec 2026 is 00:30 on 7 Dec one hour ahead (offset +60).
        let at: Int64 = 1_796_599_800_000
        XCTAssertEqual(NewWordsCheckResult(id: "c", profileId: "p1", targetId: "a", soundId: "k", position: .initial, word: "kite", result: .correct,
                                           completedAt: at, tzOffsetMin: 0).localDay, "2026-12-06")
        XCTAssertEqual(TargetHistoryEntry(id: "h", profileId: "p1", targetId: nil, description: "x", origin: .setupCode, at: at, tzOffsetMin: 60).localDay,
                       "2026-12-07")
    }
}
