package com.example.speechpractice.core

// CSV exports (EXP-03, Appendix B) and the HTML used for the PDF report (EXP-01, Appendix B.3).

object Games {
    val names = linkedMapOf(
        "ladder" to "Ladder Climb",
        "balloon" to "Balloon Pop",
        "monster" to "Feed the Monster",
        "dig" to "Treasure Dig",
        "rocket" to "Rocket Builder",
        "pairs" to "Pairs",
        "hide" to "Hide and Seek",
        "caterpillar" to "Caterpillar",
        "sentences" to "Silly Sentences",
        // Talking games (Update Brief 4, 2.7)
        "busy" to "Busy Picture",
        "box" to "What's in the Box?",
        "describe" to "Describe and Find",
        "tower" to "Sound Tower",
    )

    fun name(id: String) = names[id] ?: if (id == AwayFromScreen.GAME_ID) AwayFromScreen.NAME else id
}

/** EXP-07: replace a nickname with initials or a code for sharing outside the family or school. */
enum class NameMode { NICKNAME, INITIALS, CODE }

fun displayName(profile: Profile, mode: NameMode): String = when (mode) {
    NameMode.NICKNAME -> profile.nickname
    NameMode.INITIALS -> profile.nickname.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("") { it.first().uppercase() }
    NameMode.CODE -> "C-" + profile.id.filter { it.isLetterOrDigit() }.take(6).uppercase()
}

object Csv {
    private const val BOM = "﻿" // helps Excel open UTF-8 correctly

    fun esc(v: String): String = if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    private fun row(vararg v: Any?) = v.joinToString(",") { esc(it?.toString() ?: "") }

    private fun yn(b: Boolean) = if (b) "yes" else "no"

    /** B.1 trial-level file. Custom items' text is exported; their pictures and recordings never are. */
    fun trials(child: String, trials: List<Trial>, sessions: Map<String, Session>, appVersion: String): String {
        val sb = StringBuilder(BOM)
        sb.append("trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,prompt_mode,model_played,repetition,retry,result,scored,players,app_version\n")
        for (t in trials.sortedBy { it.completedAt }) {
            val s = sessions[t.sessionId]
            sb.append(
                row(
                    t.id, t.sessionId, child, t.localDay, Dates.localTime(t.completedAt, t.tzOffsetMin), Dates.isoUtc(t.completedAt),
                    Games.name(t.gameId), t.soundId, t.position.code, t.level.code, t.itemText, t.promptMode.code,
                    yn(t.modelPlayed), t.repetitionIndex, yn(t.isRetry), t.result.code, yn(s?.scored ?: t.result.isScored),
                    s?.players?.size ?: 1, s?.appVersion ?: appVersion,
                ),
            ).append('\n')
        }
        return sb.toString()
    }

    /** B.2 summary file: one row per child and target for the chosen dates. */
    fun summary(child: String, fromDay: String, toDay: String, targets: List<Target>, trials: List<Trial>): String {
        val sb = StringBuilder(BOM)
        sb.append("child,date_from,date_to,target_sound,position,level,trials_total,trials_scored,correct,with_help,not_yet,skipped,pct_correct,pct_with_help,pct_not_yet,sessions,practice_days\n")
        val byTarget = trials.groupBy { it.targetId }
        for (tg in targets) {
            val t = byTarget[tg.id] ?: continue
            val c = Stats.counts(t)
            sb.append(
                row(
                    child, fromDay, toDay, tg.soundId, tg.position.code, tg.level.code, c.total, c.scored, c.correct, c.withHelp,
                    c.notYet, c.skipped, Stats.oneDp(c.pctCorrect()), Stats.oneDp(c.pctWithHelp()), Stats.oneDp(c.pctNotYet()),
                    Stats.sessions(t), Stats.practiceDays(t),
                ),
            ).append('\n')
        }
        return sb.toString()
    }

    /**
     * The child's own checks (Update Brief 4, 2.3), one row per word they checked. A file of its own, so the practice files
     * above stay as they were. agreed is yes or no when the grown-up scored Correct or Not yet, and blank otherwise.
     */
    fun selfChecks(child: String, trials: List<Trial>): String {
        val sb = StringBuilder(BOM)
        sb.append("trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,child_check,adult_result,agreed\n")
        for (t in trials.filter { it.selfCheck != SelfCheck.NONE }.sortedBy { it.completedAt }) {
            sb.append(
                row(
                    t.id, t.sessionId, child, t.localDay, Dates.localTime(t.completedAt, t.tzOffsetMin), Dates.isoUtc(t.completedAt),
                    Games.name(t.gameId), t.soundId, t.position.code, t.level.code, t.itemText, t.selfCheck.code, t.result.code,
                    ChildSelfCheck.agrees(t)?.let { yn(it) },
                ),
            ).append('\n')
        }
        return sb.toString()
    }

