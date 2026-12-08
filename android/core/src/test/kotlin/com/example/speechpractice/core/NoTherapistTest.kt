package com.example.speechpractice.core

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Update Brief 4, 3.5: the "No therapist yet" path, built switched off. Kept in step with ios/SpeechCore/Tests/NoTherapistTests.swift.

private val ntPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

class NoTherapistTest {
    private val engine by lazy { PracticeEngine(ntPack) }
    private val alfie = Profile("p1", "Alfie ", "a1", createdAt = 0, updatedAt = 0)

    @AfterTest fun reset() = AdultText.use(null)

    @Test fun shipsSwitchedOffWithTheNotice() {
        val c = assertNotNull(ntPack.noTherapist)
        assertFalse(c.enabled, "built switched off")
        assertFalse(NoTherapist.on(ntPack, null))
        assertTrue(NoTherapist.on(ntPack, "on"), "the smoke test can switch it on")
        assertEquals(
            "This app is for practice. If you're worried about your child's speech, speak to your GP, health visitor or school, " +
                "or contact your local speech and language therapy service.",
            c.notice,
        )
        assertEquals("Has a speech and language therapist given you targets?", c.question)
        assertTrue(c.about.isNotEmpty())
    }

    @Test fun olderPacksHaveNoPath() {
        val old = ContentPack.load(File(System.getProperty("contentPack")).readText().replace("\"noTherapist\"", "\"noTherapistLater\""))
        assertFalse(NoTherapist.on(old, "on"))
    }

    @Test fun wordingNamesTheChild() {
        assertEquals("Which sound have you noticed Alfie finds hard?", NoTherapist.text(ntPack.noTherapist!!.pick, alfie.nickname))
    }

    @Test fun startsAtTheGentlePlaceOrTheNearestOneTheSoundHas() {
        val g = GentleStart()
        assertEquals(Position.INITIAL, NoTherapist.position(ntPack.soundById.getValue("k"), g))
        // "ng" is never at the start of English words: the end comes next.
        assertEquals(Position.FINAL, NoTherapist.position(ntPack.soundById.getValue("ng"), g))
        assertEquals(Position.INITIAL, NoTherapist.position(ntPack.soundById.getValue("sclusters"), g.copy(position = Position.FINAL)))
        assertEquals(Position.FINAL, NoTherapist.position(ntPack.soundById.getValue("k"), g.copy(position = Position.FINAL)))
    }

    @Test fun firstTargetUsesTheGentleSettings() {
        val t = NoTherapist.target(ntPack, engine, alfie, "k", "t1", 1000L)
        assertEquals("p1", t.profileId)
        assertEquals("k", t.soundId)
        assertEquals(Position.INITIAL, t.position)
        assertEquals(Level.WORDS, t.level)
        assertEquals(PromptMode.LISTEN_AND_COPY, t.promptMode)
        assertEquals(setOf(1, 2), t.syllables)
        assertTrue(t.active)
        assertEquals(1000L, t.startedAt)
        assertTrue(engine.itemsFor(t, null).size >= NoTherapist.MIN_WORDS)
    }

    @Test fun shortWordsFallBackToEveryLengthWhenTooFewFit() {
        val t = NoTherapist.target(ntPack, engine, alfie, "y", "t1", 0L)
        assertEquals(emptySet(), t.syllables, "too few short words: every length is used")
    }

    @Test fun settingsChangeOnlyWordsPerGameAndDailyGoal() {
        val before = ProfileSettings(trialsPerGame = 30, dailyGoal = 100, calmMode = true, repetitions = 3)
        val after = NoTherapist.settings(before, GentleStart())
        assertEquals(10, after.trialsPerGame)
        assertEquals(30, after.dailyGoal)
        assertEquals(before.copy(trialsPerGame = 10, dailyGoal = 30), after)
        // Out-of-range values from a file are kept within the app's limits.
        assertEquals(10, NoTherapist.settings(before, GentleStart(trialsPerGame = 3, dailyGoal = 5)).trialsPerGame)
    }

    @Test fun summaryAndHistory() {
        val t = NoTherapist.target(ntPack, engine, alfie, "k", "t1", 0L)
        assertEquals(
            "Alfie will start with short single words with /k/ at the start of words, copying each word after Pip. Each game has 10 words.",
            NoTherapist.summary(ntPack, alfie.nickname, t),
        )
        val h = NoTherapist.history(ntPack, "p1", "t1", "h1", 5L, 60)
        assertEquals("First sound picked in the getting-started guide, before any therapist targets", h.description)
        assertEquals(HistoryOrigin.MANUAL, h.origin)
        assertEquals("t1", h.targetId)
        assertEquals(60, h.tzOffsetMin)
    }

    @Test fun guideWordingIsTranslatedWhenAvailable() {
        val l = AdultText.Language("xx", "Testish", "Test", rtl = false, reviewed = true, strings = mapOf(ntPack.noTherapist!!.pick to "Quel son pour {name} ?"))
        AdultText.use(l)
        assertEquals("Quel son pour Alfie ?", NoTherapist.text(ntPack.noTherapist!!.pick, "Alfie"))
    }
}
