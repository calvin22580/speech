package com.example.speechpractice.core


// Content pack loader (TEC-19): reads packs written by tools/validate_content.py and refuses invalid ones.

data class SoundCard(val emoji: String, val name: String, val say: String)

data class SoundDef(
    val id: String,
    val ipa: String,
    val label: String,
    val emoji: String,
    val positions: List<String>,
    val phase: String,
    val cluster: Boolean = false,
    val card: SoundCard? = null,
    /** A vowel sound ("ee", "a", "oa"). */
    val vowel: Boolean = false,
    /** How the sound is written on the buttons in the listening games ("k", "ee", "sp st"). */
    val symbol: String? = null,
    /** Sounds a carrier phrase or describing word should not contain when this sound is practised (s-clusters: "s"). */
    val avoid: List<String> = emptyList(),
    /** The single sounds a cluster is made of. A word is not left out for containing one of them. */
    val parts: List<String> = emptyList(),
) {
    val positionList get() = positions.map(Position::parse)
    val targetable get() = phase == "P1"
    /** The sound can be said on its own: a consonant, or a vowel with a sound card. Clusters cannot. */
    val alone get() = !cluster && (!vowel || card != null)
    /** Consonants, clusters or vowels, for grouping the sounds in a grown-up's list. */
    val group get() = if (vowel) "vowel" else if (cluster) "cluster" else "consonant"
}

data class CarrierStem(
    val id: String,
    val text: String,
    val sounds: List<String>,
    val usesArticle: Boolean,
    /** Symbol shown on the word card for this phrase. */
    val icon: String? = null,
    /** Word categories the phrase suits; null = any. */
    val categories: List<String>? = null,
)

data class DescribingWord(val text: String, val sounds: List<String>, val effect: String? = null)

data class Avatar(val id: String, val emoji: String, val name: String, val color: String)

data class StickerPack(val id: String, val stickers: List<String>)

data class AvatarItem(val id: String, val emoji: String, val stars: Int)

data class PackItem(
    val id: String,
    val text: String,
    val article: String,
    val ipa: String,
    val targets: List<String>,
    val sounds: List<String>,
    val syllables: Int,
    val ageBand: String,
    val category: String,
    val image: String,
    val sentence: String? = null,
    val accentFlag: String? = null,
    val status: String,
    val plural: Boolean = false,
) {
    val targetSet: Set<SoundTarget> by lazy { targets.map(SoundTarget::parse).toSet() }
}

