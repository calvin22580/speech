package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val pack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

private fun profile(trials: Int = 20, reps: Int = 1, age: AgeBand? = null) =
    Profile("p1", "Amira", "fox", ageBand = age, settings = ProfileSettings(trialsPerGame = trials, repetitions = reps), createdAt = 0, updatedAt = 0)

private fun target(id: String, sound: String, pos: Position, level: Level = Level.WORDS, excluded: Set<String> = emptySet(), weight: Int = 1) =
    Target(id, "p1", sound, pos, level, excludedSounds = excluded, weight = weight, startedAt = 0)

private class MemorySink : TrialSink {
    val trials = LinkedHashMap<String, Trial>()
    override fun write(trial: Trial) { trials[trial.id] = trial }
    override fun rescore(trialId: String, result: Result, scoredAt: Long) {
        trials[trialId] = trials.getValue(trialId).copy(result = result, scoredAt = scoredAt, scoreEdited = true)
    }
}

private fun runner(p: Profile, targets: List<Target>, scored: Boolean, sink: TrialSink = MemorySink(), seed: Int = 1): SessionRunner {
    var n = 0
    val engine = PracticeEngine(pack)
    val session = Session("s1", "ladder", "jungle", 0, scored = scored, scoringMode = ScoringMode.THREE, appVersion = "1.0.0", contentVersion = pack.version, players = listOf(p.id))
    return SessionRunner(session, listOf(Seat(p, engine.sequencer(targets, p.ageBand, emptyList(), Random(seed)))), sink, newId = { "t${++n}" })
}

class ContentTest {
    @Test fun packLoadsAndValidates() {
        assertTrue(pack.items.size > 250)
        assertEquals("en-GB", pack.locale)
        assertTrue(pack.avatars.size >= 24, "PRF-01 needs at least 24 avatars")
    }

    @Test fun derivesPositionsFromTranscription() {
        // Consonants first, then the word's first full vowel ("u" as in duck; the unstressed /ɪ/ is not a target).
        assertEquals(listOf(SoundTarget("b", Position.INITIAL), SoundTarget("t", Position.FINAL), SoundTarget("k", Position.MEDIAL), SoundTarget("u", Position.MEDIAL)), Ipa.deriveTargets("ˈbʌkɪt"))
        // Initial clusters are not singleton targets: "truck" is not a /t/ word, but is /k/ final and an r-cluster word.
        assertEquals(listOf(SoundTarget("k", Position.FINAL), SoundTarget("rclusters", Position.INITIAL), SoundTarget("u", Position.MEDIAL)), Ipa.deriveTargets("trʌk"))
        assertTrue(SoundTarget("sclusters", Position.INITIAL) in Ipa.deriveTargets("spuːn"))
        assertTrue(Ipa.deriveTargets("tʃeə").contains(SoundTarget("ch", Position.INITIAL)))
        assertFailsWith<IllegalArgumentException> { Ipa.deriveTargets("kæɣ") }
    }

    @Test fun derivesClustersAndVowels() {
        fun t(ipa: String) = Ipa.deriveTargets(ipa).map { it.toString() }.toSet()
        assertTrue("lclusters:initial" in t("klɒk"))
        assertTrue("rclusters:initial" in t("treɪn"))
        assertTrue("s3clusters:initial" in t("strɔː"))
        assertFalse("sclusters:initial" in t("strɔː"))
        assertTrue("finalclusters:final" in t("hænd"))
        assertFalse("d:final" in t("hænd"))
        // Vowels: two-symbol and three-symbol vowels are one sound; schwa is never a target.
        assertEquals(setOf("t:initial", "ee:final"), t("tiː"))
        assertEquals(setOf("igh:initial"), t("aɪ"))
        assertTrue("igh:medial" in t("faɪə") || "igh:final" in t("faɪə"))
        assertEquals(setOf("k:initial", "ar:final"), t("kɑː"))
        assertTrue("a:initial" in t("æpəl"))
        assertTrue("oa:final" in t("təmɑːtəʊ") && "ar:medial" in t("təmɑːtəʊ"))
        // Every derived sound is in the pack, and the pack's words carry them.
        for (i in pack.items) for (x in i.targetSet) assertNotNull(pack.soundById[x.sound], "${i.text} ${x.sound}")
        val vowels = pack.sounds.filter { it.vowel }
        assertTrue(vowels.size >= 15)
        for (v in vowels) for (p in v.positionList) assertTrue(pack.items.count { SoundTarget(v.id, p) in it.targetSet } >= 3, "${v.id} ${p.code}")
        for (c in listOf("sclusters", "lclusters", "rclusters", "s3clusters", "finalclusters")) assertTrue(pack.soundById.getValue(c).cluster)
    }

    @Test fun clusterAndVowelTargetsHaveWords() {
        val engine = PracticeEngine(pack)
        for (id in listOf("lclusters", "rclusters", "s3clusters")) assertTrue(engine.itemsFor(target("t", id, Position.INITIAL), null).size >= 5, id)
        assertTrue(engine.itemsFor(target("t", "finalclusters", Position.FINAL), null).size >= 5)
        assertTrue(engine.itemsFor(target("t", "ee", Position.FINAL), null).size >= 5)
        // A cluster target keeps its words when one of its own single sounds is left out.
        val withL = engine.itemsFor(target("t", "lclusters", Position.INITIAL), null).size
        assertEquals(withL, engine.itemsFor(target("t", "lclusters", Position.INITIAL, excluded = setOf("l", "k")), null).size)
        // Phrases avoid the cluster's main sound: no "Look, a…" for l-clusters.
        val stems = engine.carrierStems(target("t", "lclusters", Position.INITIAL, Level.CARRIER))
        assertTrue(stems.none { "l" in it.sounds })
        // Clusters have no "on its own" level; vowels with a sound card do.
        assertFalse(pack.soundById.getValue("rclusters").alone)
        assertTrue(pack.soundById.getValue("ee").alone)
        assertFalse(pack.soundById.getValue("a").alone)
        assertEquals("ŏŏ", pack.symbol("oo_short"))
        assertEquals("k", pack.symbol("k"))
    }

    @Test fun refusesTamperedPack() {
        val bad = File(System.getProperty("contentPack")).readText().replace("\"k:initial\"", "\"k:final\"")
        assertFailsWith<InvalidContentPack> { ContentPack.load(bad) }
        assertFailsWith<InvalidContentPack> { ContentPack.load("{not json") }
    }

