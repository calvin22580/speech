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

/** A word that goes with the noun at the two-word level: a describing word before it or an action word after it. */
data class PhraseModifier(val text: String, val after: Boolean, val effect: String?) {
    fun join(word: String) = if (after) "$word $text" else "$text $word"
}

/**
 * Practice engine (spec 6.3). Builds each profile's item pool from its active targets (ENG-01),
 * draws items without repeats (ENG-02), interleaves targets (ENG-03) and builds the text that is
 * shown and said at each level (ENG-06, TGT-09, 9.2).
 */
class PracticeEngine(
    private val pack: ContentPack,
    private val flags: FeatureFlags = FeatureFlags(),
) {
    companion object {
        /** Word-length choices in the target editor; 4 stands for four or more syllables. */
        val SYLLABLE_BUCKETS = listOf(1, 2, 3, 4)
    }

    /** The word lengths in use: the adult's ticks, or the starting ticks for the child's age (4–5: one and two syllables). */
    fun syllables(target: Target, ageBand: AgeBand?): Set<Int> =
        target.syllables.ifEmpty { if (ageBand == AgeBand.YOUNG) setOf(1, 2) else SYLLABLE_BUCKETS.toSet() }

    /** Phrase levels use single things you can count ("a dog"), so the phrase reads naturally; plurals stay at word level. */
    internal fun phraseable(item: PackItem, level: Level): Boolean {
        if (item.plural) return false
        return when (level) {
            Level.TWO_WORD -> item.article == "a" || item.article == "an"
            Level.CARRIER -> item.article != "none"
            else -> true
        }
    }

    /** Everything that fits the target apart from the word-length ticks. */
    private fun candidates(target: Target, includeHidden: Boolean): List<PackItem> {
        if (target.level == Level.ISOLATION) return emptyList()
        val wanted = SoundTarget(target.soundId, target.position)
        // A cluster is never left out for the single sounds it is made of (s-clusters with "s" left out still have "spoon").
        val excluded = target.excludedSounds - target.soundId - (pack.soundById[target.soundId]?.parts ?: emptyList()).toSet()
        val all = pack.items.filter { item ->
            item.status != "retired" &&
                (item.status == "approved" || flags.allowDraftContent) &&
                wanted in item.targetSet &&
                item.sounds.none { it in excluded } &&
                !pack.isCheckWord(item.text) &&
                (target.level != Level.SENTENCE || item.sentence != null) &&
                (includeHidden || item.id !in target.hiddenItemIds)
        }
        if (target.level == Level.TWO_WORD || target.level == Level.CARRIER) {
            val fit = all.filter { phraseable(it, target.level) }
            if (fit.isNotEmpty()) return fit
        }
        return all
    }

    /** Items one target will use (also the adult's word preview, TGT-08, with hidden items kept). */
    fun itemsFor(target: Target, ageBand: AgeBand?, includeHidden: Boolean = false): List<PackItem> {
        val lengths = syllables(target, ageBand)
        return candidates(target, includeHidden).filter { minOf(it.syllables, 4) in lengths }
    }

    /** How many words each length would add, whatever is ticked now, so the editor can grey out lengths with none. */
    fun syllableCounts(target: Target): Map<Int, Int> = candidates(target, false).groupingBy { minOf(it.syllables, 4) }.eachCount()

    /** Own words for the target. One that matches a new words check word is left out, so the check stays a fair test. */
    fun customFor(target: Target, custom: List<CustomItem>) =
        custom.filter { it.soundId == target.soundId && it.position == target.position && !pack.isCheckWord(it.text) }

    /** Number of items the target can draw; the target editor warns under 5 (ENG-09). */
    fun poolSize(target: Target, ageBand: AgeBand?, custom: List<CustomItem>): Int =
        if (target.level == Level.ISOLATION) 1 else itemsFor(target, ageBand).size + customFor(target, custom).size

    /** Sounds a phrase must not contain: the target, the sounds the adult left out, and the target's partner sound. */
    private fun avoid(target: Target): Set<String> {
        val s = HashSet(target.excludedSounds)
        s.add(target.soundId)
        // A cluster also avoids its main sound: "s" for s-clusters, "l" for l-clusters.
        val own = setOf(target.soundId) + (pack.soundById[target.soundId]?.avoid ?: emptyList()) + (if (target.soundId == "sclusters") setOf("s") else emptySet())
        s.addAll(own)
        for (pair in pack.soundPairs) if (pair.any { it in own }) s.addAll(pair)
        return s
    }

    /** Carrier phrases that suit the target (sound filter) and, when given, the word's category. Never empty. */
    fun carrierStems(target: Target, category: String? = null): List<CarrierStem> {
        val a = avoid(target)
        val bySound = pack.carrierStems.filter { stem -> stem.sounds.none { it in a } }.ifEmpty { listOf(pack.carrierStems.first()) }
        if (category == null) return bySound
        return bySound.filter { it.categories?.contains(category) ?: true }.ifEmpty { bySound }
    }

    fun defaultCarrierStem(target: Target): CarrierStem = carrierStems(target).first()

    /** The one phrase used every time, or null when the target mixes phrases. */
    fun fixedCarrierStem(target: Target): CarrierStem? = target.carrierStemId?.let { id -> pack.carrierStems.firstOrNull { it.id == id } }

    fun carrierStem(target: Target) = fixedCarrierStem(target) ?: defaultCarrierStem(target)

    /** Describing words (before the noun) and action words (after it) that pass the sound filter. Never empty. */
    fun modifiers(target: Target): List<PhraseModifier> {
        val a = avoid(target)
        fun ok(w: DescribingWord) = w.sounds.none { it in a }
        val out = pack.describingWords.filter(::ok).map { PhraseModifier(it.text, false, it.effect) } +
            pack.actionWords.filter(::ok).map { PhraseModifier(it.text, true, it.effect) }
        return out.ifEmpty { pack.describingWords.map { PhraseModifier(it.text, false, it.effect) } }
    }

    fun carrierText(stem: CarrierStem, word: String, article: String): String =
        if (!stem.usesArticle) stem.text.replace("___", word)
        else when (article) {
            "an" -> stem.text.replace("a ___", "an $word")
            "some" -> stem.text.replace("a ___", "some $word")
            "none" -> stem.text.replace("a ___", word)
            else -> stem.text.replace("___", word)
        }

    /** The text for one level. [variant] steps through the phrases in order (used for previews; games mix them at random). */
    fun phrase(target: Target, word: String, article: String, sentence: String?, variant: Int): String = when (target.level) {
        Level.ISOLATION -> pack.soundById[target.soundId]?.card?.say ?: word
        Level.WORDS -> word
        Level.TWO_WORD -> {
            val mods = modifiers(target)
            mods[Math.floorMod(variant, mods.size)].join(word)
        }
        Level.CARRIER -> {
            val stems = fixedCarrierStem(target)?.let { listOf(it) } ?: carrierStems(target)
            carrierText(stems[Math.floorMod(variant, stems.size)], word, article)
        }
        Level.SENTENCE -> sentence ?: word
    }

    /** Creates a fresh sequencer for one player's active targets. Words that fit the child's favourite [theme] come first. */
    fun sequencer(targets: List<Target>, ageBand: AgeBand?, custom: List<CustomItem>, random: Random = Random.Default, theme: String? = null) =
        ItemSequencer(this, pack, targets.filter { it.active }, ageBand, custom, random, Themes.itemIds(pack, theme))
}

