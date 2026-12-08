package com.example.speechpractice.core

// Records added in Update Brief 4 (data model step). Kept in step with ios/SpeechCore/Records.swift: the same fields,
// the same stored codes and the same JSON keys, so data and codes move between the two apps unchanged.

/**
 * One word of a new words check (the untrained-word check). Stored in its own table, apart from practice trials, and
 * never counted in practice accuracy.
 */
data class NewWordsCheckResult(
    val id: String,
    val profileId: String,
    val targetId: String,
    val soundId: String,
    val position: Position,
    val word: String,
    val result: Result,
    val completedAt: Long, // epoch ms, UTC
    val tzOffsetMin: Int,
) {
    val localDay get() = Dates.localDay(completedAt, tzOffsetMin)
}

/** Who changed a child's targets: an adult in the app, or a therapist's setup code. */
enum class HistoryOrigin(val code: String) {
    MANUAL("manual"), SETUP_CODE("setup_code");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.code == s } ?: MANUAL
    }
}

/** One line in a child's target history, for example "Targets updated from setup code". */
data class TargetHistoryEntry(
    val id: String,
    val profileId: String,
    val targetId: String?,
    val description: String,
    val origin: HistoryOrigin,
    val at: Long, // epoch ms, UTC
    val tzOffsetMin: Int,
) {
    val localDay get() = Dates.localDay(at, tzOffsetMin)
}

/** A pinned "Notes for the next adult" entry. Dismissed notes are archived, never deleted, so they stay in the history. */
data class HandoverNote(
    val id: String,
    val profileId: String,
    val text: String,
    /** The adult's icon or name, as they chose to sign it. */
    val author: String,
    val at: Long,
    val tzOffsetMin: Int,
    val archivedAt: Long? = null,
) {
    companion object {
        const val MAX_TEXT = 300
    }
}

/** A planned group session, saved by name for one-tap reuse. */
data class SavedSession(
    val id: String,
    val name: String,
    val childIds: List<String>,
    /** A game id, or [SURPRISE] for "Surprise me". */
    val gameId: String,
) {
    companion object {
        const val SURPRISE = "surprise"
        const val MAX_CHILDREN = 4
        const val MAX_NAME = 40
    }
}

/** When to suggest the next level: at least [threshold]% Correct in each of the last [sessions] sessions, each with [minTrials] or more trials. */
data class NextStepRule(val threshold: Int = 80, val sessions: Int = 3, val minTrials: Int = 20) {
    fun encode() = "$threshold/$sessions/$minTrials"

    companion object {
        fun decode(s: String?): NextStepRule {
            val p = (s ?: "").split("/").map { it.trim().toIntOrNull() }
            if (p.size != 3 || p.any { it == null }) return NextStepRule()
            return NextStepRule(p[0]!!.coerceIn(50, 100), p[1]!!.coerceIn(1, 10), p[2]!!.coerceIn(1, 100))
        }
    }
}

/**
 * Device-wide grown-up settings, kept as keys in the device settings table. Missing keys read as the defaults, so a
 * device that has never seen them behaves as before.
 */