    @Test fun ukPositionsOnly() {
        // TGT-02: no final /r/ anywhere in the UK English bank.
        assertTrue(pack.items.none { SoundTarget("r", Position.FINAL) in it.targetSet })
    }
}

class EngineTest {
    private val engine = PracticeEngine(pack)

    @Test fun ac02_initialKWithSExcluded() {
        val t = target("t1", "k", Position.INITIAL, excluded = setOf("s"))
        val items = engine.itemsFor(t, null)
        assertTrue(items.size >= 5)
        for (i in items) {
            assertTrue(SoundTarget("k", Position.INITIAL) in i.targetSet, i.text)
            assertFalse("s" in i.sounds, i.text)
        }
        val seq = engine.sequencer(listOf(t), null, emptyList(), Random(3))
        repeat(60) { assertTrue(seq.next().itemId in items.map { it.id }) }
    }

    @Test fun hiddenItemsAndAgeBand() {
        val t = target("t1", "k", Position.INITIAL)
        val all = engine.itemsFor(t, null)
        val hidden = t.copy(hiddenItemIds = setOf(all.first().id))
        assertEquals(all.size - 1, engine.itemsFor(hidden, null).size)
        assertTrue(engine.itemsFor(t, AgeBand.YOUNG).all { it.syllables <= 2 })
    }

    @Test fun eng02_noRepeatsUntilUsedUpAndNeverTwiceInARow() {
        val t = target("t1", "g", Position.FINAL)
        val n = engine.itemsFor(t, null).size
        val seq = engine.sequencer(listOf(t), null, emptyList(), Random(9))
        val first = List(n) { seq.next().identity }
        assertEquals(n, first.toSet().size)
        var last = first.last()
        repeat(500) {
            val id = seq.next().identity
            assertNotEquals(last, id)
            last = id
        }
    }

    @Test fun ac14_twoTargetsInterleaveEvenly() {
        repeat(20) { seed ->
            val r = runner(profile(20), listOf(target("a", "k", Position.INITIAL), target("b", "s", Position.FINAL)), scored = false, seed = seed)
            val counts = HashMap<String, Int>()
            while (!r.isFinished) {
                val item = r.currentOrNext()
                counts.merge(item.targetId, 1, Int::plus)
                r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0)
            }
            assertTrue(counts.values.all { it in 8..12 }, counts.toString())
        }
    }

    @Test fun extraWeightGivesMore() {
        val r = runner(profile(30), listOf(target("a", "k", Position.INITIAL, weight = 2), target("b", "s", Position.FINAL)), scored = false)
        val counts = HashMap<String, Int>()
        while (!r.isFinished) { counts.merge(r.currentOrNext().targetId, 1, Int::plus); r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0) }
        assertEquals(20, counts["a"]); assertEquals(10, counts["b"])
    }

    @Test fun levelsBuildTheRightText() {
        val carrier = target("c", "k", Position.INITIAL, Level.CARRIER)
        // TGT-09: default stem avoids the target sound: "My ___" contains only /m/.
        assertEquals("my", engine.defaultCarrierStem(carrier).id)
        assertEquals("its", engine.defaultCarrierStem(carrier.copy(excludedSounds = setOf("m"))).id)
        assertEquals("I’ve got an apple", engine.phrase(carrier.copy(carrierStemId = "ivegot"), "apple", "an", null, 0))
        assertEquals("Look, some milk", engine.phrase(carrier.copy(carrierStemId = "look"), "milk", "some", null, 0))
        val two = target("w", "k", Position.INITIAL, Level.TWO_WORD)
        val phrase = engine.phrase(two, "car", "a", null, 0)
        assertTrue(phrase.endsWith(" car") && !phrase.startsWith("pink"))
        val sentence = engine.sequencer(listOf(target("s", "k", Position.INITIAL, Level.SENTENCE)), null, emptyList()).next()
        assertTrue(sentence.display.endsWith(".") || sentence.display.endsWith("?") || sentence.display.endsWith("!"))
        val iso = engine.sequencer(listOf(target("i", "s", Position.INITIAL, Level.ISOLATION)), null, emptyList()).next()
        assertTrue(iso.isSoundCard)
    }

    @Test fun ac03_levelNeverChangesOnItsOwn() {
        val r = runner(profile(20), listOf(target("c", "k", Position.INITIAL, Level.CARRIER)), scored = true)
        while (!r.isFinished) { r.currentOrNext(); r.complete(Result.CORRECT, CompletedBy.ADULT_SCORE, true, 0) }
        assertTrue(r.trials.all { it.level == Level.CARRIER })
    }

    @Test fun poolSizeWarnsUnderFive() {
        // Leaving out every other sound leaves almost no "th" words: the ENG-09 warning case.
        val t = target("t", "th", Position.MEDIAL, excluded = pack.sounds.map { it.id }.filter { it != "th" }.toSet())
        assertTrue(engine.poolSize(t, null, emptyList()) < 5)
    }
}

class SessionTest {
    private val two = listOf(target("a", "k", Position.INITIAL))

    @Test fun ac04_exactlyTheSetNumberOfTrials() {
        for (n in listOf(10, 15, 20, 35, 50)) for (reps in 1..5) {
            val sink = MemorySink()
            val r = runner(profile(n, reps), two, scored = false, sink = sink)
            var steps = 0
            while (!r.isFinished) {
                r.currentOrNext()
                val o = r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0)
                if (o.stepDone) steps++
            }
            assertEquals(n, sink.trials.size, "n=$n reps=$reps")
            assertEquals(r.steps, steps)
            assertTrue(sink.trials.values.all { it.result == Result.UNSCORED }) // AC-05
        }
    }

    @Test fun repetitionsRepeatTheSameItem() {
        val r = runner(profile(20, 3), two, scored = false)
        val a = r.currentOrNext()
        assertEquals("1/3", r.repetitionLabel)
        assertTrue(r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0).repeatSameItem)
        assertEquals(a, r.currentOrNext())
        r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0)
        assertTrue(r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0).stepDone)
        assertEquals(listOf(1, 2, 3), r.trials.map { it.repetitionIndex })
    }

    @Test fun ac06_scoreUndoSkipMatchSummary() {
        val sink = MemorySink()
        val r = runner(profile(10), two, scored = true, sink = sink)
        val script = listOf(Result.CORRECT, Result.WITH_HELP, Result.NOT_YET, Result.SKIPPED, Result.CORRECT, Result.CORRECT, Result.NOT_YET, Result.CORRECT, Result.WITH_HELP, Result.CORRECT)
        for (res in script) {
            r.currentOrNext()
            r.complete(res, CompletedBy.ADULT_SCORE, true, 0)
            r.dismissRetry()
        }
        r.undoLast(Result.NOT_YET) // last CORRECT re-marked
        val logged = Stats.counts(sink.trials.values)
        val summary = r.summary().values.single()
        assertEquals(logged, summary)
        assertEquals(Stats.Counts(10, 4, 2, 3, 1, 0), logged)
        assertTrue(sink.trials.values.last().scoreEdited)
    }

    @Test fun scr07_retryIsAnExtraFlaggedTrial() {
        val sink = MemorySink()
        val r = runner(profile(10), two, scored = true, sink = sink)
        val item = r.currentOrNext()
        r.complete(Result.NOT_YET, CompletedBy.ADULT_SCORE, true, 0)
        assertTrue(r.canRetry)
        assertEquals(item, r.requestRetry())
        r.complete(Result.CORRECT, CompletedBy.ADULT_SCORE, true, 0)
        assertFalse(r.canRetry)
        assertEquals(1, r.countedTrials)
        assertTrue(sink.trials.values.last().isRetry)
        while (!r.isFinished) { r.currentOrNext(); r.complete(Result.CORRECT, CompletedBy.ADULT_SCORE, true, 0) }
        assertEquals(11, sink.trials.size)
    }
}

