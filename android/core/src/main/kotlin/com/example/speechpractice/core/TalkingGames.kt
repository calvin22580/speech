package com.example.speechpractice.core

import kotlin.random.Random

/**
 * Talking games (Update Brief 4, 2.7): games that move from saying single words to using them. They use the usual
 * practice prompt, scoring and turn-taking, and are never offered in Listening mode (they are not in ListeningRules.games).
 */
object TalkingGames {
    /** Busy picture: find pictures hidden in a big scene and say a sentence about each one. */
    const val BUSY = "busy"

    /** All talking games, in the order they join the map. */
    val ids = listOf(BUSY)

    /** Pictures hidden in each busy picture: 8 for 4–5 year olds, 10 for older children (the brief asks for 8 to 12). */
    fun busyCount(ageBand: AgeBand?, places: Int): Int = minOf(if (ageBand == AgeBand.OLDER) 10 else 8, places)

    /** The scene for a round: the park, the kitchen and the beach in turn. Null when the content pack has none. */
    fun scene(pack: ContentPack, round: Int): BusyScene? =
        if (pack.busyScenes.isEmpty()) null else pack.busyScenes[Math.floorMod(round, pack.busyScenes.size)]

    /** Which hiding places get a picture this round: [n] different ones, picked at random. The rest stay empty. */
    fun hidingPlaces(scene: BusyScene, n: Int, random: Random): List<Int> = scene.spots.indices.shuffled(random).take(n)

    /** The word bank's article for a picture ("a", "an", "some" or "none"), or "the" for a grown-up's own word. */
    fun article(pack: ContentPack, item: PracticeItem): String? = when {
        item.itemId != null -> pack.itemById[item.itemId]?.article
        item.customItemId != null -> "the"
        else -> null
    }

    /**
     * The sentence the child says about a picture they found: "I found a cat". Only for single words: at the phrase and
     * sentence levels the word is already in a phrase, and a sound on its own has no word. Words without an article
     * ("tennis") are said on their own, as usual. The trial still records the word itself, so reports don't change.
     */
    fun foundSentence(item: PracticeItem, article: String?): String? {
        if (item.isSoundCard || item.level != Level.WORDS) return null
        return when (article) {
            "a", "an", "some", "the" -> "I found $article ${item.word}"
            else -> null
        }
    }

    /** "#RRGGBB" or "#RRGGBBAA" as 0xAARRGGBB. Anything unreadable is see-through. */
    fun argb(hex: String): Long {
        val h = hex.removePrefix("#")
        if (h.length != 6 && h.length != 8) return 0L
        val v = h.toLongOrNull(16) ?: return 0L
        return if (h.length == 6) 0xFF000000L or v else ((v and 0xFF) shl 24) or (v shr 8)
    }
}
