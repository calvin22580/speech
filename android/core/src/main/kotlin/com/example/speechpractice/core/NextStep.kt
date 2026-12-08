package com.example.speechpractice.core

/**
 * "Ready for the next step?" hints (Update Brief 4, 2.1). A card on the grown-ups' home screen when a child may be ready
 * to move a sound up a level. The grown-up always decides: the app never changes a level by itself, and the card is
 * never shown to a child. Kept in step with ios/SpeechCore/NextStep.swift.
 *
 * The rule (editable in Settings, starting values from content/next_step.json): [NextStepRule.threshold]% or more Correct
 * (With help does not count) in each of the last [NextStepRule.sessions] sessions at the target's current level, each
 * with at least [NextStepRule.minTrials] scored turns. Only games count: away from the screen logs and the new words
 * check are left out. A session with fewer scored turns for this sound than the minimum is left out (it neither counts
 * for nor against), because a game shared between several sounds gives each sound fewer turns.
 */
object NextStep {
    /** Setting holding when "Not yet" was pressed (epoch ms). Only sessions after it count, so the card returns once enough new sessions qualify. */
    fun notYetKey(targetId: String) = "nextstep_notyet:$targetId"

    /** Setting holding the day "Remind me later" was pressed. The card stays away for the rest of that day. */
    fun laterKey(targetId: String) = "nextstep_later:$targetId"

    /** The rule on this device: the grown-up's own setting once they have changed it, otherwise the content file's. */
    fun rule(pack: ContentPack, stored: String?): NextStepRule =
        if (stored.isNullOrBlank()) pack.nextStep?.rule ?: NextStepRule() else NextStepRule.decode(stored)

    /** How a level is written on the card. */
    fun levelName(pack: ContentPack, l: Level) = pack.nextStep?.levelNames?.get(l)?.takeIf { it.isNotBlank() } ?: ReportHtml.levelName(l)

    /** The level to suggest after the target's current one, or null (the top level, or a level the file leaves out). */
    fun nextLevel(pack: ContentPack, t: Target): Level? {
        val next = pack.nextStep?.nextLevel?.get(t.level) ?: return null
        // Blends (sp, bl…) are never practised on their own.
        return next.takeUnless { it == Level.ISOLATION && pack.soundById[t.soundId]?.cluster == true }
    }

    /** One session's scored turns for a target at its current level. [at] is when the session's first turn ended. */
    data class SessionScore(val sessionId: String, val at: Long, val counts: Stats.Counts) {
        fun qualifies(rule: NextStepRule) = counts.scored >= rule.minTrials && (counts.pctCorrect() ?: 0.0) >= rule.threshold
    }

    /** Sessions in games for [t] at its current level, oldest first. */
    fun sessions(t: Target, trials: List<Trial>): List<SessionScore> =
        trials.filter { it.targetId == t.id && it.level == t.level && it.source == TrialSource.GAME && it.result.isScored }
            .groupBy { it.sessionId }
            .map { (id, g) -> SessionScore(id, g.minOf { it.completedAt }, Stats.counts(g)) }
            .sortedWith(compareBy<SessionScore> { it.at }.thenBy { it.sessionId })

    /** True when the rule is met. Only sessions after [after] count (after "Not yet", that many new sessions must qualify). */
    fun met(t: Target, trials: List<Trial>, rule: NextStepRule, after: Long? = null): Boolean {
        val full = sessions(t, trials).filter { (after == null || it.at > after) && it.counts.scored >= rule.minTrials }
        return full.size >= rule.sessions && full.takeLast(rule.sessions).all { it.qualifies(rule) }
    }

    data class Hint(val target: Target, val next: Level, val text: String, val move: String, val notYet: String, val later: String)

    private val PLACE = Regex("\\{(\\w+)\\}")
    private fun fill(s: String, values: Map<String, String>) = PLACE.replace(s) { m -> values[m.groupValues[1]] ?: m.value }

    /**
     * The card for one target, or null when none is due: the target must be in use (not paused or achieved), have a
     * level to move to, meet the rule, and not be put off by "Not yet" ([notYetAt]) or "Remind me later" ([laterDay]).
     */
    fun hint(
        pack: ContentPack, nickname: String, t: Target, trials: List<Trial>, rule: NextStepRule,
        notYetAt: Long?, laterDay: String?, today: String,
    ): Hint? {
        val c = pack.nextStep ?: return null
        if (!t.active || t.status != TargetStatus.ACTIVE || ListeningRules.isListening(t.id)) return null
        val next = nextLevel(pack, t) ?: return null
        if (laterDay != null && laterDay >= today) return null
        if (!met(t, trials, rule, notYetAt)) return null
        val values = mapOf(
            "name" to nickname.trim(),
            "level" to levelName(pack, t.level),
            "next" to levelName(pack, next),
            "sound" to WeeklySummary.targetName(pack, t),
            "threshold" to "${rule.threshold}",
            "lastSessions" to if (rule.sessions == 1) "last session" else "last ${rule.sessions} sessions",
        )
        return Hint(t, next, fill(c.card, values), fill(c.move, values), fill(c.notYet, values), fill(c.later, values))
    }

    /** The line kept in the child's target history when a grown-up moves the sound up from the card. */
    fun historyText(pack: ContentPack, t: Target, next: Level) =
        "${WeeklySummary.targetName(pack, t)}: moved from ${levelName(pack, t.level)} to ${levelName(pack, next)} (Ready for the next step?)"

    /** Plain words for the rule, for Settings. */
    fun ruleText(rule: NextStepRule): String {
        val sessions = if (rule.sessions == 1) "their last session" else "each of their last ${rule.sessions} sessions"
        return "A card appears on the grown-ups' home screen when a child scores ${rule.threshold}% Correct or more (With help does not count) in " +
            "$sessions at one level, with at least ${rule.minTrials} scored turns each time. You always decide; the app never changes a level by itself."
    }
}
