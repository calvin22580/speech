package com.example.speechpractice.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 1.1: setup codes and progress summaries. Kept in step with ios/SpeechCore/Tests/CodesTests.swift,
// which reads the same fixed code below, so a code made on one app reads the same on the other.

private val codesPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

/** A full setup: two talking targets, listening, every setting, a review date, a name and a note with a non-English letter. */
internal val fullSetup = SetupCode(
    targets = listOf(
        SetupTarget("k", Position.INITIAL, Level.WORDS, PromptMode.SAY_IT_YOURSELF, setOf(1, 2), setOf("g", "t"), null, 2, true),
        SetupTarget("s", Position.FINAL, Level.CARRIER, PromptMode.LISTEN_AND_COPY, emptySet(), emptySet(), "look", 1, false),
    ),
    listening = SetupListening(listOf("k", "t"), setOf("initial", "final"), 3),
    trialsPerGame = 25, repetitions = 2, dailyGoal = 80, scoringButtons = ScoringMode.TWO,
    note = "Practise after tea. Très bien!", therapistName = "Sam Lee", reviewDate = "2027-01-15",
)

/** Made by encodeSetup(fullSetup). If this changes, codes already handed out would stop reading: don't change it. */
internal const val FULL_SETUP_CODE = "SP2-4CN1-100S-J12C-TC05-3CDX-QPPA-02MW-50P7-ADGP-T82C-CNJG-FN0W-K1CD-T6JW-V541-GPCX-35E8-G78S-B15R-G58W-P3N1-SJ0R-K9CN-Q220-VF70"

class CodesTest {
    @Test fun setupCodeRoundTrips() {
        val text = Codes.encodeSetup(fullSetup)
        assertTrue(text.startsWith("SP2-"))
        val read = Codes.read(text)
        assertEquals(Codes.Read.Setup(fullSetup), read)
    }

    @Test fun fixedCodeReadsTheSameOnBothApps() {
        assertEquals(FULL_SETUP_CODE, Codes.encodeSetup(fullSetup))
        assertEquals(Codes.Read.Setup(fullSetup), Codes.read(FULL_SETUP_CODE))
    }

    @Test fun typedCodeIsForgiving() {
        val code = Codes.encodeSetup(fullSetup)
        val messy = "Here is the code: " + code.lowercase().replace("-", " ").replace("0", "o").replace("1", "l") + " thanks, Sam"
        assertEquals(Codes.Read.Setup(fullSetup), Codes.read(messy))
        val broken = code.substring(0, 12) + "\n" + code.substring(12).replace("-", "")
        assertEquals(Codes.Read.Setup(fullSetup), Codes.read(broken))
    }

    @Test fun mistypedCodeIsRefused() {
        val code = Codes.encodeSetup(fullSetup)
        val i = code.length - 7
        val wrong = code.substring(0, i) + (if (code[i] == 'A') 'B' else 'A') + code.substring(i + 1)
        assertNull(Codes.read(wrong))
        assertNull(Codes.read(code.dropLast(3)))
        assertNull(Codes.read("SP2-"))
        assertNull(Codes.read("hello"))
    }

