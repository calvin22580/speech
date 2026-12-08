package com.example.speechpractice.core

import kotlin.random.Random

/** Adult gate (ADL-02): a written, randomised question pre-readers can't answer. */
class AdultGate(private val random: Random = Random.Default, private val clock: () -> Long = System::currentTimeMillis) {
    data class Question(val text: String, val answer: Int)

    private val words = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    private var failures = 0
    private var lockedUntil = 0L
    private var last: Question? = null

    /** A new question every time the gate opens (AC-07). */
    fun newQuestion(): Question {
        var q: Question
        do {
            val a = random.nextInt(3, 10)
            val b = random.nextInt(2, 10)
            q = Question("Type the answer: ${words[a]} plus ${words[b]}", a + b)
        } while (q == last)
        last = q
        return q
    }

    val secondsLocked get() = ((lockedUntil - clock()).coerceAtLeast(0) + 999) / 1000

    /** After 3 failed attempts, a 30-second wait. */
    fun check(q: Question, input: String): Boolean = attempt(input.trim().toIntOrNull() == q.answer)

    /**
     * Counts one try at the gate, whether it was the question or the PIN, so both share the 3-tries-then-wait rule.
     * Returns false while the wait is running, even for a right answer.
     */
    fun attempt(ok: Boolean): Boolean {
        if (clock() < lockedUntil) return false
        if (ok) failures = 0 else if (++failures >= 3) {
            failures = 0
            lockedUntil = clock() + 30_000
        }
        return ok
    }
}

/** Rewards for effort, never accuracy (spec 8). Pure rules; the data layer stores [RewardState]. */
class RewardRules(private val pack: ContentPack) {
    data class GameReward(val state: RewardState, val sticker: String?, val goalSticker: String?, val newWorld: Boolean, val newItems: List<AvatarItem>)

    companion object {
        const val GAMES_PER_WORLD = 5 // RWD-03
        const val WORLDS = 3 // one per theme (GAM-07)

        /** Game stickers are won by the first three finished games each day, so they stay special (the daily-goal sticker is extra). */
        const val STICKERS_PER_DAY = 3
    }

    fun worldsUnlocked(s: RewardState) = (1 + s.completedGames / GAMES_PER_WORLD).coerceAtMost(WORLDS)

    /** Dress-up items unlocked by [stars]: the everyday ones, plus those of the child's favourite [theme]. */
    fun unlockedItems(stars: Int, theme: String? = null) = pack.avatarItems.filter { stars >= it.stars && (it.theme == null || it.theme == theme) }

    /**
     * Applies a finished or quit game. Every completed trial earns a star whatever its score (RWD-01);
     * a finished game earns a sticker with no duplicates until the pack is complete (RWD-02);
     * reaching today's goal earns a special sticker once per day (RWD-05).
     */
    fun applyGame(before: RewardState, trialsCompleted: Int, finished: Boolean, todayTrials: Int, dailyGoal: Int, today: String): GameReward {
        var s = before.copy(stars = before.stars + trialsCompleted)
        var sticker: String? = null
        val worldsBefore = worldsUnlocked(before)
        if (s.stickerDay != today) s = s.copy(stickerDay = today, stickersToday = 0)
        if (finished) {
            if (s.stickersToday < STICKERS_PER_DAY) {
                val packIdx = Math.floorMod(s.currentWorld, pack.stickerPacks.size)
                val stickers = pack.stickerPacks[packIdx].stickers
                val owned = s.stickers.toSet()
                sticker = stickers.firstOrNull { it !in owned } ?: stickers[s.completedGames % stickers.size]
                s = s.copy(stickers = s.stickers + sticker, stickersToday = s.stickersToday + 1)
            }
            s = s.copy(completedGames = s.completedGames + 1)
        }
        var goalSticker: String? = null
        if (todayTrials >= dailyGoal && today !in s.goalDays) {
            goalSticker = pack.goalStickers[s.goalDays.size % pack.goalStickers.size]
            s = s.copy(goalDays = s.goalDays + today, stickers = s.stickers + goalSticker)
        }
        val newWorld = worldsUnlocked(s) > worldsBefore
        if (newWorld) s = s.copy(currentWorld = worldsUnlocked(s) - 1)
        val newItems = unlockedItems(s.stars) - unlockedItems(before.stars).toSet()
        return GameReward(s, sticker, goalSticker, newWorld, newItems)
    }
}

