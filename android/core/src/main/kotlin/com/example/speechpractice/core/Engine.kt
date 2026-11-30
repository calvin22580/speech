package com.example.speechpractice.core

import kotlin.random.Random

/** TEC-16 feature flags. Release builds must set allowDraftContent = false. */
data class FeatureFlags(
    val allowDraftContent: Boolean = true,
    val multiplayer: Boolean = false, // P2
    val voiceTrigger: Boolean = false, // P2
    val enforceTrial: Boolean = false, // LIC-02: switch on once store purchase is set up
    val edition: String = "home", // home | school
)

/**
 * Practice engine (spec 6.3). Builds each profile's item pool from its active targets (ENG-01),
 * draws items without repeats (ENG-02), interleaves targets (ENG-03) and builds the text that is
 * shown and said at each level (ENG-06, TGT-09, 9.2).
 */
class PracticeEngine(
    private val pack: ContentPack,
    private val flags: FeatureFlags = FeatureFlags(),
) {
    /** Items one target will use (also the adult's word preview, TGT-08, with hidden items kept). */
    fun itemsFor(target: Target, ageBand: AgeBand?, includeHidden: Boolean = false): List<PackItem> {
        if (target.level == Level.ISOLATION) return emptyList()
        val wanted = SoundTarget(target.soundId, target.position)
        val excluded = target.excludedSounds - target.soundId
        return pack.items.filter { item ->
            item.status != "retired" &&
                (item.status == "approved" || flags.allowDraftContent) &&
                wanted in item.targetSet &&
                item.sounds.none { it in excluded } &&
                (ageBand != AgeBand.YOUNG || item.syllables <= 2) &&
                (target.level != Level.SENTENCE || item.sentence != null) &&
                (includeHidden || item.id !in target.hiddenItemIds)
        }
    }

    fun customFor(target: Target, custom: List<CustomItem>) =
        custom.filter { it.soundId == target.soundId && it.position == target.position }

    /** Number of items the target can draw; the target editor warns under 5 (ENG-09). */
    fun poolSize(target: Target, ageBand: AgeBand?, custom: List<CustomItem>): Int =
        if (target.level == Level.ISOLATION) 1 else itemsFor(target, ageBand).size + customFor(target, custom).size

    fun defaultCarrierStem(target: Target): CarrierStem {
        val avoid = target.excludedSounds + target.soundId + (if (target.soundId == "sclusters") setOf("s") else emptySet())
        return pack.carrierStems.firstOrNull { stem -> stem.sounds.none { it in avoid } } ?: pack.carrierStems.first()
    }

    fun carrierStem(target: Target) =
        target.carrierStemId?.let { id -> pack.carrierStems.firstOrNull { it.id == id } } ?: defaultCarrierStem(target)

    private fun describingWords(target: Target): List<DescribingWord> {
        val avoid = target.excludedSounds + target.soundId + (if (target.soundId == "sclusters") setOf("s") else emptySet())
        return pack.describingWords.filter { w -> w.sounds.none { it in avoid } }.ifEmpty { pack.describingWords }
    }

    fun phrase(target: Target, word: String, article: String, sentence: String?, variant: Int): String = when (target.level) {
        Level.ISOLATION -> pack.soundById[target.soundId]?.card?.say ?: word
        Level.WORDS -> word
        Level.TWO_WORD -> {
            val words = describingWords(target)
            "${words[Math.floorMod(variant, words.size)].text} $word"
        }
        Level.CARRIER -> {
            val stem = carrierStem(target)
            val filled = if (!stem.usesArticle) stem.text.replace("___", word)
            else when (article) {
                "an" -> stem.text.replace("a ___", "an $word")
                "some" -> stem.text.replace("a ___", "some $word")
                "none" -> stem.text.replace("a ___", word)
                else -> stem.text.replace("___", word)
            }
            filled
        }
        Level.SENTENCE -> sentence ?: word
    }

    /** Creates a fresh sequencer for one player's active targets. */
    fun sequencer(targets: List<Target>, ageBand: AgeBand?, custom: List<CustomItem>, random: Random = Random.Default) =
        ItemSequencer(this, pack, targets.filter { it.active }, ageBand, custom, random)
}

