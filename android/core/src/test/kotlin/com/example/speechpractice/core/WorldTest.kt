package com.example.speechpractice.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 2.4: a world that changes. Kept in step with ios/SpeechCore/Tests/WorldTests.swift.
private val worldPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

class WorldTest {
    @Test fun seasonsFollowTheDate() {
        assertEquals(World.WINTER, World.season("2027-01-15"))
        assertEquals(World.WINTER, World.season("2027-02-28"))
        assertEquals(World.SPRING, World.season("2027-03-01"))
        assertEquals(World.SPRING, World.season("2027-05-31"))
        assertEquals(World.SUMMER, World.season("2027-06-01"))
        assertEquals(World.SUMMER, World.season("2027-08-31"))
        assertEquals(World.AUTUMN, World.season("2027-09-01"))
        assertEquals(World.AUTUMN, World.season("2027-11-30"))
        assertEquals(World.WINTER, World.season("2026-12-08"))
        assertTrue(World.christmas("2026-12-01"))
        assertTrue(World.christmas("2026-12-31"))
        assertFalse(World.christmas("2027-01-01"))
        assertFalse(World.christmas("2026-11-30"))
    }

    @Test fun everySeasonHasPicturesAndChristmasIsDifferent() {
        val days = listOf("2027-01-10", "2027-04-10", "2027-07-10", "2027-10-10", "2026-12-10")
        val looks = days.map { World.look(worldPack, it, on = true)!! }
        for (l in looks) {
            assertTrue(l.pictures(0).isNotEmpty(), l.season)
            assertTrue(l.pictures(1).isNotEmpty(), l.season)
            assertTrue(l.pictures(2).isNotEmpty(), l.season)
            assertEquals(l.land, l.pictures(4)) // world 4 is the water world again
        }
        assertEquals(4, looks.take(4).map { it.land }.toSet().size)
        val xmas = looks[4]
        assertEquals(World.WINTER, xmas.season)
        assertTrue(xmas.christmas)
        assertNotEquals(looks[0].land, xmas.land)
        assertFalse(looks[0].christmas)
    }

    @Test fun switchedOffShowsNothing() {
        assertNull(World.look(worldPack, "2026-12-10", on = false))
        // A pack from before this step has no pictures but still knows the season.
        val old = worldPack.copy(world = null)
        val look = World.look(old, "2027-07-10", on = true)!!
        assertEquals(World.SUMMER, look.season)
        assertTrue(look.land.isEmpty() && look.space.isEmpty())
        assertNull(World.visitor(old, "2027-07-10", null))
    }

    @Test fun aNewVisitorEachWeekFromAtLeastTwelve() {
        val visitors = worldPack.world!!.visitors
        assertTrue(visitors.size >= 12)
        assertEquals(visitors.size, visitors.map { it.id }.toSet().size)
        // 2026-12-07 is a Monday: the same visitor all week, a different one the next Monday.
        val monday = "2026-12-07"
        val week = (0..6).map { World.visitor(worldPack, Dates.addDays(monday, it), null)!!.id }.toSet()
        assertEquals(1, week.size)
        assertNotEquals(World.visitor(worldPack, "2026-12-13", null), World.visitor(worldPack, "2026-12-14", null))
        // Over as many weeks as there are visitors, every visitor comes once.
        val turns = visitors.indices.map { World.visitor(worldPack, Dates.addDays(monday, it * 7), null)!!.id }
        assertEquals(visitors.map { it.id }.toSet(), turns.toSet())
    }

    @Test fun theChildsOwnFriendDoesNotVisit() {
        val v = World.visitor(worldPack, "2026-12-08", null)!!
        val instead = World.visitor(worldPack, "2026-12-08", v.id)!!
        assertNotEquals(v.id, instead.id)
        assertEquals(v, World.visitor(worldPack, "2026-12-08", "someone-else"))
    }

    @Test fun visitorsLookAtHomeInEveryWorld() {
        val hedgehog = VisitorDef("hedgehog", "land", "")
        val whale = VisitorDef("whale", "water", "")
        val robot = VisitorDef("robot", "space", "")
        assertEquals(listOf(World.PLAIN, World.RING, World.BUBBLE), (0..2).map { World.dress(hedgehog, it) })
        assertEquals(listOf(World.POND, World.SWIM, World.BUBBLE), (0..2).map { World.dress(whale, it) })
        assertEquals(listOf(World.PLAIN, World.RING, World.PLAIN), (0..2).map { World.dress(robot, it) })
        for (v in worldPack.world!!.visitors) assertTrue(v.home in setOf("land", "water", "space") && v.says.contains("Hello"), v.id)
    }

    @Test fun theVisitorAlwaysHasASpotAndSharesTheRest() {
        val heights = listOf(0.3f, 0.68f, 0.4f, 0.72f, 0.27f, 0.6f, 0.36f, 0.7f, 0.31f, 0.64f)
        // A phone held upright (lots of room) and sideways (little room), with the 9 games and the garden.
        for ((w, h, d) in listOf(Triple(1452f, 624f, 133f), Triple(1452f, 500f, 165f))) {
            val places = List(10) { i -> w * (i + 1) / 11 to h * heights[i] }
            val s = World.scenery(w, h, places, d, d * 0.42f, visitor = true, theme = listOf("deco_a", "deco_b"), season = listOf("season_a", "season_b", "season_c", "season_d"))
            assertNotNull(s.visitor)
            assertTrue(s.pictures.any { it.name.startsWith("deco_") }, "theme at $h")
            assertTrue(s.pictures.any { it.name.startsWith("season_") }, "season at $h")
            assertTrue(s.pictures.count { it.name.startsWith("deco_") } <= World.THEME_PICTURES)
            assertTrue(s.pictures.count { it.name.startsWith("season_") } <= World.SEASON_PICTURES)
            val all = s.pictures.map { it.x to it.y } + s.visitor!!
            for ((x, y) in all) for ((px, py) in places) assertTrue(kotlin.math.hypot(x - px, y - py) >= d * 0.62f, "clear of the places")
        }
        val none = World.scenery(1452f, 624f, listOf(100f to 200f), 133f, 56f, visitor = false, theme = emptyList(), season = emptyList())
        assertNull(none.visitor)
        assertTrue(none.pictures.isEmpty())
    }
}
