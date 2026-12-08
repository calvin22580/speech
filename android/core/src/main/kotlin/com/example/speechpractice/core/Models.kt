package com.example.speechpractice.core

// Domain models. Field names follow Appendix A of the spec (data dictionary).

enum class Position(val code: String) {
    INITIAL("initial"), MEDIAL("medial"), FINAL("final");

    companion object {
        fun parse(s: String) = entries.first { it.code == s }
    }
}

enum class Level(val code: String) {
    ISOLATION("isolation"), WORDS("words"), TWO_WORD("two_word"), CARRIER("carrier"), SENTENCE("sentence");

    companion object {
        fun parse(s: String) = entries.first { it.code == s }
    }
}

enum class PromptMode(val code: String) {
    LISTEN_AND_COPY("listen_and_copy"), SAY_IT_YOURSELF("say_it_yourself");

    companion object {
        fun parse(s: String) = entries.first { it.code == s }
    }
}

enum class Result(val code: String) {
    CORRECT("correct"), WITH_HELP("with_help"), NOT_YET("not_yet"), SKIPPED("skipped"), UNSCORED("unscored");

    val isScored get() = this == CORRECT || this == WITH_HELP || this == NOT_YET

    companion object {
        fun parse(s: String) = entries.first { it.code == s }
    }
}

enum class CompletedBy(val code: String) {
    CHILD_TAP("child_tap"), ADULT_SCORE("adult_score"), VOICE("voice"),
    /** A listening game: the child picked the sound they heard. */
    LISTENING("listening");

    companion object {
        fun parse(s: String) = entries.first { it.code == s }
    }
}

/** Where a trial came from. Only games and logged away-from-screen practice count as practice; a new words check never does. */
enum class TrialSource(val code: String) {
    GAME("game"), AWAY_FROM_SCREEN("away_from_screen"), NEW_WORDS_CHECK("new_words_check");

    companion object {
        /** Unknown or missing codes read as a game trial, which is what every trial before this field was. */
        fun parse(s: String?) = entries.firstOrNull { it.code == s } ?: GAME
    }
}

/** What the child said about their own recording, when "Child checks their own word" is on. */
enum class SelfCheck(val code: String) {
    NONE("none"), THUMBS_UP("thumbs_up"), TRY_AGAIN("try_again");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.code == s } ?: NONE
    }
}

/** A target the adult has marked as achieved moves to the "Achieved" list and keeps all of its data. */
enum class TargetStatus(val code: String) {
    ACTIVE("active"), ACHIEVED("achieved");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.code == s } ?: ACTIVE
    }
}

enum class ScoringMode(val code: String) {
    THREE("three"), TWO("two");

    companion object {
        fun parse(s: String) = entries.first { it.code == s }
    }
}

enum class AgeBand(val code: String) {
    YOUNG("4-5"), OLDER("6-8");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.code == s }
    }
}

data class SoundTarget(val sound: String, val position: Position) {
    override fun toString() = "$sound:${position.code}"

    companion object {
        fun parse(s: String): SoundTarget {
            val (a, b) = s.split(':')
            return SoundTarget(a, Position.parse(b))
        }
    }
}