class StatsTest {
    private fun t(id: String, session: String, day: Long, r: Result, item: String = "car", target: String = "a") = Trial(
        id, session, "p1", target, item, null, item, "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
        result = r, completedBy = CompletedBy.ADULT_SCORE, presentedAt = day, completedAt = day, tzOffsetMin = 0, gameId = "ladder",
    )

    // AC-09 fixed dataset, hand-checked: 117 correct, 36 with help, 27 not yet, 4 skipped, 456 unscored.
    private val dataset: List<Trial> = buildList {
        var i = 0
        fun add(r: Result, n: Int) = repeat(n) { add(t("t${i++}", "s${i % 32}", 1_800_000_000_000L + (i % 18) * 86_400_000L, r)) }
        add(Result.CORRECT, 117); add(Result.WITH_HELP, 36); add(Result.NOT_YET, 27); add(Result.SKIPPED, 4); add(Result.UNSCORED, 456)
    }

    @Test fun ac09_percentagesMatchHandChecked() {
        val c = Stats.counts(dataset)
        assertEquals(640, c.total); assertEquals(180, c.scored)
        assertEquals("65%", Stats.whole(c.pctCorrect())); assertEquals("20%", Stats.whole(c.pctWithHelp())); assertEquals("15%", Stats.whole(c.pctNotYet()))
        assertEquals("65.0", Stats.oneDp(c.pctCorrect())); assertEquals("20.0", Stats.oneDp(c.pctWithHelp())); assertEquals("15.0", Stats.oneDp(c.pctNotYet()))
        assertEquals(18, Stats.practiceDays(dataset)); assertEquals(32, Stats.sessions(dataset))
    }

    @Test fun roundingHalfUpAndNothingScored() {
        assertEquals("67%", Stats.whole(Stats.pct(2, 3)))
        assertEquals("33.3", Stats.oneDp(Stats.pct(1, 3)))
        assertNull(Stats.pct(0, 0)); assertEquals("–", Stats.whole(null))
    }

    @Test fun reviewFlag() {
        val good = (0 until 3).flatMap { s -> List(10) { i -> t("g$s$i", "s$s", s * 100L + i, if (i < 8) Result.CORRECT else Result.NOT_YET) } }
        assertTrue(Stats.readyForReview(good))
        val short = good.drop(1)
        assertFalse(Stats.readyForReview(short))
    }

    @Test fun wordLevelNeedsThreeScored() {
        val rows = Stats.wordLevel(listOf(t("1", "s", 0, Result.CORRECT, "car"), t("2", "s", 0, Result.NOT_YET, "car"), t("3", "s", 0, Result.NOT_YET, "car"), t("4", "s", 0, Result.CORRECT, "cat")))
        assertEquals(listOf("car"), rows.map { it.item })
    }

    @Test fun listeningIsKeptApartFromTalking() {
        val all = listOf(
            t("1", "s", 0, Result.CORRECT, "car", "listen:k:initial"), t("2", "s", 0, Result.NOT_YET, "car", "listen:k:initial"),
            t("3", "s", 0, Result.CORRECT, "car", "listen:k:initial"), t("4", "s", 0, Result.CORRECT, "tea", "listen:t:initial"),
            t("5", "s", 0, Result.CORRECT, "k", "listen:k:alone"), t("6", "s", 0, Result.CORRECT, "cat", "a"),
        )
        // Three listening goes on "car" are not three scored tries at saying it.
        assertEquals(emptyList<Stats.WordRow>(), Stats.wordLevel(all))
        val rows = Stats.listening(all)
        assertEquals(listOf("k:alone", "k:initial", "t:initial"), rows.map { it.soundId + ":" + it.place })
        assertEquals(3, rows[1].counts.scored)
        assertEquals(2, rows[1].counts.correct)
        assertNull(ListeningRules.parts("a"))
        assertNull(ListeningRules.parts("listen:k:nowhere"))
    }

    @Test fun datesAndWeeks() {
        assertEquals("2027-02-03", Dates.localDay(1_801_669_330_000L, 0))
        assertEquals("15:42:10", Dates.localTime(1_801_669_330_000L, 0))
        assertEquals("2027-02-01", Dates.weekStart("2027-02-03"))
        assertEquals("2024-03-01", Dates.addDays("2024-02-28", 2))
        // Practice day uses local time (TEC-15): 23:30 UTC is the next day at UTC+1.
        assertEquals("2027-02-04", Dates.localDay(1_801_697_400_000L, 60))
    }
}

class ExportTest {
    @Test fun csvMatchesAppendixB() {
        val tr = Trial("t-000101", "s-000017", "p1", "a", "W0001", null, "car, red", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
            result = Result.CORRECT, completedBy = CompletedBy.ADULT_SCORE, presentedAt = 1_801_669_330_000L, completedAt = 1_801_669_330_000L, tzOffsetMin = 0, gameId = "ladder")
        val s = Session("s-000017", "ladder", "jungle", 0, scored = true, scoringMode = ScoringMode.THREE, appVersion = "1.0.0", contentVersion = "x", players = listOf("p1"))
        val csv = Csv.trials("Amira", listOf(tr), mapOf(s.id to s), "1.0.0").removePrefix("﻿").lines()
        assertEquals("trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,prompt_mode,model_played,repetition,retry,result,scored,players,app_version", csv[0])
        assertEquals("t-000101,s-000017,Amira,2027-02-03,15:42:10,2027-02-03T15:42:10Z,Ladder Climb,k,initial,words,\"car, red\",listen_and_copy,yes,1,no,correct,yes,1,1.0.0", csv[1])
        val sum = Csv.summary("Amira", "2027-01-01", "2027-01-31", listOf(target("a", "k", Position.INITIAL)), listOf(tr)).removePrefix("﻿").lines()
        assertEquals("Amira,2027-01-01,2027-01-31,k,initial,words,1,1,1,0,0,0,100.0,0.0,0.0,1,1", sum[1])
    }