data class ContentPack(
    val schema: Int,
    val id: String,
    val locale: String,
    val version: String,
    val checksum: String,
    val release: Boolean,
    val sounds: List<SoundDef>,
    val carrierStems: List<CarrierStem>,
    val describingWords: List<DescribingWord>,
    /** "-ing" words said after the noun at the two-word level ("dog running"). */
    val actionWords: List<DescribingWord> = emptyList(),
    /** Sounds made the same way apart from voicing (k/g, t/d…). A phrase with the partner of the target sound is left out too. */
    val soundPairs: List<List<String>> = emptyList(),
    val avatars: List<Avatar>,
    val stickerPacks: List<StickerPack>,
    val goalStickers: List<String>,
    val avatarItems: List<AvatarItem>,
    val items: List<PackItem>,
) {
    val soundById by lazy { sounds.associateBy { it.id } }
    /** How a sound is written on a listening button. */
    fun symbol(soundId: String) = soundById[soundId]?.symbol ?: if (soundId == "dh") "th" else soundId
    val itemById by lazy { items.associateBy { it.id } }
    val avatarById by lazy { avatars.associateBy { it.id } }
    val targetableSounds get() = sounds.filter { it.targetable }

    companion object {
        const val SUPPORTED_SCHEMA = 1

        /** Parses and validates a pack. Throws [InvalidContentPack] when it should be refused. */
        fun load(text: String): ContentPack {
            val pack = try {
                fromJson(J(MiniJson.parse(text) as Map<String, Any?>))
            } catch (e: Exception) {
                throw InvalidContentPack("Unreadable content pack: ${e.message}")
            }
            pack.validate()
            return pack
        }

        @Suppress("UNCHECKED_CAST")
        private fun fromJson(j: J) = ContentPack(
            schema = j.int("schema"), id = j.str("id"), locale = j.str("locale"), version = j.str("version"),
            checksum = j.str("checksum"), release = j.bool("release"),
            sounds = j.objs("sounds").map { s ->
                SoundDef(
                    s.str("id"), s.str("ipa"), s.str("label"), s.str("emoji"), s.strs("positions"), s.str("phase"), s.bool("cluster"),
                    s.obj("card")?.let { SoundCard(it.str("emoji"), it.str("name"), it.str("say")) },
                    s.bool("vowel"), s.strOrNull("symbol"), s.strsOrNull("avoid") ?: emptyList(), s.strsOrNull("parts") ?: emptyList(),
                )
            },
            carrierStems = j.objs("carrierStems").map {
                CarrierStem(it.str("id"), it.str("text"), it.strs("sounds"), it.bool("usesArticle"), it.strOrNull("icon"), it.strsOrNull("categories"))
            },
            describingWords = j.objs("describingWords").map { DescribingWord(it.str("text"), it.strs("sounds"), it.strOrNull("effect")) },
            actionWords = j.objsOrEmpty("actionWords").map { DescribingWord(it.str("text"), it.strs("sounds"), it.strOrNull("effect")) },
            soundPairs = j.listsOrEmpty("soundPairs"),
            avatars = j.objs("avatars").map { Avatar(it.str("id"), it.str("emoji"), it.str("name"), it.str("color")) },
            stickerPacks = j.objs("stickerPacks").map { StickerPack(it.str("id"), it.strs("stickers")) },
            goalStickers = j.strs("goalStickers"),
            avatarItems = j.objs("avatarItems").map { AvatarItem(it.str("id"), it.str("emoji"), it.int("stars")) },
            items = j.objs("items").map {
                PackItem(
                    it.str("id"), it.str("text"), it.str("article"), it.str("ipa"), it.strs("targets"), it.strs("sounds"),
                    it.int("syllables"), it.str("ageBand"), it.str("category"), it.str("image"), it.strOrNull("sentence"),
                    it.strOrNull("accentFlag"), it.str("status"), it.bool("plural"),
                )
            },
        )
    }

    fun validate() {
        fun fail(msg: String): Nothing = throw InvalidContentPack(msg)
        if (schema != SUPPORTED_SCHEMA) fail("Unsupported pack schema $schema")
        if (locale.isBlank()) fail("Pack has no locale")
        if (items.isEmpty()) fail("Pack has no items")
        val ids = HashSet<String>()
        for (i in items) {
            if (!ids.add(i.id)) fail("Duplicate item ${i.id}")
            if (i.text.isBlank() || i.image.isBlank()) fail("Item ${i.id} is missing text or picture")
            if (i.status !in setOf("draft", "approved", "retired")) fail("Item ${i.id} has bad status")
            if (release && i.status != "approved") fail("Release pack contains unapproved item ${i.id}")
            val derived = try { Ipa.deriveTargets(i.ipa).toSet() } catch (e: IllegalArgumentException) { fail("Item ${i.id}: ${e.message}") }
            if (derived != i.targetSet) fail("Item ${i.id} targets do not match its transcription")
            for (t in i.targetSet) if (soundById[t.sound] == null) fail("Item ${i.id} uses unknown sound ${t.sound}")
        }
        if (checksum.length != 64) fail("Bad checksum")
    }
}

class InvalidContentPack(msg: String) : Exception(msg)

/** Reads broad SSBE transcriptions. Mirrors tools/validate_content.py exactly. */
object Ipa {
    private val toSound = mapOf(
        "tʃ" to "ch", "dʒ" to "j", "k" to "k", "ɡ" to "g", "g" to "g", "t" to "t", "d" to "d", "f" to "f",
        "s" to "s", "ʃ" to "sh", "l" to "l", "r" to "r", "ɹ" to "r", "θ" to "th", "p" to "p", "b" to "b",
        "m" to "m", "n" to "n", "ŋ" to "ng", "h" to "h", "w" to "w", "j" to "y", "v" to "v", "z" to "z",
        "ð" to "dh", "ʒ" to "zh",
    )
    private const val VOWELS = "aeiouæɑɒɔəɜɪʊʌɛɐː"
    private const val IGNORED = "ˈˌ. "
    private val sClusterSeconds = setOf("p", "t", "k", "m", "n", "l", "w")
    private val lClusterFirsts = setOf("p", "b", "k", "ɡ", "g", "f")
    private val rClusterFirsts = setOf("p", "b", "t", "d", "k", "ɡ", "g", "f", "θ", "ʃ")
    /** Vowels are read as whole sounds, longest first: "aɪə" (fire), then two-symbol vowels, then single symbols. */
    private val vowelTokens = listOf("aɪə", "aʊə", "iː", "ɑː", "ɔː", "uː", "ɜː", "eɪ", "aɪ", "ɔɪ", "aʊ", "əʊ", "eə", "ɪə", "ʊə", "uə")
    /** The vowel sound each spelling stands for. Schwa (ə) and the rare "ʊə" are never practice targets. */
    private val vowelId = mapOf(
        "iː" to "ee", "i" to "ee", "ɪ" to "i", "e" to "e", "ɛ" to "e", "æ" to "a", "a" to "a", "ʌ" to "u", "ɐ" to "u",
        "ɑː" to "ar", "ɑ" to "ar", "ɒ" to "o", "ɔː" to "or", "ɔ" to "or", "uː" to "oo", "u" to "oo", "ʊ" to "oo_short",
        "ɜː" to "er", "ɜ" to "er", "eɪ" to "ay", "aɪ" to "igh", "aɪə" to "igh", "ɔɪ" to "oy", "aʊ" to "ow", "aʊə" to "ow",
        "əʊ" to "oa", "eə" to "air", "ɪə" to "ear",
    )

