package com.example.speechpractice.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

// Update Brief 4, 3.6: anonymous usage counts and feedback. Kept in step with ios/SpeechCore/Tests/UsageTests.swift.

private const val MS_DAY = 86_400_000L
private fun ms(day: String, hour: Int, minute: Int = 0) = Dates.dayNumber(day) * MS_DAY + hour * 3_600_000L + minute * 60_000L

class UsageTest {
    @Test fun featuresAreCountedAsTheyOpen() {
        assertEquals("away=1", Usage.count(null, "away"))
        assertEquals("away=2;progress=1", Usage.count("progress=1;away=1", "away"))
        assertEquals("progress=1", Usage.count("progress=1", "not_a_feature"), "only listed features are counted")
        assertEquals(mapOf("away" to 2, "progress" to 1), Usage.decode("away=2;progress=1;broken"))
        assertEquals("", Usage.encode(mapOf("away" to 0)))
        assertEquals("usage_features:2026-11-30", Usage.featuresKey("2026-11-30"))
    }

    @Test fun aWeekOfCounts() {
        val sessions = listOf(
            Usage.SessionTime("ladder", ms("2026-11-30", 16), ms("2026-11-30", 16, 9)),
            Usage.SessionTime("ladder", ms("2026-12-02", 16), ms("2026-12-02", 16, 4)),
            Usage.SessionTime("balloon", ms("2026-12-02", 17), ms("2026-12-02", 19)), // left open: counts 60 minutes
            Usage.SessionTime("pairs", ms("2026-12-06", 9), null), // never ended: counts as a session, no minutes
            Usage.SessionTime("away", ms("2026-12-03", 12), ms("2026-12-03", 12)),
            Usage.SessionTime("ladder", ms("2026-11-29", 23, 30), ms("2026-11-29", 23, 40)), // Sunday before in UTC...
            Usage.SessionTime("ladder", ms("2026-12-07", 0, 30), ms("2026-12-07", 0, 40)), // ...and the Monday after
        )
        val w = Usage.week("2026-11-30", sessions, 0, mapOf("weekly_summary" to 2, "away" to 1), emptyList())
        assertEquals("2026-12-06", w.toDay)
        assertEquals(4, w.sessions)
        assertEquals(3, w.days)
        assertEquals(73, w.minutes)
        assertEquals(1, w.awayLogs)
        assertEquals(listOf("ladder" to 2, "balloon" to 1, "pairs" to 1), w.games)
        assertEquals(listOf("weekly_summary" to 2, "away" to 1), w.features, "listed in the features' order")
        // One hour ahead (UK summer time), the late Sunday session falls on Monday and the Monday one stays out.
        assertEquals(5, Usage.week("2026-11-30", sessions, 60, emptyMap(), emptyList()).sessions)
        assertEquals((Dates.dayNumber("2026-11-29") * MS_DAY) to (Dates.dayNumber("2026-12-08") * MS_DAY), Usage.window("2026-11-30"))
    }

    @Test fun settingsSwitchedOn() {
        val calm = ProfileSettings(calmMode = true, recordPlayback = true)
        val profiles = listOf(
            Profile("a", "Alfie", "fox", settings = calm, createdAt = 0, updatedAt = 0, theme = "space"),
            Profile("b", "Bea", "owl", settings = ProfileSettings(calmMode = true), createdAt = 0, updatedAt = 0),
            Profile("c", "Cal", "owl", settings = calm, createdAt = 0, updatedAt = 0, archivedAt = 5),
        )
        val targets = listOf(Target("t1", "a", "k", Position.INITIAL, Level.WORDS, startedAt = 0, listenFirst = true), Target("t2", "c", "k", Position.INITIAL, Level.WORDS, startedAt = 0, listenFirst = true))
        assertEquals(
            listOf("Calm mode" to 2, "Record and listen back" to 1, "Favourite theme" to 1, "Listen first" to 1, "Daily practice reminder" to 0, "Grown-ups' screens in Polish" to 0),
            Usage.switches(profiles, targets, reminder = true, seasonalOff = false, pin = false, coachingAutomatic = false, language = "Polish"),
        )
    }

    @Test fun offeredOnceAWeekOnlyWhenSharing() {
        assertNull(Usage.due("2026-12-08", shareOn = false) { null })
        assertEquals("2026-11-30", Usage.due("2026-12-08", shareOn = true) { null })
        assertEquals("2026-11-23", Usage.due("2026-12-06", shareOn = true) { null }, "on a Sunday, last week is the one before")
        assertEquals("2026-11-30", Usage.due("2026-12-07", shareOn = true) { null })
        assertEquals("2026-11-30", Usage.due("2026-12-13", shareOn = true) { null })
        assertNull(Usage.due("2026-12-08", shareOn = true) { if (it == "usage_offered:2026-11-30") "sent" else null })
    }

    @Test fun theTextSentIsExactlyThis() {
        val w = Usage.Week(
            "2026-11-30", "2026-12-06", 4, 3, 73, 1, listOf("ladder" to 2, "balloon" to 1), listOf("weekly_summary" to 2),
            listOf("Calm mode" to 1, "Listen first" to 2, "Adult PIN" to 0),
        )
        val expected = """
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
        """.trimIndent()
        assertEquals(expected, Usage.text(w, "1.0.0", "Android") { mapOf("ladder" to "Snakes and Ladders", "balloon" to "Balloon Pop")[it] ?: it })
        val empty = Usage.text(Usage.week("2026-11-30", emptyList(), 0, emptyMap(), emptyList()), "1.0.0", "iPhone") { it }
        assertFalse("Games played" in empty || "Features opened" in empty || "Switched on" in empty)
    }

    @Test fun feedbackMessage() {
        assertEquals("Speech Practice feedback\nRating: 4 out of 5\nApp: 1.0.0, Android\n\nLovely app.", Usage.feedback(4, "  Lovely app. \n", "1.0.0", "Android"))
        assertEquals("Speech Practice feedback\nApp: 1.0.0, iPad\n\n" + "x".repeat(Usage.MAX_FEEDBACK), Usage.feedback(null, "x".repeat(2000), "1.0.0", "iPad"))
    }
}