    @Test fun namesCanBeHidden() {
        val p = profile().copy(nickname = "Amira Khan")
        assertEquals("AK", displayName(p, NameMode.INITIALS))
        assertTrue(displayName(p, NameMode.CODE).startsWith("C-"))
    }

    @Test fun reportHasDisclaimer() {
        val html = ReportHtml.build("Speech Practice", "Amira", "2027-01-01", "2027-01-31", "2027-02-01", pack, listOf(target("a", "k", Position.INITIAL)), emptyList(), emptyList())
        assertTrue(ReportHtml.DISCLAIMER in html)
    }
}

class GamesTest {
    @Test fun gam02_ladderLandsOnTopOnTheLastRoll() {
        for (steps in 2..50) repeat(5) { seed ->
            val plan = LadderPlan.create(steps, Random(seed))
            assertEquals(steps, plan.rolls.size)
            assertTrue(plan.rolls.all { it in 1..6 })
            assertEquals(plan.squares, plan.path.last())
            assertTrue(plan.path.dropLast(1).all { it < plan.squares }, "reached the top early: $steps")
            val before = listOf(0) + plan.path.dropLast(1)
            assertTrue(before.zip(plan.rolls).count { (p, d) -> (p + d) in plan.slides } <= 1, "slides should be rare: $steps")
        }
    }

    @Test fun ladderSharedBoardHasOneWinner() {
        for (turns in listOf(listOf(10, 10), listOf(7, 7, 6), listOf(5, 5, 5, 5), listOf(3, 2))) repeat(5) { seed ->
            for (w in turns.indices) {
                val plans = LadderPlan.createShared(turns, w, Random(seed))
                assertEquals(turns.size, plans.size)
                plans.forEachIndexed { i, p ->
                    assertEquals(plans[w].squares, p.squares)
                    assertEquals(turns[i], p.rolls.size)
                    assertTrue(p.rolls.all { it in 1..6 })
                    if (i == w) assertEquals(p.squares, p.path.last()) else assertTrue(p.path.all { it < p.squares }, "only the winner reaches the top")
                    // Every landing follows the board's own ladders, slides and presents.
                    var pos = 0
                    p.rolls.zip(p.path).forEach { (d, q) ->
                        val raw = pos + d
                        assertEquals(p.ladders[raw] ?: p.slides[raw] ?: p.presents[raw] ?: raw, q)
                        pos = q
                    }
                }
            }
        }
    }

