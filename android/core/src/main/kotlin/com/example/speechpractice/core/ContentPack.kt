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

/** A dress-up item. One with a [theme] is offered only to a child who picked that favourite theme (Update Brief 4, 2.6). */
data class AvatarItem(val id: String, val emoji: String, val stars: Int, val theme: String? = null)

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

/**
 * A word kept for the new words check only (Update Brief 4, 1.2). It comes from content/check_words.csv, never from the
 * practice word bank, and never appears in any game, phrase or listening activity.
 */
data class CheckWord(val id: String, val text: String, val targets: List<String>, val image: String, val status: String) {
    val targetSet: Set<SoundTarget> by lazy { targets.map(SoundTarget::parse).toSet() }
}

/**
 * A help card for the grown-up about one sound (Update Brief 4, 1.3), from content/coaching_cards.csv. The card called
 * [Coaching.DEFAULT] fills any part a sound's card leaves blank. [mouth] is the side-view mouth picture, once supplied.
 */
data class CoachingCard(
    val sound: String, val howMade: String, val cues: List<String>, val respond: String, val scoring: String,
    val mouth: String?, val status: String,
)

/** Words that fit a room or routine (Update Brief 4, 2.2): whole word bank categories, plus single words added or left out. */
data class WordMatch(val categories: List<String>, val include: List<String> = emptyList(), val exclude: List<String> = emptyList()) {
    private val inc by lazy { include.map { it.lowercase() }.toSet() }
    private val exc by lazy { exclude.map { it.lowercase() }.toSet() }
    fun matches(item: PackItem): Boolean {
        val t = item.text.trim().lowercase()
        return t !in exc && (item.category in categories || t in inc)
    }
}

/**
 * A favourite theme (Update Brief 4, 2.6), from content/themes.json: the words that fit it come up first in games, and
 * its [decorations] (picture names) are shown on the map. The first decoration is the theme's picture in the picker.
 */
data class ThemeDef(val id: String, val name: String, val match: WordMatch, val decorations: List<String>)

/**
 * A listen first word list (Update Brief 4, 2.8), from content/listen_first.csv: the word bank items the bird says for
 * one sound and position before a game. [position] is a Position code.
 */
data class ListenFirstList(val sound: String, val position: String, val items: List<String>, val status: String)

/** A season's map pictures (Update Brief 4, 2.4): [land] for the garden and water worlds, [space] for the space world. */
data class SeasonPictures(val land: List<String>, val space: List<String>)

/**
 * A weekly visitor on the map (Update Brief 4, 2.4). [home] is "land", "water" or "space", and decides how it is drawn
 * in the other worlds. [says] is what the bird says when it is tapped. Its picture is visitor_<id>.
 */
data class VisitorDef(val id: String, val home: String, val says: String) {
    val picture get() = "visitor_$id"
}

/** Seasonal pictures (winter, spring, summer, autumn, christmas) and visitors, from content/world.json. */
data class WorldContent(val seasons: Map<String, SeasonPictures>, val visitors: List<VisitorDef>)

/**
 * One shape of a busy picture (Update Brief 4, 2.7), in scene units: a scene is 100 units tall. [kind] is rect, oval,
 * poly, line or grad, and [p] holds its numbers (see tools/busy_scenes.py). Colours are 0xAARRGGBB; [colour2] is the
 * bottom colour of a grad, and [width] the thickness of a line.
 */
data class SceneShape(val kind: String, val p: List<Float>, val colour: Long, val colour2: Long = 0, val width: Float = 0f)

/** A hiding place in a busy picture: a picture [size] units across centred on ([x], [y]), turned [turn] degrees, under [cover]. */
data class SceneSpot(val x: Float, val y: Float, val size: Float, val turn: Float, val cover: List<SceneShape>)

/** A busy picture scene (the park, the kitchen, the beach), 100 units tall and [width] units wide, from content/busy_scenes.json. */
data class BusyScene(val id: String, val name: String, val width: Float, val back: List<SceneShape>, val spots: List<SceneSpot>)