/** Sticker book rules: each sticker won can be stuck once, a page holds a set number, and a full page opens the next. */
object StickerBook {
    const val PAGE_CAPACITY = 10
    const val PAGES = 4

    fun count(s: RewardState, page: Int) = s.placements.count { it.page == page }
    fun isFull(s: RewardState, page: Int) = count(s, page) >= PAGE_CAPACITY

    /** Pages the child can open: the first, plus one more for every page filled in order. */
    fun pagesOpen(s: RewardState): Int {
        var open = 1
        while (open < PAGES && isFull(s, open - 1)) open++
        return open
    }

    /** Stickers won but not on a page yet, in the order they were won. */
    fun tray(s: RewardState): List<String> {
        val placed = HashMap<String, Int>()
        for (p in s.placements) placed[p.sticker] = (placed[p.sticker] ?: 0) + 1
        val out = ArrayList<String>()
        for (st in s.stickers) {
            val n = placed[st] ?: 0
            if (n > 0) placed[st] = n - 1 else out.add(st)
        }
        return out
    }
}

/** LIC-01: one place decides what is unlocked, so pricing can change without touching games or data. */
data class Entitlement(val type: String, val source: String, val validUntil: Long? = null) // type: family|therapist (older: full|school)

enum class Plan { FREE, FAMILY, THERAPIST }

/** The plans on sale. Prices shown in the app come from the store; the ones here are only the fallback wording. */
object Plans {
    const val FAMILY_PRODUCT = "uk.speechpractice.app.family.yearly"
    const val THERAPIST_PRODUCT = "uk.speechpractice.app.therapist.yearly"
    const val TRIAL_DAYS = 7
    const val FAMILY_MAX_PROFILES = 4
    const val FAMILY_PRICE = "£39.99 a year"
    const val THERAPIST_PRICE = "£79.99 a year"
    val products = listOf(FAMILY_PRODUCT, THERAPIST_PRODUCT)
    fun planFor(productId: String) = when (productId) { FAMILY_PRODUCT -> Plan.FAMILY; THERAPIST_PRODUCT -> Plan.THERAPIST; else -> Plan.FREE }
    fun entitlementType(plan: Plan) = when (plan) { Plan.FAMILY -> "family"; Plan.THERAPIST -> "therapist"; Plan.FREE -> "" }
    fun name(plan: Plan) = when (plan) { Plan.FAMILY -> "Family"; Plan.THERAPIST -> "Therapist"; Plan.FREE -> "Free" }
}

class Entitlements(private val flags: FeatureFlags, private val owned: List<Entitlement>, private val clock: () -> Long = System::currentTimeMillis) {
    private val trialMaxProfiles = 1
    private val trialGames = setOf("ladder", "balloon")
    private val trialSounds = setOf("k", "s")

    private fun has(vararg types: String) = owned.any { it.type in types && (it.validUntil == null || it.validUntil > clock()) }
    /** With the free/full split switched off (testing builds) everyone has everything. */
    val plan: Plan get() = when {
        !flags.enforceTrial || has("therapist", "school") -> Plan.THERAPIST
        has("family", "full") -> Plan.FAMILY
        else -> Plan.FREE
    }
    /** True when the free/full split is switched on, so the app should show plans and prices. */
    val selling get() = flags.enforceTrial
    val isFull get() = plan != Plan.FREE
    val isTherapist get() = plan == Plan.THERAPIST
    fun canAddProfile(existing: Int) = when (plan) { Plan.THERAPIST -> true; Plan.FAMILY -> existing < Plans.FAMILY_MAX_PROFILES; Plan.FREE -> existing < trialMaxProfiles }
    fun canPlay(gameId: String) = isFull || gameId in trialGames
    fun canTarget(soundId: String) = isFull || soundId in trialSounds
}

/**
 * Voice trigger: decides from loudness alone when someone has said something and then stopped. It never looks at what was
 * said, so it cannot judge speech; it only saves the child a button press. Feed it microphone levels in decibels
 * (0 = as loud as the microphone goes, about -60 = a quiet room).
 */
