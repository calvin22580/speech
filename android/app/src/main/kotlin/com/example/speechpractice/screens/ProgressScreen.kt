package com.example.speechpractice.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.R
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*

private enum class Range(val label: String, val days: Int?) {
    WEEK("7 days", 7), MONTH("30 days", 30), TERM("13 weeks", 91), ALL("All", null), CUSTOM("Choose dates", null)
}

private val dayPattern = Regex("""\d{4}-\d{2}-\d{2}""")

/** RPT-01..08 and EXP-01..05: progress for one child, with filters, charts and exports. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(app: AppState, profileId: String) {
    val v = app.version
    val context = LocalContext.current
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val allTrials = remember(v) { app.repo.trials(profileId) }
    val allAway = remember(v) { app.repo.awayTrials(profileId) }
    val allSessions = remember(v) { app.repo.sessionsFor(profileId) }
    val targets = remember(v) { app.repo.targets(profileId) }
    val allChecks = remember(v) { app.repo.checkResults(profileId) }
    val history = remember(v) { app.repo.history(profileId) }
    // Handover notes (Update Brief 4, 3.2) stay in the history, pinned or taken down.
    val handover = remember(v) { app.repo.handoverNotes(profileId, includeArchived = true) }
    val today = app.today()

    var range by remember { mutableStateOf(Range.MONTH) }
    var customFrom by remember { mutableStateOf(Dates.addDays(today, -29)) }
    var customTo by remember { mutableStateOf(today) }
    var targetFilter by remember { mutableStateOf<String?>(null) }
    var gameFilter by remember { mutableStateOf<String?>(null) }
    var scoredOnly by remember { mutableStateOf(false) }
    var nameMode by remember { mutableStateOf(NameMode.NICKNAME) }
    var wordHighlights by remember { mutableStateOf(true) }
    var sessionNotes by remember { mutableStateOf(true) }
    var therapistQr by remember { mutableStateOf(false) }
    var noteFor by remember { mutableStateOf<Session?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val earliest = (allTrials + allAway).minOfOrNull { it.localDay } ?: today
    val (from, to) = when (range) {
        Range.ALL -> earliest to today
        Range.CUSTOM -> (if (dayPattern.matches(customFrom)) customFrom else earliest) to (if (dayPattern.matches(customTo)) customTo else today)
        else -> Dates.addDays(today, -(range.days!! - 1)) to today
    }
    val filter = Stats.Filter(from, to, targetFilter?.let { setOf(it) }, gameFilter, scoredOnly)
    val trials = remember(allTrials, filter) { Stats.filter(allTrials, filter) }
    // New words checks in the same dates and for the same sounds. Kept apart from the practice figures throughout.
    val checks = allChecks.filter { it.localDay >= from && it.localDay <= to && (targetFilter == null || it.targetId == targetFilter) }
    val checkRuns = NewWordsCheck.runs(checks)
    // Practice logged away from the screen in the same dates and for the same sounds (not a game, so hidden when one game is picked).
    val away = if (gameFilter != null) emptyList() else allAway.filter { it.localDay >= from && it.localDay <= to && (targetFilter == null || it.targetId == targetFilter) }
    val shownTargets = targets.filter { t -> (targetFilter == null || t.id == targetFilter) && (t.active || trials.any { it.targetId == t.id }) }
    val sessionIds = trials.map { it.sessionId }.toSet()
    val sessions = allSessions.filter { it.id in sessionIds }
    val weekStart = Dates.weekStart(today)
    val child = displayName(profile, nameMode)
    val fileBase = Exporter.safeName(child) + "-" + from + "-to-" + to

    // Update Brief 4, 1.1: a summary of the period for the therapist (figures only, no name), as a QR code or a code to type.
    fun summaryCode() = Codes.encodeSummary(ProgressSummary.build(shownTargets, allTrials, allChecks, from, to))

    fun reportHtml(): String {
        val code = if (therapistQr) summaryCode() else null
        return ReportHtml.build(
            context.getString(R.string.app_name), child, from, to, today, app.pack, shownTargets, trials, sessions,
            ReportHtml.Options(
                wordHighlights = wordHighlights, sessionNotes = sessionNotes,
                therapistQrSvg = code?.let { Qr.svg(QrCodes.modules(it), 45) }, therapistCode = code,
            ),
            checks, away,
        )
    }

    AdultScaffold("Progress: ${profile.nickname}", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 48.dp)) {
            SectionTitle("Show")
            FlowRow { for (r in Range.entries) Chip(r.label, r == range) { range = r } }
            if (range == Range.CUSTOM) Row {
                OutlinedTextField(customFrom, { customFrom = it.take(10) }, label = { Text(tr("From (yyyy-mm-dd)")) }, singleLine = true, modifier = Modifier.weight(1f).padding(end = 6.dp), isError = !dayPattern.matches(customFrom))
                OutlinedTextField(customTo, { customTo = it.take(10) }, label = { Text(tr("To")) }, singleLine = true, modifier = Modifier.weight(1f), isError = !dayPattern.matches(customTo))
            }
            if (targets.size > 1) FlowRow(Modifier.padding(top = 4.dp)) {
                Chip("All sounds", targetFilter == null) { targetFilter = null }
                for (t in targets) Chip(ReportHtml.targetLabel(app.pack, t) + if (t.active) "" else " (ended)", targetFilter == t.id) { targetFilter = t.id }
            }
            FlowRow(Modifier.padding(top = 4.dp)) {
                Chip("All games", gameFilter == null) { gameFilter = null }
                for ((id, name) in Games.names) Chip(name, gameFilter == id) { gameFilter = id }
            }
            SwitchRow("Scored sessions only", scoredOnly, { scoredOnly = it })
            MetaText(trf("{from} to {to} · {size} words practised · {sessions} sessions · {practiceDays} practice days", "from" to from, "to" to to, "size" to trials.size, "sessions" to Stats.sessions(trials), "practiceDays" to Stats.practiceDays(trials)))
            OutlinedButton(onClick = { app.go(Screen.WeeklySummary(profileId, null)) }, modifier = Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) {
                Text(tr("Weekly summary for parents"))
            }

            // RPT-02: practice volume against the daily goal (last 7 days)
            SectionTitle("Practice this week")
            val volume = Stats.volumeByDay(allTrials + allAway, Dates.addDays(today, -6), today)
            VolumeChart(volume, profile.settings.dailyGoal)
            Help(trf("Bars show words practised each day (darker = scored). The dashed line is the daily goal of {dailyGoal}.", "dailyGoal" to profile.settings.dailyGoal))

            // RPT-01, RPT-03..06 per target
            for (t in shownTargets) {
                val tt = trials.filter { it.targetId == t.id }
                val c = Stats.counts(tt)
                CardBox {
                    Text(ReportHtml.targetLabel(app.pack, t), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    MetaText(ReportHtml.levelName(t.level) + " · " + modeName(t.promptMode) + if (t.status == TargetStatus.ACHIEVED) " · achieved" else if (!t.active) " · ended" else "")
                    if (c.total == 0) Help("No practice in this period.")
                    else {
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Stat("% Correct", Stats.whole(c.pctCorrect()), Palette.correct, Modifier.weight(1f))
                            Stat("% With help", Stats.whole(c.pctWithHelp()), Palette.help, Modifier.weight(1f))
                            Stat("% Not yet", Stats.whole(c.pctNotYet()), Palette.notYet, Modifier.weight(1f))
                        }
                        MetaText("${c.scored} scored · ${c.unscored + c.skipped} unscored or skipped · ${Stats.practiceDays(allTrials.filter { it.targetId == t.id && it.localDay >= weekStart })} practice days this week")
                        // Child self-check (Update Brief 4, 2.3): only for a child who has checked their own words.
                        ChildSelfCheck.agreement(tt)?.let { a ->
                            Text(a.line, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                            MetaText(a.detail)
                        }
                        tt.maxByOrNull { it.completedAt }?.let { MetaText(trf("Last practised {localDay}", "localDay" to it.localDay)) }
                        val series = Stats.series(tt, bySession = true)
                        val checkPoints = NewWordsCheck.chartPoints(series.map { it.label }, checkRuns.filter { it.targetId == t.id })
                        if (series.isNotEmpty()) AccuracyChart(series, checkPoints) else Help("The chart appears after a scored session.")
                        if (Stats.readyForReview(allTrials.filter { it.targetId == t.id }, profile.settings.reviewThreshold)) {
                            Text(trf("Ready for review: 3 scored sessions in a row at {reviewThreshold}% or more. You might check with the therapist about moving on.", "reviewThreshold" to profile.settings.reviewThreshold), color = Palette.correct, fontSize = 15.sp)
                        }
                    }
                    NewWordsCheckPanel(app, profileId, t, checkRuns.filter { it.targetId == t.id })
                }
            }
            if (shownTargets.isEmpty()) Help("No sounds to show.")

            // Listening games: how well each sound was picked out, kept apart from the talking scores.
            val heard = Stats.listening(trials)
            if (heard.isNotEmpty()) {
                SectionTitle("Listening games")
                Help("The app says a word or a sound and the child taps the sound they heard. These results are separate from the talking scores above.")
                for (r in heard) CardBox {
                    Text((app.pack.soundById[r.soundId]?.label ?: r.soundId) + " · " + ListeningRules.placeName(r.place), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Stat("% Right first time", Stats.whole(r.counts.pctCorrect()), Palette.correct, Modifier.weight(1f))
                        // "With help" comes only from a grown-up scoring a listening game.
                        if (r.counts.withHelp > 0) Stat("% With help", Stats.whole(r.counts.pctWithHelp()), Palette.help, Modifier.weight(1f))
                        Stat("% Another listen", Stats.whole(r.counts.pctNotYet()), Palette.notYet, Modifier.weight(1f))
                    }
                    MetaText(trf("{scored} heard", "scored" to r.counts.scored))
                }
            }

            // Sound Tower: the same sounds said at other levels, kept apart from each sound's own scores.
            val climbed = Stats.otherLevels(trials)
            if (climbed.isNotEmpty()) {
                SectionTitle("Sound Tower: other levels")
                Help("In Sound Tower each word is said at every level. Levels other than the one set for the sound are shown here and do not change the scores above.")
                for (r in climbed) CardBox {
                    Text(ReportHtml.soundPlace(app.pack, r.soundId, r.position) + " · " + ReportHtml.levelName(r.level), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    if (r.counts.scored == 0) MetaText(trf("{total} said, not scored", "total" to r.counts.total))
                    else {
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Stat("% Correct", Stats.whole(r.counts.pctCorrect()), Palette.correct, Modifier.weight(1f))
                            Stat("% With help", Stats.whole(r.counts.pctWithHelp()), Palette.help, Modifier.weight(1f))
                            Stat("% Not yet", Stats.whole(r.counts.pctNotYet()), Palette.notYet, Modifier.weight(1f))
                        }
                        MetaText(trf("{scored} scored · {other} unscored or skipped", "scored" to r.counts.scored, "other" to r.counts.total - r.counts.scored))
                    }
                }
            }

            // Update Brief 4, 2.2: practice logged away from the screen, kept apart from the in-app scores.
            val awayLogs = AwayFromScreen.logs(away)
            SectionTitle("Away from the screen")
            if (awayLogs.isEmpty()) Help("Nothing logged in this period. Word hunts, routine cards and the fridge sheet are on the grown-ups' home screen.")
            else {
                Help("Logged by a grown-up after activities away from the screen. They count towards practice and rewards, and are kept separate from the in-app scores above.")
                for (l in awayLogs.take(15)) CardBox {
                    Text(l.activity, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    MetaText(SetupText.date(l.day) + " · " + (targets.firstOrNull { it.id == l.targetId }?.let { ReportHtml.targetLabel(app.pack, it) } ?: l.soundId))
                    Text(trf("{total} words practised", "total" to l.counts.total), fontSize = 15.sp)
                    if (l.counts.scored > 0) {
                        Text(trf("{correct} Correct", "correct" to l.counts.correct), fontSize = 15.sp, color = Palette.correct)
                        if (l.counts.withHelp > 0 || profile.settings.scoringButtons == ScoringMode.THREE) Text(trf("{withHelp} With help", "withHelp" to l.counts.withHelp), fontSize = 15.sp, color = Palette.help)
                        Text(trf("{notYet} Not yet", "notYet" to l.counts.notYet), fontSize = 15.sp, color = Palette.notYet)
                    }
                }
            }
            OutlinedButton(onClick = { app.go(Screen.Away(profileId)) }, modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp)) { Text(tr("Ideas and Log it")) }

            // RPT-04: word-level breakdown
            val words = Stats.wordLevel(trials)
            if (words.isNotEmpty()) {
                SectionTitle("Words to watch")
                Help("Words with 3 or more scored tries, lowest % Correct first.")
                for (w in words.take(10)) Row(Modifier.padding(vertical = 3.dp)) {
                    Text(w.item, Modifier.weight(2f), fontSize = 16.sp)
                    Text(trf("{scored} tries", "scored" to w.counts.scored), Modifier.weight(1f), color = Palette.muted)
                    Text(Stats.whole(w.counts.pctCorrect()), Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
                }
            }

            // Session notes (RPT-05)
            if (sessions.isNotEmpty()) {
                SectionTitle("Sessions")
                for (s in sessions.sortedByDescending { it.startedAt }.take(15)) {
                    val n = trials.count { it.sessionId == s.id }
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${Dates.localDay(s.startedAt, app.tzOffsetMin(s.startedAt))} · ${Games.name(s.gameId)} · $n words${if (s.scored) " · scored" else ""}", fontSize = 15.sp)
                            if (s.note.isNotBlank()) MetaText("Note: " + s.note)
                        }
                        TextButton(onClick = { noteFor = s }) { Text(if (s.note.isBlank()) "Add note" else "Edit note") }
                    }
                }
            }

            // Update Brief 4, 1.1: changes to the child's sounds, such as a setup code.
            if (history.isNotEmpty() || handover.isNotEmpty()) {
                SectionTitle("History")
                val lines = history.map { e -> e.at to "${e.description}, ${SetupText.date(Dates.localDay(e.at, e.tzOffsetMin))}" } +
                    handover.map { n ->
                        n.at to "${Handover.historyLine(n)}, ${SetupText.date(Dates.localDay(n.at, n.tzOffsetMin))}" +
                            (Handover.takenDown(n, app.tzOffsetMin(n.archivedAt ?: n.at))?.let { ". $it" } ?: "")
                    }
                for ((_, line) in lines.sortedByDescending { it.first }) {
                    Text(line, fontSize = 15.sp, modifier = Modifier.padding(vertical = 3.dp))
                }
            }

            // EXP-01..05
            SectionTitle("Share or print")
            Text(S.exportReminder, color = Palette.help, fontSize = 15.sp)
            Text(tr("Name on the report"), fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            Row {
                Chip(profile.nickname, nameMode == NameMode.NICKNAME) { nameMode = NameMode.NICKNAME }
                Chip("Initials (${displayName(profile, NameMode.INITIALS)})", nameMode == NameMode.INITIALS) { nameMode = NameMode.INITIALS }
                Chip("Code (${displayName(profile, NameMode.CODE)})", nameMode == NameMode.CODE) { nameMode = NameMode.CODE }
            }
            SwitchRow("Include words to watch", wordHighlights, { wordHighlights = it })
            SwitchRow("Include session notes", sessionNotes, { sessionNotes = it })
            SwitchRow("Add a summary QR code for the therapist", therapistQr, { therapistQr = it },
                help = "The PDF gets a QR code with this period's figures (no name). The therapist can scan it with this app to see them on screen.")
            FlowRow(Modifier.padding(top = 6.dp)) {
                Button(onClick = {
                    busy = true
                    Exporter.sharePdf(context, reportHtml(), "$fileBase.pdf") { ok -> busy = false; if (!ok) error = "The PDF couldn't be made. Try Print and choose \"Save as PDF\"." }
                }, enabled = !busy, modifier = Modifier.padding(end = 8.dp)) { Text(tr("PDF report")) }
                Button(onClick = {
                    val map = allSessions.associateBy { it.id }
                    Exporter.shareCsv(context, listOf(
                        "$fileBase-trials.csv" to Csv.trials(child, trials + away, map, app.appVersion),
                        "$fileBase-summary.csv" to Csv.summary(child, from, to, shownTargets, trials),
                    ) + (if (checks.isEmpty()) emptyList() else listOf("$fileBase-new-words-check.csv" to Csv.newWordsChecks(child, checks))) +
                        if (!ChildSelfCheck.any(trials)) emptyList() else listOf("$fileBase-self-check.csv" to Csv.selfChecks(child, trials)))
                }, enabled = !busy, modifier = Modifier.padding(end = 8.dp)) { Text(tr("Spreadsheet (CSV)")) }
                OutlinedButton(onClick = { Exporter.print(context, reportHtml(), "Speech practice report") }, enabled = !busy) { Text(tr("Print")) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedButton(onClick = {
                val summary = ProgressSummary.build(shownTargets, allTrials, allChecks, from, to)
                val text = "Speech practice summary for $child\n\n" + summary.lines(app.pack).joinToString("\n") +
                    "\n\nIf you use ${context.getString(R.string.app_name)}, you can see these figures in the app: Settings, For therapists and teachers, Scan or type a summary, then type this code:\n" +
                    Codes.encodeSummary(summary) + "\n\n" + ReportHtml.DISCLAIMER
                Exporter.shareText(context, "Speech practice summary for $child", text, "Send a summary")
            }, enabled = !busy, modifier = Modifier.padding(top = 8.dp)) { Text(tr("Send a summary to the therapist")) }
            Help("Sends this period's figures as a message (email or any app you choose), with a code the therapist can type into the app. It uses the name chosen above.")
            Help("Own words are never included. Results are adult judgements recorded during practice, not an assessment.")
        }
    }

    noteFor?.let { s ->
        var text by remember(s.id) { mutableStateOf(s.note) }
        AlertDialog(
            onDismissRequest = { noteFor = null },
            title = { Text(tr("Session note")) },
            text = { OutlinedTextField(text, { text = it.take(500) }, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)) },
            confirmButton = { Button(onClick = { app.repo.setSessionNote(s.id, text.trim()); noteFor = null; app.changed() }) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { noteFor = null }) { Text(tr("Cancel")) } },
        )
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 13.sp, color = Palette.muted)
    }
}

/** RPT-01: % Correct as a solid line with circles, % With help dashed with squares (not colour alone, UX-20). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccuracyChart(points: List<Stats.Point>, checks: List<Pair<Double, Double>> = emptyList()) {
    val last = points.last().counts
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(150.dp)) {
            Column(Modifier.fillMaxHeight().width(36.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (l in listOf("100%", "50%", "0%")) Text(l, fontSize = 11.sp, color = Palette.muted)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight().semantics {
                contentDescription = "Chart of ${points.size} sessions. Latest: ${Stats.whole(last.pctCorrect())} correct, ${Stats.whole(last.pctWithHelp())} with help."
            }) {
                val w = size.width; val h = size.height
                for (f in listOf(0f, 0.5f, 1f)) drawLine(Color(0xFFDDDDDD), Offset(0f, h * f), Offset(w, h * f), 1.5f)
                fun x(i: Int) = if (points.size == 1) w / 2 else i * w / (points.size - 1)
                fun y(p: Double?) = (h - (p ?: 0.0) / 100.0 * h).toFloat()
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                for (i in 1 until points.size) {
                    drawLine(Palette.correct, Offset(x(i - 1), y(points[i - 1].counts.pctCorrect())), Offset(x(i), y(points[i].counts.pctCorrect())), 5f)
                    drawLine(Palette.help, Offset(x(i - 1), y(points[i - 1].counts.pctWithHelp())), Offset(x(i), y(points[i].counts.pctWithHelp())), 4f, pathEffect = dash)
                }
                points.forEachIndexed { i, p ->
                    drawCircle(Palette.correct, 8f, Offset(x(i), y(p.counts.pctCorrect())))
                    drawRect(Palette.help, Offset(x(i) - 7f, y(p.counts.pctWithHelp()) - 7f), Size(14f, 14f), style = Stroke(3f))
                }
                if (checks.isNotEmpty()) {
                    // New words check: dotted line with hollow triangles, in its own colour.
                    fun cx(d: Double) = if (points.size == 1) w / 2 else (d * w / (points.size - 1)).toFloat()
                    val dots = PathEffect.dashPathEffect(floatArrayOf(3f, 7f))
                    for (i in 1 until checks.size) {
                        drawLine(CHECK_COLOUR, Offset(cx(checks[i - 1].first), y(checks[i - 1].second)), Offset(cx(checks[i].first), y(checks[i].second)), 4f, pathEffect = dots, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                    for ((cxv, cyv) in checks) {
                        val px = cx(cxv); val py = y(cyv)
                        val tri = androidx.compose.ui.graphics.Path().apply { moveTo(px, py - 9f); lineTo(px - 8f, py + 6f); lineTo(px + 8f, py + 6f); close() }
                        drawPath(tri, Color.White)
                        drawPath(tri, CHECK_COLOUR, style = Stroke(3f))
                    }
                }
            }
        }
        FlowRow(Modifier.padding(start = 36.dp, top = 4.dp)) {
            Text(tr("● % Correct"), color = Palette.correct, fontSize = 13.sp, modifier = Modifier.padding(end = 16.dp))
            Text(tr("□ - - % With help"), color = Palette.help, fontSize = 13.sp, modifier = Modifier.padding(end = 16.dp))
            if (checks.isNotEmpty()) Text(tr("△ · · New words check"), color = CHECK_COLOUR, fontSize = 13.sp)
        }
        Text("${points.first().label} to ${points.last().label} · one point per scored session", fontSize = 12.sp, color = Palette.muted, modifier = Modifier.padding(start = 36.dp))
    }
}

/** The new words check's colour on charts. */
private val CHECK_COLOUR = Color(0xFF7A5CD6)

