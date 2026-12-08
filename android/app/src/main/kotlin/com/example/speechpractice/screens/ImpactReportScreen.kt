package com.example.speechpractice.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.R
import com.example.speechpractice.core.*
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*

/** Update Brief 4, 3.1: the dates the report can cover. */
private enum class ImpactRange(val label: String) { TERM("This term"), LAST("Last term"), YEAR("This school year"), CUSTOM("Choose dates") }

private val impactDay = Regex("""\d{4}-\d{2}-\d{2}""")

/** One child's records, loaded once for the report; names are chosen when the report is made. */
private class ImpactChild(val profile: Profile, val trials: List<Trial>, val away: List<Trial>, val checks: List<NewWordsCheckResult>, val achieved: List<ImpactReport.Achieved>)

/**
 * Group impact report (Update Brief 4, 3.1): for any group and dates (this term to start with), a one-page summary and
 * a row per child, shared as a PDF or a spreadsheet. Children who have been archived are included when they practised
 * in the dates chosen, so a term's report still counts a child who has since left.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImpactReportScreen(app: AppState) {
    val v = app.version
    val context = LocalContext.current
    val today = app.today()
    val all = remember(v) { app.repo.profiles(includeArchived = true) }
    val groups = remember(all) { all.mapNotNull { it.group }.distinct().sorted() }
    var group by remember { mutableStateOf(groups.firstOrNull()) }
    var range by remember { mutableStateOf(ImpactRange.TERM) }
    var customFrom by remember { mutableStateOf(ImpactReport.thisTerm(today).fromDay) }
    var customTo by remember { mutableStateOf(today) }
    var nameMode by remember { mutableStateOf(NameMode.NICKNAME) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val period = when (range) {
        ImpactRange.TERM -> ImpactReport.thisTerm(today)
        ImpactRange.LAST -> ImpactReport.lastTerm(today)
        ImpactRange.YEAR -> ImpactReport.schoolYear(today)
        ImpactRange.CUSTOM -> {
            val a = if (impactDay.matches(customFrom)) customFrom else ImpactReport.thisTerm(today).fromDay
            val b = if (impactDay.matches(customTo)) customTo else today
            ImpactReport.Period("Chosen dates", minOf(a, b), maxOf(a, b))
        }
    }
    val members = remember(v, group) {
        all.filter { group == null || it.group == group }.sortedBy { it.nickname.lowercase() }.map { p ->
            val achieved = app.repo.targets(p.id).filter { it.status == TargetStatus.ACHIEVED && it.achievedAt != null }.map { t ->
                ImpactReport.Achieved(WeeklySummary.targetName(app.pack, t), Dates.localDay(t.achievedAt!!, app.tzOffsetMin(t.achievedAt!!)))
            }
            ImpactChild(p, app.repo.trials(p.id), app.repo.awayTrials(p.id), app.repo.checkResults(p.id), achieved)
        }
    }
    // An archived child counts only when they practised in these dates.
    val shown = members.filter { c ->
        c.profile.archivedAt == null || (c.trials + c.away).any { it.localDay >= period.fromDay && it.localDay <= period.toDay }
    }
    val groupName = group ?: "All children"
    val report = ImpactReport.build(groupName, period, shown.map { c ->
        ImpactReport.Child(displayName(c.profile, nameMode), c.trials, c.away, c.checks, c.achieved)
    })
    val fileBase = Exporter.safeName(groupName) + "-impact-report-" + period.fromDay + "-to-" + period.toDay
    fun html() = ImpactReport.html(report, context.getString(R.string.app_name), today)

    AdultScaffold("Group impact report", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 48.dp)) {
            Help("Practice for a group over a term or any dates you choose, written for SENCos, head teachers and review paperwork. It describes practice with the app and is not an assessment.")
            SectionTitle("Group")
            FlowRow {
                for (g in groups) Chip(g, g == group) { group = g }
                Chip("All children", group == null) { group = null }
            }
            SectionTitle("Dates")
            FlowRow { for (r in ImpactRange.entries) Chip(r.label, r == range) { range = r } }
            if (range == ImpactRange.CUSTOM) Row {
                OutlinedTextField(customFrom, { customFrom = it.take(10) }, label = { Text(tr("From (yyyy-mm-dd)")) }, singleLine = true, modifier = Modifier.weight(1f).padding(end = 6.dp), isError = !impactDay.matches(customFrom))
                OutlinedTextField(customTo, { customTo = it.take(10) }, label = { Text(tr("To")) }, singleLine = true, modifier = Modifier.weight(1f), isError = !impactDay.matches(customTo))
            }
            MetaText(trf("{date} to {date2}", "date" to SetupText.date(period.fromDay), "date2" to SetupText.date(period.toDay)))

            SectionTitle("Summary")
            if (shown.isEmpty()) Help("There are no children in this group yet.")
            else CardBox {
                for ((label, value) in ImpactReport.summary(report)) Column(Modifier.padding(vertical = 4.dp)) {
                    Text(label, fontSize = 14.sp, color = Palette.muted)
                    Text(value, fontSize = 16.sp)
                }
            }

            if (shown.isNotEmpty()) SectionTitle("Each child")
            for (row in report.rows) CardBox {
                Text(row.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${row.sessions} sessions · ${row.minutes} minutes · ${row.words} words" + if (row.awayWords > 0) " (+${row.awayWords} away from the screen)" else "",
                    fontSize = 15.sp,
                )
                Text(
                    "Practice accuracy: " + if (row.compared == 0) "not enough scored sessions yet" else "${ImpactReport.fromTo(row.accuracyStart, row.accuracyEnd)} (${ImpactReport.points(row.change)})",
                    fontSize = 15.sp,
                )
                if (row.checkStart != null) Text("New words check: ${ImpactReport.fromTo(row.checkStart, row.checkEnd)}", fontSize = 15.sp)
                if (row.achieved.isNotEmpty()) Text("Achieved: ${row.achieved.joinToString(", ")}", fontSize = 15.sp)
            }

            SectionTitle("Share or print")
            Text(S.exportReminder, color = Palette.help, fontSize = 15.sp)
            Text(tr("Names on the report"), fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            FlowRow {
                Chip("Nicknames", nameMode == NameMode.NICKNAME) { nameMode = NameMode.NICKNAME }
                Chip("Initials", nameMode == NameMode.INITIALS) { nameMode = NameMode.INITIALS }
                Chip("Codes", nameMode == NameMode.CODE) { nameMode = NameMode.CODE }
            }
            FlowRow(Modifier.padding(top = 6.dp)) {
                Button(onClick = {
                    busy = true
                    Exporter.sharePdf(context, html(), "$fileBase.pdf") { ok -> busy = false; if (!ok) error = "The PDF couldn't be made. Try Print and choose \"Save as PDF\"." }
                }, enabled = !busy && shown.isNotEmpty(), modifier = Modifier.padding(end = 8.dp)) { Text(tr("PDF report")) }
                Button(onClick = { Exporter.shareCsv(context, listOf("$fileBase.csv" to ImpactReport.csv(report))) },
                    enabled = !busy && shown.isNotEmpty(), modifier = Modifier.padding(end = 8.dp)) { Text(tr("Spreadsheet (CSV)")) }
                OutlinedButton(onClick = { Exporter.print(context, html(), "Group impact report") }, enabled = !busy && shown.isNotEmpty()) { Text(tr("Print")) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            Help(ImpactReport.ABOUT)
        }
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}
