package com.example.speechpractice.core

/**
 * The new words check (Update Brief 4, 1.2): a short check, scored by an adult, with words that have the target sound but
 * that the child never practises in the app. Results live in their own table and never count towards practice accuracy.
 * Kept in step with ios/SpeechCore/NewWordsCheck.swift.
 */
object NewWordsCheck {
    /** The grown-ups' home screen offers a check after this many practice sessions on a target since the last check or skip. */
    const val SESSIONS_BETWEEN = 5

    /** A list needs at least this many words before the check is offered for it. */
    const val MIN_WORDS = 5
    const val MAX_WORDS = 10

    /** Device setting that remembers when the adult last skipped the offer for a target (epoch ms). */
    fun skipKey(targetId: String) = "nwc_skip_$targetId"

    /** Check words for a talking target's sound and position, at most [MAX_WORDS]. Listening targets have none. */
    fun words(pack: ContentPack, target: Target): List<CheckWord> {
        if (ListeningRules.isListening(target.id)) return emptyList()
        val wanted = SoundTarget(target.soundId, target.position)
        return pack.checkWords.filter { it.status != "retired" && wanted in it.targetSet }.take(MAX_WORDS)
    }

    fun available(pack: ContentPack, target: Target) = words(pack, target).size >= MIN_WORDS

    /** Practice sessions with this target that ended after [sinceMs]. */
    fun sessionsSince(trials: List<Trial>, targetId: String, sinceMs: Long): Int =
        trials.filter { it.targetId == targetId && it.completedAt > sinceMs && it.source != TrialSource.NEW_WORDS_CHECK }
            .map { it.sessionId }.toSet().size

    fun lastCheckAt(checks: List<NewWordsCheckResult>, targetId: String): Long? =
        checks.filter { it.targetId == targetId }.maxOfOrNull { it.completedAt }

    /** True when the grown-ups' home screen should offer a check for this target. */
    fun due(pack: ContentPack, target: Target, trials: List<Trial>, checks: List<NewWordsCheckResult>, skippedAt: Long?): Boolean {
        if (!target.active || target.status != TargetStatus.ACTIVE || !available(pack, target)) return false
        val since = maxOf(lastCheckAt(checks, target.id) ?: 0L, skippedAt ?: 0L)
        return sessionsSince(trials, target.id, since) >= SESSIONS_BETWEEN
    }

    fun counts(checks: Collection<NewWordsCheckResult>): Stats.Counts {
        var c = 0; var h = 0; var n = 0; var s = 0; var u = 0
        for (r in checks) when (r.result) {
            Result.CORRECT -> c++
            Result.WITH_HELP -> h++
            Result.NOT_YET -> n++
            Result.SKIPPED -> s++
            Result.UNSCORED -> u++
        }
        return Stats.Counts(checks.size, c, h, n, s, u)
    }

    /** One sitting: every word scored for one target on one local day. */
    data class Run(val targetId: String, val day: String, val counts: Stats.Counts, val words: List<NewWordsCheckResult>)

    fun runs(checks: List<NewWordsCheckResult>): List<Run> =
        checks.groupBy { it.targetId to it.localDay }
            .map { (k, v) -> Run(k.first, k.second, counts(v), v.sortedBy { it.completedAt }) }
            .sortedWith(compareBy<Run>({ it.day }, { it.words.first().completedAt }))

    /** "6 of 10 correct (60%)": the plain line shown for a run. */
    fun line(run: Run) = "${run.counts.correct} of ${run.counts.scored} correct (${Stats.whole(run.counts.pctCorrect())})"

    /**
     * Where a run sits on a chart with one point per practice session ([sessionDays], oldest first): between the last
     * session on or before its day and the next one. Index units, so 0 is the first session.
     */
    fun chartX(sessionDays: List<String>, day: String): Double {
        val n = sessionDays.size
        if (n <= 1) return 0.0
        val k = sessionDays.count { it <= day }
        return when {
            k == 0 -> 0.0
            k >= n -> (n - 1).toDouble()
            else -> k - 0.5
        }
    }

    /** Chart points (x in session index units, y = % Correct) for one target's runs. Runs with nothing scored are left out. */
    fun chartPoints(sessionDays: List<String>, runs: List<Run>): List<Pair<Double, Double>> =
        runs.mapNotNull { r -> r.counts.pctCorrect()?.let { chartX(sessionDays, r.day) to it } }
}
