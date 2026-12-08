package com.example.speechpractice.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.10: milestone certificates and "Mark this sound as achieved". Kept in step with
// ios/SpeechCore/Tests/CertificatesTests.swift.

private val certPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }
private const val DAY = 86_400_000L
private const val START = 1_764_547_200_000L // 1 Dec 2025 00:00 UTC

/** [n] words, one an hour from [fromHour], in session [session]. */
private fun words(n: Int, session: String = "s", fromHour: Int = 0, source: TrialSource = TrialSource.GAME, retry: Boolean = false) = List(n) { i ->
    val at = START + (fromHour + i) * 3_600_000L
    Trial(
        "$session-$fromHour-$i", session, "p1", "tk", null, null, "cat", "k", Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, true,
        isRetry = retry, result = Result.UNSCORED, completedBy = CompletedBy.CHILD_TAP, presentedAt = at, completedAt = at, tzOffsetMin = 0,
        gameId = if (session.startsWith("cat")) "caterpillar" else "ladder", source = source,
    )
}

private fun session(id: String, game: String, end: String?, players: List<String> = listOf("p1")) =
    Session(id, game, game, START, START + 1, end, false, ScoringMode.THREE, appVersion = "1", contentVersion = "1", players = players)

class CertificatesTest {
    private val k = Target("tk", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0)

    /** Check it works: marking a sound as achieved moves it to the Achieved list and keeps its data. */
    @Test fun markAchievedKeepsTheSoundAndItsPractice() {
        val now = START + 3 * DAY
        val a = Certificates.markAchieved(k, now)
        assertEquals(TargetStatus.ACHIEVED, a.status)
        assertEquals(now, a.achievedAt)
        assertFalse(a.active, "it no longer comes up in games")
        assertEquals(k.id, a.id, "the same target, so its practice stays with it")
        assertEquals(listOf(k.soundId, k.position, k.level), listOf(a.soundId, a.position, a.level))
        val back = Certificates.practiseAgain(a)
        assertEquals(TargetStatus.ACTIVE, back.status)
        assertTrue(back.active)
        assertNull(back.achievedAt)
        assertEquals("/k/ at the start of words: marked as achieved", Certificates.achievedHistory(certPack, k))
    }

    @Test fun achievedSoundsGetACertificate() {
        val a = Certificates.markAchieved(k, START + 6 * DAY + 3_600_000L)
        val certs = Certificates.achieved(certPack, listOf(a, k.copy(id = "other")), 0)
        assertEquals(1, certs.size)
        val c = certs.single()
        assertEquals("ach:tk", c.id)
        assertEquals("2025-12-07", c.day)
        assertEquals("Achieved: /k/ at the start of words", c.label)
        assertEquals("Alfie has achieved /k/ at the start of words.", c.sentence("Alfie"))
    }

    /** One for each vehicle, dated the day of the word that unlocked it; practice away from the screen counts too. */
    @Test fun vehicleCertificates() {
        val trials = words(150) + words(60, "away", 150, TrialSource.AWAY_FROM_SCREEN) + words(195, "s2", 210)
        val certs = Certificates.vehicles(trials)
        assertEquals(2, certs.size, "405 words: two vehicles")
        assertEquals(listOf("veh:1", "veh:2"), certs.map { it.id })
        assertEquals(Dates.localDay(START + 199 * 3_600_000L, 0), certs[0].day, "the 200th word")
        assertEquals(Dates.localDay(START + 399 * 3_600_000L, 0), certs[1].day, "the 400th word")
        assertEquals("Skateboard (400 words)", certs[1].label)
        assertEquals("Alfie has practised 400 words and unlocked the skateboard.", certs[1].sentence("Alfie"))
        assertEquals("v_skateboard", certs[1].picture)
        assertTrue(Certificates.vehicles(words(199)).isEmpty())
    }

    /** One for each caterpillar the child finished, with its length; a game left before the tail has none. */
    @Test fun caterpillarCertificates() {
        val trials = words(52, "cat1") + words(3, "cat1", 60, retry = true) + words(30, "cat2", 100) + words(20, "cat3", 200) + words(10, "lad", 300)
        val sessions = listOf(
            session("cat1", "caterpillar", "finished"), session("cat2", "caterpillar", "quit"),
            session("cat3", "caterpillar", "finished", listOf("p1", "p2")), session("lad", "ladder", "finished"),
        )
        val certs = Certificates.caterpillars(sessions, trials)
        assertEquals(listOf("cat:cat1", "cat:cat3"), certs.map { it.id })
        assertEquals(52, certs[0].count, "retries are not extra parts")
        assertEquals("Alfie grew a caterpillar 52 parts long.", certs[0].sentence("Alfie"))
        assertEquals("Caterpillar, 52 parts long", certs[0].label)
        assertTrue(certs[1].together)
        assertEquals("Alfie helped grow a caterpillar, saying 20 words.", certs[1].sentence("Alfie"))
    }

    @Test fun allNewestFirst() {
        val a = Certificates.markAchieved(k, START + 30 * DAY)
        val all = Certificates.all(certPack, listOf(a), listOf(session("cat1", "caterpillar", "finished")), words(52, "cat1") + words(150, "s", 60), emptyList(), 0)
        assertEquals(listOf(Certificates.Kind.ACHIEVED, Certificates.Kind.VEHICLE, Certificates.Kind.CATERPILLAR), all.map { it.kind })
    }

    /** Check it works: a certificate shows the first name, the character and the achievement, and nothing else about the child. */
    @Test fun certificatePage() {
        val c = Certificates.vehicles(words(200)).single()
        val html = Certificates.html("Speech Practice", "Alfie Smith", c, "data:image/webp;base64,AAAA", "🦊", null)
        assertTrue("Well done, Alfie!" in html)
        assertFalse("Smith" in html, "first name only")
        assertTrue("<img class=char src=\"data:image/webp;base64,AAAA\">" in html, "the child's character")
        assertTrue("🚗" in html, "a stand-in when the vehicle picture is not available")
        assertTrue("Alfie has practised 200 words and unlocked the roller skates." in html)
        assertTrue(Certificates.longDate(c.day) in html)
        assertTrue("size: A4 landscape" in html)
        assertEquals("7 December 2026", Certificates.longDate("2026-12-07"))
        val withEmoji = Certificates.html("App", "Mia", c.copy(kind = Certificates.Kind.CATERPILLAR, picture = Certificates.CATERPILLAR_PICTURE), null, "🐼", null)
        assertTrue("🐼" in withEmoji && "🐛" in withEmoji)
        for (w in listOf("assess", "diagnos", "fail")) assertFalse(w in html.lowercase(), w)
    }
}