/** A room for word hunts ("Find 5 things in the kitchen…"). */
data class AwayRoom(val id: String, val name: String, val emoji: String, val match: WordMatch)

/** A daily routine for routine cards, with sentences for the grown-up to say ({word}, {a word}, {A word}). */
data class AwayRoutine(val id: String, val name: String, val emoji: String, val match: WordMatch, val sentences: List<String>)

/** Away from the screen activities, from content/away_activities.json. */
data class AwayActivities(val rooms: List<AwayRoom>, val routines: List<AwayRoutine>, val status: String)

/**
 * Ready for the next step? hints, from content/next_step.json: the starting rule, which level to suggest after each one,
 * how levels are named on the card, and the card's wording ({name}, {level}, {next}, {sound}, {threshold}, {lastSessions}).
 */
data class NextStepContent(
    val status: String,
    val rule: NextStepRule,
    val nextLevel: Map<Level, Level>,
    val levelNames: Map<Level, String>,
    val card: String,
    val move: String,
    val notYet: String,
    val later: String,
)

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
    /** New words check lists. Packs made before this field have none, and the check is simply not offered. */
    val checkWords: List<CheckWord> = emptyList(),
    /** Coaching cards for grown-ups. Packs made before this field have none, and no help card is offered. */
    val coachingCards: List<CoachingCard> = emptyList(),
    /** Away from the screen activities. Packs made before this field have none, and the section is not shown. */
    val away: AwayActivities? = null,
    /** Ready for the next step? hints. Packs made before this field have none, and no hint is shown. */
    val nextStep: NextStepContent? = null,
    /** Favourite themes. Packs made before this field have none, and the theme picker is not shown. */
    val themes: List<ThemeDef> = emptyList(),
    /** Seasonal pictures and visitors. Packs made before this field have none, and the map is drawn as before. */
    val world: WorldContent? = null,
    /** Listen first word lists. Packs made before this field have none, and each target's practice words are used. */
    val listenFirst: List<ListenFirstList> = emptyList(),
    /** Busy picture scenes. Packs made before this field have none, and Busy picture is not offered. */
    val busyScenes: List<BusyScene> = emptyList(),
    /** Languages for the grown-ups' screens besides English. Packs made before this field have none. */
    val adultLanguages: List<AdultText.Language> = emptyList(),
    /** The "No therapist yet" path. Packs made before this field have none, and adding a child works as before. */
    val noTherapist: NoTherapistContent? = null,
) {
    val soundById by lazy { sounds.associateBy { it.id } }
    private val checkTexts by lazy { checkWords.map { it.text.trim().lowercase() }.toSet() }

    /** True for a new words check word. Practice leaves these out everywhere, own words included. */
    fun isCheckWord(text: String) = text.trim().lowercase() in checkTexts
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
                @Suppress("UNCHECKED_CAST")  // a pack's top level is always an object; anything else is caught below
                val root = MiniJson.parse(text) as Map<String, Any?>
                fromJson(J(root))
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
            avatarItems = j.objs("avatarItems").map { AvatarItem(it.str("id"), it.str("emoji"), it.int("stars"), it.strOrNull("theme")) },
            items = j.objs("items").map {
                PackItem(
                    it.str("id"), it.str("text"), it.str("article"), it.str("ipa"), it.strs("targets"), it.strs("sounds"),
                    it.int("syllables"), it.str("ageBand"), it.str("category"), it.str("image"), it.strOrNull("sentence"),
                    it.strOrNull("accentFlag"), it.str("status"), it.bool("plural"),
                )
            },
            checkWords = j.objsOrEmpty("checkWords").map {
                CheckWord(it.str("id"), it.str("text"), it.strs("targets"), it.str("image"), it.str("status"))
            },
            coachingCards = j.objsOrEmpty("coachingCards").map {
                CoachingCard(it.str("sound"), it.str("howMade"), it.strs("cues"), it.str("respond"), it.str("scoring"), it.strOrNull("mouth"), it.str("status"))
            },
            away = j.obj("away")?.let { a ->
                fun match(o: J) = WordMatch(o.strs("categories"), o.strs("include"), o.strs("exclude"))
                AwayActivities(
                    rooms = a.objsOrEmpty("rooms").map { AwayRoom(it.str("id"), it.str("name"), it.str("emoji"), match(it)) },
                    routines = a.objsOrEmpty("routines").map { AwayRoutine(it.str("id"), it.str("name"), it.str("emoji"), match(it), it.strs("sentences")) },
                    status = a.str("status"),
                )
            },
            nextStep = j.obj("nextStep")?.let { n ->
                // Level names a newer pack may add are skipped, so an older app still reads it.
                fun levels(k: String) = (n.m[k] as? Map<String, Any?>).orEmpty().mapNotNull { (a, b) ->
                    Level.entries.firstOrNull { it.code == a }?.let { it to b }
                }
                NextStepContent(
                    status = n.str("status"),
                    rule = NextStepRule(n.int("threshold"), n.int("sessions"), n.int("minTrials")),
                    nextLevel = levels("nextLevel").mapNotNull { (a, b) -> Level.entries.firstOrNull { it.code == b }?.let { a to it } }.toMap(),
                    levelNames = levels("levelNames").mapNotNull { (a, b) -> (b as? String)?.let { a to it } }.toMap(),
                    card = n.str("card"), move = n.str("move"), notYet = n.str("notYet"), later = n.str("later"),
                )
            },
            themes = j.obj("themes")?.objsOrEmpty("themes").orEmpty().map {
                ThemeDef(it.str("id"), it.str("name"), WordMatch(it.strs("categories"), it.strs("include"), it.strs("exclude")), it.strs("decorations"))
            },
            world = j.obj("world")?.let { w ->
                WorldContent(
                    seasons = w.obj("seasons")?.m.orEmpty().mapNotNull { (k, v) ->
                        (v as? Map<String, Any?>)?.let { J(it) }?.let { k to SeasonPictures(it.strs("land"), it.strs("space")) }
                    }.toMap(),
                    visitors = w.objsOrEmpty("visitors").map { VisitorDef(it.str("id"), it.str("home"), it.str("says")) },
                )
            },
            listenFirst = j.objsOrEmpty("listenFirst").map { ListenFirstList(it.str("sound"), it.str("position"), it.strs("items"), it.str("status")) },
            busyScenes = j.objsOrEmpty("busyScenes").map { sc ->
                BusyScene(
                    sc.str("id"), sc.str("name"), sc.num("width"), sc.objs("back").map(::shape),
                    sc.objs("spots").map { SceneSpot(it.num("x"), it.num("y"), it.num("s"), it.num("r", 0f), it.objs("cover").map(::shape)) },
                )
            },
            adultLanguages = j.objsOrEmpty("adultLanguages").map { l ->
                AdultText.Language(
                    l.str("code"), l.str("name"), l.str("english"), l.bool("rtl"), l.strOrNull("status") == "reviewed",
                    (l.m["strings"] as? Map<String, Any?>).orEmpty().mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap(),
                )
            },
            noTherapist = j.obj("noTherapist")?.let { n ->
                val g = n.obj("gentle")
                val d = GentleStart()
                NoTherapistContent(
                    enabled = n.bool("enabled"), status = n.str("status"),
                    question = n.str("question"), yes = n.str("yes"), notYet = n.str("notYet"), yesHelp = n.str("yesHelp"),
                    title = n.str("title"), about = n.strs("about"), pick = n.str("pick"), pickHelp = n.str("pickHelp"),
                    summary = n.str("summary"), start = n.str("start"), notice = n.str("notice"), history = n.str("history"),
                    // Values a newer pack may add are skipped, so an older app still reads it.
                    gentle = if (g == null) d else GentleStart(
                        level = Level.entries.firstOrNull { it.code == g.strOrNull("level") } ?: d.level,
                        position = Position.entries.firstOrNull { it.code == g.strOrNull("position") } ?: d.position,
                        promptMode = PromptMode.entries.firstOrNull { it.code == g.strOrNull("promptMode") } ?: d.promptMode,
                        syllables = (g.m["syllables"] as? List<Any?>).orEmpty().mapNotNull { (it as? Number)?.toInt() }.filter { it in 1..4 }.toSet(),
                        trialsPerGame = (g.m["trialsPerGame"] as? Number)?.toInt() ?: d.trialsPerGame,
                        dailyGoal = (g.m["dailyGoal"] as? Number)?.toInt() ?: d.dailyGoal,
                    ),
                )
            },
        )

        private fun shape(j: J) = SceneShape(
            j.str("k"), j.nums("p"), TalkingGames.argb(j.str("c")), j.strOrNull("c2")?.let(TalkingGames::argb) ?: 0L, j.num("w", 0f),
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
        val checkIds = HashSet<String>()
        val itemTexts = items.map { it.text.trim().lowercase() }.toSet()
        for (c in checkWords) {
            if (!checkIds.add(c.id)) fail("Duplicate check word ${c.id}")
            if (c.text.isBlank() || c.image.isBlank()) fail("Check word ${c.id} is missing text or picture")
            if (c.status !in setOf("placeholder", "approved", "retired")) fail("Check word ${c.id} has bad status")
            if (release && c.status == "placeholder") fail("Release pack contains placeholder check word ${c.id}")
            if (c.text.trim().lowercase() in itemTexts) fail("Check word ${c.id} is also a practice word")
            for (t in c.targetSet) if (soundById[t.sound] == null) fail("Check word ${c.id} uses unknown sound ${t.sound}")
        }
        val cardSounds = HashSet<String>()
        for (c in coachingCards) {
            if (!cardSounds.add(c.sound)) fail("Two coaching cards for ${c.sound}")
            if (c.sound != Coaching.DEFAULT && soundById[c.sound] == null) fail("Coaching card for unknown sound ${c.sound}")
            if (c.status !in setOf("placeholder", "approved")) fail("Coaching card ${c.sound} has bad status")
            if (release && c.status == "placeholder") fail("Release pack contains placeholder coaching card ${c.sound}")
        }
        if (coachingCards.isNotEmpty() && Coaching.DEFAULT !in cardSounds) fail("Coaching cards have no default card")
        away?.let { a ->
            if (a.status !in setOf("placeholder", "approved")) fail("Away from the screen activities have bad status")
            if (release && a.status == "placeholder") fail("Release pack contains placeholder away from the screen activities")
            if (a.rooms.map { it.id }.toSet().size != a.rooms.size || a.routines.map { it.id }.toSet().size != a.routines.size) fail("Away from the screen ids used twice")
            for (r in a.routines) if (r.sentences.any { s -> AwayFromScreen.PLACES.none { it in s } }) fail("Routine ${r.id} has a sentence without the word")
        }
        nextStep?.let { n ->
            if (n.status !in setOf("placeholder", "approved")) fail("Next step hints have bad status")
            if (release && n.status == "placeholder") fail("Release pack contains placeholder next step wording")
            val r = n.rule
            if (r.threshold !in 50..100 || r.sessions !in 1..10 || r.minTrials !in 1..100) fail("Next step rule is out of range")
            for ((a, b) in n.nextLevel) if (b.ordinal <= a.ordinal) fail("Next step after ${a.code} must be a later level")
            for (p in listOf("{name}", "{level}", "{next}", "{sound}")) if (p !in n.card) fail("Next step card must use $p")
            if ("{next}" !in n.move) fail("Next step move button must use {next}")
        }
        if (themes.map { it.id }.toSet().size != themes.size) fail("Two themes with the same id")
        world?.let { w -> if (w.visitors.map { it.id }.toSet().size != w.visitors.size) fail("Two visitors with the same id") }
        // Placeholder lists are refused for release by tools/listen_first.py when the pack is built.
        for (l in listenFirst) for (id in l.items) if (itemById[id] == null) fail("Listen first list ${l.sound} ${l.position} uses unknown item $id")
        if (busyScenes.map { it.id }.toSet().size != busyScenes.size) fail("Two busy pictures with the same id")
        for (i in avatarItems) if (i.theme != null && themes.isNotEmpty() && themes.none { it.id == i.theme }) fail("Dress-up item ${i.id} has unknown theme ${i.theme}")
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