class VoiceGate(
    private val minSpeechMs: Int = 180,
    private val pauseMs: Int = 450,
    private val marginDb: Float = 12f,
    private val settleMs: Int = 300,
) {
    private var settled = 0
    private var floorDb = -60f
    private var loudMs = 0
    private var quietMs = 0
    /** True once a voice has been heard (before the closing pause). */
    var heard = false; private set
    /** True while the current sound is above the room's background level. */
    var loud = false; private set

    /** How loud a sound must be to count: well above the room, but never so high that a quiet child is missed. */
    val thresholdDb: Float get() = (floorDb + marginDb).coerceIn(-42f, -14f)

    /** One reading of [db] covering [ms] milliseconds. Returns true once speech and then a pause have been heard. */
    fun feed(db: Float, ms: Int): Boolean {
        if (settled < settleMs) {
            // The first moments measure the room. A room louder than -30 is treated as -30 so the gate can still open.
            floorDb = if (settled == 0) db else maxOf(floorDb, db)
            floorDb = floorDb.coerceIn(-70f, -30f)
            settled += ms
            return false
        }
        loud = db >= thresholdDb
        if (loud) {
            loudMs += ms
            quietMs = 0
            if (loudMs >= minSpeechMs) heard = true
        } else {
            quietMs += ms
            if (!heard && quietMs >= 250) loudMs = 0 // a click or a bump, not a voice
            if (heard && quietMs >= pauseMs) return true
        }
        return false
    }

    fun reset() { settled = 0; loudMs = 0; quietMs = 0; heard = false; loud = false }
}

/**
 * Home practice at a glance for the grown-up: which of the last seven days had any practice, and how many days in a
 * row. Shown only in the grown-ups' area, so it encourages a routine without putting pressure on the child.
 */
object PracticeDays {
    private const val DAY = 86_400_000L
    /** Oldest first, today last. */
    fun lastWeek(days: Set<String>, nowMs: Long, offsetMin: Int): List<Boolean> =
        (6 downTo 0).map { Dates.localDay(nowMs - it * DAY, offsetMin) in days }
    /** Days in a row up to today, or up to yesterday if today has no practice yet (so the run is not "lost" at breakfast). */
    fun inARow(days: Set<String>, nowMs: Long, offsetMin: Int): Int {
        var k = if (Dates.localDay(nowMs, offsetMin) in days) 0 else 1
        var n = 0
        while (Dates.localDay(nowMs - k * DAY, offsetMin) in days) { n++; k++ }
        return n
    }
    fun summary(days: Set<String>, nowMs: Long, offsetMin: Int, goalDays: Int? = null): String {
        val week = lastWeek(days, nowMs, offsetMin).count { it }
        val run = inARow(days, nowMs, offsetMin)
        var a = if (week == 0) "No practice in the last 7 days" else "Practised on $week of the last 7 days"
        if (goalDays != null) a += " (aim: $goalDays)"
        return if (run >= 2) "$a, $run days in a row" else a
    }
}

/**
 * A home programme: the sounds and settings a therapist wants a child to practise at home, packed into a short code
 * that can be sent by message or email and typed or pasted into the family's app. It holds no name and nothing about
 * the child, only what to practise.
 */
data class ProgrammeTarget(val soundId: String, val position: Position, val level: Level, val mode: PromptMode)

data class HomeProgramme(
    val targets: List<ProgrammeTarget>,
    val daysPerWeek: Int = 5,
    val trialsPerGame: Int = 20,
    val repetitions: Int = 1,
    val note: String = "",
) {
    fun encode(): String {
        val lines = mutableListOf("v1", "days=${daysPerWeek.coerceIn(1, 7)}", "words=$trialsPerGame", "reps=$repetitions")
        if (note.isNotBlank()) lines += "note=" + note.trim().take(MAX_NOTE).replace("%", "%25").replace("\n", "%0A")
        for (t in targets.take(Target.MAX_ACTIVE)) lines += "t=${t.soundId}/${t.position.code}/${t.level.code}/${t.mode.code}"
        return PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(lines.joinToString("\n").toByteArray(Charsets.UTF_8)) + END
    }

    companion object {
        const val PREFIX = "SP1-"
        const val END = "."
        const val MAX_NOTE = 200

        /** Reads a code however it was pasted (spaces, line breaks or words around it). Null if it is not a programme. */
        fun decode(text: String): HomeProgramme? {
            val start = text.indexOf(PREFIX)
            if (start < 0) return null
            // The code ends at its full stop, so a line break in the middle or words after it do no harm.
            val body = text.substring(start + PREFIX.length).substringBefore(END).filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            val plain = try { String(java.util.Base64.getUrlDecoder().decode(body), Charsets.UTF_8) } catch (e: IllegalArgumentException) { return null }
            val lines = plain.split("\n")
            if (lines.firstOrNull() != "v1") return null
            var days = 5; var words = 20; var reps = 1; var note = ""
            val targets = mutableListOf<ProgrammeTarget>()
            for (line in lines.drop(1)) {
                val key = line.substringBefore("=", "")
                val value = line.substringAfter("=", "")
                when (key) {
                    "days" -> days = value.toIntOrNull() ?: days
                    "words" -> words = value.toIntOrNull() ?: words
                    "reps" -> reps = value.toIntOrNull() ?: reps
                    "note" -> note = value.replace("%0A", "\n").replace("%25", "%").take(MAX_NOTE)
                    "t" -> {
                        val p = value.split("/")
                        if (p.size != 4) return null
                        val position = Position.entries.firstOrNull { it.code == p[1] } ?: return null
                        val level = Level.entries.firstOrNull { it.code == p[2] } ?: return null
                        val mode = PromptMode.entries.firstOrNull { it.code == p[3] } ?: return null
                        targets += ProgrammeTarget(p[0], position, level, mode)
                    }
                }
            }
            if (targets.isEmpty()) return null
            val clamped = ProfileSettings(trialsPerGame = words, repetitions = reps).clamped()
            return HomeProgramme(targets.take(Target.MAX_ACTIVE), days.coerceIn(1, 7), clamped.trialsPerGame, clamped.repetitions, note)
        }
    }
}

