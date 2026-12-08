import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 2.11: the grown-up's practice reminder. Kept in step with android/core/src/test/.../RemindersTest.kt.
final class RemindersTests: XCTestCase {
    private func child(_ id: String, _ name: String, archived: Bool = false) -> Profile {
        Profile(id: id, nickname: name, avatarId: "fox", createdAt: 0, updatedAt: 0, archivedAt: archived ? 1 : nil)
    }

    func testOffByDefaultAndOldHourStillReads() {
        let fresh = AdultSettings.fromMap { _ in nil }
        XCTAssertNil(fresh.reminderMinutes)
        XCTAssertEqual("Off", Reminders.summary(fresh))
        // A reminder set before this update (an hour only) carries on, every day.
        let old = AdultSettings.fromMap { $0 == AdultSettings.legacyReminderHourKey ? "16" : nil }
        XCTAssertEqual(16 * 60, old.reminderMinutes)
        XCTAssertEqual("Every day at 4:00 pm", Reminders.summary(old))
        // A new time wins over the old hour.
        let both = AdultSettings.fromMap { [AdultSettings.legacyReminderHourKey: "8", AdultSettings.reminderTimeKey: "16:30"][$0] }
        XCTAssertEqual(16 * 60 + 30, both.reminderMinutes)
    }

    func testTimeAndDaysRoundTrip() {
        let s = AdultSettings(reminderMinutes: 16 * 60 + 30, reminderDays: Reminders.weekdays)
        let map = s.toMap()
        let back = AdultSettings.fromMap { map[$0] ?? nil }
        XCTAssertEqual(s.reminderMinutes, back.reminderMinutes)
        XCTAssertEqual(Reminders.weekdays, back.reminderDays)
        XCTAssertEqual("Weekdays at 4:30 pm", Reminders.summary(back))
    }

    func testLabels() {
        XCTAssertEqual("4:30 pm", Reminders.timeLabel(16 * 60 + 30))
        XCTAssertEqual("12:00 pm", Reminders.timeLabel(12 * 60))
        XCTAssertEqual("12:15 am", Reminders.timeLabel(15))
        XCTAssertEqual("8:05 am", Reminders.timeLabel(8 * 60 + 5))
        XCTAssertEqual("every day", Reminders.daysLabel(AdultSettings.allDays))
        XCTAssertEqual("weekends", Reminders.daysLabel([5, 6]))
        XCTAssertEqual("Tuesdays", Reminders.daysLabel([1]))
        XCTAssertEqual("Mon, Wed and Fri", Reminders.daysLabel([4, 0, 2]))
    }

    func testFriendlyWordingWithFirstNamesOnly() {
        XCTAssertEqual("Time for a quick 3-minute practice with Alfie?", Reminders.message(["Alfie Smith"]))
        XCTAssertEqual("Time for a quick 3-minute practice with Alfie and Mia?", Reminders.message(["Alfie", "Mia"]))
        XCTAssertEqual("Time for a quick 3-minute practice?", Reminders.message([]))
        for m in [Reminders.message(["Alfie"]), Reminders.message([])] {
            for w in ["missed", "forgot", "streak", "again", "should", "!"] { XCTAssertFalse(m.lowercased().contains(w), "\"\(w)\" in \(m)") }
        }
    }

    func testWhoIsNamed() {
        let a = child("a", "Alfie"), b = child("b", "Mia"), c = child("c", "Sam"), old = child("o", "Ben", archived: true)
        XCTAssertEqual(["a"], Reminders.named([a, old], lockedProfileId: nil).map(\.id))
        XCTAssertEqual(["a", "b"], Reminders.named([a, b], lockedProfileId: nil).map(\.id))
        XCTAssertTrue(Reminders.named([a, b, c], lockedProfileId: nil).isEmpty)
        // A device kept for one child names that child, however many others there are.
        XCTAssertEqual(["c"], Reminders.named([a, b, c], lockedProfileId: "c").map(\.id))
        XCTAssertTrue(Reminders.named([], lockedProfileId: nil).isEmpty)
    }

    func testSkippedOnceTheNamedChildrenHavePractised() {
        XCTAssertTrue(Reminders.alreadyPractised(["a"], ["a"]))
        XCTAssertFalse(Reminders.alreadyPractised(["a", "b"], ["a"]))
        XCTAssertTrue(Reminders.alreadyPractised(["a", "b"], ["a", "b"]))
        XCTAssertTrue(Reminders.alreadyPractised([], ["x"]))
        XCTAssertFalse(Reminders.alreadyPractised([], []))
    }

    func testOnlyOnTheChosenDays() {
        // 7 December 2026 is a Monday.
        XCTAssertEqual(0, Reminders.weekday("2026-12-07"))
        XCTAssertEqual(6, Reminders.weekday("2026-12-13"))
        let weekdays = AdultSettings(reminderMinutes: 16 * 60 + 30, reminderDays: Reminders.weekdays)
        XCTAssertTrue(Reminders.onDay(weekdays, "2026-12-11"))
        XCTAssertFalse(Reminders.onDay(weekdays, "2026-12-12"))
        XCTAssertFalse(Reminders.onDay(AdultSettings(), "2026-12-11"))
    }

    func testUpcomingDays() {
        let s = AdultSettings(reminderMinutes: 16 * 60 + 30, reminderDays: Reminders.weekdays)
        // Friday morning: today, then Monday onwards.
        XCTAssertEqual(["2026-12-11", "2026-12-14", "2026-12-15"], Reminders.upcoming(s, today: "2026-12-11", nowMinutes: 9 * 60, skipToday: false, count: 3))
        // Friday evening, or after practice on Friday: Monday first.
        XCTAssertEqual(["2026-12-14"], Reminders.upcoming(s, today: "2026-12-11", nowMinutes: 17 * 60, skipToday: false, count: 1))
        XCTAssertEqual(["2026-12-14"], Reminders.upcoming(s, today: "2026-12-11", nowMinutes: 9 * 60, skipToday: true, count: 1))
        XCTAssertTrue(Reminders.upcoming(AdultSettings(), today: "2026-12-11", nowMinutes: 0, skipToday: false, count: 5).isEmpty)
        XCTAssertEqual(20, Reminders.upcoming(s, today: "2026-12-11", nowMinutes: 0, skipToday: false, count: 20).count)
    }
}