/**
 * The new words check on one target's progress card: its latest results, each on its own line, and a way to run it at
 * any time. The check uses words the child has not practised in the app; its results never change the practice figures.
 */
@Composable
private fun NewWordsCheckPanel(app: AppState, profileId: String, t: Target, runs: List<NewWordsCheck.Run>) {
    if (ListeningRules.isListening(t.id)) return
    val available = NewWordsCheck.available(app.pack, t)
    if (!available && runs.isEmpty()) return
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Theme.line)
    Text(tr("New words check"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
    if (runs.isEmpty()) MetaText("No check in these dates. It uses words that are not in any game, so it shows how the sound is carrying over.")
    for (r in runs.takeLast(3).reversed()) MetaText("${r.day}: ${NewWordsCheck.line(r)}")
    if (available && t.active && t.status == TargetStatus.ACTIVE) {
        OutlinedButton(onClick = { app.go(com.example.speechpractice.Screen.CheckWords(profileId, t.id)) }, modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp)) {
            Text(tr("Start a new words check"))
        }
    }
}

@Composable
fun VolumeChart(days: List<Stats.Volume>, goal: Int) {
    val max = maxOf(goal, days.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1) * 1.15f
    Column {
        Canvas(Modifier.fillMaxWidth().height(120.dp).semantics {
            contentDescription = "Words practised in the last 7 days: " + days.joinToString(", ") { "${it.total}" } + ". Daily goal $goal."
        }) {
            val slot = size.width / days.size
            val bw = slot * 0.6f
            days.forEachIndexed { i, d ->
                val left = i * slot + (slot - bw) / 2
                val hScored = d.scored / max * size.height
                val hInd = d.independent / max * size.height
                drawRect(Palette.primary, Offset(left, size.height - hScored), Size(bw, hScored))
                drawRect(Palette.primary.copy(alpha = 0.35f), Offset(left, size.height - hScored - hInd), Size(bw, hInd))
            }
            val gy = size.height - goal / max * size.height
            drawLine(Palette.accent, Offset(0f, gy), Offset(size.width, gy), 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
        }
        Row(Modifier.fillMaxWidth()) {
            for (d in days) Text("${weekday(d.day)}\n${d.total}", Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = Palette.muted)
        }
    }
}

private fun weekday(day: String) = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[Math.floorMod(Dates.dayNumber(day) + 3, 7).toInt()]