/**
 * Vehicles for the map: a new one for every 200 words practised, eleven in all. After the last one, every further 200
 * words unlocks a paint colour or a map background, turn about.
 */
object VehicleRules {
    const val WORDS_EACH = 200
    val ids = listOf("v_skates", "v_skateboard", "v_scooter", "v_bicycle", "v_car2", "v_car4", "v_jeep", "v_racecar", "v_helicopter", "v_plane", "v_rocket")
    val names = listOf("Roller skates", "Skateboard", "Scooter", "Bicycle", "Little car", "Big car", "Jeep", "Racing car", "Helicopter", "Plane", "Rocket")
    const val PAINTS = 6
    const val BACKGROUNDS = 4
    /** Extra map looks earned along the way, at these word counts: looks 5, 6 and 7 (Autumn, Candy, Lavender). */
    val lookWords = listOf(500, 900, 1300)
    const val FIRST_EARLY_LOOK = 5
    /** How many vehicles a child with this many words has. */
    fun unlocked(words: Int) = (words.coerceAtLeast(0) / WORDS_EACH).coerceAtMost(ids.size)
    private fun extras(words: Int) = ((words - ids.size * WORDS_EACH) / WORDS_EACH).coerceAtLeast(0)
    /** Paint colours unlocked (the 1st, 3rd, 5th... reward after the last vehicle). */
    fun paintsUnlocked(words: Int) = ((extras(words) + 1) / 2).coerceAtMost(PAINTS)
    /** Map backgrounds unlocked (the 2nd, 4th, 6th... reward after the last vehicle). */
    fun backgroundsUnlocked(words: Int) = (extras(words) / 2).coerceAtMost(BACKGROUNDS)
    /** Every map look the child has, in the order they were earned. 0 is the everyday look. */
    fun mapLooks(words: Int): List<Int> =
        listOf(0) + lookWords.indices.filter { words >= lookWords[it] }.map { FIRST_EARLY_LOOK + it } + (1..backgroundsUnlocked(words))
    /** Words needed for a map look (0 for the everyday one). */
    fun wordsForLook(look: Int): Int = when {
        look <= 0 -> 0
        look >= FIRST_EARLY_LOOK -> lookWords.getOrElse(look - FIRST_EARLY_LOOK) { Int.MAX_VALUE }
        else -> (ids.size + look * 2) * WORDS_EACH
    }
    /** Words still to go until the next reward, or null when everything is unlocked. */
    fun wordsToNext(words: Int): Int? {
        val w = words.coerceAtLeast(0)
        val next = listOfNotNull(
            if (paintsUnlocked(w) >= PAINTS && backgroundsUnlocked(w) >= BACKGROUNDS) null else w + WORDS_EACH - w % WORDS_EACH,
            lookWords.firstOrNull { it > w },
        ).minOrNull() ?: return null
        return next - w
    }
}

/**
 * The caterpillar grows one part for every word. Every twenty parts the child is asked whether to add the tail or keep
 * going; at 150 the tail goes on by itself.
 */
object CaterpillarRules {
    const val ASK_EVERY = 20
    const val TAIL_AT = 150
    const val STYLES = 6
    /** True when the caterpillar has just reached a length where the child chooses: tail, or keep going. */
    fun asksAt(parts: Int) = parts > 0 && parts % ASK_EVERY == 0 && parts < TAIL_AT
}