    @Test fun pairsTakesTwoCardsPerTurnAndRunsUntilTheGameEndsIt() {
        val sink = MemorySink()
        val a = profile()
        val seats = listOf(Seat(a, PracticeEngine(pack).sequencer(listOf(target("a", "k", Position.INITIAL)), a.ageBand, emptyList(), Random(1))),
            Seat(a, PracticeEngine(pack).sequencer(listOf(target("a", "k", Position.INITIAL)), a.ageBand, emptyList(), Random(2)), guest = true))
        val session = Session("s1", "pairs", "jungle", 0, scored = false, scoringMode = ScoringMode.THREE, appVersion = "1.0.0", contentVersion = pack.version, players = listOf(a.id))
        var n = 0
        val r = SessionRunner(session, seats, sink, newId = { "t${++n}" })
        r.stepsPerTurn = 2
        r.openEnded = true
        val order = ArrayList<Int>()
        repeat(60) {
            order.add(r.seatIndex)
            r.currentOrNext()
            if (r.turnIsLogged) r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, false, 0) else r.completeUnlogged()
        }
        assertEquals(listOf(0, 0, 1, 1, 0, 0, 1, 1), order.take(8))
        assertFalse(r.isFinished, "an open-ended game does not stop at the practice amount")
        r.finishNow()
        assertTrue(r.isFinished)
    }

    @Test fun digLayout() {
        assertEquals(listOf(2 to 5), DigLayout.beaches(10))
        assertEquals(listOf(4 to 5), DigLayout.beaches(20))
        assertEquals(listOf(5 to 6), DigLayout.beaches(30))
        assertEquals(listOf(5 to 6, 4 to 5), DigLayout.beaches(50))
        assertEquals(2, RocketRules.rockets(20))
    }

    @Test fun rewardsForEffort() {
        val rules = RewardRules(pack)
        var s = RewardState("p1")
        val r1 = rules.applyGame(s, 20, finished = true, todayTrials = 20, dailyGoal = 60, today = "2027-01-01")
        assertEquals(20, r1.state.stars); assertEquals(1, r1.state.stickers.size); assertNull(r1.goalSticker)
        s = r1.state
        repeat(4) { s = rules.applyGame(s, 20, true, 60, 60, "2027-01-01").state }
        assertEquals(2, rules.worldsUnlocked(s)) // RWD-03: new world after 5 games
        assertEquals(1, s.goalDays.size) // goal sticker once per day
        val stickers = s.stickers.filter { it !in pack.goalStickers }
        assertEquals(stickers.size, stickers.toSet().size) // no duplicates until the pack is complete
        val quit = rules.applyGame(s, 7, finished = false, 0, 60, "2027-01-02")
        assertEquals(s.stars + 7, quit.state.stars); assertNull(quit.sticker)
    }

    @Test fun wordLengthTicks() {
        val engine = PracticeEngine(pack)
        val t = target("t1", "k", Position.INITIAL)
        val counts = engine.syllableCounts(t)
        assertEquals(engine.itemsFor(t, null).size, counts.values.sum())
        // The age band only sets the starting ticks; the adult's ticks win.
        assertEquals(setOf(1, 2), engine.syllables(t, AgeBand.YOUNG))
        val long = t.copy(syllables = setOf(3, 4))
        val items = engine.itemsFor(long, AgeBand.YOUNG)
        assertEquals((counts[3] ?: 0) + (counts[4] ?: 0), items.size)
        assertTrue(items.all { it.syllables >= 3 })
        // A sound in the middle of a word can't be in a one-syllable word.
        assertEquals(null, engine.syllableCounts(target("m", "k", Position.MEDIAL))[1])
    }

    @Test fun carrierPhrasesMixAndRespectSounds() {
        val engine = PracticeEngine(pack)
        val t = target("c", "t", Position.INITIAL, Level.CARRIER)
        val stems = engine.carrierStems(t)
        // No target sound and no partner sound (t/d) in the phrase.
        assertTrue(stems.none { "t" in it.sounds || "d" in it.sounds }, stems.toString())
        assertTrue(stems.any { it.id == "thisismy" } && stems.any { it.id == "theres" } && stems.any { it.id == "ihave" })
        val seq = engine.sequencer(listOf(t), null, emptyList(), Random(5))
        val seen = HashSet<String>()
        var last = ""
        repeat(200) {
            val item = seq.next()
            val opener = item.display.removeSuffix(item.word).trim().removeSuffix(" a").removeSuffix(" an").removeSuffix(" some")
            assertNotEquals(last, opener, "same phrase twice in a row")
            last = opener
            seen.add(opener)
            assertNotNull(item.stemIcon)
            assertFalse(pack.itemById.getValue(item.itemId!!).plural)
        }
        assertTrue(seen.size >= 4, seen.toString())
        // "Same phrase every time".
        val fixed = engine.sequencer(listOf(t.copy(carrierStemId = "icansee")), null, emptyList(), Random(5))
        repeat(20) { assertTrue(fixed.next().display.startsWith("I can see ")) }
        // A phrase is only used with words it suits: "I want a…" is not used for body parts.
        assertTrue(engine.carrierStems(t, "body").none { it.id == "iwant" })
    }

    @Test fun twoWordPhrasesVary() {
        val engine = PracticeEngine(pack)
        val t = target("w", "k", Position.INITIAL, Level.TWO_WORD)
        val mods = engine.modifiers(t)
        assertTrue(mods.none { it.text in setOf("pink", "big", "green", "grey") }) // k and its partner g are left out
        assertTrue(mods.any { it.after } && mods.any { !it.after })
        val seq = engine.sequencer(listOf(t), null, emptyList(), Random(2))
        var last: String? = null
        var before = 0
        var after = 0
        repeat(100) {
            val item = seq.next()
            val mod = if (item.display.startsWith(item.word + " ")) { after++; item.display.removePrefix(item.word + " ") } else { before++; item.display.removeSuffix(" " + item.word) }
            assertNotEquals(last, mod)
            last = mod
            assertNotNull(item.effect)
            val src = pack.itemById.getValue(item.itemId!!)
            assertTrue(src.article == "a" || src.article == "an")
        }
        assertTrue(before > 10 && after > 10)
    }

    @Test fun hidingAWordMidGame() {
        val r = runner(profile(20), listOf(target("a", "g", Position.FINAL)), scored = false)
        val first = r.currentOrNext()
        assertTrue(r.hideCurrentItem())
        r.complete(Result.SKIPPED, CompletedBy.ADULT_SCORE, false, 0)
        while (!r.isFinished) {
            assertNotEquals(first.identity, r.currentOrNext().identity)
            r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0)
        }
    }

    @Test fun stickerLimitsAndBook() {
        val rules = RewardRules(pack)
        var s = RewardState("p1")
        val won = (1..5).map { rules.applyGame(s, 10, true, 10, 60, "2027-01-01").also { r -> s = r.state }.sticker }
        assertEquals(3, won.count { it != null }) // first three games of the day
        assertNotNull(rules.applyGame(s, 10, true, 10, 60, "2027-01-02").sticker)
        assertEquals(s.stickers, StickerBook.tray(s))
        s = s.copy(placements = listOf(StickerPlacement(s.stickers[0], 0.5f, 0.5f, 0)))
        assertEquals(s.stickers.drop(1), StickerBook.tray(s))
        assertEquals(1, StickerBook.pagesOpen(s))
        s = s.copy(placements = List(StickerBook.PAGE_CAPACITY) { StickerPlacement("x", 0.5f, 0.5f, 0) })
        assertEquals(2, StickerBook.pagesOpen(s))
    }

    @Test fun pinTriesShareTheWait() {
        var now = 0L
        val gate = AdultGate(Random(1)) { now }
        repeat(3) { assertFalse(gate.attempt(false)) }
        assertFalse(gate.attempt(true)); assertTrue(gate.secondsLocked > 0)
        now += 30_001
        assertTrue(gate.attempt(true))
    }

    @Test fun gateLocksAfterThreeFailures() {
        var now = 0L
        val gate = AdultGate(Random(1)) { now }
        val q = gate.newQuestion()
        assertTrue(q.text.startsWith("Type the answer:"))
        assertNotEquals(q, gate.newQuestion())
        repeat(3) { assertFalse(gate.check(q, "999")) }
        assertFalse(gate.check(q, q.answer.toString())) // locked
        now += 30_001
        assertTrue(gate.check(q, q.answer.toString()))
    }

    @Test fun practiceDays() {
        val now = 20_000L * 86_400_000L + 9 * 3_600_000L // 09:00 UTC on day 20000
        fun d(back: Int) = Dates.localDay(now - back * 86_400_000L, 0)
        val days = setOf(d(1), d(2), d(3), d(5))
        assertEquals(3, PracticeDays.inARow(days, now, 0)) // today not yet practised: the run up to yesterday still counts
        assertEquals(4, PracticeDays.inARow(days + d(0), now, 0))
        assertEquals(0, PracticeDays.inARow(setOf(d(2)), now, 0))
        assertEquals(listOf(false, true, false, true, true, true, false), PracticeDays.lastWeek(days, now, 0))
        assertEquals("Practised on 4 of the last 7 days, 3 days in a row", PracticeDays.summary(days, now, 0))
        assertEquals("No practice in the last 7 days", PracticeDays.summary(emptySet(), now, 0))
    }

    @Test fun homeProgrammeCode() {
        val plan = HomeProgramme(
            listOf(ProgrammeTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY), ProgrammeTarget("s", Position.FINAL, Level.TWO_WORD, PromptMode.SAY_IT_YOURSELF)),
            daysPerWeek = 4, trialsPerGame = 30, repetitions = 3, note = "5 minutes after tea.\n100% effort!",
        )
        val code = plan.encode()
        assertTrue(code.startsWith("SP1-"))
        assertEquals(plan, HomeProgramme.decode(code))
        // Pasted from a message with words around it and a line break in the middle.
        val messy = "Here is the plan: " + code.substring(0, 20) + "\n " + code.substring(20) + " thanks"
        assertEquals(plan, HomeProgramme.decode(messy))
        assertNull(HomeProgramme.decode("hello"))
        assertNull(HomeProgramme.decode("SP1-!!!!."))
        // A fixed code, so both platforms are known to read the same thing.
        assertEquals("SP1-djEKZGF5cz01CndvcmRzPTIwCnJlcHM9MQp0PWsvaW5pdGlhbC93b3Jkcy9saXN0ZW5fYW5kX2NvcHk.",
            HomeProgramme(listOf(ProgrammeTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY))).encode())
        assertEquals("Practised on 4 of the last 7 days (aim: 5), 3 days in a row", PracticeDays.summary(
            (1..5).filter { it != 4 }.map { Dates.localDay(20_000L * 86_400_000L - it * 86_400_000L, 0) }.toSet(), 20_000L * 86_400_000L, 0, 5))
    }

    @Test fun entitlements() {
        val trial = Entitlements(FeatureFlags(enforceTrial = true), emptyList())
        assertFalse(trial.canAddProfile(1)); assertFalse(trial.canPlay("pairs"))
        val full = Entitlements(FeatureFlags(enforceTrial = true), listOf(Entitlement("full", "store")))
        assertTrue(full.canAddProfile(3) && full.canPlay("pairs") && full.canTarget("th"))
        assertFalse(full.canAddProfile(4))
        assertEquals(Plan.FAMILY, full.plan)
        val therapist = Entitlements(FeatureFlags(enforceTrial = true), listOf(Entitlement(Plans.entitlementType(Plans.planFor(Plans.THERAPIST_PRODUCT)), "store")))
        assertTrue(therapist.canAddProfile(100) && therapist.isTherapist)
        val lapsed = Entitlements(FeatureFlags(enforceTrial = true), listOf(Entitlement("family", "store", 10)), clock = { 20 })
        assertEquals(Plan.FREE, lapsed.plan)
        assertTrue(Entitlements(FeatureFlags(), emptyList()).isTherapist)
    }
}

