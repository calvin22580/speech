package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Update Brief 4, 2.2: practice away from the screen. Kept in step with ios/SpeechCore/Tests/AwayTests.swift.

private val awayPackText: String by lazy { File(System.getProperty("contentPack")).readText() }
private val awayPack: ContentPack by lazy { ContentPack.load(awayPackText) }

private fun awayTarget(id: String, sound: String, position: Position = Position.INITIAL, level: Level = Level.WORDS) =
    Target(id, "p1", sound, position, level, startedAt = 0)

private fun item(text: String, article: String = "a", category: String = "food") =
    PackItem("i_$text", text, article, "", listOf("k-i"), listOf("k"), 1, "4-5", category, "", status = "approved")

class AwayTest {
    private val engine = PracticeEngine(awayPack)
    private val words: (Target) -> List<PackItem> = { engine.itemsFor(it.copy(level = Level.WORDS), null) }

    @Test fun packHasRoomsAndRoutinesFromTheContentFile() {
        val a = assertNotNull(awayPack.away)
        assertEquals(listOf("kitchen", "bathroom", "garden", "toybox"), a.rooms.map { it.id })
        assertEquals(listOf("bath", "car", "meal", "bedtime"), a.routines.map { it.id })
        for (r in a.routines) assertTrue(r.sentences.size in 2..3, "${r.id} has 2 or 3 sentences")
        assertEquals("placeholder", a.status)
        // A release pack refuses placeholder wording, and accepts it once approved.
        val rel = awayPack.copy(
            release = true, items = awayPack.items.map { it.copy(status = "approved") }, checkWords = emptyList(),
            coachingCards = awayPack.coachingCards.map { it.copy(status = "approved") }, nextStep = null,
        )
        assertFailsWith<InvalidContentPack> { rel.validate() }
        rel.copy(away = a.copy(status = "approved")).validate()
    }

    /** Check it works: "Find 5 things in the kitchen that start with k", built from the child's own words, grouped by room. */
    @Test fun wordHuntsComeFromTheChildsWordsGroupedByRoom() {
        val k = awayTarget("t1", "k")
        val hunts = AwayFromScreen.wordHunts(awayPack, listOf(k), words, Random(1))
        assertTrue(hunts.isNotEmpty())
        val own = words(k).map { it.id }.toSet()
        for (h in hunts) {
            assertTrue(h.ideas.size in AwayFromScreen.MIN_HUNT..AwayFromScreen.HUNT_SIZE)
            assertTrue(h.ideas.all { it.id in own }, "only the child's own words")
            assertTrue(h.ideas.all(h.room.match::matches), "every idea belongs in the ${h.room.name}")
        }
        val kitchen = hunts.first { it.room.id == "kitchen" }
        assertEquals("Find ${kitchen.count} things in the kitchen that start with “k”.", AwayFromScreen.huntText(awayPack, kitchen))
        assertTrue(kitchen.ideas.none { it.text.equals("volcano", true) })
    }

    @Test fun huntWordingFollowsWhereTheSoundIs() {
        val room = awayPack.away!!.rooms.first()
        val ideas = listOf(item("cake"), item("cookie"))
        fun text(p: Position) = AwayFromScreen.huntText(awayPack, AwayFromScreen.WordHunt(awayTarget("t", "k", p), room, ideas))
        assertEquals("Find 2 things in the kitchen that start with “k”.", text(Position.INITIAL))
        assertEquals("Find 2 things in the kitchen that have “k” in the middle.", text(Position.MEDIAL))
        assertEquals("Find 2 things in the kitchen that end with “k”.", text(Position.FINAL))
    }

    /** Single sounds, listening targets, achieved or paused targets get no activities. */
    @Test fun onlyCurrentTalkingTargetsWithWordsAreUsed() {
        val ts = listOf(
            awayTarget("a", "k"), awayTarget("b", "s", level = Level.ISOLATION),
            awayTarget("c", "t").copy(active = false), awayTarget("d", "f").copy(status = TargetStatus.ACHIEVED),
        )
        assertEquals(listOf("a"), AwayFromScreen.usableTargets(ts).map { it.id })
        assertTrue(AwayFromScreen.wordHunts(awayPack, ts.drop(1), words, Random(1)).isEmpty())
        assertTrue(AwayFromScreen.routineCards(awayPack, ts.drop(1), words, Random(1)).isEmpty())
        assertTrue(AwayFromScreen.fridgeWords(ts.drop(1), words, Random(1)).isEmpty())
    }

