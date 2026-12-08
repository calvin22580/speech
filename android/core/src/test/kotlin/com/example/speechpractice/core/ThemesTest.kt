package com.example.speechpractice.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Update Brief 4, 2.6: the theme picker. Kept in step with ios/SpeechCore/Tests/ThemesTests.swift.
private val themePack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

private fun t(id: String, sound: String, pos: Position, excluded: Set<String> = emptySet()) =
    Target(id, "p1", sound, pos, Level.WORDS, excludedSounds = excluded, startedAt = 0)

class ThemesTest {
    @Test fun sixThemesEachWithPicturesAndItems() {
        val all = Themes.all(themePack)
        assertEquals(Themes.IDS, all.map { it.id })
        for (theme in all) {
            assertTrue(theme.decorations.size >= 2, theme.id)
            assertTrue(Themes.picture(theme)!!.startsWith("deco_"), theme.id)
            assertTrue(themePack.avatarItems.count { it.theme == theme.id } >= 1, theme.id)
            assertTrue(Themes.itemIds(themePack, theme.id).size >= 10, theme.id)
        }
        assertEquals("None", Themes.name(themePack, null))
        assertEquals(emptySet(), Themes.itemIds(themePack, null))
    }

    @Test fun themedWordsComeFirstAndNoWordIsAdded() {
        // /k/ at the start of words has vehicle words (car, kite, coach…) and plenty of others.
        val k = t("k", "k", Position.INITIAL)
        val engine = PracticeEngine(themePack)
        val fav = Themes.itemIds(themePack, "vehicles")
        val pool = engine.itemsFor(k, null).map { it.id }.toSet()
        val themed = pool.filter { it in fav }
        assertTrue(themed.size >= 2, "test needs vehicle words for /k/")
        assertTrue(pool.size > themed.size)
        val plain = engine.sequencer(listOf(k), null, emptyList(), Random(4))
        val withTheme = engine.sequencer(listOf(k), null, emptyList(), Random(4), theme = "vehicles")
        assertEquals(plain.poolSize, withTheme.poolSize)
        val deck = List(pool.size) { withTheme.next().itemId }
        // The first draws are all the theme's words, then the rest; the deck is the same words as without a theme.
        assertTrue(deck.take(themed.size).all { it in fav }, deck.toString())
        assertEquals(pool, deck.toSet())
        assertEquals(pool, List(pool.size) { plain.next().itemId }.toSet())
    }

    @Test fun themeKeepsLeftOutSounds() {
        // Words with a left-out sound stay out, themed or not.
        val k = t("k", "k", Position.INITIAL, excluded = setOf("r"))
        val engine = PracticeEngine(themePack)
        for (id in Themes.IDS) {
            val seq = engine.sequencer(listOf(k), null, emptyList(), Random(1), theme = id)
            val words = List(seq.poolSize) { seq.next().itemId!! }.toSet()
            assertEquals(engine.itemsFor(k, null).map { it.id }.toSet(), words, id)
            assertTrue(words.none { w -> themePack.itemById[w]!!.sounds.contains("r") }, id)
        }
    }

    @Test fun dressUpOffersTheThemesItemsFirst() {
        val stars = 1000
        val everyday = themePack.avatarItems.filter { it.theme == null }
        assertEquals(everyday, RewardRules(themePack).unlockedItems(stars))
        val football = Themes.dressUp(themePack, stars, "football", null)
        assertTrue(football.take(2).all { it.theme == "football" })
        assertTrue(football.none { it.theme != null && it.theme != "football" })
        assertEquals(everyday, football.filter { it.theme == null })
        assertEquals(everyday, Themes.dressUp(themePack, stars, null, null))
        // An item from an earlier theme that is still being worn stays in the row, first, so it can be taken off.
        val dino = themePack.avatarItems.first { it.theme == "dinosaurs" }
        assertEquals(dino, Themes.dressUp(themePack, stars, "football", dino.emoji).first())
        // Theme items still need their stars.
        assertTrue(Themes.dressUp(themePack, 0, "space", null).isEmpty())
    }

    @Test fun themeItemsAreWornInTheRightPlace() {
        val goggles = themePack.avatarItems.first { it.id == "t_goggles" }
        val medal = themePack.avatarItems.first { it.id == "t_medal" }
        val star = themePack.avatarItems.first { it.id == "t_star" }
        val glasses = AvatarFit.spot("fox", "glasses")
        assertEquals(glasses.y, AvatarFit.spot("fox", goggles.emoji).y)
        assertTrue(AvatarFit.spot("fox", medal.emoji).y > 0.7f)
        assertTrue(AvatarFit.spot("fox", star.emoji).x > 0.6f)
    }

    @Test fun mapScenerySitsClearOfPlacesAndRoad() {
        // A phone held sideways and a tablet: places as the map lays them out.
        for ((w, h, d) in listOf(Triple(1320f, 500f, 150f), Triple(1800f, 1100f, 200f))) {
            val heights = listOf(0.3f, 0.68f, 0.4f, 0.72f, 0.27f, 0.6f, 0.36f, 0.7f, 0.31f)
            val places = heights.mapIndexed { i, y -> w * (i + 1f) / 10f to h * y }
            val size = d * 0.42f
            val spots = MapDecor.spots(w, h, places, d, size, 6)
            assertTrue(spots.size >= 3, "only ${spots.size} spots on $w x $h")
            assertEquals(spots, MapDecor.spots(w, h, places, d, size, 6))
            for ((x, y) in spots) {
                assertTrue(x - size / 2 >= 0 && x + size / 2 <= w && y - size / 2 >= 0 && y + size / 2 <= h)
                assertTrue(places.all { kotlin.math.hypot((it.first - x).toDouble(), (it.second - y).toDouble()) >= d * 0.62 + size / 2 - 0.01 })
            }
        }
    }
}