data class ProfileSettings(
    val trialsPerGame: Int = 20, // SET-01, 10..50 step 5
    val repetitions: Int = 1, // SET-02, 1..5
    val dailyGoal: Int = 60, // SET-03, 20..200
    val scoringButtons: ScoringMode = ScoringMode.THREE, // SET-04
    val writtenWord: Boolean = false, // SET-05
    val calmMode: Boolean = false, // SET-06
    val voiceVolume: Float = 1f, // SET-07
    val effectsVolume: Float = 0.7f,
    val musicVolume: Float = 0.4f,
    val reviewThreshold: Int = 80, // RPT-06
    /** The game moves on when it hears the child say something. It listens for a voice only and never judges the speech. */
    val voiceTrigger: Boolean = false,
    /** The child can record a word and hear themselves, then the model again. Nothing is kept after the game. */
    val recordPlayback: Boolean = false,
    /** After listening back, the child says whether it sounded right (thumbs up or try again). Off by default. */
    val childSelfCheck: Boolean = false,
    /** A "First, then" board before each game: the game, then the reward, ticked as each is done. Off by default. */
    val firstThen: Boolean = false,
) {
    fun clamped() = copy(
        trialsPerGame = (trialsPerGame.coerceIn(10, 50) / 5) * 5,
        repetitions = repetitions.coerceIn(1, 5),
        dailyGoal = dailyGoal.coerceIn(20, 200),
        voiceVolume = voiceVolume.coerceIn(0f, 1f),
        effectsVolume = effectsVolume.coerceIn(0f, 1f),
        musicVolume = musicVolume.coerceIn(0f, 1f),
    )
}

data class Profile(
    val id: String,
    val nickname: String,
    val avatarId: String,
    val group: String? = null,
    val ageBand: AgeBand? = null,
    val notes: String = "",
    val settings: ProfileSettings = ProfileSettings(),
    val createdAt: Long,
    val updatedAt: Long,
    val lastPlayedAt: Long? = null,
    val archivedAt: Long? = null,
    /** Favourite theme (dinosaurs, football, unicorns, vehicles, animals, space), or null for none. */
    val theme: String? = null,
    /** The last local day (yyyy-mm-dd) this child practised, kept up to date as trials are written. */
    val lastActiveDay: String? = null,
    /** How far the child's garden has grown. Only ever goes up. */
    val growthLevel: Int = 0,
) {
    init {
        require(nickname.isNotBlank() && nickname.length <= MAX_NICKNAME) { "Nickname must be 1–$MAX_NICKNAME characters" }
        require(notes.length <= MAX_NOTES) { "Notes must be $MAX_NOTES characters or fewer" }
    }

    companion object {
        const val MAX_NICKNAME = 20 // PRF-01
        const val MAX_NOTES = 500
    }
}

data class Target(
    val id: String,
    val profileId: String,
    val soundId: String,
    val position: Position,
    val level: Level,
    val promptMode: PromptMode = PromptMode.LISTEN_AND_COPY,
    val carrierStemId: String? = null, // null = automatic default (TGT-09)
    val weight: Int = 1, // ENG-03: 1 normal, 2 extra
    val excludedSounds: Set<String> = emptySet(),
    val hiddenItemIds: Set<String> = emptySet(),
    /** Word lengths the adult ticked: 1, 2, 3 and 4 (four or more syllables). Empty = the starting ticks for the child's age. */
    val syllables: Set<Int> = emptySet(),
    val active: Boolean = true,
    val startedAt: Long,
    val endedAt: Long? = null,
    /** Achieved targets keep their data and sit in their own list. */
    val status: TargetStatus = TargetStatus.ACTIVE,
    val achievedAt: Long? = null,
    /** Play 10 to 15 words with the sound, just to listen to, before each game. Off by default. */
    val listenFirst: Boolean = false,
) {
    companion object {
        const val MAX_ACTIVE = 6 // TGT-04
    }
}

data class CustomItem(
    val id: String,
    val profileId: String?, // null = device-wide
    val text: String,
    val soundId: String,
    val position: Position,
    val image: String,
)

/** What the engine hands the game framework for one attempt. */
data class PracticeItem(
    val itemId: String?,
    val customItemId: String?,
    val targetId: String,
    val soundId: String,
    val position: Position,
    val level: Level,
    val promptMode: PromptMode,
    val word: String,
    val display: String,
    val image: String,
    val isSoundCard: Boolean = false,
    /** How the picture should act out a two-word phrase ("color:#E5352B", "scale:0.55", "anim:jump", "sparkle"). */
    val effect: String? = null,
    /** Small symbol for the carrier phrase in use ("eye" for "I can see a…"). */
    val stemIcon: String? = null,
) {
    /** Identity for "never the same item twice in a row" (ENG-02). */
    val identity get() = itemId ?: customItemId ?: "card:$soundId"
}

