package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.7: talking games. Kept in step with ios/SpeechCore/Tests/TalkingGamesTests.swift.
private val talkPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

class TalkingGamesTest {
    private fun item(word: String, level: Level = Level.WORDS, itemId: String? = "x", custom: String? = null, card: Boolean = false) =
        PracticeItem(itemId, custom, "t1", "k", Position.INITIAL, level, PromptMode.LISTEN_AND_COPY, word, word, "img:x", isSoundCard = card)

    @Test fun talkingGamesAreGamesButNeverListeningGames() {
        for (id in TalkingGames.ids) {
            assertTrue(id in Games.names, id)
            assertFalse(id in ListeningRules.games, "$id must not be offered in Listening mode")
        }
        assertEquals("Busy Picture", Games.name(TalkingGames.BUSY))
        assertEquals("What's in the Box?", Games.name(TalkingGames.BOX))
        assertEquals("Describe and Find", Games.name(TalkingGames.DESCRIBE))
        // The "First, then" board doesn't put a full stop after a question mark.
        assertEquals("First, What's in the Box? Then, stars.", FirstThen.spoken(Games.name(TalkingGames.BOX), FirstThen.Prize.STARS))
    }

    @Test fun whatsInTheBoxGuessesAndOpens() {
        assertEquals(2, TalkingGames.boxChoices(AgeBand.YOUNG))
        assertEquals(2, TalkingGames.boxChoices(null))
        assertEquals(3, TalkingGames.boxChoices(AgeBand.OLDER))
        assertEquals("Is it a cat?", TalkingGames.guessSentence(item("cat"), "a"))
        assertEquals("Is it an apple?", TalkingGames.guessSentence(item("apple"), "an"))
        assertNull(TalkingGames.guessSentence(item("tennis"), "none"))
        assertNull(TalkingGames.guessSentence(item("red cat", Level.TWO_WORD), "a"))
        // The box opens the same way whatever was guessed: no right or wrong.
        assertEquals("It's a cat!", TalkingGames.revealLine(item("cat"), "a"))
        assertEquals("It's some peas!", TalkingGames.revealLine(item("peas", Level.CARRIER), "some"))
        assertEquals("It's tennis!", TalkingGames.revealLine(item("tennis"), "none"))
        assertEquals("k", TalkingGames.revealLine(item("k", Level.ISOLATION, itemId = null, card = true), null))
        val cat = item("cat", itemId = "w1")
        val choices = TalkingGames.distinctChoices(listOf(cat, cat.copy(display = "cat"), item("kite", itemId = "w2")))
        assertEquals(listOf("w1", "w2"), choices.map { it.itemId })
    }

    @Test fun describeAndFindTakesTwoAndSwaps() {
        assertEquals(4, TalkingGames.DESCRIBE_CHOICES)
        // Two players: a child on their own gets a grown-up joining in; other games are unchanged.
        assertTrue(TalkingGames.needsPartner(TalkingGames.DESCRIBE, 1))
        assertFalse(TalkingGames.needsPartner(TalkingGames.DESCRIBE, 2))
        assertFalse(TalkingGames.needsPartner(TalkingGames.BOX, 1))
        // The next player finds the picture, so with two they swap, and with more everyone has a go at both.
        assertEquals(1, TalkingGames.finder(0, 2))
        assertEquals(0, TalkingGames.finder(1, 2))
        assertEquals(listOf(1, 2, 0), (0..2).map { TalkingGames.finder(it, 3) })
        assertEquals(0, TalkingGames.finder(0, 1))
        assertEquals(3, TalkingGames.clues.size)
        assertEquals("It's a cat!", TalkingGames.describeSentence(item("cat"), "a"))
        assertNull(TalkingGames.describeSentence(item("tennis"), "none"))
        assertNull(TalkingGames.describeSentence(item("red cat", Level.TWO_WORD), "a"))
        assertNull(TalkingGames.describeSentence(item("k", Level.ISOLATION, itemId = null, card = true), null))
    }