data class AdultSettings(
    /** Daily reminder time in minutes after midnight, or null when reminders are off. */
    val reminderMinutes: Int? = null,
    /** Days the reminder may show, 0 = Monday … 6 = Sunday. */
    val reminderDays: Set<Int> = ALL_DAYS,
    /** Day the weekly summary appears on the adult home screen, 0 = Monday … 6 = Sunday. */
    val weeklySummaryDay: Int = 6,
    val seasonalDecorations: Boolean = true,
    val usageSharing: Boolean = false,
    /** Language of the grown-ups' screens (children's content stays English). */
    val adultLanguage: String = "en",
    val nextStep: NextStepRule = NextStepRule(),
) {
    /** The values to store. A null value means the key is removed (the default applies). */
    fun toMap(): Map<String, String?> = mapOf(
        REMINDER_TIME to reminderMinutes?.coerceIn(0, 1439)?.let { (if (it < 600) "0" else "") + "${it / 60}:" + (if (it % 60 < 10) "0" else "") + "${it % 60}" },
        REMINDER_DAYS to reminderDays.filter { it in 0..6 }.sorted().joinToString(","),
        SUMMARY_DAY to weeklySummaryDay.coerceIn(0, 6).toString(),
        SEASONAL to if (seasonalDecorations) null else "off",
        USAGE_SHARING to if (usageSharing) "on" else null,
        LANGUAGE to adultLanguage.ifBlank { "en" },
        NEXT_STEP to nextStep.encode(),
    )

    companion object {
        val ALL_DAYS = setOf(0, 1, 2, 3, 4, 5, 6)
        const val REMINDER_TIME = "adult_reminder_time" // "16:30"
        const val REMINDER_DAYS = "adult_reminder_days" // "0,1,2,3,4"
        const val SUMMARY_DAY = "adult_summary_day" // "6"
        const val SEASONAL = "adult_seasonal" // "off", or absent for on
        const val USAGE_SHARING = "adult_usage_sharing" // "on", or absent for off
        const val LANGUAGE = "adult_language" // "en"
        const val NEXT_STEP = "adult_next_step" // "80/3/20"
        /** The reminder before this update stored only an hour. It is read as that hour, every day. */
        const val LEGACY_REMINDER_HOUR = "reminder_hour"
        val KEYS = listOf(REMINDER_TIME, REMINDER_DAYS, SUMMARY_DAY, SEASONAL, USAGE_SHARING, LANGUAGE, NEXT_STEP)

        fun parseTime(s: String?): Int? {
            val p = (s ?: return null).split(":")
            val h = p.getOrNull(0)?.toIntOrNull() ?: return null
            val m = p.getOrNull(1)?.toIntOrNull() ?: return null
            return if (h in 0..23 && m in 0..59) h * 60 + m else null
        }

        fun fromMap(get: (String) -> String?): AdultSettings {
            val d = AdultSettings()
            val days = get(REMINDER_DAYS)?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.filter { it in 0..6 }?.toSet()
            return AdultSettings(
                reminderMinutes = parseTime(get(REMINDER_TIME)) ?: get(LEGACY_REMINDER_HOUR)?.toIntOrNull()?.takeIf { it in 0..23 }?.times(60),
                reminderDays = if (days == null || days.isEmpty()) d.reminderDays else days,
                weeklySummaryDay = get(SUMMARY_DAY)?.toIntOrNull()?.takeIf { it in 0..6 } ?: d.weeklySummaryDay,
                seasonalDecorations = get(SEASONAL) != "off",
                usageSharing = get(USAGE_SHARING) == "on",
                adultLanguage = get(LANGUAGE)?.ifBlank { null } ?: d.adultLanguage,
                nextStep = NextStepRule.decode(get(NEXT_STEP)),
            )
        }
    }
}

/** One production target inside a setup code: everything the therapist set on the Sounds – Production screen. */
data class SetupTarget(
    val soundId: String,
    val position: Position,
    val level: Level,
    val mode: PromptMode = PromptMode.LISTEN_AND_COPY,
    /** Word lengths ticked (1, 2, 3, 4 = four or more). Empty = the starting ticks for the child's age. */
    val syllables: Set<Int> = emptySet(),
    val excludedSounds: Set<String> = emptySet(),
    /** One fixed carrier phrase ("Same"), or null for "Mixed". */
    val carrierStemId: String? = null,
    val weight: Int = 1,
    val listenFirst: Boolean = false,
)

/** The listening part of a setup code: sounds to compare, where in the word, and how many choices. */
data class SetupListening(val sounds: List<String>, val places: Set<String>, val choices: Int)

/**
 * What a therapist's setup code carries. It never holds a child's name or anything about the child, only what to
 * practise. [v] is the schema version: 1 is the older home programme code (SP1-), 2 is this one. A newer app must keep
 * reading every older version.
 */
