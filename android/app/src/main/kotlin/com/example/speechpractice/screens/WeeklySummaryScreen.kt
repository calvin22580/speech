package com.example.speechpractice.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.R
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.WeeklySummary.Style
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/*
 * The weekly summary for parents (Update Brief 4, 1.4). A card on the grown-ups' home screen on the day chosen in
 * Settings (Sunday to start with), and a button on each child's Progress page. Large friendly text, shared as a picture
 * or a PDF with the child's first name only. Adults only.
 */

/** The summary of the 7 days ending [toDay] for one child, from everything saved on the device. */
fun AppState.weeklySummary(profile: Profile, toDay: String): WeeklySummary.Summary {
    val targets = repo.targets(profile.id)
    val rewards = repo.rewards(profile.id)
    val finished = repo.sessionsFor(profile.id).filter { it.endReason == "finished" && it.gameId != AwayFromScreen.GAME_ID }
        .map { val t = it.endedAt ?: it.startedAt; Dates.localDay(t, tzOffsetMin(t)) }
    val usable = AwayFromScreen.usableTargets(targets)
    val idea = if (pack.away == null) null else WeeklySummary.idea(pack, usable, awayWords(profile), Random("${profile.id}|$toDay".hashCode()))
    return WeeklySummary.build(
        pack, profile.nickname, targets, repo.trials(profile.id) + repo.awayTrials(profile.id), repo.checkResults(profile.id),
        finished, rewards.goalDays, rewards.stars, toDay, idea, profile.theme,
    )
}

/** On the grown-ups' home screen: each child's summary on the chosen day, until it is opened or put away. */
@Composable
fun WeeklySummaryCards(app: AppState, profiles: List<Profile>) {
    val v = app.version
    val today = app.today()
    val day = remember(v) { app.repo.adultSettings().weeklySummaryDay }
    val due = remember(v, profiles, today) {
        profiles.filter { it.archivedAt == null }.mapNotNull { p ->
            WeeklySummary.due(today, day, app.repo.setting(WeeklySummary.seenKey(p.id)), app.repo.firstPracticeDay(p.id))?.let { p to it }
        }
    }
    if (due.isEmpty()) return
    SectionTitle("This week")
    for ((p, end) in due) CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(app.avatar(p.avatarId), 44.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(trf("{name}'s week", "name" to WeeklySummary.firstName(p.nickname)), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                MetaText(WeeklySummary.dates(Dates.addDays(end, -6), end))
            }
        }
        Row(Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                app.repo.setSetting(WeeklySummary.seenKey(p.id), end)
                app.changed()
                app.go(Screen.WeeklySummary(p.id, end))
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("See the summary")) }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { app.repo.setSetting(WeeklySummary.seenKey(p.id), end); app.changed() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Not now")) }
        }
    }
}

@Composable
fun WeeklySummaryScreen(app: AppState, profileId: String, toDay: String?) {
    if (!app.adultUnlocked) { LaunchedEffect(Unit) { app.home() }; return }
    val v = app.version
    val context = LocalContext.current
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val end = toDay ?: app.today()
    val lines = remember(v, end) { WeeklySummary.lines(app.weeklySummary(profile, end)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val appName = context.getString(R.string.app_name)
    val file = Exporter.safeName(WeeklySummary.firstName(profile.nickname)) + "-week-" + end

    AdultScaffold("Weekly summary", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 40.dp)) {
            CardBox { for (l in lines) SummaryLine(l) }
            Row(Modifier.padding(top = 8.dp)) {
                Button(onClick = {
                    Exporter.shareImage(context, SummaryPicture.png(lines, appName), "$file.png", "Share the summary")
                }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Share as a picture")) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    busy = true
                    Exporter.sharePdf(context, WeeklySummary.html(appName, lines), "$file.pdf", title = "Share the summary") { ok ->
                        busy = false
                        if (!ok) error = "The PDF couldn't be made. Try sharing it as a picture."
                    }
                }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Share as a PDF")) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            Help(trf("Shared with {name}'s first name only. The detailed report is on the Progress page.", "name" to WeeklySummary.firstName(profile.nickname)))
        }
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}

@Composable
private fun SummaryLine(l: WeeklySummary.Line) {
    when (l.style) {
        Style.TITLE -> Text(l.text, fontSize = 30.sp, fontWeight = FontWeight.Black, color = Theme.brandDark)
        Style.DATES -> Text(l.text, fontSize = 16.sp, color = Palette.muted, modifier = Modifier.padding(bottom = 8.dp))
        Style.BIG -> Text(l.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.padding(vertical = 2.dp))
        Style.HEADING -> Text(l.text, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.brandDark, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
        Style.LABEL -> Text(l.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink, modifier = Modifier.padding(top = 6.dp))
        Style.TEXT -> Text(l.text, fontSize = 18.sp, color = Palette.ink, modifier = Modifier.padding(vertical = 1.dp))
        Style.NOTE -> Text(l.text, fontSize = 15.sp, color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The summary drawn as a picture (PNG, 1080 pixels wide) for sharing in a message. */
object SummaryPicture {
    private const val WIDTH = 1080
    private const val PAD = 72

    private fun paint(style: Style) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = when (style) { Style.TITLE -> 76f; Style.DATES -> 38f; Style.BIG -> 62f; Style.HEADING -> 48f; Style.LABEL, Style.TEXT -> 44f; Style.NOTE -> 34f }
        typeface = when (style) { Style.TITLE, Style.BIG, Style.HEADING, Style.LABEL -> Typeface.DEFAULT_BOLD; else -> Typeface.DEFAULT }
        color = when (style) { Style.TITLE, Style.HEADING -> 0xFF157A52.toInt(); Style.DATES, Style.NOTE -> 0xFF5F6B66.toInt(); else -> 0xFF1D2B24.toInt() }
    }

    private fun gap(style: Style) = when (style) { Style.HEADING -> 44; Style.LABEL -> 18; Style.DATES -> 4; Style.NOTE -> 10; else -> 6 }

    fun png(lines: List<WeeklySummary.Line>, appName: String): ByteArray {
        val all = lines + WeeklySummary.Line(Style.NOTE, appName)
        val layouts = all.map { l ->
            StaticLayout.Builder.obtain(l.text, 0, l.text.length, paint(l.style), WIDTH - 2 * PAD)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.08f).build() to gap(l.style)
        }
        val height = PAD * 2 + layouts.sumOf { it.first.height + it.second }
        val bmp = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFFFFBF2.toInt())
        c.drawRect(0f, 0f, WIDTH.toFloat(), 18f, Paint().apply { color = 0xFF1F9D6B.toInt() })
        var y = PAD.toFloat()
        for ((layout, g) in layouts) {
            y += g
            c.save(); c.translate(PAD.toFloat(), y); layout.draw(c); c.restore()
            y += layout.height
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }
}