data class Session(
    val id: String,
    val gameId: String,
    val themeId: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val endReason: String? = null, // finished | quit
    val scored: Boolean,
    val scoringMode: ScoringMode,
    val note: String = "",
    val appVersion: String,
    val contentVersion: String,
    val players: List<String>, // SessionPlayer rows; seat = index (MP-01)
)

data class Trial(
    val id: String,
    val sessionId: String,
    val profileId: String,
    val targetId: String,
    val itemId: String?,
    val customItemId: String?,
    val itemText: String,
    val soundId: String,
    val position: Position,
    val level: Level,
    val promptMode: PromptMode,
    val modelPlayed: Boolean,
    val repetitionIndex: Int = 1,
    val isRetry: Boolean = false,
    val result: Result,
    val completedBy: CompletedBy,
    val presentedAt: Long, // epoch ms, UTC
    val completedAt: Long, // epoch ms, UTC
    val scoredAt: Long? = null,
    val scoreEdited: Boolean = false,
    val tzOffsetMin: Int, // TEC-15: device offset at the time
    val gameId: String,
    val seat: Int = 0,
    val source: TrialSource = TrialSource.GAME,
    val selfCheck: SelfCheck = SelfCheck.NONE,
) {
    /** Local calendar day ("practice day"), yyyy-mm-dd. */
    val localDay get() = Dates.localDay(completedAt, tzOffsetMin)
}

data class StickerPlacement(val sticker: String, val x: Float, val y: Float, val page: Int)

data class RewardState(
    val profileId: String,
    val stars: Int = 0,
    val stickers: List<String> = emptyList(),
    val completedGames: Int = 0,
    val currentWorld: Int = 0,
    val equippedItem: String? = null,
    val goalDays: Set<String> = emptySet(),
    val placements: List<StickerPlacement> = emptyList(),
    /** Stickers won from finished games on [stickerDay] (limit per day, RewardRules.STICKERS_PER_DAY). */
    val stickerDay: String? = null,
    val stickersToday: Int = 0,
)

object Dates {
    private const val DAY = 86_400_000L

    /** yyyy-mm-dd for an instant shifted by a fixed offset, without java.time (keeps core portable). */
    fun localDay(epochMs: Long, offsetMin: Int): String {
        val days = Math.floorDiv(epochMs + offsetMin * 60_000L, DAY)
        return civil(days)
    }

    fun localTime(epochMs: Long, offsetMin: Int): String {
        val ms = Math.floorMod(epochMs + offsetMin * 60_000L, DAY)
        val s = ms / 1000
        return "%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
    }

    fun isoUtc(epochMs: Long) = localDay(epochMs, 0) + "T" + localTime(epochMs, 0) + "Z"

    /** Days since epoch → civil date (Howard Hinnant's algorithm). */
    fun civil(daysSinceEpoch: Long): String {
        val z = daysSinceEpoch + 719468
        val era = Math.floorDiv(z, 146097)
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        var y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        if (m <= 2) y += 1
        return "%04d-%02d-%02d".format(y, m, d)
    }

    fun dayNumber(day: String): Long {
        val (y0, m, d) = day.split('-').map { it.toLong() }
        val y = if (m <= 2) y0 - 1 else y0
        val era = Math.floorDiv(y, 400)
        val yoe = y - era * 400
        val mp = (m + 9) % 12
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    fun addDays(day: String, n: Int) = civil(dayNumber(day) + n)

    /** Monday-based week key (yyyy-mm-dd of that Monday). 1970-01-01 was a Thursday. */
    fun weekStart(day: String): String {
        val n = dayNumber(day)
        val dow = Math.floorMod(n + 3, 7) // 0 = Monday
        return civil(n - dow)
    }
}