/**
 * Sound Tower, a game that opens at 500 words. Each tower is one word climbed through the levels: a listening floor
 * first (which sound is in the word?), then the sound on its own, the word, two words, a phrase and a sentence, as far
 * as the word allows. Talking at the child's own level is saved under their target as usual; the other levels are saved
 * apart ("<target>@<level>") so they never change the target's own scores.
 */
object TowerRules {
    const val UNLOCK_WORDS = 500
    private const val AT = "@"

    fun levelTargetId(target: Target, level: Level) = if (level == target.level) target.id else target.id + AT + level.code
    fun baseTargetId(targetId: String) = targetId.substringBefore(AT)
    /** The level a Sound Tower trial was saved at, or null for an ordinary trial. */
    fun levelOf(targetId: String): Level? =
        if (AT !in targetId || ListeningRules.isListening(targetId)) null else Level.entries.firstOrNull { it.code == targetId.substringAfter(AT) }

    /** True when the game is open for a child with this many words. */
    fun unlocked(words: Int) = words >= UNLOCK_WORDS

    /**
     * The word a tower is built on. A target practised as a sound on its own gives a sound card, so a word with the sound is
     * found for it instead, and the tower climbs from the sound card through that word.
     */
    fun baseWord(engine: PracticeEngine, target: Target, drawn: PracticeItem, ageBand: AgeBand?, random: kotlin.random.Random): PracticeItem {
        if (!drawn.isSoundCard) return drawn
        val w = engine.itemsFor(target.copy(level = Level.WORDS), ageBand).randomOrNull(random) ?: return drawn
        return PracticeItem(w.id, null, target.id, target.soundId, target.position, Level.WORDS, target.promptMode, w.text, w.text, w.image)
    }

    /** The talking floors for one word, lowest first. [base] is a word from the child's list for [target]. */
    fun floors(engine: PracticeEngine, pack: ContentPack, target: Target, base: PracticeItem, random: kotlin.random.Random): List<PracticeItem> {
        val out = ArrayList<PracticeItem>()
        fun floor(level: Level, display: String, effect: String? = null, stemIcon: String? = null) {
            out.add(base.copy(targetId = levelTargetId(target, level), level = level, display = display, effect = effect, stemIcon = stemIcon, isSoundCard = false))
        }
        val sound = pack.soundById[target.soundId]
        sound?.card?.let { card ->
            out.add(base.copy(itemId = null, customItemId = null, targetId = levelTargetId(target, Level.ISOLATION), level = Level.ISOLATION,
                word = card.name, display = card.say, image = card.emoji, isSoundCard = true, effect = null, stemIcon = null))
        }
        if (base.isSoundCard) return out
        floor(Level.WORDS, base.word)
        val item = base.itemId?.let { pack.itemById[it] } ?: return out
        val levelTarget = target.copy(level = Level.TWO_WORD)
        if (engine.phraseable(item, Level.TWO_WORD)) {
            val m = engine.modifiers(levelTarget).random(random)
            floor(Level.TWO_WORD, m.join(item.text), m.effect)
        }
        if (engine.phraseable(item, Level.CARRIER)) {
            val stem = engine.carrierStems(target.copy(level = Level.CARRIER), item.category).random(random)
            floor(Level.CARRIER, engine.carrierText(stem, item.text, item.article), stemIcon = stem.icon)
        }
        item.sentence?.let { floor(Level.SENTENCE, it) }
        return out
    }

    /**
     * The listening floor: the app says the word and the child picks the sound from [choices]. The other choice is a sound
     * of the same kind (a vowel for a vowel, a cluster for a cluster) that is not in the word, so there is one right answer.
     */
    fun listenStep(pack: ContentPack, target: Target, base: PracticeItem, random: kotlin.random.Random): Pair<PracticeItem, List<String>>? {
        if (base.isSoundCard) return null
        val item = base.itemId?.let { pack.itemById[it] }
        val inWord = item?.sounds?.toSet() ?: emptySet()
        val own = pack.soundById[target.soundId] ?: return null
        val partner = pack.soundPairs.firstOrNull { target.soundId in it }?.firstOrNull { it != target.soundId }
        fun fits(s: SoundDef) = s.id != target.soundId && s.targetable && s.id !in inWord && target.position in s.positionList && s.id !in own.parts
        val same = pack.sounds.filter { fits(it) && it.group == own.group }
        val other = partner?.let { pack.soundById[it] }?.takeIf { fits(it) }
            ?: same.randomOrNull(random)
            ?: pack.sounds.filter { fits(it) && it.group == "consonant" }.randomOrNull(random)
            ?: return null
        val place = target.position.code
        val heard = base.copy(targetId = "listen:${target.soundId}:$place", level = Level.WORDS, display = base.word, isSoundCard = false, effect = null, stemIcon = null)
        return heard to listOf(target.soundId, other.id).shuffled(random)
    }
}

