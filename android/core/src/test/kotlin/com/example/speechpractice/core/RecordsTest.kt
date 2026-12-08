package com.example.speechpractice.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, step 1: the new records. The same checks run in ios/SpeechCore's RecordsTests.swift.

/** A version 2 setup code as JSON, shared word for word with the Swift tests, so both apps must read it the same way. */
internal const val SHARED_SETUP_JSON =
    """{"v":2,"t":[{"s":"k","p":"initial","l":"words","m":"listen_and_copy","y":[1,2],"x":["g"],"f":true},""" +
        """{"s":"s","p":"final","l":"carrier","m":"say_it_yourself","c":"see","w":2}],""" +
        """"ls":{"s":["k","t"],"p":["initial","final"],"n":2},"tp":15,"r":3,"g":80,"b":"two",""" +
        """"n":"Practise 5 minutes after school","th":"Sam","rv":"2027-01-15","future":{"x":1}}"""

class RecordsTest {
    @Test fun newFieldsDefaultToHowThingsWereBefore() {
        val t = Target("a", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0)
        assertEquals(TargetStatus.ACTIVE, t.status)
        assertNull(t.achievedAt)
        assertEquals(false, t.listenFirst)
        val p = Profile("p1", "Alfie", "fox", createdAt = 0, updatedAt = 0)
        assertNull(p.theme)
        assertEquals(0, p.growthLevel)
        assertEquals(false, p.settings.childSelfCheck)
        assertEquals(false, p.settings.calmMode)
    }

    @Test fun storedCodesReadBackAndUnknownCodesFallBackSafely() {
        for (s in TrialSource.entries) assertEquals(s, TrialSource.parse(s.code))
        for (s in SelfCheck.entries) assertEquals(s, SelfCheck.parse(s.code))
        for (s in TargetStatus.entries) assertEquals(s, TargetStatus.parse(s.code))
        for (s in HistoryOrigin.entries) assertEquals(s, HistoryOrigin.parse(s.code))
        assertEquals(TrialSource.GAME, TrialSource.parse(null))
        assertEquals(TrialSource.GAME, TrialSource.parse("something_new"))
        assertEquals(SelfCheck.NONE, SelfCheck.parse(null))
        assertEquals(TargetStatus.ACTIVE, TargetStatus.parse(""))
        assertEquals(HistoryOrigin.MANUAL, HistoryOrigin.parse(null))
        assertEquals(listOf("game", "away_from_screen", "new_words_check"), TrialSource.entries.map { it.code })
        assertEquals(listOf("none", "thumbs_up", "try_again"), SelfCheck.entries.map { it.code })
    }

    @Test fun adultSettingsDefaultsWhenNothingIsStored() {
        val a = AdultSettings.fromMap { null }
        assertEquals(AdultSettings(), a)
        assertNull(a.reminderMinutes)
        assertEquals(6, a.weeklySummaryDay) // Sunday
        assertTrue(a.seasonalDecorations)
        assertEquals(false, a.usageSharing) // off by default
        assertEquals("en", a.adultLanguage)
        assertEquals(NextStepRule(80, 3, 20), a.nextStep)
    }

    @Test fun adultSettingsRoundTripThroughTheSettingsTable() {
        val a = AdultSettings(
            reminderMinutes = 16 * 60 + 30, reminderDays = setOf(0, 1, 2, 3, 4), weeklySummaryDay = 4, seasonalDecorations = false,
            usageSharing = true, adultLanguage = "pl", nextStep = NextStepRule(85, 4, 25),
        )
        val stored = a.toMap()
        assertEquals("16:30", stored[AdultSettings.REMINDER_TIME])
        assertEquals("0,1,2,3,4", stored[AdultSettings.REMINDER_DAYS])
        assertEquals("85/4/25", stored[AdultSettings.NEXT_STEP])
        assertEquals(a, AdultSettings.fromMap { stored[it] })
        assertEquals("07:05", AdultSettings(reminderMinutes = 7 * 60 + 5).toMap()[AdultSettings.REMINDER_TIME])
    }

    @Test fun theOlderReminderHourIsReadAsTheReminderTime() {
        val old = mapOf(AdultSettings.LEGACY_REMINDER_HOUR to "16")
        assertEquals(16 * 60, AdultSettings.fromMap { old[it] }.reminderMinutes)
        val both = mapOf(AdultSettings.LEGACY_REMINDER_HOUR to "16", AdultSettings.REMINDER_TIME to "08:15")
        assertEquals(8 * 60 + 15, AdultSettings.fromMap { both[it] }.reminderMinutes)
    }