    /** New words check results, one row per word. A file of its own, so the practice files above stay as they were. */
    fun newWordsChecks(child: String, checks: List<NewWordsCheckResult>): String {
        val sb = StringBuilder(BOM)
        sb.append("check_id,child,date_local,time_local,timestamp_utc,target_sound,position,word,result\n")
        for (c in checks.sortedBy { it.completedAt }) {
            sb.append(
                row(
                    c.id, child, c.localDay, Dates.localTime(c.completedAt, c.tzOffsetMin), Dates.isoUtc(c.completedAt),
                    c.soundId, c.position.code, c.word, c.result.code,
                ),
            ).append('\n')
        }
        return sb.toString()
    }
}

/** Builds the printable report as HTML; each platform turns it into a PDF or sends it to print. */
object ReportHtml {
    const val DISCLAIMER = "Results are adult judgements recorded during practice. This is not an assessment."

    /**
     * [therapistQrSvg] and [therapistCode]: an optional QR code (and the same code as text) carrying a summary of the
     * period for the therapist to scan with the app (Update Brief 4, 1.1). Left out unless the adult switches it on.
     */
    data class Options(
        val wordHighlights: Boolean = true, val sessionNotes: Boolean = true,
        val therapistQrSvg: String? = null, val therapistCode: String? = null,
    )

    private fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun targetLabel(pack: ContentPack, t: Target): String {
        val s = pack.soundById[t.soundId]
        val pos = if (s?.cluster == true) "" else ", ${t.position.code}"
        return "${s?.label ?: t.soundId} /${s?.ipa ?: t.soundId}/$pos, ${levelName(t.level)}"
    }

    /** A sound and where it is, without the level ("“k” as in car /k/, initial"). */
    fun soundPlace(pack: ContentPack, soundId: String, position: Position): String {
        val s = pack.soundById[soundId]
        val pos = if (s?.cluster == true) "" else ", ${position.code}"
        return "${s?.label ?: soundId} /${s?.ipa ?: soundId}/$pos"
    }

    fun levelName(l: Level) = when (l) {
        Level.ISOLATION -> "sound on its own"
        Level.WORDS -> "single words"
        Level.TWO_WORD -> "two-word phrases"
        Level.CARRIER -> "carrier phrases"
        Level.SENTENCE -> "sentences"
    }

