package com.example.speechpractice.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.1: "Ready for the next step?" hints. Kept in step with ios/SpeechCore/Tests/NextStepTests.swift.

private val nsPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

/** One session of [correct] Correct, [help] With help and [notYet] Not yet turns, ending at hour [n] of a fixed day. */
private fun session(
    n: Int, correct: Int, help: Int = 0, notYet: Int = 0, target: String = "tk", level: Level = Level.WORDS,
    source: TrialSource = TrialSource.GAME, unscored: Int = 0,
): List<Trial> {
    val results = List(correct) { Result.CORRECT } + List(help) { Result.WITH_HELP } + List(notYet) { Result.NOT_YET } + List(unscored) { Result.UNSCORED }
    val start = 1_765_000_000_000L + n * 3_600_000L
    return results.mapIndexed { i, r ->
        Trial(
            "t$n-$i", "s$n", "p1", target, null, null, "cat", "k", Position.INITIAL, level, PromptMode.LISTEN_AND_COPY, true,
            result = r, completedBy = CompletedBy.ADULT_SCORE, presentedAt = start + i, completedAt = start + i, tzOffsetMin = 0,
            gameId = "ladder", source = source,
        )
    }
}

class NextStepTest {
    private val k = Target("tk", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0)
    private val rule = NextStepRule()

    private fun hint(trials: List<Trial>, t: Target = k, r: NextStepRule = rule, notYetAt: Long? = null, laterDay: String? = null, today: String = "2026-12-07") =
        NextStep.hint(nsPack, "Alfie", t, trials, r, notYetAt, laterDay, today)

    /** Check it works: the default rule is 80% Correct in each of the last 3 sessions, at least 20 scored turns in each. */
    @Test fun defaultRuleComesFromTheContentFile() {
        assertEquals(NextStepRule(80, 3, 20), nsPack.nextStep?.rule)
        assertEquals(NextStepRule(80, 3, 20), NextStep.rule(nsPack, null))
        assertEquals(NextStepRule(90, 2, 10), NextStep.rule(nsPack, "90/2/10"), "the grown-up's own setting wins")
        assertEquals(NextStepRule(), NextStep.rule(nsPack, "nonsense"))
    }

    @Test fun showsTheCardWhenTheLastThreeSessionsQualify() {
        val trials = session(1, 16, notYet = 4) + session(2, 17, 1, 2) + session(3, 20)
        val h = assertNotNull(hint(trials))
        assertEquals(Level.CARRIER, h.next, "the brief's example: single words, then carrier phrases")
        assertEquals(
            "Alfie has scored 80% or more at single words for /k/ at the start of words in the last 3 sessions. " +
                "You or Alfie's therapist may want to try carrier phrases next.",
            h.text,
        )
        assertEquals("Move to carrier phrases", h.move)
        assertEquals("Not yet", h.notYet)
        assertEquals("Remind me later", h.later)
    }

    /** Check it works: With help does not count as Correct. */
    @Test fun withHelpDoesNotCount() {
        val trials = session(1, 20) + session(2, 20) + session(3, 15, help = 5)
        assertNull(hint(trials), "15 of 20 Correct is 75%, even though the other 5 were With help")
        assertNull(hint(trials + session(4, 20) + session(5, 20)), "the weaker session is still one of the last 3")
        assertNotNull(hint(trials + session(4, 20) + session(5, 20) + session(6, 20)), "three more good sessions move it out")
    }

    @Test fun needsEnoughSessionsAtTheCurrentLevel() {
        assertNull(hint(session(1, 20) + session(2, 20)), "only 2 sessions")
        val otherLevel = session(1, 20, level = Level.ISOLATION) + session(2, 20) + session(3, 20)
        assertNull(hint(otherLevel), "a session at another level does not count")
        val away = session(1, 20, source = TrialSource.AWAY_FROM_SCREEN) + session(2, 20) + session(3, 20)
        assertNull(hint(away), "practice away from the screen does not count")
        val otherSound = session(1, 20, target = "ts") + session(2, 20) + session(3, 20)
        assertNull(hint(otherSound), "another sound's session does not count")
    }

    /** Check it works: a session needs at least 20 scored turns; shorter ones are left out, not counted against. */
    @Test fun shortSessionsAreLeftOut() {
        val trials = session(1, 20) + session(2, 20) + session(3, 10, notYet = 9, unscored = 5) + session(4, 20)
        assertTrue(NextStep.met(k, trials, rule), "session 3 has only 19 scored turns, so it is left out")
        assertNull(hint(session(1, 20) + session(2, 20) + session(3, 19)), "19 turns is not enough")
        assertNotNull(hint(session(1, 10) + session(2, 10) + session(3, 10), r = NextStepRule(80, 3, 10)), "a lower minimum in Settings")
    }

