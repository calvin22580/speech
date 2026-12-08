package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.3: the child checks their own word. Kept in step with ios/SpeechCore/Tests/ChildSelfCheckTests.swift.

private val scPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

private fun t(id: String, result: Result, check: SelfCheck, target: String = "tk", i: Int = 0) = Trial(
    id, "s1", "p1", target, null, null, "cat", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
    result = result, completedBy = CompletedBy.ADULT_SCORE, presentedAt = 1_765_000_000_000L + i, completedAt = 1_765_000_000_000L + i,
    tzOffsetMin = 0, gameId = "ladder", selfCheck = check,
)

private class Sink : TrialSink {
    val written = ArrayList<Trial>()
    override fun write(trial: Trial) { written.add(trial) }
    override fun rescore(trialId: String, result: Result, scoredAt: Long) {}
}

class ChildSelfCheckTest {
    private val k = Target("tk", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0)
    private val s = Target("ts", "p1", "s", Position.FINAL, Level.WORDS, startedAt = 0)

    /** Check it works: the setting is off by default, and only works with Record and listen back, in talking games. */
    @Test fun offByDefaultAndOnlyWithRecording() {
        assertFalse(ProfileSettings().childSelfCheck)
        val on = ProfileSettings(childSelfCheck = true)
        assertTrue(ChildSelfCheck.on(on, recordOn = true, listening = false))
        assertFalse(ChildSelfCheck.on(on, recordOn = false, listening = false), "needs Record and listen back")
        assertFalse(ChildSelfCheck.on(on, recordOn = true, listening = true), "not in listening games")
        assertFalse(ChildSelfCheck.on(ProfileSettings(), recordOn = true, listening = false))
    }

    /** Check it works: the child's answer is stored with the trial the grown-up scores. */
    @Test fun answerIsStoredWithTheTrial() {
        val p = Profile("p1", "Alfie", "fox", settings = ProfileSettings(trialsPerGame = 4, childSelfCheck = true), createdAt = 0, updatedAt = 0)
        val session = Session("s1", "ladder", "jungle", 0, scored = true, scoringMode = ScoringMode.THREE, appVersion = "1", contentVersion = scPack.version, players = listOf("p1"))
        val sink = Sink()
        var n = 0
        val r = SessionRunner(session, listOf(Seat(p, PracticeEngine(scPack).sequencer(listOf(k), null, emptyList(), Random(1)))), sink, newId = { "t${++n}" })
        r.currentOrNext()
        r.complete(Result.CORRECT, CompletedBy.ADULT_SCORE, true, 0, SelfCheck.THUMBS_UP)
        r.currentOrNext()
        r.complete(Result.WITH_HELP, CompletedBy.ADULT_SCORE, true, 0, SelfCheck.TRY_AGAIN)
        r.currentOrNext()
        r.complete(Result.CORRECT, CompletedBy.ADULT_SCORE, true, 0)
        assertEquals(listOf(SelfCheck.THUMBS_UP, SelfCheck.TRY_AGAIN, SelfCheck.NONE), sink.written.map { it.selfCheck })
        assertEquals(listOf(Result.CORRECT, Result.WITH_HELP, Result.CORRECT), sink.written.map { it.result }, "the grown-up's score is kept as given")
    }

    /** Thumbs up agrees with Correct, try again with Not yet; With help and words without a check are left out. */
    @Test fun agreementComparesTheChildWithTheGrownUp() {
        assertEquals(true, ChildSelfCheck.agrees(t("a", Result.CORRECT, SelfCheck.THUMBS_UP)))
        assertEquals(false, ChildSelfCheck.agrees(t("b", Result.NOT_YET, SelfCheck.THUMBS_UP)))
        assertEquals(true, ChildSelfCheck.agrees(t("c", Result.NOT_YET, SelfCheck.TRY_AGAIN)))
        assertEquals(false, ChildSelfCheck.agrees(t("d", Result.CORRECT, SelfCheck.TRY_AGAIN)))
        assertNull(ChildSelfCheck.agrees(t("e", Result.WITH_HELP, SelfCheck.THUMBS_UP)))
        assertNull(ChildSelfCheck.agrees(t("f", Result.CORRECT, SelfCheck.NONE)))
        assertNull(ChildSelfCheck.agrees(t("g", Result.UNSCORED, SelfCheck.THUMBS_UP)), "independent play has no grown-up score")
    }

