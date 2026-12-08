package com.example.speechpractice.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*

// Update Brief 4, 3.6: anonymous usage counts kept on this device, sent only when the adult chooses, and a feedback form.
// The app has no internet access: both go out through the adult's own email or messaging app.

private val PLATFORM = Usage.ANDROID

/** The feature counted when [s] is opened, or null. Ids are the same on both apps (Usage.FEATURES). */
fun usageFeature(s: Screen): String? = when (s) {
    is Screen.Progress -> "progress"
    is Screen.WeeklySummary -> "weekly_summary"
    is Screen.CheckWords -> "new_words_check"
    Screen.CoachingCards -> "coaching_cards"
    Screen.SessionPlanner -> "session_planner"
    is Screen.Away -> "away"
    is Screen.Certificates -> "certificates"
    is Screen.CustomWords -> "own_words"
    Screen.SetupCodeCreate -> "setup_code_create"
    is Screen.SetupCodeScan -> "setup_code_scan"
    Screen.GroupOverview -> "group_overview"
    Screen.ImpactReport -> "impact_report"
    is Screen.ProfileExport -> "profile_export"
    Screen.ProfileImport -> "profile_import"
    is Screen.Stickers -> "sticker_book"
    is Screen.Garden -> "garden"
    Screen.Feedback -> "feedback"
    else -> null
}

/** Counts one opening of [feature] in this week's on-device counts. Nothing is sent. */
fun AppState.countUsage(feature: String) {
    val key = Usage.featuresKey(Dates.weekStart(today()))
    repo.setSetting(key, Usage.count(repo.setting(key), feature))
}

val AppState.usageSharing get() = repo.setting(Usage.SHARE_SETTING) == "on"

/** The counts for the week starting [weekStart] (a Monday). */
fun AppState.usageWeek(weekStart: String): Usage.Week {
    val (from, to) = Usage.window(weekStart)
    val profiles = repo.profiles(includeArchived = true)
    val switches = Usage.switches(
        profiles, profiles.flatMap { repo.targets(it.id) },
        reminder = repo.adultSettings().reminderMinutes != null,
        seasonalOff = repo.setting(AdultSettings.SEASONAL) == "off",
        pin = hasPin,
        coachingAutomatic = coachingAutomatic(),
        language = AdultText.language.takeIf { it.code != AdultText.ENGLISH.code }?.english,
    )
    return Usage.week(weekStart, repo.sessionTimes(from, to), tzOffsetMin(), Usage.decode(repo.setting(Usage.featuresKey(weekStart))), switches)
}

fun AppState.usageText(weekStart: String) = Usage.text(usageWeek(weekStart), appVersion, PLATFORM) { Games.name(it) }

/** Opens the adult's email app addressed to the developer, or the share sheet while no address is set. */
fun sendToDeveloper(context: Context, subject: String, text: String) {
    if (S.developerEmail.isNotBlank() && Exporter.email(context, S.developerEmail, subject, text)) return
    Exporter.shareText(context, subject, text, tr("Send"))
}

/** Settings: what is counted, the sharing switch (off by default) and a way to see the counts. */
@Composable
fun UsageSection(app: AppState) {
    val v = app.version
    val sharing = remember(v) { app.usageSharing }
    SectionTitle("Anonymous usage counts")
    Help("The app counts, on this device only, how it is used: sessions, minutes and days each week, which games and features are opened, and which settings are switched on. No names, words, scores, recordings or device details.")
    SwitchRow("Share anonymous usage with the developer", sharing, { on ->
        app.repo.setSetting(Usage.SHARE_SETTING, if (on) "on" else null); app.changed()
    }, help = "Off unless you switch it on. Once a week the grown-ups' home screen offers last week's counts. You see exactly what they say, and they are sent only if you press Send, from your own email or messaging app. Nothing is sent by itself.")
    OutlinedButton(onClick = { app.go(Screen.Usage(null)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("See the counts")) }
}

/** Adult home: once a week while sharing is on, offers last week's counts. */
@Composable
fun UsageCard(app: AppState) {
    val v = app.version
    val week = remember(v) { Usage.due(app.today(), app.usageSharing) { app.repo.setting(it) } } ?: return
    CardBox {
        Text(tr("Last week's anonymous usage counts"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Help("You chose to share these with the developer. See exactly what they say, then send them from your email or messaging app.")
        Row {
            Button(onClick = { app.go(Screen.Usage(week)) }, modifier = Modifier.padding(end = 8.dp).heightIn(min = 48.dp)) { Text(tr("See and send")) }
            OutlinedButton(onClick = { app.repo.setSetting(Usage.offeredKey(week), "skipped"); app.changed() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Not this week")) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsageScreen(app: AppState, weekStart: String?) {
    val context = LocalContext.current
    val v = app.version
    val thisWeek = remember { Dates.weekStart(app.today()) }
    val lastWeek = remember { Dates.addDays(thisWeek, -7) }
    var week by remember { mutableStateOf(weekStart ?: lastWeek) }
    val text = remember(v, week) { app.usageText(week) }
    val sharing = remember(v) { app.usageSharing }
    AdultScaffold("Anonymous usage counts", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 40.dp)) {
            FlowRow {
                Chip("Last week", week == lastWeek) { week = lastWeek }
                Chip("This week so far", week == thisWeek) { week = thisWeek }
            }
            Help("This is everything that would be sent, word for word. It stays on this device unless you press Send.")
            CardBox { Text(text, fontSize = 14.sp, fontFamily = FontFamily.Monospace) }
            if (sharing) {
                Button(onClick = {
                    sendToDeveloper(context, Usage.USAGE_SUBJECT, text)
                    if (week != thisWeek) { app.repo.setSetting(Usage.offeredKey(week), "sent"); app.changed() }
                }, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text(tr("Send to the developer")) }
            } else {
                Help("Sharing is off. To send these, switch it on in Settings, under Anonymous usage counts.")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeedbackScreen(app: AppState) {
    val context = LocalContext.current
    var rating by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    AdultScaffold("Send feedback", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 40.dp)) {
            Help("Tell the developer what works well and what could be better. Your message opens in your email or messaging app, so you can check it before it goes.")
            Text(tr("How would you rate the app? (optional)"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            FlowRow { for (n in 1..5) Chip("★".repeat(n), rating == n) { rating = if (rating == n) null else n } }
            Help("1 star: not helpful. 5 stars: very helpful.")
            OutlinedTextField(
                message, { message = it.take(Usage.MAX_FEEDBACK) }, label = { Text(tr("Your feedback")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).padding(top = 8.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                supportingText = { Text(trf("{length}/{max}. Please don't include your child's name or other personal details.", "length" to message.length, "max" to Usage.MAX_FEEDBACK)) },
            )
            Button(onClick = {
                sendToDeveloper(context, Usage.FEEDBACK_SUBJECT, Usage.feedback(rating, message, app.appVersion, PLATFORM))
                sent = true
            }, enabled = message.isNotBlank() || rating != null, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text(tr("Send")) }
            if (sent) Help("Thank you. If your email or messaging app didn't open, you can press Send again.")
        }
    }
}
