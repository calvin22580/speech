package com.example.speechpractice.core

import kotlin.random.Random

/**
 * Talking games (Update Brief 4, 2.7): games that move from saying single words to using them. They use the usual
 * practice prompt, scoring and turn-taking, and are never offered in Listening mode (they are not in ListeningRules.games).
 */
object TalkingGames {
    /** Busy picture: find pictures hidden in a big scene and say a sentence about each one. */
    const val BUSY = "busy"

    /** What's in the box?: a box shakes, the child guesses what is inside from 2 or 3 pictures by saying the word, then it opens. */
    const val BOX = "box"

    /**
     * Describe and find (2 players): one player looks at a secret picture and describes it without saying its name, the
     * next player finds it among 4 pictures, then they swap. Each go belongs to the describer, so only a child's own goes
     * are scored; a grown-up's goes are not logged, as in every game.
     */
    const val DESCRIBE = "describe"

    /** All talking games, in the order they join the map. */
    val ids = listOf(BUSY, BOX, DESCRIBE)

    private val ARTICLES = setOf("a", "an", "some", "the")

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
    fun foundSentence(item: PracticeItem, article: String?): String? = withArticle(item, article)?.let { "I found $it" }

    /** The guess the child says in What's in the box?: "Is it a cat?". Single words only, like [foundSentence]. */
    fun guessSentence(item: PracticeItem, article: String?): String? = withArticle(item, article)?.let { "Is it $it?" }

    /** "a cat" for a single word with an article; null when the word is said as usual. */
    private fun withArticle(item: PracticeItem, article: String?): String? =
        if (item.isSoundCard || item.level != Level.WORDS || article !in ARTICLES) null else "$article ${item.word}"

    /** Pictures to choose between in What's in the box?: 2 for 4–5 year olds, 3 for older children. */
    fun boxChoices(ageBand: AgeBand?): Int = if (ageBand == AgeBand.OLDER) 3 else 2

    /** The choices with no word twice (a list with only one word gives one choice). */
    fun distinctChoices(items: List<PracticeItem>): List<PracticeItem> = items.distinctBy { it.identity }

    /** What the bird says when the box opens, whatever was guessed: "It's a cat!" ("It's tennis!" when there's no article). */
    fun revealLine(item: PracticeItem, article: String?): String = when {
        item.isSoundCard -> item.display
        article in ARTICLES -> "It's $article ${item.word}!"
        else -> "It's ${item.word}!"
    }

    /** Pictures to find the secret one among in Describe and find. */
    const val DESCRIBE_CHOICES = 4

    /** Describe and find needs two players: a child who starts it alone gets a grown-up joining in. */
    fun needsPartner(gameId: String, seats: Int): Boolean = gameId == DESCRIBE && seats < 2

    /** Who finds the describer's picture: the next player along, so everyone describes and everyone finds. */
    fun finder(describer: Int, players: Int): Int = if (players < 2) describer else Math.floorMod(describer + 1, players)

    /** Questions that help a describer get going. The bird asks one when it is tapped. */
    val clues = listOf("What colour is it?", "Where do you find it?", "What does it do?")

    /** What the describer says once their picture is found: "It's a cat!". Single words only, like [foundSentence]. */
    fun describeSentence(item: PracticeItem, article: String?): String? = withArticle(item, article)?.let { "It's $it!" }

    /** "#RRGGBB" or "#RRGGBBAA" as 0xAARRGGBB. Anything unreadable is see-through. */
    fun argb(hex: String): Long {
        val h = hex.removePrefix("#")
        if (h.length != 6 && h.length != 8) return 0L
        val v = h.toLongOrNull(16) ?: return 0L
        return if (h.length == 6) 0xFF000000L or v else ((v and 0xFF) shl 24) or (v shr 8)
    }
}
