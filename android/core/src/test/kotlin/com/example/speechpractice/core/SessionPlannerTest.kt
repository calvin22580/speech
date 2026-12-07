package com.example.speechpractice.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 1.5: the session planner. Kept in step with ios/SpeechCore/Tests/SessionPlannerTests.swift.

private const val PLAN_DAY = 86_400_000L

private fun planTrial(id: String, session: String, at: Long, source: TrialSource = TrialSource.GAME) = Trial(
    id, session, "p1", "t1", null, null, "cat", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
    result = Result.CORRECT, completedBy = CompletedBy.ADULT_SCORE, presentedAt = at, completedAt = at, tzOffsetMin = 0, gameId = "ladder",
    source = source,
)

class SessionPlannerTest {
    /** Check it works: the picker shows each child's last session date and how many words they practised in it. */
    @Test fun lastSessionIsTheLatestWithItsWordCount() {
        val base = Dates.dayNumber("2026-12-01") * PLAN_DAY
        val trials = listOf(
            planTrial("a", "s1", base), planTrial("b", "s1", base + 1000),
            planTrial("c", "s2", base + 2 * PLAN_DAY), planTrial("d", "s2", base + 2 * PLAN_DAY + 1000), planTrial("e", "s2", base + 2 * PLAN_DAY + 2000),
            planTrial("f", "chk", base + 3 * PLAN_DAY, TrialSource.NEW_WORDS_CHECK),
        )
        assertEquals(SessionPlanner.LastSession("2026-12-03", 3), SessionPlanner.lastSession(trials))
        assertNull(SessionPlanner.lastSession(emptyList()))
    }

    @Test fun describesTheLastSessionInPlainWords() {
        assertEquals("No sessions yet", SessionPlanner.describe(null, "2026-12-07"))
        assertEquals("Last session today · 24 words", SessionPlanner.describe(SessionPlanner.LastSession("2026-12-07", 24), "2026-12-07"))
        assertEquals("Last session yesterday · 1 word", SessionPlanner.describe(SessionPlanner.LastSession("2026-12-06", 1), "2026-12-07"))
        assertEquals("Last session 3 Dec (4 days ago) · 18 words", SessionPlanner.describe(SessionPlanner.LastSession("2026-12-03", 18), "2026-12-07"))
        assertEquals("Last session 30 Dec 2025 (342 days ago) · 5 words", SessionPlanner.describe(SessionPlanner.LastSession("2025-12-30", 5), "2026-12-07"))
    }

    /** Check it works: up to four children, in the order picked. */
    @Test fun upToFourChildrenInTheOrderPicked() {
        var s = emptyList<String>()
        for (id in listOf("a", "b", "c", "d", "e")) s = SessionPlanner.toggle(s, id)
        assertEquals(listOf("a", "b", "c", "d"), s)
        s = SessionPlanner.toggle(s, "b")
        assertEquals(listOf("a", "c", "d"), s)
        assertEquals(listOf("a", "c", "d", "e"), SessionPlanner.toggle(s, "e"))
    }

    /** Check it works: "Surprise me" always lands on a real game; a chosen game is kept. */
    @Test fun surpriseMePicksARealGame() {
        val r = Random(7)
        val picked = (1..60).map { SessionPlanner.pickGame(SavedSession.SURPRISE, r) }.toSet()
        assertTrue(picked.all { it in Games.names }, "always a real game")
        assertTrue(picked.size > 3, "varied")
        assertEquals("pairs", SessionPlanner.pickGame("pairs", r))
        assertTrue(SessionPlanner.pickGame("not-a-game", r) in Games.names)
    }

    /** Check it works: a saved session skips children who can no longer play, and never has more than four. */
    @Test fun playersSkipChildrenWhoCannotPlay() {
        assertEquals(listOf("b", "d"), SessionPlanner.players(listOf("a", "b", "b", "c", "d")) { it in setOf("b", "d") })
        assertEquals(4, SessionPlanner.players(listOf("a", "b", "c", "d", "e")) { true }.size)
        assertTrue(SessionPlanner.players(listOf("a")) { false }.isEmpty())
    }

    @Test fun savedSessionNamesAreTidied() {
        assertEquals("Tuesday Group A", SessionPlanner.cleanName("  Tuesday   Group A "))
        assertNull(SessionPlanner.cleanName("   "))
        assertEquals(SavedSession.MAX_NAME, SessionPlanner.cleanName("x".repeat(80))!!.length)
    }
}