    /** Check it works: each routine gets the child's words and 2 or 3 sentences, each with a word in it. */
    @Test fun routineCardsHaveWordsAndSentences() {
        val cards = AwayFromScreen.routineCards(awayPack, listOf(awayTarget("t1", "k")), words, Random(3))
        assertEquals(listOf("bath", "car", "meal", "bedtime"), cards.map { it.routine.id })
        for (c in cards) {
            assertTrue(c.words.size in 1..AwayFromScreen.ROUTINE_WORDS)
            assertEquals(c.routine.sentences.size, c.sentences.size)
            for (s in c.sentences) {
                assertFalse(s.contains("{"), s)
                assertTrue(c.words.any { s.contains(it.text) }, "$s uses one of the card's words")
            }
        }
        val meal = cards.first { it.routine.id == "meal" }
        assertTrue(meal.words.any(meal.routine.match::matches), "mealtime words come first")
    }

    @Test fun sentencesUseTheRightLittleWord() {
        assertEquals("I spy a cake!", AwayFromScreen.say("I spy {a word}!", item("cake")))
        assertEquals("I spy an egg!", AwayFromScreen.say("I spy {a word}!", item("egg", "an")))
        assertEquals("Would you like some peas?", AwayFromScreen.say("Would you like {a word}?", item("peas", "some")))
        assertEquals("Some peas are here.", AwayFromScreen.say("{A word} are here.", item("peas", "some")))
        assertEquals("Night night, cat!", AwayFromScreen.say("Night night, {word}!", item("cat")))
        assertEquals("Once upon a time there was Kate.", AwayFromScreen.say("Once upon a time there was {a word}.", item("Kate", "")))
    }

    /** Check it works: the fridge sheet holds this week's words from every target, with no repeats, and a tick box per day. */
    @Test fun fridgeSheetTakesWordsFromEachTargetInTurn() {
        val ts = listOf(awayTarget("t1", "k"), awayTarget("t2", "s"))
        val fw = AwayFromScreen.fridgeWords(ts, words, Random(5))
        assertEquals(AwayFromScreen.FRIDGE_MAX, fw.size)
        assertEquals(fw.size, fw.map { it.id }.toSet().size)
        val kWords = words(ts[0]).map { it.id }.toSet()
        val sWords = words(ts[1]).map { it.id }.toSet()
        assertTrue(fw.count { it.id in kWords } >= 5 && fw.count { it.id in sWords } >= 5, "both targets share the sheet")

        val colour = AwayFromScreen.fridgeHtml("Speech Practice", "Alfie", awayPack, ts, fw, true, "2026-12-07") { "data:image/png;base64,AAAA" }
        assertTrue(colour.contains("Alfie"))
        assertTrue(colour.contains(fw.first().text))
        assertEquals(fw.size * 7, Regex("class=box").findAll(colour).count(), "a tick box for each day")
        assertTrue(colour.contains("not an assessment"))
        val bw = AwayFromScreen.fridgeHtml("Speech Practice", "Alfie", awayPack, ts, fw, false, "2026-12-07") { null }
        assertFalse(bw.contains("<img"), "no picture without one")
        assertTrue(bw.contains("colour"))
    }

    /** Check it works: "Log it" saves one trial per word, with the totals entered, tagged away from the screen. */
    @Test fun logItSavesTrialsTaggedAwayFromScreen() {
        val t = awayTarget("t1", "k")
        var n = 0
        val log = AwayFromScreen.Log(words = 10, correct = 5, withHelp = 2, notYet = 1)
        assertTrue(log.valid)
        val trials = AwayFromScreen.trials(log, "Word hunt: kitchen", t, "s1", 1_000_000, 60) { "x${n++}" }
        assertEquals(10, trials.size)
        assertTrue(trials.all { it.source == TrialSource.AWAY_FROM_SCREEN && it.gameId == AwayFromScreen.GAME_ID && it.targetId == "t1" })
        val c = Stats.counts(trials)
        assertEquals(listOf(5, 2, 1, 2), listOf(c.correct, c.withHelp, c.notYet, c.unscored))
        assertEquals(10, trials.map { it.id }.toSet().size)
        val s = AwayFromScreen.session("s1", "p1", 1_000_000, log, ScoringMode.THREE, "1.0", "c1")
        assertTrue(s.scored)
        assertEquals("Away from the screen", Games.name(s.gameId))
        assertFalse(AwayFromScreen.session("s2", "p1", 0, AwayFromScreen.Log(4), ScoringMode.THREE, "1.0", "c1").scored)
    }

