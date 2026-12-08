package com.example.speechpractice.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 3.1: group impact report. Kept in step with ios/SpeechCore/Tests/SpeechCoreTests/ImpactReportTests.swift.
private const val MIN = 60_000L
private const val DAY_MS = 86_400_000L

/** Noon UTC on a day. */
private fun at(day: String) = Dates.dayNumber(day) * DAY_MS + 12 * 60 * MIN

private fun t(id: String, session: String, day: String, result: Result, offsetMin: Long = 0, source: TrialSource = TrialSource.GAME) = Trial(
    id, session, "p1", "t1", null, null, "cat", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
    result = result, completedBy = CompletedBy.ADULT_SCORE, presentedAt = at(day) + offsetMin * MIN, completedAt = at(day) + offsetMin * MIN + 20_000,
    tzOffsetMin = 0, gameId = "ladder", source = source,
)

/** A scored session on [day]: [correct] Correct then [other] Not yet, a minute apart. */
private fun session(id: String, day: String, correct: Int, other: Int): List<Trial> =
    (0 until correct).map { t("$id-c$it", id, day, Result.CORRECT, it.toLong()) } +
        (0 until other).map { t("$id-n$it", id, day, Result.NOT_YET, (correct + it).toLong()) }

private fun check(id: String, target: String, day: String, result: Result) =
    NewWordsCheckResult(id, "p1", target, "k", Position.INITIAL, "cot", result, at(day), 0)

class ImpactReportTest {
    private val autumn = ImpactReport.Period("This term", "2026-09-01", "2026-12-08")

    @Test fun termsFollowTheSchoolYear() {
        assertEquals(ImpactReport.Period("This term", "2026-09-01", "2026-12-08"), ImpactReport.thisTerm("2026-12-08"))
        assertEquals(ImpactReport.Period("Last term", "2026-04-01", "2026-08-31"), ImpactReport.lastTerm("2026-12-08"))
        assertEquals(ImpactReport.Period("This term", "2027-01-01", "2027-02-10"), ImpactReport.thisTerm("2027-02-10"))
        assertEquals(ImpactReport.Period("Last term", "2026-09-01", "2026-12-31"), ImpactReport.lastTerm("2027-02-10"))
        assertEquals(ImpactReport.Period("Last term", "2027-01-01", "2027-03-31"), ImpactReport.lastTerm("2027-05-05"))
        assertEquals(ImpactReport.Period("This school year", "2026-09-01", "2027-05-05"), ImpactReport.schoolYear("2027-05-05"))
        assertEquals("2027-09-01", ImpactReport.schoolYear("2027-09-01").fromDay)
    }

    @Test fun accuracyComparesTheFirstAndLastThreeScoredSessions() {
        val trials = session("s1", "2026-09-07", 2, 8) + session("s2", "2026-09-08", 3, 7) + session("s3", "2026-09-09", 4, 6) +
            session("s4", "2026-10-01", 5, 5) + session("s5", "2026-10-02", 6, 4) + session("s6", "2026-10-03", 7, 3) +
            session("s7", "2026-10-04", 8, 2) +
            // An unscored game doesn't count as a scored session.
            listOf(t("u1", "u", "2026-10-05", Result.UNSCORED))
        val a = ImpactReport.accuracy(trials)
        assertEquals(7, a.scoredSessions)
        assertEquals(3, a.compared)
        assertEquals(30.0, a.start!!, 0.001) // 9 of 30
        assertEquals(70.0, a.end!!, 0.001) // 21 of 30
        // Fewer than 6: half at each end, never overlapping; under 2: no figure.
        val four = ImpactReport.accuracy(session("a", "2026-09-07", 1, 9) + session("b", "2026-09-08", 2, 8) + session("c", "2026-09-09", 3, 7) + session("d", "2026-09-10", 4, 6))
        assertEquals(2, four.compared)
        assertEquals(15.0, four.start!!, 0.001)
        assertEquals(35.0, four.end!!, 0.001)
        val one = ImpactReport.accuracy(session("a", "2026-09-07", 5, 5))
        assertEquals(0, one.compared)
        assertNull(one.start)
    }

    @Test fun minutesCountTimeOnPracticeWordsUpToAnHourAGame() {
        // 10 words a minute apart: from the first shown to the last finished is 9 minutes 20 seconds.
        assertEquals(9, ImpactReport.minutes(session("a", "2026-09-07", 5, 5)))
        val leftOpen = listOf(t("x1", "x", "2026-09-07", Result.CORRECT, 0), t("x2", "x", "2026-09-07", Result.CORRECT, 300))
        assertEquals(60, ImpactReport.minutes(leftOpen))
        assertEquals(0, ImpactReport.minutes(emptyList()))
    }