/**
 * Silly sentences: which box a practice word can go in, so the sentence always reads as real English.
 * Box 0 is who, 2 is what and 3 is where. Words that are not things (hug, thirty, north) are left out.
 */
object SillyRules {
    const val WHO = 0
    const val WHAT = 2
    const val WHERE = 3
    private val whoWords = setOf(
        "girl", "doctor", "chef", "princess", "teacher", "soldier", "magician", "engineer", "author", "athlete",
        "dragon", "fairy", "witch", "angel", "pirate", "ghost", "creature", "teddy", "robot", "doll", "snowman",
    )
    private val notThings = setOf(
        "hug", "laughing", "dancing", "kiss", "juggling", "think", "thank you", "smile", "laugh", "speech", "magic", "wish",
        "hatching", "washing", "watching", "shopping", "north", "south", "night", "healthy", "half", "thirsty", "cough",
        "toothache", "breath", "thirteen", "thousand", "thursday", "thirty", "crash", "catch", "hockey", "golf", "yoga",
        "tennis", "skating", "surf", "fishing", "marathon", "chess", "birthday", "flash", "splash", "thunder", "sunshine",
        "rain", "froth", "cash", "luggage", "ice", "fire", "shadow",
    )
    private val whereWords = setOf(
        "kitchen", "bathroom", "house", "shed", "bath", "bathtub", "shower", "bed", "sofa", "couch", "roof", "sea", "ocean",
        "volcano", "cliff", "reef", "wood", "bush", "hedge", "galaxy", "cloud", "rock", "bus", "boat", "ship", "slide",
    )
    private val notPlaces = setOf("deckchair", "statue")

    /** The box for a word, or null when it cannot be used. */
    fun box(word: String, category: String, plural: Boolean): Int? {
        val w = word.lowercase()
        if (w in notThings) return null
        if (!plural && (w in whoWords || (category == "animals" && w != "cage"))) return WHO
        if (category == "animals" && w != "cage") return null
        if (w in whereWords || (category == "places" && w !in notPlaces)) return WHERE
        return WHAT
    }

    /** Puts a describing word in front of the last word of a phrase: "an apple" with "big" is "a big apple". */
    fun describe(phrase: String, word: String): String {
        val parts = phrase.split(" ").toMutableList()
        if (parts.isEmpty() || word.isBlank()) return phrase
        parts.add(parts.lastIndex, word.trim())
        val at = parts.lastIndex - 2
        if (at >= 0 && parts[at].lowercase() in setOf("a", "an")) {
            val an = word.trim().first().lowercaseChar() in "aeiou"
            parts[at] = (if (an) "an" else "a").let { if (parts[at].first().isUpperCase()) it.replaceFirstChar(Char::uppercase) else it }
        }
        return parts.joinToString(" ")
    }

    /** The whole sentence from the four boxes, with the describing word (if any) in front of box [at]. */
    fun sentence(parts: List<String?>, describing: String?, at: Int): String {
        val text = parts.mapIndexedNotNull { i, p -> if (p != null && describing != null && i == at) describe(p, describing) else p }.joinToString(" ")
        return text.replaceFirstChar { it.uppercase() } + "."
    }
}

/**
 * Where an accessory sits on each animal friend so that it is worn, not balanced on top: glasses over the eyes, hats on
 * the head, the bow by one ear. All numbers are fractions of the friend's picture.
 */