data class SetupCode(
    val v: Int = VERSION,
    val targets: List<SetupTarget>,
    val listening: SetupListening? = null,
    val trialsPerGame: Int = 20,
    val repetitions: Int = 1,
    val dailyGoal: Int = 60,
    val scoringButtons: ScoringMode = ScoringMode.THREE,
    /** Practice days a week, from older home programme codes. */
    val daysPerWeek: Int? = null,
    val note: String = "",
    val therapistName: String = "",
    /** yyyy-mm-dd, or null. */
    val reviewDate: String? = null,
) {
    /** Compact JSON with short keys, so the QR code stays small. */
    fun toJson(): String {
        val m = LinkedHashMap<String, Any?>()
        m["v"] = v
        m["t"] = targets.take(Target.MAX_ACTIVE).map { t ->
            LinkedHashMap<String, Any?>().apply {
                put("s", t.soundId); put("p", t.position.code); put("l", t.level.code); put("m", t.mode.code)
                if (t.syllables.isNotEmpty()) put("y", t.syllables.sorted())
                if (t.excludedSounds.isNotEmpty()) put("x", t.excludedSounds.sorted())
                if (t.carrierStemId != null) put("c", t.carrierStemId)
                if (t.weight != 1) put("w", t.weight)
                if (t.listenFirst) put("f", true)
            }
        }
        listening?.let { l -> m["ls"] = mapOf("s" to l.sounds, "p" to l.places.sorted(), "n" to l.choices) }
        m["tp"] = trialsPerGame; m["r"] = repetitions; m["g"] = dailyGoal; m["b"] = scoringButtons.code
        daysPerWeek?.let { m["d"] = it }
        if (note.isNotBlank()) m["n"] = note.trim().take(MAX_NOTE)
        if (therapistName.isNotBlank()) m["th"] = therapistName.trim().take(MAX_NAME)
        reviewDate?.let { m["rv"] = it }
        return MiniJson.write(m)
    }

    companion object {
        const val VERSION = 2
        const val MAX_NOTE = 300
        const val MAX_NAME = 30

        /** Reads any version. Unknown keys are ignored and missing ones take their defaults. Null if it is not a setup code. */
        @Suppress("UNCHECKED_CAST")
        fun fromJson(text: String): SetupCode? {
            val m = (try { MiniJson.parse(text) } catch (e: IllegalArgumentException) { null }) as? Map<String, Any?> ?: return null
            val v = (m["v"] as? Number)?.toInt() ?: return null
            if (v < 1) return null
            fun num(map: Map<String, Any?>, k: String) = (map[k] as? Number)?.toInt()
            fun strs(x: Any?) = (x as? List<Any?>)?.mapNotNull { it as? String } ?: emptyList()
            val targets = (m["t"] as? List<Any?>).orEmpty().mapNotNull { row ->
                val t = row as? Map<String, Any?> ?: return@mapNotNull null
                val sound = t["s"] as? String ?: return@mapNotNull null
                val position = Position.entries.firstOrNull { it.code == t["p"] } ?: return@mapNotNull null
                val level = Level.entries.firstOrNull { it.code == t["l"] } ?: return@mapNotNull null
                SetupTarget(
                    soundId = sound, position = position, level = level,
                    mode = PromptMode.entries.firstOrNull { it.code == t["m"] } ?: PromptMode.LISTEN_AND_COPY,
                    syllables = (t["y"] as? List<Any?>).orEmpty().mapNotNull { (it as? Number)?.toInt() }.filter { it in 1..4 }.toSet(),
                    excludedSounds = strs(t["x"]).toSet(), carrierStemId = t["c"] as? String,
                    weight = (num(t, "w") ?: 1).coerceIn(1, 2), listenFirst = t["f"] as? Boolean ?: false,
                )
            }.take(Target.MAX_ACTIVE)
            val listening = (m["ls"] as? Map<String, Any?>)?.let { l ->
                val sounds = strs(l["s"]).take(ListeningRules.MAX_SOUNDS)
                val places = strs(l["p"]).filter { it in ListeningRules.places }.toSet().ifEmpty { setOf("initial") }
                SetupListening(sounds, places, (num(l, "n") ?: 2).coerceIn(2, 5))
            }?.takeIf { it.sounds.size >= ListeningRules.MIN_SOUNDS }
            if (targets.isEmpty() && listening == null) return null
            val clamped = ProfileSettings(
                trialsPerGame = num(m, "tp") ?: 20, repetitions = num(m, "r") ?: 1, dailyGoal = num(m, "g") ?: 60,
            ).clamped()
            return SetupCode(
                v = v, targets = targets, listening = listening,
                trialsPerGame = clamped.trialsPerGame, repetitions = clamped.repetitions, dailyGoal = clamped.dailyGoal,
                scoringButtons = ScoringMode.entries.firstOrNull { it.code == m["b"] } ?: ScoringMode.THREE,
                daysPerWeek = num(m, "d")?.coerceIn(1, 7),
                note = (m["n"] as? String ?: "").take(MAX_NOTE), therapistName = (m["th"] as? String ?: "").take(MAX_NAME),
                reviewDate = (m["rv"] as? String)?.takeIf { Regex("""\d{4}-\d{2}-\d{2}""").matches(it) },
            )
        }

        /** An older home programme code (version 1) read as a setup code. */
        fun fromHomeProgramme(p: HomeProgramme) = SetupCode(
            v = 1, targets = p.targets.map { SetupTarget(it.soundId, it.position, it.level, it.mode) },
            trialsPerGame = p.trialsPerGame, repetitions = p.repetitions, daysPerWeek = p.daysPerWeek, note = p.note,
        )
    }
}
