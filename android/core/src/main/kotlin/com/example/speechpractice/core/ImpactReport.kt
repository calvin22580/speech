package com.example.speechpractice.core

import kotlin.math.roundToLong

/**
 * Group impact report (Update Brief 4, 3.1): practice for a group of children over a date range, for SENCos, head teachers
 * and EHCP or annual review paperwork. A one-page summary, then a row per child; PDF and CSV. It describes practice in the
 * app: it is not an assessment and never says whether a child has a difficulty.
 */
object ImpactReport {
    /** The most one game counts for in practice minutes, so a game left open doesn't count as practice. */
    const val SESSION_CAP_MS = 60 * 60_000L

    /** Scored sessions compared at each end for the change in accuracy: the first 3 and the last 3. */
    const val SESSIONS_COMPARED = 3

    /** A date range (local days, both included) with a plain name. */
    data class Period(val name: String, val fromDay: String, val toDay: String)

    /**
     * School terms in England, kept simple because half-terms and Easter move: autumn 1 Sep to 31 Dec, spring 1 Jan to
     * 31 Mar, summer 1 Apr to 31 Aug. "This term" runs from the start of the term to today.
     */
    fun thisTerm(today: String): Period {
        val (start, _) = termOf(today)
        return Period("This term", start, today)
    }

    /** The whole term before this one. */
    fun lastTerm(today: String): Period {
        val (start, _) = termOf(today)
        val (s, e) = termOf(Dates.addDays(start, -1))
        return Period("Last term", s, e)
    }

    /** The school year so far: from 1 September to today. */
    fun schoolYear(today: String): Period {
        val y = today.take(4).toInt()
        val m = today.substring(5, 7).toInt()
        return Period("This school year", "${if (m >= 9) y else y - 1}-09-01", today)
    }

    private fun termOf(day: String): Pair<String, String> {
        val y = day.take(4)
        return when (day.substring(5, 7).toInt()) {
            in 9..12 -> "$y-09-01" to "$y-12-31"
            in 1..3 -> "$y-01-01" to "$y-03-31"
            else -> "$y-04-01" to "$y-08-31"
        }
    }

    /** A sound marked as achieved, and the local day it was marked. */
    data class Achieved(val label: String, val day: String)

    /** One child's records: practice trials from games, practice logged away from the screen, new words checks. */
    class Child(
        val name: String,
        val trials: List<Trial>,
        val away: List<Trial> = emptyList(),
        val checks: List<NewWordsCheckResult> = emptyList(),
        val achieved: List<Achieved> = emptyList(),
    )

    /** One child's line in the report. Percentages are exact; they are rounded when shown. */
    data class Row(
        val name: String,
        val sessions: Int,
        val minutes: Int,
        val words: Int,
        val awayWords: Int,
        val scoredSessions: Int,
        /** Scored sessions in each of the two groups compared (up to 3; fewer when there are under 6). 0 = no figure. */
        val compared: Int,
        val accuracyStart: Double?,
        val accuracyEnd: Double?,
        val checkStart: Double?,
        val checkEnd: Double?,
        val achieved: List<String>,
    ) {
        /** Change in % Correct, in percentage points, or null without enough scored sessions. */
        val change: Double? get() = if (accuracyStart != null && accuracyEnd != null) accuracyEnd - accuracyStart else null
    }

    data class Report(val group: String, val period: Period, val rows: List<Row>) {
        val children get() = rows.size
        val minutes get() = rows.sumOf { it.minutes }
        val words get() = rows.sumOf { it.words }
        val awayWords get() = rows.sumOf { it.awayWords }
        val sessions get() = rows.sumOf { it.sessions }
        val achieved get() = rows.sumOf { it.achieved.size }
        val withChange get() = rows.count { it.change != null }
        val averageChange: Double? get() = rows.mapNotNull { it.change }.takeIf { it.isNotEmpty() }?.average()
        /** Children with a first and a latest new words check to compare. */
        val withChecks get() = rows.count { it.checkStart != null && it.checkEnd != null }
        val averageCheckStart: Double? get() = rows.filter { it.checkEnd != null }.mapNotNull { it.checkStart }.takeIf { it.isNotEmpty() }?.average()
        val averageCheckEnd: Double? get() = rows.filter { it.checkStart != null }.mapNotNull { it.checkEnd }.takeIf { it.isNotEmpty() }?.average()
    }

    fun build(group: String, period: Period, children: List<Child>): Report =
        Report(group, period, children.map { row(it, period) })

    fun row(c: Child, period: Period): Row {
        fun inRange(day: String) = day >= period.fromDay && day <= period.toDay
        val trials = c.trials.filter { inRange(it.localDay) }
        val away = c.away.filter { inRange(it.localDay) }
        val acc = accuracy(trials)
        val chk = checks(c.checks.filter { inRange(it.localDay) })
        return Row(
            name = c.name, sessions = Stats.sessions(trials), minutes = minutes(trials), words = trials.size, awayWords = away.size,
            scoredSessions = acc.scoredSessions, compared = acc.compared, accuracyStart = acc.start, accuracyEnd = acc.end,
            checkStart = chk.first, checkEnd = chk.second, achieved = c.achieved.filter { inRange(it.day) }.map { it.label },
        )
    }