    @Test fun logsThatDoNotAddUpAreRefused() {
        assertFalse(AwayFromScreen.Log(0).valid)
        assertFalse(AwayFromScreen.Log(3, correct = 3, notYet = 1).valid)
        assertFalse(AwayFromScreen.Log(AwayFromScreen.MAX_LOG_WORDS + 1).valid)
        assertFalse(AwayFromScreen.Log(5, correct = -1).valid)
        assertTrue(AwayFromScreen.trials(AwayFromScreen.Log(0), "x", awayTarget("t", "k"), "s", 0, 0) { "id" }.isEmpty())
    }

    /** Check it works: reports show each logged activity once, newest first, apart from in-app practice figures. */
    @Test fun reportsListLoggedActivitiesSeparately() {
        val t = awayTarget("t1", "k")
        var n = 0
        val day = 86_400_000L
        val base = Dates.dayNumber("2026-12-05") * day
        val a = AwayFromScreen.trials(AwayFromScreen.Log(6, 4, 1, 1), "Routine: Bath time", t, "s1", base, 0) { "a${n++}" }
        val b = AwayFromScreen.trials(AwayFromScreen.Log(3), "Fridge sheet", t, "s2", base + day, 0) { "b${n++}" }
        val logs = AwayFromScreen.logs(a + b)
        assertEquals(listOf("2026-12-06", "2026-12-05"), logs.map { it.day })
        assertEquals(listOf("Fridge sheet", "Routine: Bath time"), logs.map { it.activity })
        assertEquals(6, logs[1].counts.total)
        assertEquals(4, logs[1].counts.correct)

        val html = ReportHtml.build("App", "Alfie", "2026-12-01", "2026-12-07", "2026-12-07", awayPack, listOf(t), emptyList(), emptyList(), away = a + b)
        assertTrue(html.contains("Practice away from the screen"))
        assertTrue(html.contains("Routine: Bath time"))
        val without = ReportHtml.build("App", "Alfie", "2026-12-01", "2026-12-07", "2026-12-07", awayPack, listOf(t), emptyList(), emptyList())
        assertFalse(without.contains("away from the screen"), "the report is unchanged when nothing was logged")

        val csv = Csv.trials("Alfie", a, emptyMap(), "1.0")
        assertTrue(csv.lines().drop(1).filter { it.isNotBlank() }.all { it.contains("Away from the screen") })
    }

    @Test fun lastSessionOnThePlannerIgnoresAwayPractice() {
        var n = 0
        val away = AwayFromScreen.trials(AwayFromScreen.Log(5), "Fridge sheet", awayTarget("t1", "k"), "s1", 1000, 0) { "a${n++}" }
        assertEquals(null, SessionPlanner.lastSession(away))
    }

    /** The colour-in sheet's pictures: edges become dark lines, flat colour becomes white. */
    @Test fun outlineTurnsEdgesIntoDarkLines() {
        val w = 24; val h = 24
        val red = 0xFFE5352B.toInt(); val clear = 0x00000000
        val px = IntArray(w * h) { i -> val x = i % w; val y = i / w; if (x in 6..17 && y in 6..17) red else clear }
        val out = Outline.trace(px, w, h)
        fun grey(x: Int, y: Int) = out[y * w + x] and 0xFF
        assertTrue(out.all { it ushr 24 == 0xFF && (it and 0xFF) == (it shr 8 and 0xFF) }, "opaque grey")
        assertEquals(255, grey(1, 1), "empty background stays white")
        assertEquals(255, grey(12, 12), "flat colour inside becomes white to colour in")
        assertTrue(grey(6, 12) < 100, "the edge is a dark line")
        assertTrue(grey(17, 12) < 100)
    }
}
