package com.example.speechpractice.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Update Brief 4, 2.5: something that grows. Kept in step with ios/SpeechCore/Tests/GardenTests.swift.
class GardenTest {
    @Test fun aNewPlantEveryFiftyWords() {
        assertEquals(0, Garden.level(49, 0))
        assertEquals(1, Garden.level(50, 0))
        assertEquals(7, Garden.level(399, 0))
        assertEquals(listOf("plant_daisy", "plant_tulip", "plant_bush"), Garden.plants(3))
        assertEquals(30, Garden.plants(30).size)
        assertTrue(Garden.plants(0).isEmpty())
    }

    @Test fun neverShrinksOrGoesBackwards() {
        // Fewer words than before (records cleared, say) keeps the highest level reached.
        assertEquals(12, Garden.level(100, 12))
        // Over every word count, the level, the friend's size and what it wears only ever go up.
        var level = 0
        var size = 0
        var wears = 0
        for (words in 0..3000 step 10) {
            val l = Garden.level(words, level)
            assertTrue(l >= level)
            assertTrue(Garden.size(l) >= size)
            assertTrue(Garden.wearing(l).size >= wears || "crown" in Garden.wearing(l))
            assertTrue(Garden.scale(l) in 0.45f..1f)
            level = l; size = Garden.size(l); wears = Garden.wearing(l).size
        }
        assertEquals(Garden.MAX_SIZE, Garden.size(level))
        assertEquals(listOf("bow", "glasses", "crown"), Garden.wearing(level))
        assertEquals(listOf("bow", "glasses", "cap"), Garden.wearing(14))
    }

    @Test fun welcomeBackAfterAWeekAway() {
        assertFalse(Garden.welcomeBack(null, "2026-12-08"))
        assertFalse(Garden.welcomeBack("2026-12-02", "2026-12-08"))
        assertTrue(Garden.welcomeBack("2026-12-01", "2026-12-08"))
        assertTrue(Garden.welcomeBack("2026-10-01", "2026-12-08"))
        val w = Garden.welcome("Alfie Smith")
        assertTrue(w.startsWith("Welcome back, Alfie!"))
        // Never mentions the days missed.
        for (line in listOf(w, Garden.WELCOME_SPOKEN)) assertFalse(Regex("day|week|miss(ed)? (you )?for", RegexOption.IGNORE_CASE).containsMatchIn(line.replace("missed you", "")))
    }

    @Test fun friendAndNewPlants() {
        assertEquals("hedgehog", Garden.friend("fox"))
        assertEquals("rabbit", Garden.friend("hedgehog"))
        assertEquals(0, Garden.newSince(null, 5))
        assertEquals(2, Garden.newSince(3, 5))
        assertEquals(0, Garden.newSince(9, 5))
    }
}
