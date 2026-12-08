package com.example.speechpractice.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.R
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Target
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Practice away from the screen (Update Brief 4, 2.2). Grown-ups only: word hunts by room, routine cards with sentences
 * to say, and a fridge sheet to print in colour or black and white to colour in, all from the child's own words. After an
 * activity, "Log it" adds the words to the child's practice: they count towards the daily goal, stars and vehicles, and
 * are tagged "Away from the screen" in reports.
 */

/** The words a target uses away from the screen: the child's own word list for that sound, as single words. */
fun AppState.awayWords(profile: Profile): (Target) -> List<PackItem> = { t -> engine.itemsFor(t.copy(level = Level.WORDS), profile.ageBand) }

/** On the grown-ups' home screen: the "Away from the screen" section, with a button for each child who has sounds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AwaySection(app: AppState, profiles: List<Profile>) {
    if (app.pack.away == null) return
    val v = app.version
    val ready = remember(v, profiles) {
        profiles.filter { it.archivedAt == null && AwayFromScreen.usableTargets(app.repo.targets(it.id)).isNotEmpty() }
    }
    if (ready.isEmpty()) return
    SectionTitle("Away from the screen")
    Help("Word hunts, routine cards and a fridge sheet to do together in everyday life, using each child's own words.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (p in ready) OutlinedButton(onClick = { app.go(Screen.Away(p.id)) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(iconFor("walk"), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (ready.size == 1) trf("Ideas for {name}", "name" to p.nickname) else p.nickname)
        }
    }
}

private enum class AwayTab(val label: String) { HUNTS("Word hunts"), ROUTINES("Routine cards"), FRIDGE("Fridge sheet") }

/** What "Log it" was pressed on: the activity's name, the sounds it can be logged for, and the words it suggested. */
private data class LogFor(val activity: String, val targets: List<Target>, val suggested: Int)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AwayScreen(app: AppState, profileId: String) {
    if (!app.adultUnlocked) { LaunchedEffect(Unit) { app.home() }; return }
    val v = app.version
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val targets = remember(v) { AwayFromScreen.usableTargets(app.repo.targets(profileId)) }
    var tab by rememberSaveable { mutableStateOf(AwayTab.HUNTS) }
    // The same ideas all week (so a printed sheet matches the screen), with "Different ideas" for a fresh set.
    var shuffle by rememberSaveable { mutableIntStateOf(0) }
    val weekStart = Dates.weekStart(app.today())
    val words = remember(v) { app.awayWords(profile) }
    val seed = "$profileId|$weekStart|$shuffle".hashCode()
    val hunts = remember(v, seed) { AwayFromScreen.wordHunts(app.pack, targets, words, Random(seed)) }
    val routines = remember(v, seed) { AwayFromScreen.routineCards(app.pack, targets, words, Random(seed + 1)) }
    val fridge = remember(v, seed) { AwayFromScreen.fridgeWords(targets, words, Random(seed + 2)) }
    var logging by remember { mutableStateOf<LogFor?>(null) }
    var logged by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun sheet(colour: Boolean, then: (String) -> Unit) {
        busy = true
        scope.launch {
            val html = withContext(Dispatchers.Default) {
                AwayFromScreen.fridgeHtml(context.getString(R.string.app_name), profile.nickname, app.pack, targets, fridge, colour, weekStart) {
                    if (colour) FridgePictures.colour(it.image) else FridgePictures.outline(it.image)
                }
            }
            then(html)
        }
    }