    @Test fun aWeakSessionAmongTheLastThreeStopsIt() {
        assertNull(hint(session(1, 20) + session(2, 15, notYet = 5) + session(3, 20)))
        assertNotNull(hint(session(1, 10, notYet = 10) + session(2, 20) + session(3, 20) + session(4, 20)), "older weak sessions don't matter")
    }

    /** Check it works: "Not yet" hides it until 3 more sessions qualify. */
    @Test fun notYetWaitsForThreeNewSessions() {
        val before = session(1, 20) + session(2, 20) + session(3, 20)
        val pressed = before.maxOf { it.completedAt } + 1
        assertNull(hint(before, notYetAt = pressed))
        val two = before + session(10, 20) + session(11, 20)
        assertNull(hint(two, notYetAt = pressed), "only 2 new sessions")
        assertNotNull(hint(two + session(12, 18, notYet = 2), notYetAt = pressed), "3 new sessions qualify")
        assertNull(hint(two + session(12, 15, notYet = 5), notYetAt = pressed), "the third new session is below 80%")
    }

    /** Check it works: "Remind me later" puts it away for the rest of the day. */
    @Test fun remindMeLaterWaitsForAnotherDay() {
        val trials = session(1, 20) + session(2, 20) + session(3, 20)
        assertNull(hint(trials, laterDay = "2026-12-07", today = "2026-12-07"))
        assertNotNull(hint(trials, laterDay = "2026-12-07", today = "2026-12-08"))
    }

    @Test fun onlyForSoundsInUseWithALevelToMoveTo() {
        val trials = session(1, 20) + session(2, 20) + session(3, 20)
        assertNull(hint(trials, k.copy(active = false)), "paused")
        assertNull(hint(trials, k.copy(status = TargetStatus.ACHIEVED)), "achieved")
        val top = k.copy(level = Level.SENTENCE)
        assertNull(hint(session(1, 20, level = Level.SENTENCE) + session(2, 20, level = Level.SENTENCE) + session(3, 20, level = Level.SENTENCE), top), "nothing after sentences")
        assertEquals(Level.WORDS, NextStep.nextLevel(nsPack, k.copy(level = Level.ISOLATION)))
        assertEquals(Level.CARRIER, NextStep.nextLevel(nsPack, k.copy(level = Level.TWO_WORD)))
        assertEquals(Level.SENTENCE, NextStep.nextLevel(nsPack, k.copy(level = Level.CARRIER)))
        assertNull(NextStep.hint(nsPack.copy(nextStep = null), "Alfie", k, trials, rule, null, null, "2026-12-07"), "a pack without the file shows nothing")
    }

    /** Check it works: never "passed", "failed" or "assessment"; one session reads naturally. */
    @Test fun wordingStaysWithinAPracticeTool() {
        val trials = session(1, 20) + session(2, 20) + session(3, 20)
        val h = assertNotNull(hint(trials))
        for (w in listOf("pass", "fail", "assess", "diagnos")) assertFalse(w in h.text.lowercase(), w)
        val one = assertNotNull(hint(session(1, 20), r = NextStepRule(80, 1, 20)))
        assertTrue("in the last session." in one.text, one.text)
        assertEquals(
            "/k/ at the start of words: moved from single words to carrier phrases (Ready for the next step?)",
            NextStep.historyText(nsPack, k, Level.CARRIER),
        )
        assertTrue("80% Correct or more" in NextStep.ruleText(rule))
    }

    @Test fun packRefusesBrokenWording() {
        val n = nsPack.nextStep!!
        assertFailsWith<InvalidContentPack> { nsPack.copy(nextStep = n.copy(card = "Try {next} next.")).validate() }
        assertFailsWith<InvalidContentPack> { nsPack.copy(nextStep = n.copy(nextLevel = mapOf(Level.CARRIER to Level.WORDS))).validate() }
        assertFailsWith<InvalidContentPack> { nsPack.copy(nextStep = n.copy(rule = NextStepRule(30, 3, 20))).validate() }
        val release = assertFailsWith<InvalidContentPack> {
            nsPack.copy(release = true, checkWords = emptyList(), coachingCards = emptyList(), away = null, items = nsPack.items.map { it.copy(status = "approved") }).validate()
        }
        assertEquals("Release pack contains placeholder next step wording", release.message)
    }
}