    @Test fun olderHomeProgrammeCodeStillReads() {
        val old = HomeProgramme(listOf(ProgrammeTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY)), 4, 30, 2, "Every day").encode()
        val read = Codes.read("code: $old") as Codes.Read.Setup
        assertEquals(1, read.code.v)
        assertEquals("k", read.code.targets.single().soundId)
        assertEquals(30, read.code.trialsPerGame)
        assertEquals(4, read.code.daysPerWeek)
        assertEquals("Every day", read.code.note)
    }

    @Test fun soundsNotInTheTableAreSpelledOut() {
        val c = SetupCode(targets = listOf(SetupTarget("spl", Position.INITIAL, Level.WORDS, excludedSounds = setOf("ar"))))
        assertEquals(Codes.Read.Setup(c), Codes.read(Codes.encodeSetup(c)))
    }

    @Test fun longTextIsCutAtALetterNotInTheMiddleOfOne() {
        val name = "é".repeat(40) // 80 bytes; the name has room for 63
        val c = SetupCode(targets = listOf(SetupTarget("k", Position.INITIAL, Level.WORDS)), therapistName = name)
        val read = (Codes.read(Codes.encodeSetup(c)) as Codes.Read.Setup).code
        assertEquals("é".repeat(31), read.therapistName)
    }

    @Test fun aNewerCodeWithExtraPartsStillReads() {
        // A later version may add parts at the end; this version reads what it knows and leaves the rest.
        val payload = Codes.payload(Codes.encodeSetup(fullSetup), Codes.SETUP_PREFIX)!! + byteArrayOf(0x5A, 0x11)
        val crc = Codes.crc16(payload)
        val text = "SP2-" + Codes.base32(payload + byteArrayOf((crc shr 8).toByte(), crc.toByte()))
        assertEquals(Codes.Read.Setup(fullSetup), Codes.read(text))
    }

    @Test fun anEmptySetupIsNotACode() {
        assertNull(Codes.read(Codes.encodeSetup(SetupCode(targets = emptyList()))))
    }

    @Test fun summaryRoundTripsAndCarriesNoNamesOrWords() {
        val targets = listOf(
            Target("t1", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0),
            Target("t2", "p1", "s", Position.FINAL, Level.SENTENCE, startedAt = 0),
            Target("t3", "p1", "f", Position.INITIAL, Level.WORDS, startedAt = 0),
        )
        val day = 86_400_000L
        val start = Dates.dayNumber("2026-12-01") * day
        fun trial(id: String, session: String, target: String, at: Long, r: Result) = Trial(
            id, session, "p1", target, null, null, "cat", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
            result = r, completedBy = CompletedBy.ADULT_SCORE, presentedAt = at, completedAt = at, tzOffsetMin = 0, gameId = "ladder",
        )
        val trials = listOf(
            trial("a", "s1", "t1", start, Result.CORRECT), trial("b", "s1", "t1", start + 1, Result.WITH_HELP),
            trial("c", "s2", "t1", start + day, Result.NOT_YET), trial("d", "s2", "t1", start + day + 1, Result.CORRECT),
            trial("e", "s3", "t2", start + 2 * day, Result.CORRECT),
            trial("old", "s0", "t1", start - 5 * day, Result.CORRECT),
        )
        val checks = (1..10).map { NewWordsCheckResult("n$it", "p1", "t1", "k", Position.INITIAL, "w$it", if (it <= 7) Result.CORRECT else Result.NOT_YET, start + 3 * day, 0) }
        val s = ProgressSummary.build(targets, trials, checks, "2026-12-01", "2026-12-07")
        assertEquals(2, s.rows.size, "a target with no practice is left out")
        val k = s.rows[0]
        assertEquals(listOf(4, 4, 2, 1, 1, 2, 2), listOf(k.trials, k.scored, k.correct, k.withHelp, k.notYet, k.sessions, k.days))
        assertEquals(ProgressSummary.CheckLine("2026-12-04", 7, 10), k.check)

        val text = Codes.encodeSummary(s)
        assertTrue(text.startsWith("SPR-"))
        assertEquals(Codes.Read.Summary(s), Codes.read(text))

        val lines = s.lines(codesPack)
        assertEquals("Practice from 2026-12-01 to 2026-12-07", lines[0])
        assertTrue("Correct: 50%" in lines)
        assertTrue("With help: 25%" in lines)
        assertTrue("New words check (2026-12-04): 7 of 10 correct" in lines)
    }

    @Test fun setupSummaryReadsInPlainEnglish() {
        val lines = SetupText.lines(codesPack, fullSetup)
        assertEquals(4, lines.size)
        assertEquals(
            "/k/ at the start of words, single words, 1–2 syllables, say it yourself, leaving out words with /ɡ/, /t/, extra practice, listen first",
            lines[0],
        )
        assertTrue(lines[1].startsWith("/s/ at the end of words, "))
        assertTrue(lines[1].contains("the same phrase every time"))
        assertTrue(lines[2].startsWith("Listening: /k/, /t/"))
        assertEquals("25 words per game, say each word 2 times, daily goal of 80 words, Correct / Not yet buttons", lines[3])
        val unknown = SetupText.target(codesPack, SetupTarget("?27", Position.INITIAL, Level.WORDS))
        assertTrue(unknown.contains("Update the app"))
    }

    @Test fun lengthsReadNaturally() {
        assertEquals("word lengths to suit the child's age", SetupText.lengths(emptySet()))
        assertEquals("1 syllable", SetupText.lengths(setOf(1)))
        assertEquals("1–2 syllables", SetupText.lengths(setOf(1, 2)))
        assertEquals("2 or more syllables", SetupText.lengths(setOf(2, 3, 4)))
        assertEquals("1, 3 syllables", SetupText.lengths(setOf(1, 3)))
        assertEquals("4 or more syllables", SetupText.lengths(setOf(4)))
    }

    // ---- applying a code

    private fun t(id: String, sound: String, pos: Position, level: Level, active: Boolean = true, started: Long = 0) =
        Target(id, "child", sound, pos, level, active = active, startedAt = started)

    @Test fun aCodeMadeOnOneDeviceGivesIdenticalSettingsOnAnother() {
        // Device A: the therapist's sounds and settings.
        val draft = listOf(
            t("d1", "k", Position.INITIAL, Level.WORDS).copy(promptMode = PromptMode.SAY_IT_YOURSELF, syllables = setOf(1, 2), excludedSounds = setOf("r"), weight = 2),
            t("d2", "s", Position.FINAL, Level.CARRIER).copy(carrierStemId = "look", listenFirst = true),
            t("off", "f", Position.INITIAL, Level.WORDS, active = false),
        )
        val settings = ProfileSettings(trialsPerGame = 30, repetitions = 3, dailyGoal = 100, scoringButtons = ScoringMode.TWO)
        val code = Codes.setupFrom(draft, settings, ListeningPlan(listOf("k", "t"), setOf("initial"), 3, true), " Five minutes a day ", "Sam", "2027-02-01")
        val text = Codes.encodeSetup(code)

        // Devices B and C, each with a different child already set up.
        fun applyOn(existing: List<Target>): SetupApply.Plan {
            val read = (Codes.read(text) as Codes.Read.Setup).code
            var n = 0
            return SetupApply.plan(codesPack, read, "child", existing, ProfileSettings(), ListeningPlan(save = false), 1000) { "new${n++}" }
        }
        val b = applyOn(emptyList())
        val c = applyOn(listOf(t("old", "g", Position.FINAL, Level.SENTENCE)))
        fun shape(p: SetupApply.Plan) = p.active.map { listOf(it.soundId, it.position, it.level, it.promptMode, it.syllables, it.excludedSounds, it.carrierStemId, it.weight, it.listenFirst) }
        assertEquals(shape(b), shape(c))
        assertEquals(draft.filter { it.active }.map { listOf(it.soundId, it.position, it.level, it.promptMode, it.syllables, it.excludedSounds, it.carrierStemId, it.weight, it.listenFirst) }, shape(b))
        assertEquals(listOf(30, 3, 100), listOf(b.settings.trialsPerGame, b.settings.repetitions, b.settings.dailyGoal))
        assertEquals(ScoringMode.TWO, b.settings.scoringButtons)
        assertEquals(ListeningPlan(listOf("k", "t"), setOf("initial"), 3, false), b.listening)
        assertEquals("Five minutes a day", code.note)
    }

    @Test fun applyingACodeNeverDeletesAndKeepsHistoryOfMatchingSounds() {
        val existing = listOf(
            t("keep", "k", Position.INITIAL, Level.WORDS, started = 5).copy(hiddenItemIds = setOf("cat")),
            t("other", "s", Position.INITIAL, Level.WORDS, started = 6),
            t("ended", "f", Position.FINAL, Level.WORDS, active = false, started = 1),
            t("level", "t", Position.INITIAL, Level.WORDS, started = 7),
        )
        val code = SetupCode(targets = listOf(
            SetupTarget("k", Position.INITIAL, Level.WORDS, syllables = setOf(1)),
            SetupTarget("t", Position.INITIAL, Level.SENTENCE),
            SetupTarget("?29", Position.INITIAL, Level.WORDS),
        ))
        val plan = SetupApply.plan(codesPack, code, "child", existing, ProfileSettings(), ListeningPlan(), 99) { "fresh" }
        // Every row written is either one that was there (same id) or new; nothing is removed.
        val byId = plan.save.associateBy { it.id }
        assertEquals(setOf("keep", "other", "level", "fresh"), byId.keys)
        assertTrue(byId.getValue("keep").active, "the same sound, position and level carries on")
        assertEquals(setOf("cat"), byId.getValue("keep").hiddenItemIds, "its hidden words are kept")
        assertEquals(setOf(1), byId.getValue("keep").syllables)
        assertEquals(false, byId.getValue("other").active)
        assertEquals(99L, byId.getValue("other").endedAt)
        assertEquals(false, byId.getValue("level").active, "a new level starts a new target; the old one keeps its history")
        assertEquals(Level.SENTENCE, byId.getValue("fresh").level)
        assertEquals(99L, byId.getValue("fresh").startedAt)
        assertEquals(listOf("?29"), plan.skipped.map { it.soundId })
        assertNull(plan.listening, "no listening in the code leaves the child's listening choices alone")
    }

    @Test fun olderCodesLeaveTheDailyGoalAndButtonsAlone() {
        val old = HomeProgramme(listOf(ProgrammeTarget("k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY)), 5, 25, 1).encode()
        val code = (Codes.read(old) as Codes.Read.Setup).code
        val mine = ProfileSettings(dailyGoal = 150, scoringButtons = ScoringMode.TWO)
        val plan = SetupApply.plan(codesPack, code, "child", emptyList(), mine, ListeningPlan(), 0) { "n" }
        assertEquals(150, plan.settings.dailyGoal)
        assertEquals(ScoringMode.TWO, plan.settings.scoringButtons)
        assertEquals(25, plan.settings.trialsPerGame)
    }

    // ---- printing

    @Test fun datesReadNaturally() {
        assertEquals("7 Dec 2026", SetupText.date("2026-12-07"))
        assertEquals("15 Jan 2027", SetupText.date("2027-01-15"))
    }

    @Test fun qrPictureHasAQuietMargin() {
        val svg = Qr.svg(listOf(booleanArrayOf(true, false), booleanArrayOf(false, true)), 40)
        assertTrue(svg.contains("viewBox=\"0 0 10 10\""))
        assertTrue(svg.contains("M4 4h1v1h-1z") && svg.contains("M5 5h1v1h-1z"))
        assertTrue(!svg.contains("M5 4"))
    }

    @Test fun homeworkCardShowsEverythingButNoName() {
        val html = SetupText.homeworkCard("Speech Practice", codesPack, fullSetup, FULL_SETUP_CODE, "<svg></svg>",
            listOf(listOf(SetupText.CardWord("cat", "data:image/webp;base64,AAAA", "🐱"), SetupText.CardWord("cup", null, "☕"))))
        assertTrue(html.contains(FULL_SETUP_CODE))
        assertTrue(html.contains("<svg></svg>"))
        assertTrue(html.contains("/k/ at the start of words"))
        assertTrue(html.contains("data:image/webp;base64,AAAA") && html.contains("☕"))
        assertTrue(html.contains("Practise after tea. Très bien!"))
        assertTrue(html.contains("15 Jan 2027"))
        assertTrue(html.contains("A note from Sam Lee"))
    }

    @Test fun reportOnlyHasTheTherapistQrWhenAskedFor() {
        val plain = ReportHtml.build("App", "Child", "2026-12-01", "2026-12-07", "2026-12-07", codesPack, emptyList(), emptyList(), emptyList())
        assertTrue(!plain.contains("For the therapist"))
        val withQr = ReportHtml.build("App", "Child", "2026-12-01", "2026-12-07", "2026-12-07", codesPack, emptyList(), emptyList(), emptyList(),
            ReportHtml.Options(therapistQrSvg = "<svg id=q></svg>", therapistCode = "SPR-ABCD"))
        assertTrue(withQr.contains("For the therapist") && withQr.contains("<svg id=q></svg>") && withQr.contains("SPR-ABCD"))
    }
}