class DemoDataTest {
    private fun make(seed: Int): Pair<List<Target>, DemoData.History> {
        var n = 0
        val now = 1_767_225_600_000L // 2026-01-01T00:00Z
        val targets = DemoData.targets(pack, "demo", now - 40 * 86_400_000L) { "id${++n}" }
        val h = DemoData.history("demo", targets, PracticeEngine(pack), null, now, 60, "1.0.0", pack.version, { "id${++n}" }, random = Random(seed))
        return targets to h
    }

    @Test fun demoHistoryLooksLikeRealPractice() {
        val (targets, h) = make(7)
        assertEquals(2, targets.size)
        assertTrue(targets.all { it.level == Level.WORDS && it.position == Position.INITIAL })
        assertTrue(h.sessions.size >= 15, "about four weeks of games")
        assertTrue(h.trials.all { t -> h.sessions.any { it.id == t.sessionId } })
        assertTrue(h.trials.all { t -> targets.any { it.id == t.targetId } })
        // Every trial is in the past, before "today" in the given time zone.
        assertTrue(h.trials.all { it.localDay < "2026-01-01" })
        assertEquals(h.trials.size, h.trials.map { it.id }.toSet().size)
        // Scored sessions have adult scores; the others are unscored child taps.
        val scored = h.sessions.filter { it.scored }.map { it.id }.toSet()
        assertTrue(scored.isNotEmpty())
        assertTrue(h.trials.filter { it.sessionId in scored }.all { it.result.isScored && it.completedBy == CompletedBy.ADULT_SCORE })
        assertTrue(h.trials.filter { it.sessionId !in scored }.all { it.result == Result.UNSCORED })
    }

    @Test fun demoAccuracyImprovesOverTime() {
        val (_, h) = make(11)
        val scored = h.trials.filter { it.result.isScored }.sortedBy { it.completedAt }
        val half = scored.size / 2
        val early = Stats.counts(scored.take(half)).pctCorrect()!!
        val late = Stats.counts(scored.drop(half)).pctCorrect()!!
        assertTrue(late > early, "late $late should beat early $early")
    }

    @Test fun groupPlayTakesTurnsAndGrownUpsAreNotLogged() {
        val a = profile(12)
        val b = a.copy(id = "p2", nickname = "Ben")
        val engine = PracticeEngine(pack)
        val sink = MemorySink()
        var n = 0
        val seqA = engine.sequencer(listOf(target("a", "k", Position.INITIAL)), null, emptyList(), Random(1))
        val seqB = engine.sequencer(listOf(target("b", "s", Position.FINAL).copy(profileId = "p2")), null, emptyList(), Random(2))
        val session = Session("s1", "ladder", "jungle", 0, scored = false, scoringMode = ScoringMode.THREE, appVersion = "1.0.0", contentVersion = pack.version, players = listOf("p1", "p2"))
        val r = SessionRunner(session, listOf(Seat(a, seqA), Seat(b, seqB), Seat(a, seqA, guest = true)), sink, newId = { "t${++n}" })
        val order = ArrayList<Int>()
        while (!r.isFinished) {
            order.add(r.seatIndex)
            r.currentOrNext()
            if (!r.turnIsLogged) assertTrue(r.completeUnlogged()) else r.complete(Result.UNSCORED, CompletedBy.CHILD_TAP, true, 0)
        }
        // Twelve turns, shared in order between two children and a grown-up.
        assertEquals(List(12) { it % 3 }, order)
        assertEquals(r.steps, r.stepsDone)
        assertEquals(4, r.countedFor("p1")); assertEquals(4, r.countedFor("p2"))
        assertEquals(8, r.trials.size)
        assertTrue(r.trials.filter { it.profileId == "p2" }.all { it.soundId == "s" && it.seat == 1 })
        // A shared board mixes both children's words, and a child saying another child's word is not logged.
        val r2 = SessionRunner(session, listOf(Seat(a, seqA), Seat(b, seqB)), sink, newId = { "u${++n}" })
        val board = r2.drawBoard(4)
        assertEquals(listOf("a", "b", "a", "b"), board.map { it.targetId })
        r2.present(board[1])
        assertFalse(r2.turnIsLogged)
        assertTrue(r2.completeUnlogged())
        assertEquals(1, r2.seatIndex)
        r2.present(board[1])
        assertTrue(r2.turnIsLogged)
    }