class ItemSequencer internal constructor(
    private val engine: PracticeEngine,
    private val pack: ContentPack,
    targets: List<Target>,
    ageBand: AgeBand?,
    custom: List<CustomItem>,
    private val random: Random,
) {
    private class Source(val target: Target, val items: List<PracticeItem>) {
        var deck = ArrayDeque<PracticeItem>()
    }

    private val sentenceLookup = HashMap<String, Pair<String, String?>>() // identity -> (article, sentence)
    private val sources: List<Source>
    private var rotation = ArrayDeque<Source>()
    private var lastIdentity: String? = null
    private var lastSource: Source? = null
    private var variant = 0

    init {
        sources = targets.mapNotNull { t ->
            val items = buildItems(t, ageBand, custom)
            if (items.isEmpty()) null else Source(t, items)
        }
    }

    val isEmpty get() = sources.isEmpty()
    val targetIds get() = sources.map { it.target.id }

    private fun buildItems(t: Target, ageBand: AgeBand?, custom: List<CustomItem>): List<PracticeItem> {
        if (t.level == Level.ISOLATION) {
            val s = pack.soundById[t.soundId] ?: return emptyList()
            val card = s.card ?: return emptyList()
            return listOf(
                PracticeItem(null, null, t.id, t.soundId, t.position, t.level, t.promptMode, card.name, card.say, card.emoji, isSoundCard = true),
            )
        }
        val builtIn = engine.itemsFor(t, ageBand).map { item ->
            sentenceLookup[item.id] = item.article to item.sentence
            PracticeItem(item.id, null, t.id, t.soundId, t.position, t.level, t.promptMode, item.text, item.text, item.image)
        }
        val own = engine.customFor(t, custom).map { c ->
            PracticeItem(null, c.id, t.id, t.soundId, t.position, t.level, t.promptMode, c.text, c.text, c.image)
        }
        return builtIn + own
    }

    private fun refillRotation() {
        val cycle = sources.flatMap { s -> List(s.target.weight.coerceIn(1, 2)) { s } }.shuffled(random).toMutableList()
        // Avoid the same target twice in a row across cycles when there is a choice.
        if (cycle.size > 1 && cycle.first() === lastSource) {
            val i = cycle.indexOfFirst { it !== lastSource }
            if (i > 0) cycle[0] = cycle[i].also { cycle[i] = cycle[0] }
        }
        rotation = ArrayDeque(cycle)
    }

    private fun draw(src: Source): PracticeItem {
        if (src.deck.isEmpty()) {
            val fresh = src.items.shuffled(random).toMutableList()
            if (fresh.size > 1 && fresh.first().identity == lastIdentity) {
                fresh[0] = fresh[1].also { fresh[1] = fresh[0] }
            }
            src.deck = ArrayDeque(fresh)
        }
        var item = src.deck.removeFirst()
        if (item.identity == lastIdentity && src.deck.isNotEmpty()) {
            val alt = src.deck.removeFirst()
            src.deck.addLast(item)
            item = alt
        }
        return item
    }

    /** Next practice item (one per game step). */
    fun next(): PracticeItem {
        check(!isEmpty) { "No practice items for these targets" }
        if (rotation.isEmpty()) refillRotation()
        val src = rotation.removeFirst()
        val raw = draw(src)
        lastIdentity = raw.identity
        lastSource = src
        val (article, sentence) = raw.itemId?.let { sentenceLookup[it] } ?: ("a" to null)
        val display = if (raw.isSoundCard) raw.display
        else if (raw.customItemId != null && src.target.level == Level.SENTENCE) raw.word
        else engine.phrase(src.target, raw.word, article, sentence, variant++)
        return raw.copy(display = display)
    }

    /** Draws [n] items at once, e.g. for a Pairs board. */
    fun take(n: Int) = List(n) { next() }
}