    AdultScaffold("Away from the screen", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarBubble(app.avatar(profile.avatarId), 48.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(trf("Ideas for {name}", "name" to profile.nickname), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                    MetaText(targets.joinToString("; ") { ReportHtml.targetLabel(app.pack, it) })
                }
            }
            if (targets.isEmpty()) {
                Help(trf("{name} needs a sound practised in words for these ideas. Single sounds and listening games are practised in the app.", "name" to profile.nickname))
                return@Column
            }
            Help(trf("Do these together in everyday life. Afterwards, tap Log it to add the words to {name}'s practice: they count towards the daily goal, stars and vehicles.", "name" to profile.nickname))
            FlowRow(Modifier.padding(vertical = 4.dp)) { for (t in AwayTab.entries) Chip(t.label, tab == t) { tab = t } }

            when (tab) {
                AwayTab.HUNTS -> {
                    if (hunts.isEmpty()) Help(trf("There aren't enough of {name}'s words in any one room for a word hunt. Try the routine cards or the fridge sheet.", "name" to profile.nickname))
                    for (h in hunts) CardBox {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(h.room.emoji, fontSize = 30.sp)
                            Text(AwayFromScreen.huntText(app.pack, h), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.weight(1f).padding(start = 10.dp))
                        }
                        MetaText("Ideas if you get stuck:")
                        WordRow(h.ideas)
                        Button(onClick = { logging = LogFor("Word hunt: ${h.room.name}", listOf(h.target), h.count) }, modifier = Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text(tr("Log it")) }
                    }
                }
                AwayTab.ROUTINES -> for (c in routines) CardBox {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.routine.emoji, fontSize = 30.sp)
                        Text(tr(c.routine.name), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.padding(start = 10.dp))
                    }
                    WordRow(c.words)
                    MetaText("Things to say:")
                    for (s in c.sentences) Text("• $s", fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(vertical = 2.dp))
                    Button(onClick = { logging = LogFor("Routine card: ${c.routine.name}", targets, c.words.size) }, modifier = Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text(tr("Log it")) }
                }
                AwayTab.FRIDGE -> CardBox {
                    Text(tr("This week's words"), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                    Help(trf("An A4 page of {count} words with pictures and a tick box for each day. Pin it up and tick a box each time you practise a word.", "count" to fridge.size))
                    WordRow(fridge)
                    Text(tr("In colour"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    SheetButtons(busy, onShare = {
                        sheet(true) { html -> Exporter.sharePdf(context, html, "${Exporter.safeName(profile.nickname)}-fridge-sheet.pdf", title = "Share the fridge sheet") { ok -> busy = false; if (!ok) error = SHEET_FAILED } }
                    }, onPrint = { sheet(true) { html -> Exporter.print(context, html, "Fridge sheet"); busy = false } })
                    Text(tr("Black and white, to colour in"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    SheetButtons(busy, onShare = {
                        sheet(false) { html -> Exporter.sharePdf(context, html, "${Exporter.safeName(profile.nickname)}-colour-in-sheet.pdf", title = "Share the fridge sheet") { ok -> busy = false; if (!ok) error = SHEET_FAILED } }
                    }, onPrint = { sheet(false) { html -> Exporter.print(context, html, "Fridge sheet to colour in"); busy = false } })
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    Button(onClick = { logging = LogFor("Fridge sheet", targets, fridge.size) }, modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp)) { Text(tr("Log it")) }
                }
            }
            OutlinedButton(onClick = { shuffle++ }, modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp)) {
                Icon(iconFor("dice"), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Different ideas"))
            }
        }
    }

    logging?.let { l ->
        LogDialog(app, profile, l, onDismiss = { logging = null }) { message -> logging = null; logged = message }
    }
    logged?.let { m -> AlertDialog(onDismissRequest = { logged = null }, text = { Text(m, fontSize = 17.sp) }, confirmButton = { TextButton(onClick = { logged = null }) { Text(tr("OK")) } }) }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}

private const val SHEET_FAILED = "The sheet couldn't be made. Try Print and choose \"Save as PDF\"."

@Composable
private fun SheetButtons(busy: Boolean, onShare: () -> Unit, onPrint: () -> Unit) {
    Row(Modifier.padding(top = 4.dp)) {
        Button(onClick = onShare, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Share")) }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onPrint, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Print")) }
    }
}

