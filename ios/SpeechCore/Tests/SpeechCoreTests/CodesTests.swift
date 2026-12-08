import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 1.1: setup codes and progress summaries. Same checks as android/core's CodesTest.kt, including the
// same fixed code, so a code made on one app reads the same on the other.

private let fullSetup = SetupCode(
    targets: [
        SetupTarget(soundId: "k", position: .initial, level: .words, mode: .sayItYourself, syllables: [1, 2], excludedSounds: ["g", "t"],
                    carrierStemId: nil, weight: 2, listenFirst: true),
        SetupTarget(soundId: "s", position: .final, level: .carrier, mode: .listenAndCopy, syllables: [], excludedSounds: [],
                    carrierStemId: "look", weight: 1, listenFirst: false),
    ],
    listening: SetupListening(sounds: ["k", "t"], places: ["initial", "final"], choices: 3),
    trialsPerGame: 25, repetitions: 2, dailyGoal: 80, scoringButtons: .two,
    note: "Practise after tea. Très bien!", therapistName: "Sam Lee", reviewDate: "2027-01-15"
)

/// Made by Kotlin's encodeSetup(fullSetup). If this changes, codes already handed out would stop reading: don't change it.
private let fullSetupCode = "SP2-4CN1-100S-J12C-TC05-3CDX-QPPA-02MW-50P7-ADGP-T82C-CNJG-FN0W-K1CD-T6JW-V541-GPCX-35E8-G78S-B15R-G58W-P3N1-SJ0R-K9CN-Q220-VF70"

private func codeTarget(_ id: String, _ sound: String, _ pos: Position, _ level: Level, active: Bool = true, started: Int64 = 0) -> Target {
    Target(id: id, profileId: "child", soundId: sound, position: pos, level: level, active: active, startedAt: started)
}

final class CodesTests: XCTestCase {
    func testSetupCodeRoundTrips() {
        let text = Codes.encodeSetup(fullSetup)
        XCTAssertTrue(text.hasPrefix("SP2-"))
        XCTAssertEqual(Codes.read(text), .setup(fullSetup))
    }

    func testFixedCodeReadsTheSameOnBothApps() {
        XCTAssertEqual(Codes.encodeSetup(fullSetup), fullSetupCode)
        XCTAssertEqual(Codes.read(fullSetupCode), .setup(fullSetup))
    }

    func testTypedCodeIsForgiving() {
        let code = Codes.encodeSetup(fullSetup)
        let messy = "Here is the code: " + code.lowercased().replacingOccurrences(of: "-", with: " ").replacingOccurrences(of: "0", with: "o")
            .replacingOccurrences(of: "1", with: "l") + " thanks, Sam"
        XCTAssertEqual(Codes.read(messy), .setup(fullSetup))
        let broken = String(code.prefix(12)) + "\n" + String(code.dropFirst(12)).replacingOccurrences(of: "-", with: "")
        XCTAssertEqual(Codes.read(broken), .setup(fullSetup))
    }

    func testMistypedCodeIsRefused() {
        var chars = Array(Codes.encodeSetup(fullSetup))
        let i = chars.count - 7
        chars[i] = chars[i] == "A" ? "B" : "A"
        XCTAssertNil(Codes.read(String(chars)))
        XCTAssertNil(Codes.read(String(Codes.encodeSetup(fullSetup).dropLast(3))))
        XCTAssertNil(Codes.read("SP2-"))
        XCTAssertNil(Codes.read("hello"))
    }