class ItemSequencer internal constructor(
    private val engine: PracticeEngine,
    private val pack: ContentPack,
    targets: List<Target>,
    ageBand: AgeBand?,
    custom: List<CustomItem>,
    private val random: Random,
    /** Words that fit the child's favourite theme (Update Brief 4, 2.6): they lead each new deck. */
    private val favourite: Set<String> = emptySet(),
) {
    private class Source(val target: Target, var items: List<PracticeItem>) {
        var deck = ArrayDeque<PracticeItem>()
    }

    private var sources: List<Source>
    private var rotation = ArrayDeque<Source>()

    /**
     * Listening games pick the next sound at random, so the child cannot guess it from the order (two sounds would
     * otherwise simply take turns). The same sound never comes more than three times running.
     */
    val randomOrder = targets.isNotEmpty() && targets.all { ListeningRules.isListening(it.id) }
    private var run = 0

    /** True when a word came from one of this list's targets. */
    fun owns(targetId: String): Boolean {
        if (sources.any { it.target.id == targetId }) return true
        // Sound Tower: the same sound at another level ("<target>@two_word"), or the listening step for one of the sounds.
        val base = TowerRules.baseTargetId(targetId)
        if (base != targetId && sources.any { it.target.id == base }) return true
        val heard = ListeningRules.parts(targetId)?.first
        return heard != null && sources.any { it.target.soundId == heard }
    }

    /** The targets this list draws from (Sound Tower climbs each one through the levels). */
    val targets: List<Target> get() = sources.map { it.target }
    private var lastIdentity: String? = null
    private var lastSource: Source? = null
    private var lastStemId: String? = null
    private var lastModifier: String? = null

    init {
        sources = targets.mapNotNull { t ->
            val items = buildItems(t, ageBand, custom)
            if (items.isEmpty()) null else Source(t, items)
        }
    }

    val isEmpty get() = sources.isEmpty()
    val targetIds get() = sources.map { it.target.id }

    /** Different items left to draw from. */
    val poolSize get() = sources.sumOf { it.items.size }

    private fun buildItems(t: Target, ageBand: AgeBand?, custom: List<CustomItem>): List<PracticeItem> {
        if (t.level == Level.ISOLATION) {
            val s = pack.soundById[t.soundId] ?: return emptyList()
            // Listening games can use any sound that can be said on its own, with or without a cue card. Clusters cannot.
            val card = s.card ?: return if (ListeningRules.isListening(t.id) && s.alone) listOf(
                PracticeItem(null, null, t.id, t.soundId, t.position, t.level, t.promptMode, s.label, pack.symbol(t.soundId), s.emoji, isSoundCard = true),
            ) else emptyList()
            return listOf(
                PracticeItem(null, null, t.id, t.soundId, t.position, t.level, t.promptMode, card.name, card.say, card.emoji, isSoundCard = true),
            )
        }
        val builtIn = engine.itemsFor(t, ageBand).map { item ->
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
            val shuffled = src.items.shuffled(random)
            val fresh = (if (favourite.isEmpty()) shuffled else Themes.favouritesFirst(shuffled) { it.itemId in favourite }).toMutableList()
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
        val src = if (randomOrder && sources.size > 1) {
            val last = lastSource?.target?.soundId
            val pool = if (run >= 3) sources.filter { it.target.soundId != last }.ifEmpty { sources } else sources
            pool.random(random)
        } else {
            if (rotation.isEmpty()) refillRotation()
            rotation.removeFirst()
        }
        run = if (src.target.soundId == lastSource?.target?.soundId) run + 1 else 1
        val raw = draw(src)
        lastIdentity = raw.identity
        lastSource = src
        if (raw.isSoundCard) return raw // display is already the card's sound
        val packItem = raw.itemId?.let { pack.itemById[it] }
        val target = src.target
        return when (target.level) {
            Level.TWO_WORD -> {
                // A different describing or action word each time, never the same twice in a row.
                val all = engine.modifiers(target)
                val m = (if (all.size > 1) all.filter { it.text != lastModifier } else all).random(random)
                lastModifier = m.text
                raw.copy(display = m.join(raw.word), effect = m.effect)
            }
            Level.CARRIER -> {
                val stem = engine.fixedCarrierStem(target) ?: run {
                    val all = engine.carrierStems(target, packItem?.category)
                    (if (all.size > 1) all.filter { it.id != lastStemId } else all).random(random)
                }
                lastStemId = stem.id
                raw.copy(display = engine.carrierText(stem, raw.word, packItem?.article ?: "a"), stemIcon = stem.icon)
            }
            Level.SENTENCE -> raw.copy(display = if (raw.customItemId != null) raw.word else packItem?.sentence ?: raw.word)
            else -> raw.copy(display = raw.word)
        }
    }

    /** Draws [n] items at once, e.g. for a Pairs board. */
    fun take(n: Int) = List(n) { next() }

    /** Stops offering an item for the rest of the game (an adult hid it from the word card). Keeps at least one item. */
    fun remove(identity: String): Boolean {
        if (poolSize <= 1) return false
        var removed = false
        for (s in sources) if (s.items.any { it.identity == identity }) {
            s.items = s.items.filter { it.identity != identity }
            s.deck.removeAll { it.identity == identity }
            removed = true
        }
        if (removed) {
            sources = sources.filter { it.items.isNotEmpty() }
            rotation.removeAll { it.items.isEmpty() }
        }
        return removed
    }
}