/** Word pictures with their names, wrapping onto more lines on a narrow screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordRow(words: List<PackItem>) {
    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (w in words) Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PictureCard(w.image, 64.dp)
            Text(w.text, fontSize = 14.sp, textAlign = TextAlign.Center, color = Palette.ink, maxLines = 2)
        }
    }
}

/** "Log it": which sound (if there's a choice), how many words, and optionally how they went. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogDialog(app: AppState, profile: Profile, l: LogFor, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    var targetId by rememberSaveable { mutableStateOf(l.targets.first().id) }
    var words by rememberSaveable { mutableIntStateOf(l.suggested.coerceIn(1, AwayFromScreen.MAX_LOG_WORDS)) }
    var correct by rememberSaveable { mutableIntStateOf(0) }
    var withHelp by rememberSaveable { mutableIntStateOf(0) }
    var notYet by rememberSaveable { mutableIntStateOf(0) }
    val two = profile.settings.scoringButtons == ScoringMode.TWO
    val log = AwayFromScreen.Log(words, correct, if (two) 0 else withHelp, notYet)

    fun save() {
        val target = l.targets.firstOrNull { it.id == targetId } ?: return
        val now = System.currentTimeMillis()
        val sessionId = app.repo.newId()
        val session = AwayFromScreen.session(sessionId, profile.id, now, log, profile.settings.scoringButtons, app.appVersion, app.pack.version)
        val trials = AwayFromScreen.trials(log, l.activity, target, sessionId, now, app.tzOffsetMin(now)) { app.repo.newId() }
        if (trials.isEmpty()) return
        app.repo.importHistory(listOf(session), trials)
        // Rewards for effort: a star for every word, and the daily goal sticker if this reaches it. No game sticker.
        val before = app.repo.rewards(profile.id)
        val res = app.rewards.applyGame(before, trials.size, false, app.repo.trialsSince(profile.id, app.startOfTodayMs(now)), profile.settings.dailyGoal, app.today(now))
        app.repo.saveRewards(res.state)
        app.changed()
        onSaved(
            "Logged ${trials.size} word${if (trials.size == 1) "" else "s"} for ${profile.nickname}: ${trials.size} more star${if (trials.size == 1) "" else "s"}." +
                if (res.goalSticker != null) " ${profile.nickname} reached today's goal and won a sticker!" else "",
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(trf("Log it: {activity}", "activity" to l.activity)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (l.targets.size > 1) {
                    Text(tr("Which sound?"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow { for (t in l.targets) Chip(ReportHtml.targetLabel(app.pack, t), targetId == t.id) { targetId = t.id } }
                }
                StepperRow("Words practised", words, 1..AwayFromScreen.MAX_LOG_WORDS, 1, { words = it; correct = minOf(correct, it); withHelp = minOf(withHelp, it - correct); notYet = minOf(notYet, it - correct - withHelp) })
                Text(tr("How did they go? (optional)"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                val room = words - log.scored
                StepperRow("Correct", correct, 0..(correct + room), 1, { correct = it })
                if (!two) StepperRow("With help", withHelp, 0..(withHelp + room), 1, { withHelp = it })
                StepperRow("Not yet", notYet, 0..(notYet + room), 1, { notYet = it })
                Help(if (log.scored == 0) "Leave these at 0 if you didn't keep count." else "${words - log.scored} word${if (words - log.scored == 1) "" else "s"} not scored.")
            }
        },
        confirmButton = { Button(onClick = { save() }, enabled = log.valid) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/**
 * Pictures for the fridge sheet, as data: URLs the PDF can hold: the illustration itself in colour, or its outline in
 * black on white to colour in (traced on the device by Outline, at most 256 pixels across).
 */
private object FridgePictures {
    private const val SIDE = 256

    fun colour(ref: String): String? =
        Media.assetName(ref)?.let { Media.imageBytes(it) }?.let { "data:image/webp;base64," + Base64.encodeToString(it, Base64.NO_WRAP) }

    fun outline(ref: String): String? {
        val bytes = Media.assetName(ref)?.let { Media.imageBytes(it) } ?: return null
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val scale = SIDE.toFloat() / maxOf(src.width, src.height)
        val w = maxOf(1, (src.width * scale).roundToInt())
        val h = maxOf(1, (src.height * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val lines = Bitmap.createBitmap(Outline.trace(px, w, h), w, h, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        lines.compress(Bitmap.CompressFormat.PNG, 100, out)
        return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
