package com.example.speechpractice.core

/**
 * The "No therapist yet" path (Update Brief 4, 3.5), built switched off. When a child is added, the grown-up is asked
 * whether a speech and language therapist has given them targets. "Yes" leads to a setup code or choosing the sounds as
 * before. "Not yet" leads to a short guide: what the app is for, one sound the grown-up has noticed the child finds hard,
 * and a gentle start. The notice ("This app is for practice…") is on every screen of the guide. Nothing here tests,
 * screens or compares a child's speech. Wording and settings come from content/no_therapist.json.
 * Kept in step with ios/SpeechCore/NoTherapist.swift.
 */
data class GentleStart(
    val level: Level = Level.WORDS,
    val position: Position = Position.INITIAL,
    val promptMode: PromptMode = PromptMode.LISTEN_AND_COPY,
    /** Word lengths to start with. Every length is used when fewer than [NoTherapist.MIN_WORDS] words fit. */
    val syllables: Set<Int> = setOf(1, 2),
    val trialsPerGame: Int = 10,
    val dailyGoal: Int = 30,
)

data class NoTherapistContent(
    /** False: the path is switched off and adding a child works as before. */
    val enabled: Boolean,
    val status: String,
    val question: String,
    val yes: String,
    val notYet: String,
    val yesHelp: String,
    val title: String,
    val about: List<String>,
    val pick: String,
    val pickHelp: String,
    val summary: String,
    val start: String,
    val notice: String,
    val history: String,
    val gentle: GentleStart,
)

object NoTherapist {
    /** Device setting that switches the path on while the content file has it off. Only the smoke test writes it. */
    const val TRY_SETTING = "try_no_therapist"

    /** Fewer words than this at the gentle word lengths, and every length is used instead. */
    const val MIN_WORDS = 5

    /** True when the question and guide are shown: switched on in the content file (or by [TRY_SETTING]). */
    fun on(pack: ContentPack, trySetting: String?): Boolean {
        val c = pack.noTherapist ?: return false
        return c.enabled || trySetting == "on"
    }

    /** Wording from the file in the grown-ups' language, with the child's first name filled in. */
    fun text(template: String, name: String): String = AdultText.f(template, "name" to name.trim())

    /** Where in words to start: the gentle place if the sound has it, otherwise the end, then the start, then the middle. */
    fun position(sound: SoundDef, gentle: GentleStart): Position {
        if (sound.cluster) return Position.INITIAL
        val list = sound.positionList
        return listOf(gentle.position, Position.FINAL, Position.INITIAL, Position.MEDIAL).firstOrNull { it in list } ?: Position.INITIAL
    }

    /** The first target for a child started on the guide, with the gentle settings. */
    fun target(pack: ContentPack, engine: PracticeEngine, profile: Profile, soundId: String, id: String, now: Long): Target {
        val g = pack.noTherapist?.gentle ?: GentleStart()
        val sound = pack.soundById.getValue(soundId)
        // Blends are never practised on their own.
        val level = if (sound.cluster && g.level == Level.ISOLATION) Level.WORDS else g.level
        val t = Target(
            id = id, profileId = profile.id, soundId = soundId, position = position(sound, g), level = level,
            promptMode = g.promptMode, syllables = g.syllables, startedAt = now,
        )
        val few = t.level != Level.ISOLATION && t.syllables.isNotEmpty() && engine.itemsFor(t, profile.ageBand).size < MIN_WORDS
        return if (few) t.copy(syllables = emptySet()) else t
    }

    /** The child's settings with the gentle words per game and daily goal. Everything else stays as it is. */
    fun settings(current: ProfileSettings, gentle: GentleStart): ProfileSettings =
        current.copy(trialsPerGame = gentle.trialsPerGame, dailyGoal = gentle.dailyGoal).clamped()

    /** "Alfie will start with short single words with /k/ at the start of words…" for the sound picked. */
    fun summary(pack: ContentPack, name: String, target: Target): String {
        val c = pack.noTherapist ?: return ""
        return AdultText.f(
            c.summary, "name" to name.trim(), "target" to WeeklySummary.targetName(pack, target),
            "trials" to c.gentle.trialsPerGame,
        )
    }

    /** The line added to the child's history, so a therapist can see later how the first sound was chosen. */
    fun history(pack: ContentPack, profileId: String, targetId: String, id: String, now: Long, tzOffsetMin: Int) =
        TargetHistoryEntry(
            id, profileId, targetId, pack.noTherapist?.history?.takeIf { it.isNotBlank() } ?: "First sound picked in the getting-started guide",
            HistoryOrigin.MANUAL, now, tzOffsetMin,
        )
}
