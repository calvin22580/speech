import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 3.4: grown-ups' screens in other languages. Same checks as android/core's AdultTextTest.kt.

final class AdultTextTests: XCTestCase {
    private let test = AdultText.Language(code: "xx", name: "Testish", english: "Test", rtl: true,
                                          strings: ["Settings": "Réglages", "Ideas for {name}": "Idées : {name}", "Blank": "  "])

    override func tearDown() {
        AdultText.use(nil)
        super.tearDown()
    }

    private func language(_ code: String) -> AdultText.Language { pack.adultLanguages.first { $0.code == code }! }

    func testEnglishIsTheFallback() {
        XCTAssertEqual(AdultText.t("Settings"), "Settings")
        XCTAssertEqual(AdultText.f("Ideas for {name}", [("name", "Alfie")]), "Ideas for Alfie")
        AdultText.use(test)
        XCTAssertEqual(AdultText.t("Settings"), "Réglages")
        XCTAssertEqual(AdultText.f("Ideas for {name}", [("name", "Alfie")]), "Idées : Alfie")
        XCTAssertEqual(AdultText.t("Not translated"), "Not translated")
        XCTAssertEqual(AdultText.t("Blank"), "Blank", "a blank cell shows the English")
        XCTAssertTrue(AdultText.rtl)
        AdultText.use(nil)
        XCTAssertEqual(AdultText.t("Settings"), "Settings")
        XCTAssertFalse(AdultText.rtl)
    }

    func testDraftsAreHiddenUntilSwitchedOn() {
        let checked = AdultText.Language(code: "yy", name: "Testish", english: "Test", rtl: true, reviewed: true, strings: test.strings)
        XCTAssertEqual(AdultText.offered([test, checked], drafts: false).map(\.code), ["en", "yy"])
        XCTAssertEqual(AdultText.offered([test, checked], drafts: true).map(\.code), ["en", "xx", "yy"])
        // A draft picked earlier falls back to English once drafts are switched off.
        XCTAssertEqual(AdultText.pick([test], code: "xx", drafts: false).code, "en")
        XCTAssertEqual(AdultText.pick([test], code: "xx", drafts: true).code, "xx")
        XCTAssertEqual(AdultText.pick([test], code: nil, drafts: true).code, "en")
        XCTAssertEqual(AdultText.label(test), "Testish (Test, needs native speaker review)")
        XCTAssertEqual(AdultText.label(checked), "Testish (Test)")
        XCTAssertEqual(AdultText.label(AdultText.english), "English")
        XCTAssertEqual(AdultText.coverage(test, ["Settings", "Blank"]), 50)
    }

    func testTheSixLanguagesShipAsDrafts() throws {
        let all = pack.adultLanguages
        XCTAssertEqual(all.map(\.code), ["pl", "ur", "pa", "ro", "ar", "bn"])
        XCTAssertEqual(Set(all.filter(\.rtl).map(\.code)), ["ur", "ar"])
        XCTAssertTrue(all.allSatisfy { !$0.reviewed }, "machine translations stay drafts until a native speaker checks them")
        XCTAssertEqual(AdultText.offered(all, drafts: false).map(\.code), ["en"])
        let placeholder = try NSRegularExpression(pattern: "\\{[A-Za-z_][A-Za-z0-9_]*\\}")
        func found(_ s: String) -> [String] {
            placeholder.matches(in: s, range: NSRange(s.startIndex..., in: s)).map { String(s[Range($0.range, in: s)!]) }.sorted()
        }
        for l in all { for (en, tr) in l.strings { XCTAssertEqual(found(en), found(tr), "\(l.code): \(en)") } }
    }

    func testWeeklySummaryFollowsTheLanguageButChildrensWordsStayEnglish() {
        let s = WeeklySummary.Summary(child: "Alfie", fromDay: "2026-11-30", toDay: "2026-12-06", words: 12, days: 1, targets: [], check: nil,
                                      rewards: WeeklySummary.Rewards(stars: 0, vehicles: [], stickers: 0, items: []),
                                      idea: "Bath time: try saying “Splash! There's a duck!”")
        let english = WeeklySummary.lines(s).map(\.text)
        XCTAssertEqual(english[0], "Alfie's week")
        XCTAssertEqual(english[2], "12 words practised")
        XCTAssertEqual(english[3], "1 day of practice")
        AdultText.use(language("pl"))
        let polish = WeeklySummary.lines(s).map(\.text)
        XCTAssertEqual(polish[0], "Tydzień: Alfie")
        XCTAssertEqual(polish[2], "Ćwiczone słowa: 12")
        XCTAssertTrue(polish.contains(s.idea!), "the idea is built beforehand and shown as built")
        XCTAssertTrue(WeeklySummary.html(appName: "App", WeeklySummary.lines(s)).hasPrefix("<!doctype html><html><head>"), "Polish is left to right")
        AdultText.use(language("ar"))
        XCTAssertTrue(WeeklySummary.html(appName: "App", WeeklySummary.lines(s)).hasPrefix("<!doctype html><html dir=\"rtl\"><head>"))
        AdultText.use(nil)
        XCTAssertEqual(WeeklySummary.lines(s).map(\.text), english, "English is unchanged")
    }

    func testReminderAndWordHuntFollowTheLanguage() throws {
        XCTAssertEqual(Reminders.message(["Alfie", "Bea"]), "Time for a quick 3-minute practice with Alfie and Bea?")
        AdultText.use(language("pl"))
        XCTAssertEqual(Reminders.message(["Alfie", "Bea"]), "Czas na szybkie, 3-minutowe ćwiczenie: Alfie i Bea?")
        let kitchen = try XCTUnwrap(pack.away?.rooms.first { $0.id == "kitchen" })
        let words = pack.items.filter { ["cup", "cake", "cooker"].contains($0.text) }
        let hunt = AwayFromScreen.WordHunt(target: Target(id: "t", profileId: "p1", soundId: "k", position: .initial, level: .words, startedAt: 0),
                                           room: kitchen, ideas: words)
        let text = AwayFromScreen.huntText(pack, hunt)
        XCTAssertTrue(text.hasPrefix("Miejsce: kuchnia. Znajdź tyle rzeczy, które zaczynają się na "), text)
        AdultText.use(nil)
        XCTAssertTrue(AwayFromScreen.huntText(pack, hunt).hasPrefix("Find \(hunt.count) things in the kitchen that start with "))
    }
}