    fun build(
        appName: String, child: String, fromDay: String, toDay: String, createdDay: String,
        pack: ContentPack, targets: List<Target>, trials: List<Trial>, sessions: List<Session>, options: Options = Options(),
        checks: List<NewWordsCheckResult> = emptyList(), away: List<Trial> = emptyList(),
    ): String {
        val byTarget = trials.groupBy { it.targetId }
        val checkRuns = NewWordsCheck.runs(checks)
        val shown = targets.filter { byTarget.containsKey(it.id) || it.active }
        val sb = StringBuilder()
        sb.append(
            """<!doctype html><html><head><meta charset="utf-8"><style>
            @page { margin: 16mm 14mm 20mm 14mm; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 11pt; color: #000; }
            h1 { font-size: 18pt; margin: 0 0 4pt; } h2 { font-size: 13pt; margin: 16pt 0 6pt; border-bottom: 1px solid #000; }
            table { border-collapse: collapse; width: 100%; } th, td { border: 1px solid #444; padding: 3pt 5pt; text-align: left; font-size: 11pt; }
            th { background: #eee; } .meta { margin: 2pt 0; } .chart { page-break-inside: avoid; margin-bottom: 10pt; }
            .note { margin: 4pt 0; } .foot { position: fixed; bottom: 0; left: 0; right: 0; font-size: 9.5pt; border-top: 1px solid #000; padding-top: 3pt; }
            </style></head><body>""",
        )
        sb.append("<h1>${h(appName)}: practice report</h1>")
        sb.append("<p class=meta><b>Child:</b> ${h(child)}</p>")
        sb.append("<p class=meta><b>Dates:</b> $fromDay to $toDay &nbsp; <b>Created:</b> $createdDay</p>")
        sb.append("<p class=meta><b>Active targets:</b> ${h(targets.filter { it.active }.joinToString("; ") { targetLabel(pack, it) }.ifEmpty { "none" })}</p>")

        sb.append("<h2>Summary</h2><table><tr><th>Target</th><th>Trials</th><th>Scored</th><th>% Correct</th><th>% With help</th><th>% Not yet</th><th>Sessions</th><th>Practice days</th></tr>")
        for (tg in shown) {
            val t = byTarget[tg.id].orEmpty()
            val c = Stats.counts(t)
            sb.append("<tr><td>${h(targetLabel(pack, tg))}</td><td>${c.total}</td><td>${c.scored}</td><td>${Stats.whole(c.pctCorrect())}</td><td>${Stats.whole(c.pctWithHelp())}</td><td>${Stats.whole(c.pctNotYet())}</td><td>${Stats.sessions(t)}</td><td>${Stats.practiceDays(t)}</td></tr>")
        }
        sb.append("</table><p style='font-size:10pt'>Percentages use scored trials only (Correct + With help + Not yet). Skipped and unscored trials count towards practice but not accuracy.</p>")

        sb.append("<h2>Accuracy over time</h2>")
        for (tg in shown) {
            val series = Stats.series(byTarget[tg.id].orEmpty(), bySession = true)
            sb.append("<div class=chart><p><b>${h(targetLabel(pack, tg))}</b></p>")
            val checkPoints = NewWordsCheck.chartPoints(series.map { it.label }, checkRuns.filter { it.targetId == tg.id })
            if (series.isEmpty()) sb.append("<p>No scored sessions in this period.</p>") else sb.append(lineChart(series, checkPoints))
            sb.append("</div>")
        }

        if (checkRuns.isNotEmpty()) {
            sb.append("<h2>New words check</h2><table><tr><th>Date</th><th>Target</th><th>Words</th><th>Correct</th><th>With help</th><th>Not yet</th><th>% Correct</th></tr>")
            val targetById = targets.associateBy { it.id }
            for (r in checkRuns) {
                val tg = targetById[r.targetId]
                val first = r.words.first()
                val label = tg?.let { targetLabel(pack, it) } ?: "${pack.soundById[first.soundId]?.label ?: first.soundId}, ${first.position.code}"
                sb.append("<tr><td>${r.day}</td><td>${h(label)}</td><td>${r.counts.scored}</td><td>${r.counts.correct}</td><td>${r.counts.withHelp}</td><td>${r.counts.notYet}</td><td>${Stats.whole(r.counts.pctCorrect())}</td></tr>")
            }
            sb.append("</table><p style='font-size:10pt'>The new words check uses words with the target sound that the child has not practised in the app, scored by an adult. These results are kept separate from practice accuracy and are not included in any figure above.</p>")
        }

        val awayLogs = AwayFromScreen.logs(away)
        if (awayLogs.isNotEmpty()) {
            sb.append("<h2>Practice away from the screen</h2><table><tr><th>Date</th><th>Target</th><th>Activity</th><th>Words</th><th>Correct</th><th>With help</th><th>Not yet</th></tr>")
            val targetById = targets.associateBy { it.id }
            for (l in awayLogs) {
                val label = targetById[l.targetId]?.let { targetLabel(pack, it) } ?: "${pack.soundById[l.soundId]?.label ?: l.soundId}, ${l.position.code}"
                sb.append("<tr><td>${l.day}</td><td>${h(label)}</td><td>${h(l.activity)}</td><td>${l.counts.total}</td><td>${l.counts.correct}</td><td>${l.counts.withHelp}</td><td>${l.counts.notYet}</td></tr>")
            }
            sb.append("</table><p style='font-size:10pt'>Activities done away from the screen and logged by the adult afterwards. They count towards practice and rewards, and are kept separate from the in-app practice figures above.</p>")
        }

        if (ChildSelfCheck.any(trials)) {
            sb.append("<h2>Child's own check</h2>")
            val rows = shown.mapNotNull { tg -> ChildSelfCheck.agreement(byTarget[tg.id].orEmpty())?.let { tg to it } }
            if (rows.isEmpty()) sb.append("<p>No words were checked by both the child and the adult in this period.</p>") else {
                sb.append("<table><tr><th>Target</th><th>Words checked by both</th><th>Child agreed with adult</th></tr>")
                for ((tg, a) in rows) sb.append("<tr><td>${h(targetLabel(pack, tg))}</td><td>${a.compared}</td><td>${Stats.whole(a.pct)}</td></tr>")
                sb.append("</table>")
            }
            sb.append("<p style='font-size:10pt'>${h(ChildSelfCheck.NOTE)}</p>")
        }

        sb.append("<h2>Practice volume (trials per week)</h2>")
        val weeks = Stats.volumeByWeek(trials)
        if (weeks.isEmpty()) sb.append("<p>No practice in this period.</p>") else {
            sb.append("<table><tr><th>Week starting</th><th>Unscored</th><th>Scored</th><th>Total</th></tr>")
            for (w in weeks) sb.append("<tr><td>${w.day}</td><td>${w.independent}</td><td>${w.scored}</td><td>${w.total}</td></tr>")
            sb.append("</table>")
        }

        val heard = Stats.listening(trials)
        if (heard.isNotEmpty()) {
            // "With help" only appears when a grown-up scored listening games.
            val helped = heard.any { it.counts.withHelp > 0 }
            sb.append("<h2>Listening games</h2><table><tr><th>Sound</th><th>Where</th><th>Heard</th><th>% Right first time</th>${if (helped) "<th>% With help</th>" else ""}<th>% Needed another listen</th></tr>")
            for (r in heard) sb.append("<tr><td>${h(pack.soundById[r.soundId]?.label ?: r.soundId)}</td><td>${ListeningRules.placeName(r.place)}</td><td>${r.counts.scored}</td><td>${Stats.whole(r.counts.pctCorrect())}</td>${if (helped) "<td>${Stats.whole(r.counts.pctWithHelp())}</td>" else ""}<td>${Stats.whole(r.counts.pctNotYet())}</td></tr>")
            sb.append("</table><p style='font-size:10pt'>In a listening game the app says a word or a sound and the child taps the sound they heard. These results are separate from the talking targets above.</p>")
        }

        val climbed = Stats.otherLevels(trials)
        if (climbed.isNotEmpty()) {
            sb.append("<h2>Sound Tower: other levels</h2><table><tr><th>Sound</th><th>Level</th><th>Scored</th><th>% Correct</th><th>% With help</th><th>% Not yet</th></tr>")
            for (r in climbed) sb.append("<tr><td>${h(soundPlace(pack, r.soundId, r.position))}</td><td>${levelName(r.level)}</td><td>${r.counts.scored}</td><td>${Stats.whole(r.counts.pctCorrect())}</td><td>${Stats.whole(r.counts.pctWithHelp())}</td><td>${Stats.whole(r.counts.pctNotYet())}</td></tr>")
            sb.append("</table><p style='font-size:10pt'>Sound Tower climbs each word from the sound on its own up to a sentence. Practice at the target's own level is in the table above; the other levels are shown here and never change the target's own scores.</p>")
        }

        if (options.wordHighlights) {
            val words = Stats.wordLevel(trials).take(5)
            if (words.isNotEmpty()) {
                sb.append("<h2>Word highlights (lowest % Correct, 3+ scored trials)</h2><table><tr><th>Item</th><th>Scored</th><th>% Correct</th><th>% With help</th><th>% Not yet</th></tr>")
                for (w in words) sb.append("<tr><td>${h(w.item)}</td><td>${w.counts.scored}</td><td>${Stats.whole(w.counts.pctCorrect())}</td><td>${Stats.whole(w.counts.pctWithHelp())}</td><td>${Stats.whole(w.counts.pctNotYet())}</td></tr>")
                sb.append("</table>")
            }
        }
        if (options.sessionNotes) {
            val notes = sessions.filter { it.note.isNotBlank() }.sortedByDescending { it.startedAt }
            if (notes.isNotEmpty()) {
                sb.append("<h2>Session notes</h2>")
                for (s in notes) sb.append("<p class=note><b>${Dates.localDay(s.startedAt, 0)} · ${h(Games.name(s.gameId))}:</b> ${h(s.note)}</p>")
            }
        }
        if (options.therapistQrSvg != null) {
            sb.append("<div style='page-break-inside: avoid'><h2>For the therapist</h2><table style='width:auto'><tr><td style='border:none;padding:0 10pt 0 0'>${options.therapistQrSvg}</td>")
            sb.append("<td style='border:none;vertical-align:top'>Scan this QR code with the app (Settings, For therapists and teachers, Scan or type a summary) to see this period's figures on screen: words practised, accuracy and new words check results. It holds no name.")
            options.therapistCode?.let { sb.append("<p style='font-family:monospace;font-size:9pt;word-break:break-all'>${h(it)}</p>") }
            sb.append("</td></tr></table></div>")
        }
        sb.append("<div class=foot>$DISCLAIMER</div></body></html>")
        return sb.toString()
    }