    func testOlderHomeProgrammeCodeStillReads() {
        let old = HomeProgramme(targets: [ProgrammeTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy)],
                                daysPerWeek: 4, trialsPerGame: 30, repetitions: 2, note: "Every day").encode()
        guard case .setup(let c)? = Codes.read("code: " + old) else { return XCTFail("old code not read") }
        XCTAssertEqual(c.v, 1)
        XCTAssertEqual(c.targets.map(\.soundId), ["k"])
        XCTAssertEqual(c.trialsPerGame, 30)
        XCTAssertEqual(c.daysPerWeek, 4)
        XCTAssertEqual(c.note, "Every day")
    }

    func testSoundsNotInTheTableAreSpelledOut() {
        let c = SetupCode(targets: [SetupTarget(soundId: "spl", position: .initial, level: .words, excludedSounds: ["ar"])])
        XCTAssertEqual(Codes.read(Codes.encodeSetup(c)), .setup(c))
    }

    func testLongTextIsCutAtALetterNotInTheMiddleOfOne() {
        let c = SetupCode(targets: [SetupTarget(soundId: "k", position: .initial, level: .words)], therapistName: String(repeating: "é", count: 40))
        guard case .setup(let read)? = Codes.read(Codes.encodeSetup(c)) else { return XCTFail() }
        XCTAssertEqual(read.therapistName, String(repeating: "é", count: 31))
    }

    func testANewerCodeWithExtraPartsStillReads() {
        let payload = Codes.payload(Codes.encodeSetup(fullSetup), Codes.setupPrefix)! + [0x5A, 0x11]
        let crc = Codes.crc16(payload)
        let text = "SP2-" + Codes.base32(payload + [UInt8(crc >> 8), UInt8(crc & 0xFF)])
        XCTAssertEqual(Codes.read(text), .setup(fullSetup))
    }

    func testAnEmptySetupIsNotACode() {
        XCTAssertNil(Codes.read(Codes.encodeSetup(SetupCode(targets: []))))
    }

    func testSummaryRoundTripsAndCarriesNoNamesOrWords() {
        let targets = [codeTarget("t1", "k", .initial, .words), codeTarget("t2", "s", .final, .sentence), codeTarget("t3", "f", .initial, .words)]
        let day: Int64 = 86_400_000
        let start = Dates.dayNumber("2026-12-01") * day
        func trial(_ id: String, _ session: String, _ target: String, _ at: Int64, _ r: TrialResult) -> Trial {
            Trial(id: id, sessionId: session, profileId: "p1", targetId: target, itemId: nil, customItemId: nil, itemText: "cat", soundId: "k",
                  position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: r, completedBy: .adultScore,
                  presentedAt: at, completedAt: at, tzOffsetMin: 0, gameId: "ladder")
        }
        let trials = [
            trial("a", "s1", "t1", start, .correct), trial("b", "s1", "t1", start + 1, .withHelp),
            trial("c", "s2", "t1", start + day, .notYet), trial("d", "s2", "t1", start + day + 1, .correct),
            trial("e", "s3", "t2", start + 2 * day, .correct),
            trial("old", "s0", "t1", start - 5 * day, .correct),
        ]
        let checks = (1...10).map {
            NewWordsCheckResult(id: "n\($0)", profileId: "p1", targetId: "t1", soundId: "k", position: .initial, word: "w\($0)",
                                result: $0 <= 7 ? .correct : .notYet, completedAt: start + 3 * day, tzOffsetMin: 0)
        }
        let s = ProgressSummary.build(targets: targets, trials: trials, checks: checks, from: "2026-12-01", to: "2026-12-07")
        XCTAssertEqual(s.rows.count, 2, "a target with no practice is left out")
        let k = s.rows[0]
        XCTAssertEqual([k.trials, k.scored, k.correct, k.withHelp, k.notYet, k.sessions, k.days], [4, 4, 2, 1, 1, 2, 2])
        XCTAssertEqual(k.check, ProgressSummary.CheckLine(day: "2026-12-04", correct: 7, scored: 10))

        let text = Codes.encodeSummary(s)
        XCTAssertTrue(text.hasPrefix("SPR-"))
        XCTAssertEqual(Codes.read(text), .summary(s))

        let lines = s.lines(pack)
        XCTAssertEqual(lines[0], "Practice from 2026-12-01 to 2026-12-07")
        XCTAssertTrue(lines.contains("Correct: 50%"))
        XCTAssertTrue(lines.contains("With help: 25%"))
        XCTAssertTrue(lines.contains("New words check (2026-12-04): 7 of 10 correct"))
    }

    func testSetupSummaryReadsInPlainEnglish() {
        let lines = SetupText.lines(pack, fullSetup)
        XCTAssertEqual(lines.count, 4)
        XCTAssertEqual(lines[0], "/k/ at the start of words, single words, 1–2 syllables, say it yourself, leaving out words with /ɡ/, /t/, extra practice, listen first")
        XCTAssertTrue(lines[1].hasPrefix("/s/ at the end of words, "))
        XCTAssertTrue(lines[1].contains("the same phrase every time"))
        XCTAssertTrue(lines[2].hasPrefix("Listening: /k/, /t/"))
        XCTAssertEqual(lines[3], "25 words per game, say each word 2 times, daily goal of 80 words, Correct / Not yet buttons")
        XCTAssertTrue(SetupText.target(pack, SetupTarget(soundId: "?27", position: .initial, level: .words)).contains("Update the app"))
    }

    func testLengthsReadNaturally() {
        XCTAssertEqual(SetupText.lengths([]), "word lengths to suit the child's age")
        XCTAssertEqual(SetupText.lengths([1]), "1 syllable")
        XCTAssertEqual(SetupText.lengths([1, 2]), "1–2 syllables")
        XCTAssertEqual(SetupText.lengths([2, 3, 4]), "2 or more syllables")
        XCTAssertEqual(SetupText.lengths([1, 3]), "1, 3 syllables")
        XCTAssertEqual(SetupText.lengths([4]), "4 or more syllables")
    }

    // MARK: applying a code

    private func shape(_ t: Target) -> String {
        "\(t.soundId) \(t.position) \(t.level) \(t.promptMode) \(t.syllables.sorted()) \(t.excludedSounds.sorted()) \(t.carrierStemId ?? "-") \(t.weight) \(t.listenFirst)"
    }

    func testACodeMadeOnOneDeviceGivesIdenticalSettingsOnAnother() {
        var k = codeTarget("d1", "k", .initial, .words)
        k.promptMode = .sayItYourself; k.syllables = [1, 2]; k.excludedSounds = ["r"]; k.weight = 2
        var s = codeTarget("d2", "s", .final, .carrier)
        s.carrierStemId = "look"; s.listenFirst = true
        let draft = [k, s, codeTarget("off", "f", .initial, .words, active: false)]
        var settings = ProfileSettings()
        settings.trialsPerGame = 30; settings.repetitions = 3; settings.dailyGoal = 100; settings.scoringButtons = .two
        let code = Codes.setupFrom(draft, settings: settings, listening: ListeningPlan(sounds: ["k", "t"], places: ["initial"], choices: 3, save: true),
                                   note: " Five minutes a day ", therapistName: "Sam", reviewDate: "2027-02-01")
        let text = Codes.encodeSetup(code)

        func applyOn(_ existing: [Target]) -> SetupApply.Plan {
            guard case .setup(let read)? = Codes.read(text) else { XCTFail(); fatalError() }
            var n = 0
            return SetupApply.plan(pack, code: read, profileId: "child", existing: existing, settings: ProfileSettings(),
                                   listening: ListeningPlan(save: false), now: 1000) { n += 1; return "new\(n)" }
        }
        let b = applyOn([])
        let c = applyOn([codeTarget("old", "g", .final, .sentence)])
        XCTAssertEqual(b.active.map(shape), c.active.map(shape))
        XCTAssertEqual(b.active.map(shape), draft.filter(\.active).map(shape))
        XCTAssertEqual([b.settings.trialsPerGame, b.settings.repetitions, b.settings.dailyGoal], [30, 3, 100])
        XCTAssertEqual(b.settings.scoringButtons, .two)
        XCTAssertEqual(b.listening, ListeningPlan(sounds: ["k", "t"], places: ["initial"], choices: 3, save: false))
        XCTAssertEqual(code.note, "Five minutes a day")
    }

    func testApplyingACodeNeverDeletesAndKeepsHistoryOfMatchingSounds() {
        var keep = codeTarget("keep", "k", .initial, .words, started: 5)
        keep.hiddenItemIds = ["cat"]
        let existing = [keep, codeTarget("other", "s", .initial, .words, started: 6),
                        codeTarget("ended", "f", .final, .words, active: false, started: 1), codeTarget("level", "t", .initial, .words, started: 7)]
        let code = SetupCode(targets: [
            SetupTarget(soundId: "k", position: .initial, level: .words, syllables: [1]),
            SetupTarget(soundId: "t", position: .initial, level: .sentence),
            SetupTarget(soundId: "?29", position: .initial, level: .words),
        ])
        let plan = SetupApply.plan(pack, code: code, profileId: "child", existing: existing, settings: ProfileSettings(),
                                   listening: ListeningPlan(), now: 99) { "fresh" }
        let byId = Dictionary(uniqueKeysWithValues: plan.save.map { ($0.id, $0) })
        XCTAssertEqual(Set(byId.keys), ["keep", "other", "level", "fresh"])
        XCTAssertTrue(byId["keep"]!.active, "the same sound, position and level carries on")
        XCTAssertEqual(byId["keep"]!.hiddenItemIds, ["cat"], "its hidden words are kept")
        XCTAssertEqual(byId["keep"]!.syllables, [1])
        XCTAssertFalse(byId["other"]!.active)
        XCTAssertEqual(byId["other"]!.endedAt, 99)
        XCTAssertFalse(byId["level"]!.active, "a new level starts a new target; the old one keeps its history")
        XCTAssertEqual(byId["fresh"]!.level, .sentence)
        XCTAssertEqual(byId["fresh"]!.startedAt, 99)
        XCTAssertEqual(plan.skipped.map(\.soundId), ["?29"])
        XCTAssertNil(plan.listening, "no listening in the code leaves the child's listening choices alone")
    }

    func testOlderCodesLeaveTheDailyGoalAndButtonsAlone() {
        let old = HomeProgramme(targets: [ProgrammeTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy)], trialsPerGame: 25).encode()
        guard case .setup(let code)? = Codes.read(old) else { return XCTFail() }
        var mine = ProfileSettings()
        mine.dailyGoal = 150; mine.scoringButtons = .two
        let plan = SetupApply.plan(pack, code: code, profileId: "child", existing: [], settings: mine, listening: ListeningPlan(), now: 0) { "n" }
        XCTAssertEqual(plan.settings.dailyGoal, 150)
        XCTAssertEqual(plan.settings.scoringButtons, .two)
        XCTAssertEqual(plan.settings.trialsPerGame, 25)
    }

    // MARK: printing

    func testDatesReadNaturally() {
        XCTAssertEqual(SetupText.date("2026-12-07"), "7 Dec 2026")
        XCTAssertEqual(SetupText.date("2027-01-15"), "15 Jan 2027")
    }

    func testQrPictureHasAQuietMargin() {
        let svg = Qr.svg([[true, false], [false, true]], sizeMm: 40)
        XCTAssertTrue(svg.contains("viewBox=\"0 0 10 10\""))
        XCTAssertTrue(svg.contains("M4 4h1v1h-1z") && svg.contains("M5 5h1v1h-1z"))
        XCTAssertFalse(svg.contains("M5 4"))
    }

    func testHomeworkCardShowsEverythingButNoName() {
        let html = SetupText.homeworkCard(appName: "Speech Practice", pack: pack, code: fullSetup, codeText: fullSetupCode, qrSvg: "<svg></svg>",
                                          examples: [[SetupText.CardWord(text: "cat", imageSrc: "data:image/webp;base64,AAAA", emoji: "🐱"),
                                                      SetupText.CardWord(text: "cup", imageSrc: nil, emoji: "☕")]])
        XCTAssertTrue(html.contains(fullSetupCode))
        XCTAssertTrue(html.contains("<svg></svg>"))
        XCTAssertTrue(html.contains("/k/ at the start of words"))
        XCTAssertTrue(html.contains("data:image/webp;base64,AAAA") && html.contains("☕"))
        XCTAssertTrue(html.contains("Practise after tea. Très bien!"))
        XCTAssertTrue(html.contains("15 Jan 2027"))
        XCTAssertTrue(html.contains("A note from Sam Lee"))
    }

    func testReportOnlyHasTheTherapistQrWhenAskedFor() {
        let plain = ReportHtml.build(appName: "App", child: "Child", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                     targets: [], trials: [], sessions: [])
        XCTAssertFalse(plain.contains("For the therapist"))
        let withQr = ReportHtml.build(appName: "App", child: "Child", from: "2026-12-01", to: "2026-12-07", created: "2026-12-07", pack: pack,
                                      targets: [], trials: [], sessions: [], options: ReportHtml.Options(therapistQrSvg: "<svg id=q></svg>", therapistCode: "SPR-ABCD"))
        XCTAssertTrue(withQr.contains("For the therapist") && withQr.contains("<svg id=q></svg>") && withQr.contains("SPR-ABCD"))
    }
}
