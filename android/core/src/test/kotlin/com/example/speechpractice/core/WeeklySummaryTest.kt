package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 1.4: the weekly summary for parents. Kept in step with ios/SpeechCore/Tests/WeeklySummaryTests.swift.

private val sumPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }
private const val DAY_MS = 86_400_000L

private fun at(day: String, i: Int = 0) = Dates.dayNumber(day) * DAY_MS + 3_600_000L + i

private fun trial(id: String, target: String, day: String, result: Result, source: TrialSource = TrialSource.GAME, i: Int = 0) = Trial(
    id, "s-$day-$target-$source", "p1", target, null, null, "cat", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
    result = result, completedBy = CompletedBy.ADULT_SCORE, presentedAt = at(day, i), completedAt = at(day, i), tzOffsetMin = 0, gameId = "ladder", source = source,
)

private fun many(prefix: String, target: String, day: String, correct: Int, notYet: Int, source: TrialSource = TrialSource.GAME) =
    List(correct) { trial("$prefix-c$it", target, day, Result.CORRECT, source, it) } + List(notYet) { trial("$prefix-n$it", target, day, Result.NOT_YET, source, 100 + it) }

class WeeklySummaryTest {
    private val k = Target("tk", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0)
    private val s = Target("ts", "p1", "s", Position.FINAL, Level.WORDS, startedAt = 0)

    /** Check it works: shown on the chosen day (default Sunday), until opened or put away, then the next week's. */
    @Test fun appearsOnTheChosenDayUntilSeen() {
        assertEquals(6, WeeklySummary.weekday("2026-12-06")) // a Sunday
        assertEquals(0, WeeklySummary.weekday("2026-12-07")) // a Monday
        assertEquals("2026-12-06", WeeklySummary.periodEnd("2026-12-06", 6))
        assertEquals("2026-12-06", WeeklySummary.periodEnd("2026-12-12", 6))
        assertEquals("2026-12-13", WeeklySummary.periodEnd("2026-12-13", 6))
        assertEquals("2026-12-09", WeeklySummary.periodEnd("2026-12-12", 2)) // Wednesday
        assertEquals("2026-12-06", WeeklySummary.due("2026-12-08", 6, null, "2026-11-30"))
        assertNull(WeeklySummary.due("2026-12-08", 6, "2026-12-06", "2026-11-30"), "already seen")
        assertEquals("2026-12-13", WeeklySummary.due("2026-12-13", 6, "2026-12-06", "2026-11-30"), "next week's replaces it")
        assertNull(WeeklySummary.due("2026-12-08", 6, null, null), "never practised")
        assertNull(WeeklySummary.due("2026-12-08", 6, null, "2026-12-07"), "started after that week")
    }

    /** Check it works: words and days practised this week include practice away from the screen. */
    @Test fun countsWordsAndDaysIncludingAwayFromTheScreen() {
        val trials = many("a", "tk", "2026-12-01", 3, 1) + many("b", "tk", "2026-12-06", 2, 0, TrialSource.AWAY_FROM_SCREEN) +
            many("old", "tk", "2026-11-28", 5, 5)
        val sum = WeeklySummary.build(sumPack, "Alfie Smith", listOf(k), trials, emptyList(), emptyList(), emptySet(), 100, "2026-12-06", null)
        assertEquals("Alfie", sum.child, "first name only")
        assertEquals("2026-11-30", sum.fromDay)
        assertEquals(6, sum.words)
        assertEquals(2, sum.days)
        assertEquals(6, sum.rewards.stars, "a star for every word")
    }

    /** Check it works: "/k/ at the start of words: 45% → 62%", from in-app scored practice only. */
    @Test fun eachSoundComparesThisWeekWithLastWeek() {
        val trials = many("last", "tk", "2026-11-25", 9, 11) + many("now", "tk", "2026-12-02", 13, 8) +
            many("away", "tk", "2026-12-03", 0, 10, TrialSource.AWAY_FROM_SCREEN)
        val sum = WeeklySummary.build(sumPack, "Alfie", listOf(k, s), trials, emptyList(), emptyList(), emptySet(), 0, "2026-12-06", null)
        assertEquals(1, sum.targets.size, "sounds with no scored practice in either week are left out")
        val t = sum.targets[0]
        assertEquals("/k/ at the start of words", t.name)
        assertEquals("45%", t.last)
        assertEquals("62%", t.now)
        assertFalse(t.down)
        val lines = WeeklySummary.lines(sum).map { it.text }
        assertTrue("Last week 45% → this week 62%" in lines)
        assertFalse(WeeklySummary.DOWN_NOTE in lines)
    }

    /** Check it works: a drop is described kindly, never as worse. */
    @Test fun aDropSaysAccuracyVaries() {
        val trials = many("last", "tk", "2026-11-25", 8, 2) + many("now", "tk", "2026-12-02", 5, 5)
        val sum = WeeklySummary.build(sumPack, "Alfie", listOf(k), trials, emptyList(), emptyList(), emptySet(), 0, "2026-12-06", null)
        assertTrue(sum.targets[0].down)
        val text = WeeklySummary.lines(sum).joinToString("\n") { it.text }
        assertTrue(text.contains("Last week 80% → this week 50%"))
        assertTrue(text.contains("Accuracy varies from week to week; keep practising."))
        for (bad in listOf("worse", "fell", "dropped", "fail", "poor", "assessment of")) assertFalse(text.contains(bad, ignoreCase = true), bad)
    }