    /** Black-and-white friendly: % Correct solid line with circles, % With help dashed with squares (EXP-02). */
    fun lineChart(points: List<Stats.Point>, checks: List<Pair<Double, Double>> = emptyList()): String {
        val w = 640; val hgt = 200; val left = 40; val bottom = 30; val top = 10; val right = 10
        val pw = w - left - right; val ph = hgt - top - bottom
        fun xAt(i: Double) = left + if (points.size == 1) pw / 2.0 else i * pw / (points.size - 1.0)
        fun x(i: Int) = xAt(i.toDouble())
        fun y(p: Double) = top + ph - p / 100.0 * ph
        val sb = StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='100%' viewBox='0 0 $w $hgt'>")
        for (g in listOf(0, 25, 50, 75, 100)) {
            sb.append("<line x1='$left' x2='${w - right}' y1='${y(g.toDouble())}' y2='${y(g.toDouble())}' stroke='#bbb' stroke-width='0.5'/>")
            sb.append("<text x='${left - 4}' y='${y(g.toDouble()) + 4}' font-size='10' text-anchor='end'>$g%</text>")
        }
        val c = points.mapIndexed { i, p -> x(i) to y(p.counts.pctCorrect() ?: 0.0) }
        val hp = points.mapIndexed { i, p -> x(i) to y(p.counts.pctWithHelp() ?: 0.0) }
        sb.append("<polyline fill='none' stroke='#000' stroke-width='2' points='${c.joinToString(" ") { "${it.first},${it.second}" }}'/>")
        sb.append("<polyline fill='none' stroke='#000' stroke-width='1.5' stroke-dasharray='6,4' points='${hp.joinToString(" ") { "${it.first},${it.second}" }}'/>")
        c.forEach { sb.append("<circle cx='${it.first}' cy='${it.second}' r='3.5' fill='#000'/>") }
        hp.forEach { sb.append("<rect x='${it.first - 3}' y='${it.second - 3}' width='6' height='6' fill='#fff' stroke='#000'/>") }
        val every = maxOf(1, points.size / 8)
        points.forEachIndexed { i, p -> if (i % every == 0) sb.append("<text x='${x(i)}' y='${hgt - 10}' font-size='9' text-anchor='middle'>${p.label.substring(5)}</text>") }
        sb.append("<circle cx='${left + 10}' cy='${top + 6}' r='3.5'/><text x='${left + 18}' y='${top + 10}' font-size='10'>% Correct (solid)</text>")
        sb.append("<rect x='${left + 127}' y='${top + 3}' width='6' height='6' fill='#fff' stroke='#000'/><text x='${left + 138}' y='${top + 10}' font-size='10'>% With help (dashed)</text>")
        if (checks.isNotEmpty()) {
            // New words check: dotted line with triangles, drawn only when there are checks, so other charts stay as they were.
            val k = checks.map { xAt(it.first) to y(it.second) }
            if (k.size > 1) sb.append("<polyline fill='none' stroke='#000' stroke-width='1.5' stroke-dasharray='2,3' points='${k.joinToString(" ") { "${it.first},${it.second}" }}'/>")
            k.forEach { sb.append("<polygon points='${it.first},${it.second - 4.5} ${it.first - 4.5},${it.second + 3.5} ${it.first + 4.5},${it.second + 3.5}' fill='#fff' stroke='#000'/>") }
            sb.append("<polygon points='${left + 262},${top + 1.5} ${left + 257.5},${top + 9.5} ${left + 266.5},${top + 9.5}' fill='#fff' stroke='#000'/><text x='${left + 272}' y='${top + 10}' font-size='10'>New words check, % Correct (dotted)</text>")
        }
        sb.append("</svg>")
        return sb.toString()
    }
}