    @Test fun theChildSaysASentenceAboutWhatTheyFound() {
        assertEquals("I found a cat", TalkingGames.foundSentence(item("cat"), "a"))
        assertEquals("I found an apple", TalkingGames.foundSentence(item("apple"), "an"))
        assertEquals("I found some peas", TalkingGames.foundSentence(item("peas"), "some"))
        assertEquals("I found the kite", TalkingGames.foundSentence(item("kite", itemId = null, custom = "c1"), "the"))
        // No article ("tennis"), a phrase or sentence level, or a sound on its own: said as usual.
        assertNull(TalkingGames.foundSentence(item("tennis"), "none"))
        assertNull(TalkingGames.foundSentence(item("red cat", Level.TWO_WORD), "a"))
        assertNull(TalkingGames.foundSentence(item("I can see a cat", Level.CARRIER), "a"))
        assertNull(TalkingGames.foundSentence(item("The cat sat.", Level.SENTENCE), "a"))
        assertNull(TalkingGames.foundSentence(item("k", Level.ISOLATION, itemId = null, card = true), null))
    }

    @Test fun articlesComeFromTheWordBank() {
        val word = talkPack.items.first { it.article == "an" }
        assertEquals("an", TalkingGames.article(talkPack, item(word.text, itemId = word.id)))
        assertEquals("the", TalkingGames.article(talkPack, item("kite", itemId = null, custom = "c1")))
        assertNull(TalkingGames.article(talkPack, item("k", itemId = null, card = true)))
    }

    @Test fun threeScenesEachWithTwelveHidingPlaces() {
        val scenes = talkPack.busyScenes
        assertEquals(listOf("park", "kitchen", "beach"), scenes.map { it.id })
        for (s in scenes) {
            assertEquals(12, s.spots.size, s.id)
            assertTrue(s.width > 100f, s.id)
            assertTrue(s.back.isNotEmpty(), s.id)
            for (sp in s.spots) {
                assertTrue(sp.cover.isNotEmpty(), "${s.id}: every picture is partly hidden")
                assertTrue(sp.x in 0f..s.width && sp.y in 0f..100f, s.id)
            }
            for (sh in s.back + s.spots.flatMap { it.cover }) assertTrue(sh.kind in setOf("rect", "oval", "poly", "line", "grad"), sh.kind)
        }
        // Rounds go park, kitchen, beach, then the park again.
        assertEquals("park", TalkingGames.scene(talkPack, 0)?.id)
        assertEquals("beach", TalkingGames.scene(talkPack, 2)?.id)
        assertEquals("park", TalkingGames.scene(talkPack, 3)?.id)
        assertNull(TalkingGames.scene(talkPack.copy(busyScenes = emptyList()), 0))
    }

    @Test fun eightToTwelvePicturesInDifferentPlaces() {
        assertEquals(8, TalkingGames.busyCount(AgeBand.YOUNG, 12))
        assertEquals(8, TalkingGames.busyCount(null, 12))
        assertEquals(10, TalkingGames.busyCount(AgeBand.OLDER, 12))
        val scene = assertNotNull(TalkingGames.scene(talkPack, 0))
        repeat(20) { seed ->
            val places = TalkingGames.hidingPlaces(scene, 10, Random(seed))
            assertEquals(10, places.size)
            assertEquals(10, places.toSet().size)
            assertTrue(places.all { it in scene.spots.indices })
        }
    }

    @Test fun coloursAreRead() {
        assertEquals(0xFF86CC66L, TalkingGames.argb("#86CC66"))
        assertEquals(0x703B3F45L, TalkingGames.argb("#3B3F4570"))
        assertEquals(0L, TalkingGames.argb("blue"))
        val first = talkPack.busyScenes.first().back.first()
        assertEquals("grad", first.kind)
        assertTrue(first.colour2 != 0L)
    }
}
