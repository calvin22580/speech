package com.example.speechpractice.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.11: the grown-up's practice reminder. Kept in step with ios/SpeechCore/Tests/RemindersTests.swift.
class RemindersTest {
    private fun child(id: String, name: String, archived: Boolean = false) =
        Profile(id, name, "fox", createdAt = 0, updatedAt = 0, archivedAt = if (archived) 1L else null)

    @Test fun offByDefaultAndOldHourStillReads() {
        val fresh = AdultSettings.fromMap { null }
        assertNull(fresh.reminderMinutes)
        assertEquals("Off", Reminders.summary(fresh))
        // A reminder set before this update (an hour only) carries on, every day.
        val old = AdultSettings.fromMap { if (it == AdultSettings.LEGACY_REMINDER_HOUR) "16" else null }
        assertEquals(16 * 60, old.reminderMinutes)
        assertEquals("Every day at 4:00 pm", Reminders.summary(old))
        // A new time wins over the old hour.
        val both = AdultSettings.fromMap { mapOf(AdultSettings.LEGACY_REMINDER_HOUR to "8", AdultSettings.REMINDER_TIME to "16:30")[it] }
        assertEquals(16 * 60 + 30, both.reminderMinutes)
    }

    @Test fun timeAndDaysRoundTrip() {
        val s = AdultSettings(reminderMinutes = 16 * 60 + 30, reminderDays = Reminders.WEEKDAYS)
        val back = AdultSettings.fromMap { s.toMap()[it] }
        assertEquals(s.reminderMinutes, back.reminderMinutes)
        assertEquals(Reminders.WEEKDAYS, back.reminderDays)
        assertEquals("Weekdays at 4:30 pm", Reminders.summary(back))
    }

    @Test fun labels() {
        assertEquals("4:30 pm", Reminders.timeLabel(16 * 60 + 30))
        assertEquals("12:00 pm", Reminders.timeLabel(12 * 60))
        assertEquals("12:15 am", Reminders.timeLabel(15))
        assertEquals("8:05 am", Reminders.timeLabel(8 * 60 + 5))
        assertEquals("every day", Reminders.daysLabel(AdultSettings.ALL_DAYS))
        assertEquals("weekends", Reminders.daysLabel(setOf(5, 6)))
        assertEquals("Tuesdays", Reminders.daysLabel(setOf(1)))
        assertEquals("Mon, Wed and Fri", Reminders.daysLabel(setOf(4, 0, 2)))
    }

    @Test fun friendlyWordingWithFirstNamesOnly() {
        assertEquals("Time for a quick 3-minute practice with Alfie?", Reminders.message(listOf("Alfie Smith")))
        assertEquals("Time for a quick 3-minute practice with Alfie and Mia?", Reminders.message(listOf("Alfie", "Mia")))
        assertEquals("Time for a quick 3-minute practice?", Reminders.message(emptyList()))
        for (m in listOf(Reminders.message(listOf("Alfie")), Reminders.message(emptyList()))) {
            for (w in listOf("missed", "forgot", "streak", "again", "should", "!")) assertFalse(m.contains(w, ignoreCase = true), "\"$w\" in $m")
        }
    }

    @Test fun whoIsNamed() {
        val a = child("a", "Alfie"); val b = child("b", "Mia"); val c = child("c", "Sam"); val old = child("o", "Ben", archived = true)
        assertEquals(listOf("a"), Reminders.named(listOf(a, old), null).map { it.id })
        assertEquals(listOf("a", "b"), Reminders.named(listOf(a, b), null).map { it.id })
        assertTrue(Reminders.named(listOf(a, b, c), null).isEmpty())
        // A device kept for one child names that child, however many others there are.
        assertEquals(listOf("c"), Reminders.named(listOf(a, b, c), "c").map { it.id })
        assertTrue(Reminders.named(emptyList(), null).isEmpty())
    }

    @Test fun skippedOnceTheNamedChildrenHavePractised() {
        assertTrue(Reminders.alreadyPractised(listOf("a"), setOf("a")))
        assertFalse(Reminders.alreadyPractised(listOf("a", "b"), setOf("a")))
        assertTrue(Reminders.alreadyPractised(listOf("a", "b"), setOf("a", "b")))
        assertTrue(Reminders.alreadyPractised(emptyList(), setOf("x")))
        assertFalse(Reminders.alreadyPractised(emptyList(), emptySet()))
    }

    @Test fun onlyOnTheChosenDays() {
        // 7 December 2026 is a Monday.
        assertEquals(0, Reminders.weekday("2026-12-07"))
        assertEquals(6, Reminders.weekday("2026-12-13"))
        val weekdays = AdultSettings(reminderMinutes = 16 * 60 + 30, reminderDays = Reminders.WEEKDAYS)
        assertTrue(Reminders.onDay(weekdays, "2026-12-11"))
        assertFalse(Reminders.onDay(weekdays, "2026-12-12"))
        assertFalse(Reminders.onDay(AdultSettings(), "2026-12-11"))
    }

    @Test fun upcomingDays() {
        val s = AdultSettings(reminderMinutes = 16 * 60 + 30, reminderDays = Reminders.WEEKDAYS)
        // Friday morning: today, then Monday onwards.
        assertEquals(listOf("2026-12-11", "2026-12-14", "2026-12-15"), Reminders.upcoming(s, "2026-12-11", 9 * 60, false, 3))
        // Friday evening, or after practice on Friday: Monday first.
        assertEquals("2026-12-14", Reminders.upcoming(s, "2026-12-11", 17 * 60, false, 1).single())
        assertEquals("2026-12-14", Reminders.upcoming(s, "2026-12-11", 9 * 60, true, 1).single())
        assertTrue(Reminders.upcoming(AdultSettings(), "2026-12-11", 0, false, 5).isEmpty())
        assertEquals(20, Reminders.upcoming(s, "2026-12-11", 0, false, 20).size)
    }
}
