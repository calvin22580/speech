package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Update Brief 4, 1.2: the new words check. Kept in step with ios/SpeechCore/Tests/NewWordsCheckTests.swift.

private val packText: String by lazy { File(System.getProperty("contentPack")).readText() }
private val pack: ContentPack by lazy { ContentPack.load(packText) }

private fun target(id: String, sound: String, pos: Position, level: Level = Level.WORDS) =
    Target(id, "p1", sound, pos, level, startedAt = 0)

private fun trial(id: String, session: String, target: String, at: Long, result: Result = Result.CORRECT, item: String = "cat") = Trial(
    id, session, "p1", target, null, null, item, "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
    result = result, completedBy = CompletedBy.ADULT_SCORE, presentedAt = at, completedAt = at, tzOffsetMin = 0, gameId = "ladder",
)

private fun check(id: String, target: String, word: String, result: Result, at: Long) =
    NewWordsCheckResult(id, "p1", target, "k", Position.INITIAL, word, result, at, 0)

private const val DAY = 86_400_000L

class NewWordsCheckTest {
    @Test fun packHasCheckListsKeptApartFromPractice() {
        assertTrue(pack.checkWords.size >= 100, "check words load from the pack")
        val practice = pack.items.map { it.text.lowercase() }.toSet()
        for (c in pack.checkWords) assertFalse(c.text.lowercase() in practice, "${c.text} is also a practice word")
        assertTrue(NewWordsCheck.available(pack, target("t1", "k", Position.INITIAL)))
    }

    /** Check it works: check words never appear in any game, carrier phrase, two-word phrase or listening activity. */
    @Test fun checkWordsNeverReachPractice() {
        val engine = PracticeEngine(pack)
        val checkTexts = pack.checkWords.map { it.text.lowercase() }.toSet()
        val phraseWords = (pack.carrierStems.map { it.text } + pack.describingWords.map { it.text } + pack.actionWords.map { it.text })
            .flatMap { it.lowercase().split(Regex("[^a-z']+")) }.toSet()
        for (w in checkTexts) assertFalse(w in phraseWords, "$w is in a carrier or two-word phrase")
        for (s in pack.targetableSounds) for (pos in s.positionList) for (level in Level.entries) {
            val t = target("t-${s.id}-${pos.code}-${level.code}", s.id, pos, level)
            val items = engine.itemsFor(t, null, includeHidden = true)
            for (i in items) {
                assertFalse(i.text.lowercase() in checkTexts, "${i.text} reached ${t.id}")
                assertFalse(i.sentence?.lowercase()?.split(Regex("[^a-z']+"))?.any { it in checkTexts } ?: false, "${i.sentence} uses a check word")
            }
            if (items.isEmpty()) continue
            val seq = engine.sequencer(listOf(t), null, emptyList(), Random(3))
            repeat(30) { val p = seq.next(); assertFalse(p.word.lowercase() in checkTexts) }
        }
        // Listening games draw their words through the same engine.
        val listen = target("listen:k:initial", "k", Position.INITIAL)
        for (i in engine.itemsFor(listen, null)) assertFalse(i.text.lowercase() in checkTexts)
    }

    @Test fun ownWordsThatMatchACheckWordAreLeftOut() {
        val engine = PracticeEngine(pack)
        val word = NewWordsCheck.words(pack, target("t1", "k", Position.INITIAL)).first().text
        val custom = listOf(
            CustomItem("c1", "p1", word.replaceFirstChar { it.uppercase() }, "k", Position.INITIAL, "🙂"),
            CustomItem("c2", "p1", "kazoo-thing", "k", Position.INITIAL, "🙂"),
        )
        assertEquals(listOf("c2"), engine.customFor(target("t1", "k", Position.INITIAL), custom).map { it.id })
    }

    @Test fun packRefusesACheckWordThatIsAlsoAPracticeWord() {
        val practiceWord = pack.items.first().text
        val first = pack.checkWords.first().text
        val bad = packText.replace("\"text\": \"$first\"", "\"text\": \"$practiceWord\"")
        assertTrue(bad != packText)
        assertFailsWith<InvalidContentPack> { ContentPack.load(bad) }
    }

    @Test fun wordsAreForTheTargetsSoundAndPositionOnly() {
        val t = target("t1", "s", Position.FINAL)
        val words = NewWordsCheck.words(pack, t)
        assertTrue(words.isNotEmpty() && words.size <= NewWordsCheck.MAX_WORDS)
        for (w in words) assertTrue(SoundTarget("s", Position.FINAL) in w.targetSet)
        assertTrue(NewWordsCheck.words(pack, target("listen:s:final", "s", Position.FINAL)).isEmpty(), "never for listening")
    }

