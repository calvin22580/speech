package com.example.speechpractice.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Progress and report figures (spec 6.5). Everything is a sum over trials. */
object Stats {
    data class Counts(
        val total: Int, val correct: Int, val withHelp: Int, val notYet: Int, val skipped: Int, val unscored: Int,
    ) {
        /** RPT-02: scored trials = Correct + With help + Not yet. */
        val scored get() = correct + withHelp + notYet
        fun pctCorrect() = pct(correct, scored)
        fun pctWithHelp() = pct(withHelp, scored)
        fun pctNotYet() = pct(notYet, scored)
    }

    /** Exact percentage, or null when nothing was scored. */
    fun pct(n: Int, d: Int): Double? = if (d == 0) null else n * 100.0 / d

    /** Whole numbers on screen and in PDFs (half up). */
    fun whole(p: Double?): String = p?.let { BigDecimal.valueOf(it).setScale(0, RoundingMode.HALF_UP).toPlainString() + "%" } ?: "–"

    /** One decimal place in CSV (half up). Empty when nothing was scored. */
    fun oneDp(p: Double?): String = p?.let { BigDecimal.valueOf(it).setScale(1, RoundingMode.HALF_UP).toPlainString() } ?: ""

    fun counts(trials: Collection<Trial>): Counts {
        var c = 0; var h = 0; var n = 0; var s = 0; var u = 0
        for (t in trials) when (t.result) {
            Result.CORRECT -> c++
            Result.WITH_HELP -> h++
            Result.NOT_YET -> n++
            Result.SKIPPED -> s++
            Result.UNSCORED -> u++
        }
        return Counts(trials.size, c, h, n, s, u)
    }

    data class Filter(
        val fromDay: String? = null, // inclusive, local yyyy-mm-dd
        val toDay: String? = null,
        val targetIds: Set<String>? = null,
        val gameId: String? = null,
        val scoredOnly: Boolean = false,
    )

    fun filter(trials: List<Trial>, f: Filter) = trials.filter { t ->
        val d = t.localDay
        (f.fromDay == null || d >= f.fromDay) && (f.toDay == null || d <= f.toDay) &&
            (f.targetIds == null || t.targetId in f.targetIds) && (f.gameId == null || t.gameId == f.gameId) &&
            (!f.scoredOnly || t.result.isScored)
    }

    data class Point(val label: String, val counts: Counts)

    /** RPT-01: accuracy over time, by session or by practice day; points with nothing scored are left out. */
    fun series(trials: List<Trial>, bySession: Boolean): List<Point> {
        val groups = if (bySession) trials.groupBy { it.sessionId }.values.sortedBy { g -> g.minOf { it.completedAt } }
        else trials.groupBy { it.localDay }.toSortedMap().values.toList()
        return groups.map { g ->
            Point(if (bySession) g.first().localDay else g.first().localDay, counts(g))
        }.filter { it.counts.scored > 0 }
    }

    /** Practice days (distinct local days with any trial). */
    fun practiceDays(trials: Collection<Trial>) = trials.map { it.localDay }.toSet().size

    fun sessions(trials: Collection<Trial>) = trials.map { it.sessionId }.toSet().size

    /** RPT-04: trials per day, independent (unscored) and scored (incl. skipped in a scored session). */
    data class Volume(val day: String, val independent: Int, val scored: Int) { val total get() = independent + scored }

    fun volumeByDay(trials: List<Trial>, fromDay: String, toDay: String): List<Volume> {
        val byDay = trials.groupBy { it.localDay }
        val out = ArrayList<Volume>()
        var d = fromDay
        var guard = 0
        while (d <= toDay && guard++ < 4000) {
            val t = byDay[d].orEmpty()
            out.add(Volume(d, t.count { it.result == Result.UNSCORED }, t.count { it.result != Result.UNSCORED }))
            d = Dates.addDays(d, 1)
        }
        return out
    }

    fun volumeByWeek(trials: List<Trial>): List<Volume> =
        trials.groupBy { Dates.weekStart(it.localDay) }.toSortedMap().map { (w, t) ->
            Volume(w, t.count { it.result == Result.UNSCORED }, t.count { it.result != Result.UNSCORED })
        }

    /**
     * Listening games: one row for each sound and place, with how many were heard and how many were right first time
     * (correct) or needed another listen (not yet).
     */
    data class ListeningRow(val soundId: String, val place: String, val counts: Counts)

    fun listening(trials: List<Trial>): List<ListeningRow> =
        trials.filter { ListeningRules.parts(it.targetId) != null }.groupBy { it.targetId }
            .map { (id, t) -> ListeningRules.parts(id)!!.let { (sound, place) -> ListeningRow(sound, place, counts(t)) } }
            .sortedWith(compareBy<ListeningRow> { it.soundId }.thenBy { ListeningRules.places.indexOf(it.place) })

    /**
     * Sound Tower: practice at levels other than the target's own, one row for each target and level. These never
     * count in the target's own scores.
     */
    data class LevelRow(val targetId: String, val soundId: String, val position: Position, val level: Level, val counts: Counts)

    fun otherLevels(trials: List<Trial>): List<LevelRow> =
        trials.filter { TowerRules.levelOf(it.targetId) != null }.groupBy { it.targetId }
            .map { (id, t) -> LevelRow(TowerRules.baseTargetId(id), t.first().soundId, t.first().position, TowerRules.levelOf(id)!!, counts(t)) }
            .sortedWith(compareBy<LevelRow> { it.soundId }.thenBy { it.position.ordinal }.thenBy { it.level.ordinal })

    /** RPT-05: per item once it has 3 or more scored trials, hardest first. */
    data class WordRow(val item: String, val counts: Counts)

    fun wordLevel(trials: List<Trial>, minScored: Int = 3): List<WordRow> =
        // Talking only: a listening answer says nothing about how the word was said.
        trials.filter { it.result.isScored && !ListeningRules.isListening(it.targetId) }.groupBy { it.itemId ?: it.customItemId ?: it.itemText }
            .map { (_, t) -> WordRow(t.first().itemText, counts(t)) }
            .filter { it.counts.scored >= minScored }
            .sortedWith(compareBy<WordRow> { it.counts.pctCorrect() ?: 0.0 }.thenBy { it.item })

    /**
     * RPT-06 review flag (information only): the last [sessionsInRow] scored sessions for a target
     * each had at least [minTrials] scored trials and Correct at or above [threshold]%.
     */
    fun readyForReview(trials: List<Trial>, threshold: Int = 80, sessionsInRow: Int = 3, minTrials: Int = 10): Boolean {
        val sessions = trials.filter { it.result.isScored }.groupBy { it.sessionId }.values
            .sortedBy { g -> g.minOf { it.completedAt } }
        if (sessions.size < sessionsInRow) return false
        return sessions.takeLast(sessionsInRow).all { g ->
            val c = counts(g)
            c.scored >= minTrials && (c.pctCorrect() ?: 0.0) >= threshold
        }
    }

    /** Daily goal progress for one local day. */
    fun trialsOnDay(trials: List<Trial>, day: String) = trials.count { it.localDay == day }
}