object AvatarFit {
    /** Centre ([x], [y]) and [width] of the accessory's square picture, and how far it is tilted in degrees. */
    class Spot(val x: Float, val y: Float, val width: Float, val tilt: Float)
    /** For each friend: how far down the eyes are, how far apart they are, and where the top of the head is. */
    private val faces = mapOf(
        "bear" to floatArrayOf(0.45f, 0.26f, 0.16f),
        "bee" to floatArrayOf(0.48f, 0.22f, 0.28f),
        "butterfly" to floatArrayOf(0.52f, 0.22f, 0.33f),
        "cat" to floatArrayOf(0.45f, 0.28f, 0.22f),
        "chick" to floatArrayOf(0.43f, 0.26f, 0.19f),
        "cow" to floatArrayOf(0.4f, 0.21f, 0.19f),
        "dino" to floatArrayOf(0.42f, 0.19f, 0.23f),
        "dog" to floatArrayOf(0.36f, 0.21f, 0.21f),
        "dolphin" to floatArrayOf(0.44f, 0.3f, 0.28f),
        "dragon" to floatArrayOf(0.42f, 0.23f, 0.22f),
        "fox" to floatArrayOf(0.45f, 0.22f, 0.24f),
        "frog" to floatArrayOf(0.31f, 0.3f, 0.21f),
        "hamster" to floatArrayOf(0.43f, 0.21f, 0.22f),
        "hedgehog" to floatArrayOf(0.52f, 0.22f, 0.3f),
        "koala" to floatArrayOf(0.47f, 0.25f, 0.18f),
        "lion" to floatArrayOf(0.43f, 0.2f, 0.21f),
        "monkey" to floatArrayOf(0.43f, 0.2f, 0.16f),
        "mouse" to floatArrayOf(0.42f, 0.22f, 0.21f),
        "octopus" to floatArrayOf(0.43f, 0.22f, 0.12f),
        "owl" to floatArrayOf(0.41f, 0.22f, 0.18f),
        "panda" to floatArrayOf(0.44f, 0.23f, 0.16f),
        "penguin" to floatArrayOf(0.36f, 0.18f, 0.16f),
        "pig" to floatArrayOf(0.43f, 0.26f, 0.21f),
        "rabbit" to floatArrayOf(0.52f, 0.22f, 0.35f),
        "tiger" to floatArrayOf(0.42f, 0.24f, 0.21f),
        "turtle" to floatArrayOf(0.35f, 0.26f, 0.18f),
        "unicorn" to floatArrayOf(0.46f, 0.2f, 0.22f),
        "whale" to floatArrayOf(0.43f, 0.4f, 0.19f),
    )
    private val ids = mapOf(
        "🧢" to "cap", "🎀" to "bow", "🕶️" to "glasses", "🎩" to "tophat", "👑" to "crown", "🥳" to "party",
        // Theme items (Update Brief 4, 2.6).
        "🦕" to "t_dino", "🍃" to "t_leaf", "🏅" to "t_medal", "🧣" to "t_scarf", "💠" to "t_gem", "💖" to "t_heart",
        "🥽" to "t_goggles", "🚗" to "t_car", "🦚" to "t_feather", "🌸" to "t_daisy", "✨" to "t_star", "🌛" to "t_moon",
    )

    /** [item] is the accessory's id or its emoji. */
    fun spot(avatarId: String, item: String): Spot {
        val f = faces[avatarId] ?: floatArrayOf(0.43f, 0.23f, 0.2f)
        val id = ids[item] ?: item
        return when (id) {
            "glasses", "t_goggles" -> Spot(0.5f, f[0], (f[1] * 2.5f).coerceIn(0.45f, 0.8f), 0f)
            "bow" -> Spot(0.5f + f[1] * 0.95f, f[2] + 0.04f, 0.34f, 16f)
            // Hung round the neck, under the chin.
            "t_medal" -> Spot(0.5f, 0.86f, 0.3f, 0f)
            "t_scarf" -> Spot(0.5f, 0.82f, 0.5f, 0f)
            "crown" -> Spot(0.5f, f[2] - 0.08f, 0.46f, 0f)
            "party" -> Spot(0.5f, f[2] - 0.13f, 0.44f, 8f)
            // Other theme items are clipped on by one ear, like the bow.
            else -> if (id.startsWith("t_")) Spot(0.5f + f[1] * 0.95f, f[2] + 0.03f, 0.28f, 16f) else Spot(0.5f, f[2] - 0.1f, 0.56f, 0f)
        }
    }
}