    @Test fun badStoredValuesFallBackToDefaults() {
        val bad = mapOf(
            AdultSettings.REMINDER_TIME to "25:99", AdultSettings.REMINDER_DAYS to "9,x", AdultSettings.SUMMARY_DAY to "8",
            AdultSettings.NEXT_STEP to "abc", AdultSettings.LANGUAGE to " ",
        )
        assertEquals(AdultSettings(), AdultSettings.fromMap { bad[it] })
        assertEquals(NextStepRule(100, 10, 100), NextStepRule.decode("150/40/500"))
    }

    @Test fun setupCodeRoundTripsEverySetting() {
        val code = SetupCode(
            targets = listOf(
                SetupTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, setOf(1, 2), setOf("g"), listenFirst = true),
                SetupTarget("s", Position.FINAL, Level.CARRIER, PromptMode.SAY_IT_YOURSELF, carrierStemId = "see", weight = 2),
            ),
            listening = SetupListening(listOf("k", "t"), setOf("initial", "final"), 2),
            trialsPerGame = 15, repetitions = 3, dailyGoal = 80, scoringButtons = ScoringMode.TWO,
            note = "Practise 5 minutes after school", therapistName = "Sam", reviewDate = "2027-01-15",
        )
        assertEquals(code, SetupCode.fromJson(code.toJson()))
        assertTrue(code.toJson().startsWith("""{"v":2,"""))
    }

    @Test fun theSharedSetupCodeReadsTheSameOnBothApps() {
        val c = assertNotNull(SetupCode.fromJson(SHARED_SETUP_JSON))
        assertEquals(2, c.v)
        assertEquals(2, c.targets.size)
        assertEquals(SetupTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, setOf(1, 2), setOf("g"), null, 1, true), c.targets[0])
        assertEquals(SetupTarget("s", Position.FINAL, Level.CARRIER, PromptMode.SAY_IT_YOURSELF, emptySet(), emptySet(), "see", 2, false), c.targets[1])
        assertEquals(SetupListening(listOf("k", "t"), setOf("initial", "final"), 2), c.listening)
        assertEquals(15, c.trialsPerGame); assertEquals(3, c.repetitions); assertEquals(80, c.dailyGoal); assertEquals(ScoringMode.TWO, c.scoringButtons)
        assertNull(c.daysPerWeek)
        assertEquals("Practise 5 minutes after school", c.note); assertEquals("Sam", c.therapistName); assertEquals("2027-01-15", c.reviewDate)
    }

    @Test fun setupCodeIgnoresWhatItDoesNotKnowAndRefusesWhatIsNotACode() {
        assertNull(SetupCode.fromJson("hello"))
        assertNull(SetupCode.fromJson("""{"t":[]}""")) // no version
        assertNull(SetupCode.fromJson("""{"v":2,"t":[]}""")) // nothing to practise
        // A later version with extra fields still gives what this app understands.
        val later = SetupCode.fromJson("""{"v":7,"t":[{"s":"k","p":"initial","l":"words","new":"x"}],"tp":999,"extra":[1,2]}""")
        assertNotNull(later)
        assertEquals(7, later.v)
        assertEquals(50, later.trialsPerGame) // clamped to what the app allows
        assertEquals(PromptMode.LISTEN_AND_COPY, later.targets.single().mode)
        // Note and name are cut to their limits; a review date that is not a date is dropped.
        val long = SetupCode.fromJson("""{"v":2,"t":[{"s":"k","p":"initial","l":"words"}],"n":"${"a".repeat(400)}","th":"${"b".repeat(50)}","rv":"soon"}""")!!
        assertEquals(SetupCode.MAX_NOTE, long.note.length)
        assertEquals(SetupCode.MAX_NAME, long.therapistName.length)
        assertNull(long.reviewDate)
    }

    @Test fun anOlderHomeProgrammeCodeStillReadsAsASetupCode() {
        // Made by the app before this update (version 1).
        val v1 = HomeProgramme.decode("SP1-djEKZGF5cz01CndvcmRzPTIwCnJlcHM9MQp0PWsvaW5pdGlhbC93b3Jkcy9saXN0ZW5fYW5kX2NvcHk.")!!
        val c = SetupCode.fromHomeProgramme(v1)
        assertEquals(1, c.v)
        assertEquals(listOf(SetupTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY)), c.targets)
        assertEquals(5, c.daysPerWeek)
        assertEquals(20, c.trialsPerGame)
    }

    @Test fun recordsKnowTheirLocalDay() {
        // 23:30 UTC on 6 Dec 2026 is 00:30 on 7 Dec one hour ahead (offset +60).
        val at = 1796599800000L
        assertEquals("2026-12-06", NewWordsCheckResult("c", "p1", "a", "k", Position.INITIAL, "kite", Result.CORRECT, at, 0).localDay)
        assertEquals("2026-12-07", TargetHistoryEntry("h", "p1", null, "x", HistoryOrigin.SETUP_CODE, at, 60).localDay)
    }
}