    @Test fun voiceGateOpensOnSpeechThenAPause() {
        val g = VoiceGate()
        fun run(levels: List<Pair<Float, Int>>): Boolean { var done = false; for ((db, n) in levels) repeat(n) { if (g.feed(db, 50)) done = true }; return done }
        // A quiet room, then a short bump: not a voice.
        assertFalse(run(listOf(-55f to 8, -20f to 2, -55f to 20)))
        assertFalse(g.heard)
        // A word (about half a second), then a pause.
        assertFalse(run(listOf(-22f to 10)))
        assertTrue(g.heard)
        assertTrue(run(listOf(-55f to 10)))
        // A noisy room needs a louder voice, but a voice still opens it.
        g.reset()
        assertFalse(run(listOf(-34f to 8, -30f to 20)))
        assertTrue(run(listOf(-12f to 8, -34f to 10)))
    }

    @Test fun vehiclesUnlockEveryTwoHundredWords() {
        assertEquals(0, VehicleRules.unlocked(199))
        assertEquals(1, VehicleRules.unlocked(200))
        assertEquals(11, VehicleRules.unlocked(2200))
        assertEquals(11, VehicleRules.unlocked(9999))
        assertEquals(0, VehicleRules.paintsUnlocked(2399))
        assertEquals(1, VehicleRules.paintsUnlocked(2400))
        assertEquals(0, VehicleRules.backgroundsUnlocked(2400))
        assertEquals(1, VehicleRules.backgroundsUnlocked(2600))
        assertEquals(2, VehicleRules.paintsUnlocked(2800))
        assertEquals(50, VehicleRules.wordsToNext(150))
        assertEquals(null, VehicleRules.wordsToNext(2200 + 200 * 20))
    }

    @Test fun newMapLooksAtFiveNineAndThirteenHundredWords() {
        assertEquals(listOf(0), VehicleRules.mapLooks(499))
        assertEquals(listOf(0, 5), VehicleRules.mapLooks(500))
        assertEquals(listOf(0, 5, 6), VehicleRules.mapLooks(900))
        assertEquals(listOf(0, 5, 6, 7), VehicleRules.mapLooks(1300))
        assertEquals(listOf(0, 5, 6, 7, 1), VehicleRules.mapLooks(2600))
        assertEquals(listOf(0, 5, 6, 7, 1, 2, 3, 4), VehicleRules.mapLooks(99999))
        assertEquals(500, VehicleRules.wordsForLook(5))
        assertEquals(1300, VehicleRules.wordsForLook(7))
        assertEquals(2600, VehicleRules.wordsForLook(1))
        assertEquals(50, VehicleRules.wordsToNext(450)) // the Autumn map comes before the next vehicle at 600
        assertEquals(100, VehicleRules.wordsToNext(500))
    }

    @Test fun caterpillarAsksEveryTwentyParts() {
        assertEquals(listOf(20, 40, 60, 80, 100, 120, 140), (1..200).filter { CaterpillarRules.asksAt(it) })
        assertEquals(150, CaterpillarRules.TAIL_AT)
    }

