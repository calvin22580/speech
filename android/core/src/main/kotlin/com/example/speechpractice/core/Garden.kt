package com.example.speechpractice.core

/**
 * Something that grows (Update Brief 4, 2.5): each child's garden, reached from the map. A new plant grows for every
 * 50 words practised (in the app or away from the screen), and the garden friend gets bigger and gains things to wear.
 * The garden only ever grows: the highest level reached is kept on the profile (growth_level), so it never shrinks,
 * wilts or goes backwards, whatever happens to the practice records and however long the gap.
 *
 * A child coming back after a week or more away is welcomed by name, with no mention of the days missed.
 */
object Garden {
    /** The garden's place on the map: one more stop at the end of the road, after the games. */
    const val PLACE = "garden"
    const val NAME = "My garden"
    const val WORDS_PER_PLANT = 50
    /** Days away before the "welcome back". */
    const val AWAY_DAYS = 7
    /** The friend grows one size every few plants, up to [MAX_SIZE]. */
    const val PLANTS_PER_SIZE = 3
    const val MAX_SIZE = 8

    /** Plant pictures, in the order they grow (then round again). */
    val PLANTS = listOf(
        "plant_daisy", "plant_tulip", "plant_bush", "plant_rose", "plant_corn", "plant_mushroom",
        "plant_thistle", "plant_cabbage", "plant_tulip", "plant_lettuce", "plant_daisy", "plant_tree",
    )
    const val SEED = "plant_seed"

    /** Things the friend wears, and the number of plants that brings each one. Later ones are added, never swapped out. */
    val WEARS = listOf(4 to "bow", 8 to "glasses", 14 to "cap", 24 to "crown")

    /** Said by Pip (recorded voice). The welcome on screen also has the child's name. */
    const val LOOK = "Look at your garden! It grows when you practise."
    const val GROWN = "Your garden has grown!"
    const val EMPTY = "Practise some words to grow your first flower!"
    const val WELCOME_SPOKEN = "Welcome back! Your garden missed you. Let's grow it some more."

    fun welcome(name: String) = "Welcome back, ${name.trim().split(Regex("\\s+")).first()}! Your garden missed you, let's grow it some more."

    /** Plants grown: one per 50 words, never less than the highest already reached. */
    fun level(totalWords: Int, stored: Int): Int = maxOf(stored.coerceAtLeast(0), totalWords.coerceAtLeast(0) / WORDS_PER_PLANT)

    /** The garden's plants in the order they grew. */
    fun plants(level: Int): List<String> = List(level.coerceAtLeast(0)) { PLANTS[it % PLANTS.size] }

    /** The friend's size step, 0 to [MAX_SIZE]. */
    fun size(level: Int): Int = (level.coerceAtLeast(0) / PLANTS_PER_SIZE).coerceAtMost(MAX_SIZE)

    /** How big the friend is drawn, as a share of the largest: from a little under half to full size. */
    fun scale(level: Int): Float = 0.45f + 0.55f * size(level) / MAX_SIZE

    /** What the friend wears (dress-up item ids). A crown takes the cap's place on the head; nothing is ever taken away otherwise. */
    fun wearing(level: Int): List<String> {
        val got = WEARS.filter { level >= it.first }.map { it.second }
        return if ("crown" in got) got - "cap" else got
    }

    /** The garden friend: a hedgehog, or a rabbit when the child's own friend is the hedgehog. */
    fun friend(avatarId: String) = if (avatarId == "hedgehog") "rabbit" else "hedgehog"

    /** Plants new since the garden was last looked at (they grow in with a little pop). */
    fun newSince(seen: Int?, level: Int): Int = if (seen == null) 0 else (level - seen).coerceAtLeast(0)

    /** True when the child is back after [AWAY_DAYS] or more days since they were last here. */
    fun welcomeBack(lastActiveDay: String?, today: String): Boolean =
        lastActiveDay != null && Dates.dayNumber(today) - Dates.dayNumber(lastActiveDay) >= AWAY_DAYS

    /** Settings key: the garden level the child last saw. */
    fun seenKey(profileId: String) = "garden_seen:$profileId"
}