    /** Minutes spent on practice words: for each game, from the first word shown to the last word finished (at most an hour). */
    fun minutes(trials: List<Trial>): Int {
        val ms = trials.groupBy { it.sessionId }.values.sumOf { g ->
            (g.maxOf { it.completedAt } - g.minOf { it.presentedAt }).coerceIn(0L, SESSION_CAP_MS)
        }
        return (ms / 60_000.0).roundToLong().toInt()
    }

    data class Accuracy(val scoredSessions: Int, val compared: Int, val start: Double?, val end: Double?)

    /**
     * % Correct over the first 3 scored sessions and over the last 3 (With help and Not yet are not correct). With fewer
     * than 6 scored sessions each end uses half of them, so the two never overlap; with fewer than 2 there is no figure.
     */
    fun accuracy(trials: List<Trial>): Accuracy {
        val sessions = trials.groupBy { it.sessionId }.values
            .filter { g -> g.any { it.result.isScored } }
            .sortedBy { g -> g.minOf { it.completedAt } }
        val k = minOf(SESSIONS_COMPARED, sessions.size / 2)
        if (k == 0) return Accuracy(sessions.size, 0, null, null)
        val start = Stats.counts(sessions.take(k).flatten()).pctCorrect()
        val end = Stats.counts(sessions.takeLast(k).flatten()).pctCorrect()
        return Accuracy(sessions.size, k, start, end)
    }

    /**
     * New words check % Correct at the start and at the end of the period. For sounds checked more than once: their first
     * checks against their latest checks, pooled. When no sound was checked twice there is only a start figure.
     */
    fun checks(checks: List<NewWordsCheckResult>): Pair<Double?, Double?> {
        val byTarget = NewWordsCheck.runs(checks).groupBy { it.targetId }.values
        if (byTarget.isEmpty()) return null to null
        val twice = byTarget.filter { it.size >= 2 }
        fun pooled(runs: List<NewWordsCheck.Run>): Double? = Stats.pct(runs.sumOf { it.counts.correct }, runs.sumOf { it.counts.scored })
        return if (twice.isEmpty()) pooled(byTarget.map { it.first() }) to null
        else pooled(twice.map { it.first() }) to pooled(twice.map { it.last() })
    }

    /** "+12", "−5" or "0": a change in percentage points, whole numbers. */
    fun points(change: Double?): String {
        if (change == null) return "–"
        val n = change.roundToLong()
        return when {
            n > 0 -> "+$n"
            n < 0 -> "−${-n}"
            else -> "0"
        }
    }

    /** "45% → 62%", "45%" when there is no end figure, or "–". */
    fun fromTo(start: Double?, end: Double?): String = when {
        start == null -> "–"
        end == null -> Stats.whole(start)
        else -> "${Stats.whole(start)} → ${Stats.whole(end)}"
    }

    private fun thousands(n: Int): String = "%,d".format(java.util.Locale.UK, n)

    private fun perChild(total: Int, children: Int): String =
        if (children == 0) "0" else (total.toDouble() / children).let { if (it >= 10) it.roundToLong().toString() else "%.1f".format(java.util.Locale.UK, it) }

