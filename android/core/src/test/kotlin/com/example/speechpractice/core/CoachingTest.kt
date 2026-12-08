package com.example.speechpractice.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 1.3: coaching cards for grown-ups. Kept in step with ios/SpeechCore/Tests/CoachingTests.swift.

private val packText: String by lazy { File(System.getProperty("contentPack")).readText() }
private val pack: ContentPack by lazy { ContentPack.load(packText) }

class CoachingTest {
    /** Check it works: one card per sound that can be practised, each with how it is made and two or three cues. */
    @Test fun everyPractisedSoundHasItsOwnCard() {
        val sounds = Coaching.listed(pack)
        assertTrue(sounds.isNotEmpty())
        for (s in sounds) {
            val c = assertNotNull(Coaching.card(pack, s.id), s.id)
            assertFalse(c.general, "${s.id} has a card of its own")
            assertTrue(c.howMade.isNotBlank(), "${s.id} says how the sound is made")
            assertTrue(c.cues.size in 2..3, "${s.id} has two or three cues")
            assertTrue(c.respond.isNotBlank() && c.scoring.isNotBlank(), "${s.id} says how to respond and how to score")
        }
    }

    /** Check it works: the cards stay placeholders, clearly marked, until the SLT lead approves them. */
    @Test fun placeholderWordingIsMarkedAsDraft() {
        val k = assertNotNull(Coaching.card(pack, "k"))
        assertTrue(k.draft)
        assertTrue(k.cues.any { it.contains("back", ignoreCase = true) }, "the k card has the brief's example cue")
    }

    @Test fun blankPartsTakeTheDefaultCardsWording() {
        val d = pack.coachingCards.first { it.sound == Coaching.DEFAULT }
        val k = assertNotNull(Coaching.card(pack, "k"))
        assertEquals(d.respond, k.respond)
        assertEquals(d.scoring, k.scoring)
        assertTrue(k.respond.contains("Don't say \"no\""), "respond says not to say no or wrong")
    }

    @Test fun aSoundWithoutACardGetsTheGeneralTips() {
        val trimmed = pack.copy(coachingCards = pack.coachingCards.filter { it.sound != "r" })
        val r = assertNotNull(Coaching.card(trimmed, "r"))
        assertTrue(r.general)
        assertNull(r.mouth)
        assertEquals(trimmed.coachingCards.first { it.sound == Coaching.DEFAULT }.cues, r.cues)
    }

    @Test fun noCardsMeansNoHelpButton() {
        val none = pack.copy(coachingCards = emptyList())
        assertNull(Coaching.card(none, "k"))
        assertTrue(Coaching.listed(none).isEmpty())
        assertFalse(Coaching.showAutomatically(none, "k", automaticOn = true, alreadyShown = false))
    }

    /** Check it works: shown by itself the first time only, and never once "Don't show again" is pressed. */
    @Test fun shownAutomaticallyOnlyTheFirstTime() {
        assertTrue(Coaching.showAutomatically(pack, "k", automaticOn = true, alreadyShown = false))
        assertFalse(Coaching.showAutomatically(pack, "k", automaticOn = true, alreadyShown = true))
        assertFalse(Coaching.showAutomatically(pack, "k", automaticOn = false, alreadyShown = false))
    }

    @Test fun packRefusesBrokenCards() {
        val noDefault = packText.replace("\"sound\": \"default\"", "\"sound\": \"zz\"")
        assertTrue(noDefault != packText)
        assertFailsWith<InvalidContentPack> { ContentPack.load(noDefault) }
        val twice = packText.replace("\"sound\": \"g\"", "\"sound\": \"k\"")
        assertTrue(twice != packText)
        assertFailsWith<InvalidContentPack> { ContentPack.load(twice) }
        // A release pack refuses placeholder cards, and accepts them once approved.
        val approvedWords = pack.copy(release = true, items = pack.items.map { it.copy(status = "approved") }, checkWords = emptyList(), away = null, nextStep = null)
        assertFailsWith<InvalidContentPack> { approvedWords.validate() }
        approvedWords.copy(coachingCards = pack.coachingCards.map { it.copy(status = "approved") }).validate()
    }
}