    @Test fun onlyOneWeekScored() {
        val now = WeeklySummary.build(sumPack, "A", listOf(k), many("n", "tk", "2026-12-02", 3, 1), emptyList(), emptyList(), emptySet(), 0, "2026-12-06", null)
        assertTrue(WeeklySummary.lines(now).any { it.text == "This week 75%" })
        val last = WeeklySummary.build(sumPack, "A", listOf(k), many("l", "tk", "2026-11-25", 1, 1), emptyList(), emptyList(), emptySet(), 0, "2026-12-06", null)
        assertTrue(WeeklySummary.lines(last).any { it.text == "Last week 50%. No scored practice this week." })
    }

    /** Check it works: the latest new words check result, if any. */
    @Test fun showsTheLatestNewWordsCheck() {
        fun r(id: String, day: String, res: Result) = NewWordsCheckResult(id, "p1", "tk", "k", Position.INITIAL, "kite$id", res, at(day), 0)
        val checks = listOf(r("1", "2026-11-20", Result.NOT_YET), r("2", "2026-12-03", Result.CORRECT), r("3", "2026-12-03", Result.CORRECT), r("4", "2026-12-03", Result.NOT_YET), r("5", "2026-12-09", Result.CORRECT))
        val sum = WeeklySummary.build(sumPack, "A", listOf(k), emptyList(), checks, emptyList(), emptySet(), 0, "2026-12-06", null)
        val c = assertNotNull(sum.check)
        assertEquals("2026-12-03", c.day, "the latest up to the end of the week")
        assertEquals(2, c.counts.correct)
        assertTrue(WeeklySummary.lines(sum).any { it.text == "3 Dec 2026: 2 of 3 words Correct (67%)" })
        assertNull(WeeklySummary.build(sumPack, "A", listOf(k), emptyList(), emptyList(), emptyList(), emptySet(), 0, "2026-12-06", null).check)
    }

    /** Check it works: vehicles, stickers and dress-up items earned that week. */
    @Test fun rewardsEarnedThatWeek() {
        val before = many("old", "tk", "2026-11-20", 190, 0)
        val week = many("w", "tk", "2026-12-02", 15, 0)
        val later = many("later", "tk", "2026-12-08", 5, 0)
        val games = listOf("2026-12-01", "2026-12-01", "2026-12-01", "2026-12-01", "2026-12-04", "2026-11-29")
        val items = sumPack.avatarItems.sortedBy { it.stars }
        val threshold = items.first { it.stars > 0 }.stars
        // Stars now are such that the first item with a cost was opened during the week.
        val starsNow = threshold + 2 + later.size
        val sum = WeeklySummary.build(sumPack, "A", listOf(k), before + week + later, emptyList(), games, setOf("2026-12-02", "2026-11-01"), starsNow, "2026-12-06", null)
        assertEquals(listOf(VehicleRules.names[0]), sum.rewards.vehicles, "200 words opened the first vehicle")
        assertEquals(3 + 1 + 1, sum.rewards.stickers, "three game stickers a day at most, plus the goal sticker")
        assertEquals(15, sum.rewards.stars)
        assertTrue(sum.rewards.items.any { it.stars == threshold })
        val text = WeeklySummary.lines(sum).map { it.text }
        assertTrue("🚗 New vehicle: ${VehicleRules.names[0]}" in text)
        assertTrue("🌟 5 stickers" in text)
    }

    @Test fun aQuietWeekIsStillFriendly() {
        val sum = WeeklySummary.build(sumPack, "Alfie", listOf(k), emptyList(), emptyList(), emptyList(), emptySet(), 0, "2026-12-06", null)
        val lines = WeeklySummary.lines(sum)
        assertEquals(WeeklySummary.Style.TITLE, lines.first().style)
        assertEquals("Alfie's week", lines.first().text)
        assertEquals("30 Nov to 6 Dec 2026", lines[1].text)
        assertTrue(lines.any { it.text.startsWith("No practice this week. A few minutes together") })
        assertTrue(lines.last().text.contains("not an assessment"))
        assertEquals("29 Dec 2025 to 4 Jan 2026", WeeklySummary.dates("2025-12-29", "2026-01-04"))
    }

    /** Check it works: one suggested activity away from the screen. */
    @Test fun suggestsOneAwayFromTheScreenActivity() {
        val engine = PracticeEngine(sumPack)
        val idea = assertNotNull(WeeklySummary.idea(sumPack, listOf(k), { engine.itemsFor(it, null) }, Random(4)))
        assertTrue(idea.startsWith("Find ") || idea.contains("try saying"), idea)
        assertNull(WeeklySummary.idea(sumPack, listOf(k.copy(level = Level.ISOLATION)), { engine.itemsFor(it, null) }, Random(4)))
        val sum = WeeklySummary.build(sumPack, "A", listOf(k), emptyList(), emptyList(), emptyList(), emptySet(), 0, "2026-12-06", idea)
        assertTrue(WeeklySummary.lines(sum).any { it.text == idea })
    }

    @Test fun pdfHasEveryLineAndTheFirstNameOnly() {
        val sum = WeeklySummary.build(sumPack, "Alfie Smith", listOf(k), many("n", "tk", "2026-12-02", 3, 1), emptyList(), emptyList(), emptySet(), 0, "2026-12-06", "Find 5 things")
        val lines = WeeklySummary.lines(sum)
        val html = WeeklySummary.html("Speech Practice", lines)
        assertTrue(html.contains("Alfie&#39;s week") || html.contains("Alfie's week"))
        assertFalse(html.contains("Smith"))
        assertTrue(html.contains("This week 75%"))
        assertTrue(html.contains("class=title"))
    }
}
