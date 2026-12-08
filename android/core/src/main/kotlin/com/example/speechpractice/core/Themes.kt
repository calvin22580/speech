package com.example.speechpractice.core

/**
 * Favourite themes (Update Brief 4, 2.6). A grown-up picks one on the child's profile page (dinosaurs, football,
 * unicorns, vehicles, animals or space). The theme:
 * - offers that theme's dress-up items, first in the row, alongside the everyday ones;
 * - shows the theme's pictures on the map;
 * - puts words that fit the theme first when a game draws words. It only changes the order: the words still come from
 *   the child's own sounds, positions and left-out sounds, so a theme never adds a word those would not allow.
 */
object Themes {
    /** The themes in the brief, in the order the picker shows them. */
    val IDS = listOf("dinosaurs", "football", "unicorns", "vehicles", "animals", "space")

    /** The pack's themes in picker order. */
    fun all(pack: ContentPack): List<ThemeDef> = pack.themes.sortedBy { IDS.indexOf(it.id).let { i -> if (i < 0) IDS.size else i } }

    fun byId(pack: ContentPack, id: String?): ThemeDef? = id?.let { pack.themes.firstOrNull { t -> t.id == it } }

    /** The theme's name for grown-ups, or "None". */
    fun name(pack: ContentPack, id: String?) = byId(pack, id)?.name ?: "None"

    /** The picker picture: the theme's first decoration. */
    fun picture(theme: ThemeDef): String? = theme.decorations.firstOrNull()

    /** Ids of the pack's words that fit the theme. Used only to order words, never to add them. */
    fun itemIds(pack: ContentPack, id: String?): Set<String> {
        val t = byId(pack, id) ?: return emptySet()
        return pack.items.filter { t.match.matches(it) }.map { it.id }.toSet()
    }

    /** Pictures for the map, or none without a theme. */
    fun decorations(pack: ContentPack, id: String?): List<String> = byId(pack, id)?.decorations.orEmpty()

    /**
     * The dress-up row: the item being worn if it belongs to another theme (so it can still be seen and taken off),
     * then this theme's unlocked items, then the everyday ones. Items of other themes are not offered.
     */
    fun dressUp(pack: ContentPack, stars: Int, theme: String?, wearing: String?): List<AvatarItem> {
        val open = pack.avatarItems.filter { stars >= it.stars }
        val mine = if (theme == null) emptyList() else open.filter { it.theme == theme }
        val everyday = open.filter { it.theme == null }
        val worn = open.filter { it.emoji == wearing && it !in mine && it !in everyday }
        return worn + mine + everyday
    }

    /** Orders a deck so the theme's words come first; each part keeps its own shuffle. */
    fun <T> favouritesFirst(items: List<T>, isFavourite: (T) -> Boolean): List<T> {
        val (fav, rest) = items.partition(isFavourite)
        return fav + rest
    }
}

/**
 * Where scenery goes on the map (the favourite theme's pictures now; later seasonal pictures and visitors): spots on the
 * land clear of the game places and of the road between them. All numbers are in the map's own units (dp).
 */
object MapDecor {
    /**
     * Up to [count] spots on land [w] x [h] for pictures [size] across. [places] are the game places in road order and
     * [d] is a place's size. Spots keep [size] clear of the land's edge, away from each place, off the road and apart from
     * each other. The same map always gives the same spots.
     */
    fun spots(w: Float, h: Float, places: List<Pair<Float, Float>>, d: Float, size: Float, count: Int): List<Pair<Float, Float>> {
        if (count <= 0 || w <= size || h <= size) return emptyList()
        // The road: in from the left edge, through every place in turn, out to the right edge.
        val road = buildList {
            places.firstOrNull()?.let { add(0f to it.second) }
            addAll(places)
            places.lastOrNull()?.let { add(w to it.second) }
        }
        val out = ArrayList<Pair<Float, Float>>()
        val half = size / 2
        for (k in 0 until 400) {
            val x = half + ((k * 0.618034f + 0.11f) % 1f) * (w - size)
            val y = half + ((k * 0.381966f + 0.37f) % 1f) * (h - size)
            if (places.any { hypot(it.first - x, it.second - y) < d * 0.62f + half }) continue
            if (road.zipWithNext().any { (a, b) -> toSegment(x, y, a, b) < d * 0.22f + half }) continue
            if (out.any { hypot(it.first - x, it.second - y) < size * 1.6f }) continue
            out.add(x to y)
            if (out.size == count) break
        }
        return out
    }

    private fun hypot(a: Float, b: Float) = kotlin.math.sqrt(a * a + b * b)

    private fun toSegment(x: Float, y: Float, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val len = dx * dx + dy * dy
        val t = if (len == 0f) 0f else (((x - a.first) * dx + (y - a.second) * dy) / len).coerceIn(0f, 1f)
        return hypot(x - (a.first + t * dx), y - (a.second + t * dy))
    }
}