    /** Check it works: "Child agreed with adult: X%" for each target. */
    @Test fun agreementFigure() {
        val trials = listOf(
            t("1", Result.CORRECT, SelfCheck.THUMBS_UP), t("2", Result.CORRECT, SelfCheck.THUMBS_UP),
            t("3", Result.NOT_YET, SelfCheck.TRY_AGAIN), t("4", Result.NOT_YET, SelfCheck.THUMBS_UP),
            t("5", Result.WITH_HELP, SelfCheck.TRY_AGAIN), t("6", Result.CORRECT, SelfCheck.NONE),
        )
        val a = assertNotNull(ChildSelfCheck.agreement(trials))
        assertEquals(ChildSelfCheck.Agreement(4, 3), a)
        assertEquals("Child agreed with adult: 75%", a.line)
        assertEquals("3 of 4 words checked by both", a.detail)
        assertNull(ChildSelfCheck.agreement(listOf(t("x", Result.CORRECT, SelfCheck.NONE))))
        assertEquals("1 of 1 word checked by both", ChildSelfCheck.agreement(trials.take(1))!!.detail)
    }

    /** The child's answer changes no practice figure: accuracy comes from the grown-up's scores only. */
    @Test fun practiceAccuracyIsUnchanged() {
        val with = listOf(t("1", Result.CORRECT, SelfCheck.TRY_AGAIN), t("2", Result.NOT_YET, SelfCheck.THUMBS_UP))
        assertEquals(Stats.counts(with.map { it.copy(selfCheck = SelfCheck.NONE) }), Stats.counts(with))
    }

    /** Check it works: the report shows agreement per target, and reports without self-checks are exactly as before. */
    @Test fun reportShowsAgreementPerTarget() {
        val plain = listOf(t("1", Result.CORRECT, SelfCheck.NONE), t("2", Result.NOT_YET, SelfCheck.NONE, "ts"))
        val before = ReportHtml.build("App", "Alfie", "2026-12-01", "2026-12-07", "2026-12-07", scPack, listOf(k, s), plain, emptyList())
        assertFalse("Child's own check" in before)
        val checked = listOf(
            t("1", Result.CORRECT, SelfCheck.THUMBS_UP), t("2", Result.NOT_YET, SelfCheck.THUMBS_UP),
            t("3", Result.NOT_YET, SelfCheck.TRY_AGAIN, "ts"),
        )
        val html = ReportHtml.build("App", "Alfie", "2026-12-01", "2026-12-07", "2026-12-07", scPack, listOf(k, s), checked, emptyList())
        assertTrue("<h2>Child's own check</h2>" in html)
        assertTrue("<th>Child agreed with adult</th>" in html)
        assertTrue("${ReportHtml.targetLabel(scPack, k)}</td><td>2</td><td>50%</td>" in html, "k: 1 of 2")
        assertTrue("${ReportHtml.targetLabel(scPack, s)}</td><td>1</td><td>100%</td>" in html, "s: 1 of 1")
        val withHelpOnly = ReportHtml.build("App", "Alfie", "2026-12-01", "2026-12-07", "2026-12-07", scPack, listOf(k), listOf(t("1", Result.WITH_HELP, SelfCheck.THUMBS_UP)), emptyList())
        assertTrue("No words were checked by both" in withHelpOnly)
    }

    /** The CSV of the child's checks is a file of its own; the trials file is unchanged. */
    @Test fun csvOfTheChildsChecks() {
        val trials = listOf(t("1", Result.CORRECT, SelfCheck.THUMBS_UP), t("2", Result.WITH_HELP, SelfCheck.TRY_AGAIN, i = 1), t("3", Result.CORRECT, SelfCheck.NONE, i = 2))
        val csv = Csv.selfChecks("Alfie", trials).removePrefix("﻿").trim().lines()
        assertEquals("trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,child_check,adult_result,agreed", csv[0])
        assertEquals(3, csv.size, "header and the two checked words")
        assertTrue(csv[1].startsWith("1,s1,Alfie,") && csv[1].endsWith(",cat,thumbs_up,correct,yes"), csv[1])
        assertTrue(csv[2].endsWith(",cat,try_again,with_help,"), csv[2])
        assertFalse("thumbs_up" in Csv.trials("Alfie", trials, emptyMap(), "1"))
    }
}
