package com.example.speechpractice.core

import kotlin.random.Random

/**
 * Listen first (Update Brief 4, 2.8). For a target with "Listen first" switched on, before a talking game starts, the
 * bird says 10 to 15 words with the target sound while their pictures float slowly past. The child just listens: nothing
 * is scored or recorded. It takes about 30 seconds and a grown-up can skip it.
 *
 * The words come from content/listen_first.csv (lists for the SLT lead to edit). A target with no list uses its own
 * practice words. It is not repeated for the same child within [AGAIN_AFTER_MS], so "Again" goes straight back in.
 */
object ListenFirst {
    /** At most this many words, however many targets have it on. */
    const val MAX_WORDS = 15
    /** Words taken from a target's practice words when it has no list. */
    const val PRACTICE_WORDS = 12
    /** Time for each word: 12 words take about 30 seconds. */
    const val WORD_MS = 2500L
    /** Not again for the same child within this time (so it comes once a sitting, not before every "Again"). */
    const val AGAIN_AFTER_MS = 20 * 60_000L

    /** Said by the bird (recorded voice) before and after the words. */
    const val INTRO = "Let's listen first."
    const val OUTRO = "Now it's your turn!"

    /** Settings key: when the child last heard listen first (ms). */
    fun heardKey(profileId: String) = "listen_heard:$profileId"

    /** True when listen first is due: never heard, or heard more than [AGAIN_AFTER_MS] ago. */
    fun due(heardAt: Long?, now: Long) = heardAt == null || now - heardAt >= AGAIN_AFTER_MS || now < heardAt

    /** The list for a target from the content file (empty when it has none). */
    fun listFor(pack: ContentPack, target: Target): List<PackItem> =
        pack.listenFirst.firstOrNull { it.sound == target.soundId && it.position == target.position.code }
            ?.items?.mapNotNull { pack.itemById[it] }.orEmpty()

    /**
     * The words to say for the [targets] that have listen first switched on: each one's list (or, with no list, some of
     * its own practice words), taken in turn, no word twice, up to [MAX_WORDS]. Empty when none has it on.
     */
    fun words(pack: ContentPack, engine: PracticeEngine, targets: List<Target>, ageBand: AgeBand?, random: Random = Random): List<PackItem> {
        val on = targets.filter { it.active && it.listenFirst }
        val lists = on.map { t -> listFor(pack, t).ifEmpty { engine.itemsFor(t, ageBand).shuffled(random).take(PRACTICE_WORDS) } }
        val out = LinkedHashMap<String, PackItem>()
        var k = 0
        while (out.size < MAX_WORDS && lists.any { k < it.size }) {
            for (l in lists) {
                val item = l.getOrNull(k) ?: continue
                if (out.size < MAX_WORDS) out.putIfAbsent(item.id, item)
            }
            k++
        }
        return out.values.toList()
    }
}
