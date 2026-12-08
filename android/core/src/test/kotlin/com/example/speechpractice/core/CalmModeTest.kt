package com.example.speechpractice.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.9: low-stimulation mode and the "First, then" board. Kept in step with
// ios/SpeechCore/Tests/CalmModeTests.swift.
private val calmPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

class CalmModeTest {
    @Test fun effectsQuieterVoiceUnchanged() {
        val s = ProfileSettings(effectsVolume = 0.8f, voiceVolume = 0.9f)
        assertEquals(0.8f, CalmMode.effectsVolume(s), 0.001f)
        assertEquals(0.4f, CalmMode.effectsVolume(s.copy(calmMode = true)), 0.001f)
        assertEquals(0.9f, CalmMode.voiceVolume(s.copy(calmMode = true)), 0.001f)
        assertTrue(CalmMode.SATURATION in 0.3f..0.9f)
    }

    @Test fun firstThenOffByDefault() {
        assertEquals(false, ProfileSettings().firstThen)
        assertEquals(false, ProfileSettings().calmMode)
    }

    @Test fun boardShowsTheStickerTheGameWillGive() {
        val rules = RewardRules(calmPack)
        var s = RewardState("p1")
        val today = "2026-12-08"
        // Each finished game: the board's sticker is the one the reward then gives.
        repeat(RewardRules.STICKERS_PER_DAY) {
            assertEquals(FirstThen.Prize.STICKER, FirstThen.prize(s, today))
            val next = FirstThen.nextSticker(calmPack, s, today)
            assertNotNull(next)
            val r = rules.applyGame(s, 10, finished = true, todayTrials = 10, dailyGoal = 200, today = today)
            assertEquals(next, r.sticker)
            assertEquals(FirstThen.Prize.STICKER, FirstThen.got(r.sticker))
            s = r.state
        }
        // Today's stickers are used up: stars only, and the board says so.
        assertEquals(FirstThen.Prize.STARS, FirstThen.prize(s, today))
        assertNull(FirstThen.nextSticker(calmPack, s, today))
        val r = rules.applyGame(s, 10, finished = true, todayTrials = 20, dailyGoal = 200, today = today)
        assertNull(r.sticker)
        assertEquals(FirstThen.Prize.STARS, FirstThen.got(r.sticker))
        // A new day brings stickers back.
        assertEquals(FirstThen.Prize.STICKER, FirstThen.prize(r.state, "2026-12-09"))
        assertEquals(rules.applyGame(r.state, 5, true, 5, 200, "2026-12-09").sticker, FirstThen.nextSticker(calmPack, r.state, "2026-12-09"))
    }

    @Test fun wording() {
        assertEquals("First, Rocket Builder. Then, a sticker.", FirstThen.spoken("Rocket Builder", FirstThen.Prize.STICKER))
        assertEquals("First, Rocket Builder. Then, stars.", FirstThen.spoken("Rocket Builder", FirstThen.Prize.STARS))
        assertEquals("Sticker", FirstThen.name(FirstThen.Prize.STICKER))
    }
}