    @Test fun soundTowerClimbsTheLevels() {
        val engine = PracticeEngine(pack)
        val t = target("t1", "k", Position.INITIAL, Level.WORDS)
        val cat = pack.items.first { it.text == "cat" }
        val base = PracticeItem(cat.id, null, t.id, "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, "cat", "cat", cat.image)
        val floors = TowerRules.floors(engine, pack, t, base, Random(1))
        // Sound on its own (k has a sound card), word, two words, a phrase and a sentence.
        assertEquals(listOf(Level.ISOLATION, Level.WORDS, Level.TWO_WORD, Level.CARRIER, Level.SENTENCE), floors.map { it.level })
        assertTrue(floors[0].isSoundCard)
        assertEquals("cat", floors[1].display)
        assertTrue(floors[2].display.split(" ").contains("cat") && floors[2].display != "cat")
        assertEquals(cat.sentence, floors[4].display)
        // The child's own level is saved under the target; the others are kept apart.
        assertEquals("t1", floors[1].targetId)
        assertEquals("t1@two_word", floors[2].targetId)
        assertEquals(Level.TWO_WORD, TowerRules.levelOf(floors[2].targetId))
        assertNull(TowerRules.levelOf("t1"))
        assertNull(TowerRules.levelOf("listen:k:initial"))
        assertEquals("t1", TowerRules.baseTargetId(floors[2].targetId))
        // A cluster has no "on its own" floor.
        val tr = target("t2", "rclusters", Position.INITIAL)
        val train = pack.items.first { it.text == "train" }
        val trainBase = base.copy(itemId = train.id, targetId = "t2", soundId = "rclusters", word = "train", display = "train", image = train.image)
        assertEquals(Level.WORDS, TowerRules.floors(engine, pack, tr, trainBase, Random(1)).first().level)
        // The listening floor: the word's own sound and one other sound that is not in the word.
        repeat(10) { i ->
            val (heard, choices) = TowerRules.listenStep(pack, t, base, Random(i))!!
            assertEquals("listen:k:initial", heard.targetId)
            assertEquals(2, choices.size)
            assertTrue("k" in choices)
            assertTrue(choices.none { it != "k" && it in cat.sounds })
        }
        assertEquals("g", TowerRules.listenStep(pack, t, base, Random(1))!!.second.first { it != "k" }) // k's partner sound
        val (_, rChoices) = TowerRules.listenStep(pack, tr, trainBase, Random(2))!!
        assertTrue(rChoices.all { pack.soundById.getValue(it).cluster })
        // A target practised as a sound on its own climbs from the sound card through a word with the sound.
        val iso = target("t3", "k", Position.INITIAL, Level.ISOLATION)
        val card = PracticeItem(null, null, "t3", "k", Position.INITIAL, Level.ISOLATION, PromptMode.LISTEN_AND_COPY, "Coughing", "k", "x", isSoundCard = true)
        val word = TowerRules.baseWord(engine, iso, card, null, Random(3))
        assertFalse(word.isSoundCard)
        assertTrue(pack.itemById.getValue(word.itemId!!).targetSet.any { it.sound == "k" && it.position == Position.INITIAL })
        val isoFloors = TowerRules.floors(engine, pack, iso, word, Random(3))
        assertEquals("t3", isoFloors[0].targetId)
        assertEquals("t3@words", isoFloors[1].targetId)
        assertEquals(base, TowerRules.baseWord(engine, t, base, null, Random(3)))
        // Opens at 500 words; it is a game like the others.
        assertFalse(TowerRules.unlocked(499))
        assertTrue(TowerRules.unlocked(500))
        assertEquals("Sound Tower", Games.name("tower"))
        // The tower's other levels and its listening floor count as this child's own practice.
        val seq = engine.sequencer(listOf(t), null, emptyList())
        assertTrue(seq.owns("t1@sentence"))
        assertTrue(seq.owns("listen:k:initial"))
        assertFalse(seq.owns("listen:s:initial"))
        assertFalse(seq.owns("other@sentence"))
        // Other levels are reported apart from the target's own scores.
        val now = 1_700_000_000_000L
        fun trial(id: String, targetId: String, level: Level, r: Result) = Trial(id, "s", "p1", targetId, cat.id, null, "cat", "k", Position.INITIAL, level,
            PromptMode.LISTEN_AND_COPY, true, result = r, completedBy = CompletedBy.ADULT_SCORE, presentedAt = now, completedAt = now, tzOffsetMin = 0, gameId = "tower")
        val trials = listOf(trial("a", "t1", Level.WORDS, Result.CORRECT), trial("b", "t1@sentence", Level.SENTENCE, Result.NOT_YET), trial("c", "t1@sentence", Level.SENTENCE, Result.CORRECT))
        val rows = Stats.otherLevels(trials)
        assertEquals(1, rows.size)
        assertEquals(Level.SENTENCE, rows[0].level)
        assertEquals(2, rows[0].counts.scored)
        val html = ReportHtml.build("App", "Amira", "2023-11-14", "2023-11-14", "2023-11-14", pack, listOf(t), trials, emptyList())
        assertTrue("Sound Tower: other levels" in html)
    }

    @Test fun sillySentencesUseRealSubjectsAndPlaces() {
        assertEquals(SillyRules.WHO, SillyRules.box("cat", "animals", false))
        assertEquals(SillyRules.WHO, SillyRules.box("pirate", "fantasy", false))
        assertEquals(null, SillyRules.box("hug", "people", false))
        assertEquals(null, SillyRules.box("Thursday", "school", false))
        assertEquals(SillyRules.WHAT, SillyRules.box("witches", "fantasy", true))
        assertEquals(SillyRules.WHERE, SillyRules.box("castle", "places", false))
        assertEquals(SillyRules.WHERE, SillyRules.box("kitchen", "home", false))
        assertEquals(SillyRules.WHAT, SillyRules.box("statue", "places", false))
        assertEquals(SillyRules.WHAT, SillyRules.box("sock", "clothes", false))
        assertEquals("a big apple", SillyRules.describe("an apple", "big"))
        assertEquals("an orange sock", SillyRules.describe("a sock", "orange"))
        assertEquals("next to the tiny castle", SillyRules.describe("next to the castle", "tiny"))
        assertEquals("shiny grandma", SillyRules.describe("grandma", "shiny"))
        assertEquals("The cat is hugging a pink sock on the moon.", SillyRules.sentence(listOf("the cat", "is hugging", "a sock", "on the moon"), "pink", 2))
        assertEquals("The cat is hugging.", SillyRules.sentence(listOf("the cat", "is hugging", null, null), null, 2))
    }

    @Test fun listeningPlanAndChoices() {
        val plan = ListeningPlan(listOf("k", "t", "s", "sh"), setOf("alone", "initial"), 3, true)
        assertEquals(plan, ListeningPlan.decode(plan.encode()))
        assertEquals(false, ListeningPlan.decode(null).ready)
        assertEquals(false, ListeningPlan(listOf("k")).ready)
        val targets = ListeningRules.targets(plan, "p", 0)
        assertEquals(8, targets.size)
        assertEquals(Level.ISOLATION, targets.first().level)
        assertEquals(setOf("t", "s", "sh"), targets.first().excludedSounds)
        assertEquals(true, ListeningRules.isListening(targets.first().id))
        // The choices come in a new order each time, so the right one is not always in the same place.
        val firsts = HashSet<String>()
        repeat(40) { i ->
            val shown = ListeningRules.options(plan, "s", kotlin.random.Random(i))
            assertEquals(3, shown.size)
            assertEquals(true, "s" in shown)
            assertEquals(3, shown.toSet().size)
            firsts.add(shown.first())
        }
        assertTrue(firsts.size >= 3)
        assertEquals(setOf("k", "t"), ListeningRules.options(ListeningPlan(listOf("k", "t"), choices = 5), "t", kotlin.random.Random(1)).toSet())
    }

    @Test fun listeningSoundsComeInARandomOrder() {
        val plan = ListeningPlan(listOf("k", "t"), setOf("initial"), 2, true)
        val seq = PracticeEngine(pack).sequencer(ListeningRules.targets(plan, "p", 0), null, emptyList(), Random(7))
        assertTrue(seq.randomOrder)
        val order = List(60) { seq.next().soundId }
        // Not simply taking turns, never more than three the same in a row, and both sounds come up.
        assertTrue(order.zipWithNext().any { (a, b) -> a == b })
        assertTrue(order.windowed(4).none { w -> w.toSet().size == 1 })
        assertEquals(setOf("k", "t"), order.toSet())
        // Talking targets keep taking turns as before.
        assertFalse(PracticeEngine(pack).sequencer(listOf(target("a", "k", Position.INITIAL), target("b", "t", Position.INITIAL)), null, emptyList()).randomOrder)
    }

    @Test fun listeningWithAdultScoring() {
        val plan = ListeningPlan(listOf("k", "t"), setOf("initial"), 2, save = false)
        val sink = MemorySink()
        val p = profile(trials = 10)
        val seq = PracticeEngine(pack).sequencer(ListeningRules.targets(plan, "p1", 0), null, emptyList(), Random(3))
        val session = Session("s1", "balloon", "t", 0, scored = true, scoringMode = ScoringMode.THREE, appVersion = "1", contentVersion = "1", players = listOf("p1"))
        val r = SessionRunner(session, listOf(Seat(p, seq)), sink, tzOffsetMin = { 0 }, newId = { java.util.UUID.randomUUID().toString() })
        r.currentOrNext()
        // The grown-up's "With help" is saved even though the plan does not save automatic answers, and it can be changed.
        assertTrue(r.completeListening(Result.WITH_HELP, CompletedBy.ADULT_SCORE, save = true, presentedAt = 0))
        val t = sink.trials.values.single()
        assertEquals(Result.WITH_HELP, t.result)
        assertTrue(ListeningRules.isListening(t.targetId))
        assertNotNull(r.lastScored)
        r.undoLast(Result.CORRECT)
        assertEquals(Result.CORRECT, sink.trials.values.single().result)
        assertEquals(1, Stats.listening(sink.trials.values.toList()).single().counts.withHelp + Stats.listening(sink.trials.values.toList()).single().counts.correct)
    }
}
