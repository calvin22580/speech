package com.example.speechpractice.core

/**
 * A world that changes (Update Brief 4, 2.4). The map follows the seasons by the device's date: winter brings snow on
 * the garden hills, frozen edges round the islands and extra stars in space; spring, summer and autumn have their own
 * touches; December is the Christmas version of winter. Each season also dots a few pictures about the map. The
 * grown-up can switch this off (AdultSettings.seasonalDecorations); the map then looks as it always did.
 *
 * Each week a visitor appears somewhere on the map, taking turns from content/world.json. Tapping it makes it hop and
 * the bird says hello to it. Everything is in the app, so it all works offline.
 */
object World {
    const val WINTER = "winter"
    const val SPRING = "spring"
    const val SUMMER = "summer"
    const val AUTUMN = "autumn"
    const val CHRISTMAS = "christmas"

    /** How a visitor is drawn: as it is, swimming, in a little pond, in a rubber ring, or in a space bubble. */
    const val PLAIN = "plain"
    const val SWIM = "swim"
    const val POND = "pond"
    const val RING = "ring"
    const val BUBBLE = "bubble"

    /** Map pictures for each season and theme: as many as there is room for, up to these. */
    const val SEASON_PICTURES = 3
    const val THEME_PICTURES = 6

    private fun month(day: String) = day.substring(5, 7).toIntOrNull() ?: 1

    /** The season for a day ("2026-12-08"), by month as in the UK: winter is December to February, spring March to May, and so on. */
    fun season(day: String): String = when (month(day)) {
        12, 1, 2 -> WINTER
        3, 4, 5 -> SPRING
        6, 7, 8 -> SUMMER
        else -> AUTUMN
    }

    /** December: winter with Christmas pictures. */
    fun christmas(day: String) = month(day) == 12

    /** What the map shows for the season. [land] pictures are for the garden and water worlds, [space] for the space world. */
    data class Look(val season: String, val christmas: Boolean, val land: List<String>, val space: List<String>) {
        fun pictures(world: Int) = if (world % 3 == 2) space else land
    }

    /** The season's look for [day], or null when seasonal decorations are switched off. */
    fun look(pack: ContentPack, day: String, on: Boolean): Look? {
        if (!on) return null
        val season = season(day)
        val xmas = christmas(day)
        val pictures = pack.world?.seasons?.get(if (xmas) CHRISTMAS else season)
        return Look(season, xmas, pictures?.land.orEmpty(), pictures?.space.orEmpty())
    }

    /** The week a day falls in, counting weeks that start on a Monday. */
    fun week(day: String): Long = Math.floorDiv(Dates.dayNumber(day) + 3, 7L)

    /**
     * This week's visitor: they take turns, a new one each Monday, the same for every child. A visitor that is the child's
     * own friend ([avatarId]) lets the next one come instead.
     */
    fun visitor(pack: ContentPack, day: String, avatarId: String?): VisitorDef? {
        val all = pack.world?.visitors.orEmpty()
        if (all.isEmpty()) return null
        val i = Math.floorMod(week(day), all.size.toLong()).toInt()
        return if (all[i].id == avatarId && all.size > 1) all[(i + 1) % all.size] else all[i]
    }

    /** How [v] is drawn in a world (0 garden, 1 water, 2 space), so it always looks at home. */
    fun dress(v: VisitorDef, world: Int): String = when (world % 3) {
        0 -> if (v.home == "water") POND else PLAIN
        1 -> if (v.home == "water") SWIM else RING
        else -> if (v.home == "space") PLAIN else BUBBLE
    }

    /** A picture placed on the map, at its centre. */
    data class Placed(val name: String, val x: Float, val y: Float)

    /** Where the map's extras go: the visitor's spot (null with no visitor) and the theme and season pictures. */
    data class Scenery(val visitor: Pair<Float, Float>?, val pictures: List<Placed>)

    /**
     * Spots for the visitor, the favourite theme's pictures and the season's pictures, clear of the places and the road
     * (see [MapDecor.spots]). The visitor always comes first. When room is short, as on a phone held sideways, the theme
     * and the season take turns for what is left, so both still show.
     */
    fun scenery(
        w: Float, h: Float, places: List<Pair<Float, Float>>, d: Float, size: Float,
        visitor: Boolean, theme: List<String>, season: List<String>,
    ): Scenery {
        val themed = if (theme.isEmpty()) emptyList() else List(THEME_PICTURES) { theme[it % theme.size] }
        val seasonal = if (season.isEmpty()) emptyList() else List(minOf(SEASON_PICTURES, season.size)) { season[it] }
        val order = ArrayList<String>()
        for (k in 0 until maxOf(themed.size, seasonal.size)) {
            themed.getOrNull(k)?.let { order.add(it) }
            seasonal.getOrNull(k)?.let { order.add(it) }
        }
        val count = order.size + if (visitor) 1 else 0
        val spots = MapDecor.spots(w, h, places, d, size, count)
        val own = if (visitor) spots.firstOrNull() ?: (size / 2 to h - size / 2) else null
        val rest = if (visitor) spots.drop(1) else spots
        return Scenery(own, rest.zip(order) { (x, y), name -> Placed(name, x, y) })
    }
}