/** Where the child's friend sits in each vehicle, so they look as if they are driving it. Fractions of the vehicle's picture. */
object VehicleSeats {
    class Seat(val x: Float, val y: Float, val size: Float)
    private val seats = mapOf(
        "v_skates" to Seat(0.45f, 0.14f, 0.42f),
        "v_skateboard" to Seat(0.5f, 0.36f, 0.44f),
        "v_scooter" to Seat(0.52f, 0.3f, 0.36f),
        "v_bicycle" to Seat(0.4f, 0.24f, 0.34f),
        "v_car2" to Seat(0.47f, 0.38f, 0.27f),
        "v_car4" to Seat(0.52f, 0.39f, 0.24f),
        "v_jeep" to Seat(0.42f, 0.37f, 0.27f),
        "v_racecar" to Seat(0.47f, 0.38f, 0.23f),
        "v_helicopter" to Seat(0.38f, 0.5f, 0.27f),
        "v_plane" to Seat(0.62f, 0.41f, 0.21f),
        "v_rocket" to Seat(0.55f, 0.48f, 0.22f),
    )
    fun seat(vehicle: String): Seat = seats[vehicle] ?: Seat(0.5f, 0.3f, 0.4f)
}

/**
 * What a grown-up chose for the listening games: the sounds to tell apart (two to five), where in the word to listen
 * for them, how many sounds the child chooses between, and whether right answers are saved to progress.
 */
data class ListeningPlan(
    val sounds: List<String> = emptyList(),
    val places: Set<String> = setOf("initial"),
    val choices: Int = 2,
    val save: Boolean = true,
) {
    /** A listening game needs at least two sounds to compare. */
    val ready get() = sounds.size >= ListeningRules.MIN_SOUNDS
    fun encode() = listOf(sounds.joinToString(","), places.sorted().joinToString(","), choices.toString(), if (save) "1" else "0").joinToString("|")

    companion object {
        fun decode(text: String?): ListeningPlan {
            val parts = (text ?: "").split("|")
            if (parts.size < 4) return ListeningPlan()
            val places = parts[1].split(",").filter { it in ListeningRules.places }.toSet()
            return ListeningPlan(
                parts[0].split(",").filter { it.isNotBlank() }.take(ListeningRules.MAX_SOUNDS),
                places.ifEmpty { setOf("initial") }, (parts[2].toIntOrNull() ?: 2).coerceIn(2, 5), parts[3] == "1",
            )
        }
    }
}

object ListeningRules {
    const val MIN_SOUNDS = 2
    const val MAX_SOUNDS = 5
    const val ALONE = "alone"
    /** Where to listen: the sound on its own, or at the beginning, middle or end of words. */
    val places = listOf(ALONE, "initial", "medial", "final")
    /** Games with a listening version. Hide and Seek and Silly Sentences are talking only. */
    val games = setOf("ladder", "balloon", "monster", "dig", "rocket", "pairs", "caterpillar")
    private const val PREFIX = "listen:"

    fun planKey(profileId: String) = "listening_$profileId"
    fun modeKey(profileId: String, gameId: String) = "mode_${profileId}_$gameId"
    fun isListening(targetId: String) = targetId.startsWith(PREFIX)
    /** The sound and the place a listening target stands for, or null for a talking target. */
    fun parts(targetId: String): Pair<String, String>? {
        if (!isListening(targetId)) return null
        val bits = targetId.removePrefix(PREFIX).split(":")
        return if (bits.size == 2 && bits[0].isNotEmpty() && bits[1] in places) bits[0] to bits[1] else null
    }
    /** How a place is written for a grown-up. */
    fun placeName(place: String) = when (place) {
        ALONE -> "On its own"
        "medial" -> "Middle of words"
        "final" -> "End of words"
        else -> "Start of words"
    }
    /** How a sound is written on the buttons the child chooses between, when there is no content pack to ask (see [ContentPack.symbol]). */
    fun symbol(soundId: String) = if (soundId == "dh") "th" else soundId

    /** One word list for each sound and place. Words never contain another of the chosen sounds, so there is one right answer. */
    fun targets(plan: ListeningPlan, profileId: String, now: Long): List<Target> =
        plan.sounds.take(MAX_SOUNDS).flatMap { sound ->
            places.filter { it in plan.places }.map { place ->
                Target(
                    id = "$PREFIX$sound:$place", profileId = profileId, soundId = sound,
                    position = if (place == ALONE) Position.INITIAL else Position.parse(place),
                    level = if (place == ALONE) Level.ISOLATION else Level.WORDS,
                    excludedSounds = plan.sounds.filter { it != sound }.toSet(), startedAt = now,
                )
            }
        }

    /** The sounds to show for one word: always the right one, with others from the plan, in a new random order each time. */
    fun options(plan: ListeningPlan, correct: String, random: kotlin.random.Random): List<String> {
        val others = plan.sounds.filter { it != correct }.shuffled(random).take(plan.choices.coerceIn(2, 5) - 1)
        return (others + correct).shuffled(random)
    }
}