    private data class Seg(val consonant: Boolean, val sym: String)

    private fun segment(ipa: String): List<Seg> {
        val out = ArrayList<Seg>()
        var i = 0
        while (i < ipa.length) {
            if (i + 1 < ipa.length) {
                val two = ipa.substring(i, i + 2)
                if (two == "tʃ" || two == "dʒ") { out.add(Seg(true, two)); i += 2; continue }
            }
            val c = ipa[i].toString()
            when {
                IGNORED.contains(c) -> i++
                toSound.containsKey(c) -> { out.add(Seg(true, c)); i++ }
                VOWELS.contains(c) -> {
                    val tok = vowelTokens.firstOrNull { ipa.startsWith(it, i) } ?: c
                    out.add(Seg(false, tok))
                    i += tok.length
                }
                else -> throw IllegalArgumentException("unknown IPA symbol \"$c\" in \"$ipa\"")
            }
        }
        return out
    }

    /** Single consonants in each position, consonant clusters and vowels. */
    fun deriveTargets(ipa: String): List<SoundTarget> {
        val s = segment(ipa)
        val n = s.size
        var ic = 0
        while (ic < n && s[ic].consonant) ic++
        var fc = 0
        while (fc < n && s[n - 1 - fc].consonant) fc++
        val onset = s.take(ic).map { it.sym }
        val out = LinkedHashSet<SoundTarget>()
        if (ic == 1) out.add(SoundTarget(toSound.getValue(s[0].sym), Position.INITIAL))
        if (ic == 2 && onset[0] == "s" && onset[1] in sClusterSeconds) out.add(SoundTarget("sclusters", Position.INITIAL))
        if (fc == 1 && n > 1) out.add(SoundTarget(toSound.getValue(s[n - 1].sym), Position.FINAL))
        for (i in ic until n - fc) if (s[i].consonant) out.add(SoundTarget(toSound.getValue(s[i].sym), Position.MEDIAL))
        if (ic == 2 && onset[1] == "l" && onset[0] in lClusterFirsts) out.add(SoundTarget("lclusters", Position.INITIAL))
        if (ic == 2 && (onset[1] == "r" || onset[1] == "ɹ") && onset[0] in rClusterFirsts) out.add(SoundTarget("rclusters", Position.INITIAL))
        if (ic == 3 && onset[0] == "s" && onset[1] in setOf("p", "t", "k") && onset[2] in setOf("l", "r", "ɹ", "w", "j")) out.add(SoundTarget("s3clusters", Position.INITIAL))
        if (fc >= 2 && n > fc) out.add(SoundTarget("finalclusters", Position.FINAL))
        // Vowels: the first full vowel in the word, and the last sound too when the word ends in a full vowel.
        val first = (0 until n).firstOrNull { !s[it].consonant && vowelId[s[it].sym] != null }
        if (first != null) {
            val pos = if (first == 0) Position.INITIAL else if (first == n - 1) Position.FINAL else Position.MEDIAL
            out.add(SoundTarget(vowelId.getValue(s[first].sym), pos))
        }
        if (n > 0 && !s[n - 1].consonant && vowelId[s[n - 1].sym] != null && first != n - 1) out.add(SoundTarget(vowelId.getValue(s[n - 1].sym), Position.FINAL))
        return out.toList()
    }
}