    /** The summary lines, in order, for the PDF and the screen. */
    fun summary(r: Report): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out += "Children" to "${r.children}"
        out += "Practice time in the app" to "${thousands(r.minutes)} minutes (${perChild(r.minutes, r.children)} per child on average)"
        out += "Words practised" to thousands(r.words) + " in the app" + if (r.awayWords > 0) ", plus ${thousands(r.awayWords)} away from the screen" else ""
        out += "Practice sessions" to "${thousands(r.sessions)} (${perChild(r.sessions, r.children)} per child on average)"
        out += "Change in practice accuracy" to (
            r.averageChange?.let { "${points(it)} percentage points on average, from the first to the last 3 scored sessions (${r.withChange} of ${r.children} children had enough scored sessions)" }
                ?: "Not enough scored sessions to compare yet"
            )
        out += "New words check" to (
            if (r.withChecks > 0) "${Stats.whole(r.averageCheckStart)} correct at the first check, ${Stats.whole(r.averageCheckEnd)} at the latest, on average (${r.withChecks} of ${r.children} children checked more than once)"
            else "No child had a new words check more than once in these dates"
            )
        out += "Sounds marked as achieved" to "${r.achieved}"
        return out
    }

    const val ABOUT = "Practice accuracy is the share of words marked Correct by an adult in scored sessions; With help and Not yet " +
        "are not counted as correct. The new words check uses words with the target sound that the child has not practised in the " +
        "app, and is kept separate from practice accuracy. Practice time counts the time spent on practice words in the app's games " +
        "(up to an hour for any one game); practice away from the screen is counted in words only. This report describes practice " +
        "with the app. It is not an assessment and does not identify or diagnose any difficulty."

    private fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** The PDF: a one-page summary, then one row per child. */
    fun html(r: Report, appName: String, createdDay: String): String {
        val sb = StringBuilder()
        sb.append(
            """<!doctype html><html><head><meta charset="utf-8"><style>
            @page { margin: 16mm 14mm 20mm 14mm; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 11pt; color: #000; }
            h1 { font-size: 18pt; margin: 0 0 4pt; } h2 { font-size: 13pt; margin: 16pt 0 6pt; border-bottom: 1px solid #000; }
            table { border-collapse: collapse; width: 100%; } th, td { border: 1px solid #444; padding: 4pt 5pt; text-align: left; font-size: 10.5pt; vertical-align: top; }
            th { background: #eee; } .meta { margin: 2pt 0; } .sum th { width: 34%; } .about { font-size: 10pt; margin-top: 10pt; }
            .rows { page-break-before: always; } .foot { position: fixed; bottom: 0; left: 0; right: 0; font-size: 9.5pt; border-top: 1px solid #000; padding-top: 3pt; }
            </style></head><body>""",
        )
        sb.append("<h1>${h(appName)}: group impact report</h1>")
        sb.append("<p class=meta><b>Group:</b> ${h(r.group)}</p>")
        sb.append("<p class=meta><b>Dates:</b> ${SetupText.date(r.period.fromDay)} to ${SetupText.date(r.period.toDay)} (${h(r.period.name.lowercase())}) &nbsp; <b>Created:</b> ${SetupText.date(createdDay)}</p>")
        sb.append("<h2>Summary</h2><table class=sum>")
        for ((k, v) in summary(r)) sb.append("<tr><th>${h(k)}</th><td>${h(v)}</td></tr>")
        sb.append("</table><p class=about>${h(ABOUT)}</p>")
        sb.append("<div class=rows><h2>Each child</h2><table><tr><th>Child</th><th>Sessions</th><th>Minutes</th><th>Words</th>")
        sb.append("<th>Practice accuracy (first → last scored sessions)</th><th>Change</th><th>New words check (first → latest)</th><th>Sounds achieved</th></tr>")
        for (row in r.rows) {
            val words = thousands(row.words) + if (row.awayWords > 0) " + ${thousands(row.awayWords)} away" else ""
            val acc = if (row.compared == 0) "Not enough scored sessions" else fromTo(row.accuracyStart, row.accuracyEnd) + " (${row.compared} each)"
            sb.append("<tr><td>${h(row.name)}</td><td>${row.sessions}</td><td>${row.minutes}</td><td>$words</td><td>${h(acc)}</td><td>${points(row.change)}</td>")
            sb.append("<td>${h(fromTo(row.checkStart, row.checkEnd))}</td><td>${h(row.achieved.joinToString("; ").ifEmpty { "–" })}</td></tr>")
        }
        sb.append("</table><p class=about>Change is in percentage points. \"3 each\" means the first 3 and the last 3 scored sessions were compared; with fewer than 6 scored sessions, half of them at each end.</p></div>")
        sb.append("<div class=foot>${h(ReportHtml.DISCLAIMER)}</div></body></html>")
        return sb.toString()
    }

    /** The spreadsheet: one row per child, then a row for the whole group. Percentages to one decimal place. */
    fun csv(r: Report): String {
        val sb = StringBuilder("\uFEFF") // helps Excel open UTF-8 correctly, as the other spreadsheets do
        sb.append("group,from_date,to_date,child,sessions,practice_minutes,words_in_app,words_away,scored_sessions,sessions_compared,")
        sb.append("accuracy_start_pct,accuracy_end_pct,accuracy_change_points,check_start_pct,check_end_pct,sounds_achieved\n")
        val lead = "${Csv.esc(r.group)},${r.period.fromDay},${r.period.toDay}"
        for (row in r.rows) {
            sb.append("$lead,${Csv.esc(row.name)},${row.sessions},${row.minutes},${row.words},${row.awayWords},${row.scoredSessions},${row.compared},")
            sb.append("${Stats.oneDp(row.accuracyStart)},${Stats.oneDp(row.accuracyEnd)},${Stats.oneDp(row.change)},${Stats.oneDp(row.checkStart)},${Stats.oneDp(row.checkEnd)},")
            sb.append("${Csv.esc(row.achieved.joinToString("; "))}\n")
        }
        sb.append("$lead,All ${r.children} children,${r.sessions},${r.minutes},${r.words},${r.awayWords},${r.rows.sumOf { it.scoredSessions }},,")
        sb.append(",,${Stats.oneDp(r.averageChange)},${Stats.oneDp(r.averageCheckStart)},${Stats.oneDp(r.averageCheckEnd)},${r.achieved}\n")
        return sb.toString()
    }
}