    @Test fun newWordsChecksCompareSoundsCheckedMoreThanOnce() {
        val checks = (0 until 10).map { check("a$it", "t1", "2026-09-10", if (it < 4) Result.CORRECT else Result.NOT_YET) } +
            (0 until 10).map { check("b$it", "t1", "2026-11-10", if (it < 7) Result.CORRECT else Result.NOT_YET) } +
            // Checked once only: left out of the comparison.
            (0 until 10).map { check("c$it", "t2", "2026-10-10", Result.CORRECT) }
        val (start, end) = ImpactReport.checks(checks)
        assertEquals(40.0, start!!, 0.001)
        assertEquals(70.0, end!!, 0.001)
        val once = ImpactReport.checks(checks.filter { it.targetId == "t2" })
        assertEquals(100.0, once.first!!, 0.001)
        assertNull(once.second)
        assertEquals(null to null, ImpactReport.checks(emptyList()))
    }

    @Test fun aGroupReportHasASummaryAndARowPerChild() {
        val alfie = ImpactReport.Child(
            "Alfie",
            trials = session("s1", "2026-09-07", 2, 8) + session("s2", "2026-10-01", 8, 2) + session("old", "2026-07-01", 10, 0),
            away = listOf(t("w1", "away", "2026-10-02", Result.CORRECT, source = TrialSource.AWAY_FROM_SCREEN)),
            achieved = listOf(ImpactReport.Achieved("/k/ at the start of words", "2026-11-20"), ImpactReport.Achieved("/f/, start", "2026-06-01")),
        )
        val bea = ImpactReport.Child("Bea", trials = session("b1", "2026-09-08", 5, 5))
        val r = ImpactReport.build("Year 1 Robins", autumn, listOf(alfie, bea))
        assertEquals(2, r.children)
        val a = r.rows[0]
        // The July game is outside the dates.
        assertEquals(2, a.sessions)
        assertEquals(20, a.words)
        assertEquals(1, a.awayWords)
        assertEquals(1, a.compared)
        assertEquals(60.0, a.change!!, 0.001)
        assertEquals(listOf("/k/ at the start of words"), a.achieved)
        assertNull(r.rows[1].change)
        assertEquals(30, r.words)
        assertEquals(60.0, r.averageChange!!, 0.001)
        assertEquals(1, r.withChange)
        assertEquals(1, r.achieved)

        val lines = ImpactReport.summary(r).toMap()
        assertEquals("2", lines["Children"])
        assertEquals("30 in the app, plus 1 away from the screen", lines["Words practised"])
        assertEquals("+60 percentage points on average, from the first to the last 3 scored sessions (1 of 2 children had enough scored sessions)", lines["Change in practice accuracy"])
        assertEquals("No child had a new words check more than once in these dates", lines["New words check"])

        val html = ImpactReport.html(r, "Speech Practice", "2026-12-08")
        assertTrue("group impact report" in html)
        assertTrue("1 Sep 2026 to 8 Dec 2026" in html)
        assertTrue("page-break-before" in html)
        assertTrue(ReportHtml.DISCLAIMER in html)
        // Plain practice wording only: nothing that reads as a diagnosis or a test result.
        for (word in listOf("diagnos", "disorder", "delay", "impair", "passed", "failed")) assertFalse(word in html.replace(ImpactReport.ABOUT, "").lowercase(), word)

        val csv = ImpactReport.csv(r).trimEnd().lines()
        assertEquals(4, csv.size)
        assertTrue(csv[0].startsWith("\uFEFFgroup,from_date,to_date,child,sessions,practice_minutes"))
        assertEquals("Year 1 Robins,2026-09-01,2026-12-08,Alfie,2,19,20,1,2,1,20.0,80.0,60.0,,,/k/ at the start of words", csv[1])
        assertTrue(csv[3].startsWith("Year 1 Robins,2026-09-01,2026-12-08,All 2 children,3,"))
    }

    @Test fun changesAreShownInPercentagePoints() {
        assertEquals("+12", ImpactReport.points(11.6))
        assertEquals("−5", ImpactReport.points(-5.2))
        assertEquals("0", ImpactReport.points(0.3))
        assertEquals("–", ImpactReport.points(null))
        assertEquals("45% → 62%", ImpactReport.fromTo(45.0, 62.0))
        assertEquals("45%", ImpactReport.fromTo(45.0, null))
        assertEquals("–", ImpactReport.fromTo(null, null))
    }
}