    @Test fun offeredAfterFivePracticeSessionsAndAgainAfterFiveMore() {
        val t = target("t1", "k", Position.INITIAL)
        val trials = (1..4).map { trial("x$it", "s$it", "t1", it * DAY) }
        assertFalse(NewWordsCheck.due(pack, t, trials, emptyList(), null), "4 sessions is not enough")
        val five = trials + trial("x5", "s5", "t1", 5 * DAY) + trial("x5b", "s5", "t1", 5 * DAY + 1000)
        assertTrue(NewWordsCheck.due(pack, t, five, emptyList(), null))
        // Another target's sessions don't count.
        assertFalse(NewWordsCheck.due(pack, t, trials + trial("o1", "s9", "t2", 6 * DAY), emptyList(), null))
        // A check resets the count; so does a skip.
        val checks = listOf(check("c1", "t1", "cookie", Result.CORRECT, 5 * DAY + 5000))
        assertFalse(NewWordsCheck.due(pack, t, five, checks, null))
        assertFalse(NewWordsCheck.due(pack, t, five, emptyList(), skippedAt = 5 * DAY + 5000))
        val later = five + (6..10).map { trial("y$it", "s$it", "t1", it * DAY) }
        assertTrue(NewWordsCheck.due(pack, t, later, checks, null))
        // Achieved or paused targets are not offered.
        assertFalse(NewWordsCheck.due(pack, t.copy(status = TargetStatus.ACHIEVED), later, checks, null))
        assertFalse(NewWordsCheck.due(pack, t.copy(active = false), later, checks, null))
    }

    @Test fun runsGroupOneTargetsWordsByDay() {
        val checks = listOf(
            check("a", "t1", "cookie", Result.CORRECT, 10 * DAY), check("b", "t1", "comet", Result.NOT_YET, 10 * DAY + 60_000),
            check("c", "t1", "cub", Result.WITH_HELP, 10 * DAY + 120_000), check("d", "t1", "cookie", Result.CORRECT, 20 * DAY),
            check("e", "t2", "sun", Result.CORRECT, 10 * DAY),
        )
        val runs = NewWordsCheck.runs(checks)
        assertEquals(3, runs.size)
        val first = runs.first { it.targetId == "t1" }
        assertEquals(3, first.counts.scored)
        assertEquals("1 of 3 correct (33%)", NewWordsCheck.line(first))
    }

    @Test fun chartPositionsSitBetweenSessions() {
        val days = listOf("2026-12-01", "2026-12-03", "2026-12-05")
        assertEquals(0.0, NewWordsCheck.chartX(days, "2026-11-30"))
        assertEquals(0.5, NewWordsCheck.chartX(days, "2026-12-02"))
        assertEquals(1.5, NewWordsCheck.chartX(days, "2026-12-03"))
        assertEquals(2.0, NewWordsCheck.chartX(days, "2026-12-09"))
        assertEquals(0.0, NewWordsCheck.chartX(listOf("2026-12-01"), "2026-12-09"))
    }

    /** Check it works: a report clearly separates practice accuracy from check accuracy. */
    @Test fun reportKeepsCheckResultsApartFromPracticeAccuracy() {
        val t = target("t1", "k", Position.INITIAL)
        val trials = listOf(trial("x1", "s1", "t1", DAY, Result.CORRECT), trial("x2", "s1", "t1", DAY + 1, Result.NOT_YET))
        val checks = listOf(
            check("c1", "t1", "cookie", Result.NOT_YET, 2 * DAY), check("c2", "t1", "comet", Result.NOT_YET, 2 * DAY + 1),
            check("c3", "t1", "cub", Result.NOT_YET, 2 * DAY + 2), check("c4", "t1", "cuff", Result.CORRECT, 2 * DAY + 3),
        )
        val session = Session("s1", "ladder", "jungle", DAY, scored = true, scoringMode = ScoringMode.THREE, appVersion = "1", contentVersion = "1", players = listOf("p1"))
        val plain = ReportHtml.build("App", "Amira", "1970-01-01", "1970-01-10", "1970-01-10", pack, listOf(t), trials, listOf(session))
        val withChecks = ReportHtml.build("App", "Amira", "1970-01-01", "1970-01-10", "1970-01-10", pack, listOf(t), trials, listOf(session), checks = checks)
        // Practice accuracy is 50% either way; the check's 25% sits in its own section.
        assertTrue(plain.contains("<td>50%</td>") && withChecks.contains("<td>50%</td>"))
        assertFalse(plain.contains("New words check"), "reports without checks are unchanged")
        val section = withChecks.substringAfter("<h2>New words check</h2>")
        assertTrue(section.contains("<td>4</td><td>1</td><td>0</td><td>3</td><td>25%</td>"))
        assertTrue(section.contains("kept separate from practice accuracy"))
        assertEquals(withChecks.substringBefore("<h2>Accuracy over time</h2>"), plain.substringBefore("<h2>Accuracy over time</h2>"))
        assertTrue(withChecks.contains("New words check, % Correct (dotted)"))
        // The practice CSV never carries check words; the check has its own file.
        val csv = Csv.trials("Amira", trials, mapOf("s1" to session), "1")
        assertFalse(csv.contains("cookie"))
        val checkCsv = Csv.newWordsChecks("Amira", checks)
        assertEquals(5, checkCsv.trim().lines().size)
        assertTrue(checkCsv.lines()[1].endsWith(",k,initial,cookie,not_yet"))
    }

    @Test fun chartWithoutChecksIsUnchanged() {
        val c = Stats.Counts(2, 1, 1, 0, 0, 0)
        val pts = listOf(Stats.Point("2026-12-01", c), Stats.Point("2026-12-02", c))
        assertEquals(ReportHtml.lineChart(pts), ReportHtml.lineChart(pts, emptyList()))
        assertFalse(ReportHtml.lineChart(pts).contains("polygon"))
        assertTrue(ReportHtml.lineChart(pts, listOf(0.5 to 40.0)).contains("polygon"))
    }
}
