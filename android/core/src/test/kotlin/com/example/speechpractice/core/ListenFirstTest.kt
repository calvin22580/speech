package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Update Brief 4, 2.8: listen first. Kept in step with ios/SpeechCore/Tests/ListenFirstTests.swift.
private val listenPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

private fun lt(id: String, sound: String, pos: Position, on: Boolean = true) =
    Target(id, "p1", sound, pos, Level.WORDS, startedAt = 0, listenFirst = on)

class ListenFirstTest {
    /**
     * Every consonant sound and cluster has a list of 10 to 15. Vowels, and three-sound clusters (too few words yet), have
     * none: listen first uses some of the child's own practice words for them (see aTargetWithNoListUsesItsPracticeWords).
     */
    @Test fun everyPractisedSoundHasAListOfTenToFifteen() {
        for (s in listenPack.targetableSounds) for (pos in s.positions) {
            val list = ListenFirst.listFor(listenPack, lt("t", s.id, Position.parse(pos)))
            if (list.isEmpty() && (s.vowel || s.id == "s3clusters")) continue
            assertTrue(list.size in 10..15, "${s.id} $pos has ${list.size}")
            val target = SoundTarget(s.id, Position.parse(pos))
            for (item in list) {
                assertTrue(target in item.targetSet, "${item.text} for ${s.id} $pos")
                assertFalse(listenPack.isCheckWord(item.text), item.text)
            }
            assertEquals(list.size, list.map { it.id }.toSet().size)
        }
    }

    @Test fun offByDefaultAndOnlyForTargetsSwitchedOn() {
        val engine = PracticeEngine(listenPack)
        assertFalse(Target("t", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0).listenFirst)
        assertTrue(ListenFirst.words(listenPack, engine, listOf(lt("k", "k", Position.INITIAL, on = false)), null).isEmpty())
        assertTrue(ListenFirst.words(listenPack, engine, emptyList(), null).isEmpty())
        val k = lt("k", "k", Position.INITIAL)
        assertEquals(ListenFirst.listFor(listenPack, k), ListenFirst.words(listenPack, engine, listOf(k, lt("s", "s", Position.INITIAL, on = false)), null))
        // A target that has ended is left out.
        assertTrue(ListenFirst.words(listenPack, engine, listOf(k.copy(active = false)), null).isEmpty())
    }

    @Test fun twoTargetsShareUpToFifteenWords() {
        val engine = PracticeEngine(listenPack)
        val k = lt("k", "k", Position.INITIAL)
        val s = lt("s", "s", Position.FINAL)
        val words = ListenFirst.words(listenPack, engine, listOf(k, s), null)
        assertEquals(ListenFirst.MAX_WORDS, words.size)
        assertEquals(words.size, words.map { it.id }.toSet().size)
        val kWords = ListenFirst.listFor(listenPack, k).map { it.id }.toSet()
        val sWords = ListenFirst.listFor(listenPack, s).map { it.id }.toSet()
        assertTrue(words.count { it.id in kWords } >= 7 && words.count { it.id in sWords } >= 7)
        assertTrue(words.all { it.id in kWords || it.id in sWords })
    }

    @Test fun aTargetWithNoListUsesItsPracticeWords() {
        val engine = PracticeEngine(listenPack)
        val k = lt("k", "k", Position.INITIAL, on = true).copy(excludedSounds = setOf("t"))
        val noLists = listenPack.copy(listenFirst = emptyList())
        val words = ListenFirst.words(noLists, engine, listOf(k), null, Random(3))
        assertEquals(ListenFirst.PRACTICE_WORDS, words.size)
        val allowed = engine.itemsFor(k, null).map { it.id }.toSet()
        assertTrue(words.all { it.id in allowed })
    }

    @Test fun onceASittingNotBeforeEveryAgain() {
        val now = 10_000_000_000L
        assertTrue(ListenFirst.due(null, now))
        assertFalse(ListenFirst.due(now - 5 * 60_000L, now))
        assertTrue(ListenFirst.due(now - 25 * 60_000L, now))
        assertTrue(ListenFirst.due(now + 60_000L, now)) // a clock moved back never blocks it
        assertTrue(ListenFirst.WORD_MS * 12 in 25_000L..35_000L) // about 30 seconds
    }
}
