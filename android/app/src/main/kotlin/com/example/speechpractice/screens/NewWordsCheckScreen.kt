package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.ui.*

/** What Pip asks for each picture. Pip never says the word first. */
const val WHATS_THIS = "What's this?"

/**
 * Update Brief 4, 1.2: the new words check. One picture at a time, no game and no timer. Pip asks "What's this?" and the
 * adult scores the answer. Each word is saved straight away in its own table (never a practice trial) and earns the child
 * one star for trying; nothing else is won.
 */
@Composable
fun NewWordsCheckScreen(app: AppState, profileId: String, targetId: String) {
    val profile = remember { app.repo.profile(profileId) }
    val target = remember { app.repo.targets(profileId).firstOrNull { it.id == targetId } }
    if (profile == null || target == null) { LaunchedEffect(Unit) { app.back() }; return }
    val all = remember { NewWordsCheck.words(app.pack, target) }
    // The order is drawn once and kept, so turning the device mid-check carries on with the same word.
    var order by rememberSaveable { mutableStateOf(all.shuffled().joinToString(",") { it.id }) }
    val words = remember(order) { order.split(",").mapNotNull { id -> all.firstOrNull { it.id == id } } }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var counts by rememberSaveable { mutableStateOf("0,0,0") } // correct, with help, not yet
    val calm = app.calm(profile)
    val mode = profile.settings.scoringButtons
    val word = words.getOrNull(index)
    val upright = isUpright()
    val label = ReportHtml.targetLabel(app.pack, target)

    LaunchedEffect(index) { if (word != null) app.voice.speak(WHATS_THIS) }
    DisposableEffect(Unit) { onDispose { app.voice.stop() } }

    fun score(r: Result) {
        val w = word ?: return
        val now = System.currentTimeMillis()
        app.repo.saveCheckResult(
            NewWordsCheckResult(app.repo.newId(), profileId, target.id, target.soundId, target.position, w.text, r, now, app.tzOffsetMin(now)),
        )
        // A star for every word, whatever the answer: the reward is for trying.
        val rw = app.repo.rewards(profileId)
        app.repo.saveRewards(rw.copy(stars = rw.stars + 1))
        val c = counts.split(",").map { it.toInt() }.toMutableList()
        when (r) { Result.CORRECT -> c[0]++; Result.WITH_HELP -> c[1]++; else -> c[2]++ }
        counts = c.joinToString(",")
        app.voice.effect(Effect.COIN)
        index++
        app.changed()
    }

    val c = counts.split(",").map { it.toInt() }
    val done = c.sum()
    Column(Modifier.fillMaxSize().background(Theme.cream).systemBarsPadding().padding(12.dp)) {
        // Grown-up strip: what is being checked, how far through, and a way out at any time (words so far are kept).
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { app.back() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (word == null) "Done" else "Stop") }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tr("New words check"), fontSize = 18.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                Text("$label · ${minOf(index + 1, words.size)} of ${words.size}", fontSize = 14.sp, color = Theme.inkSoft)
            }
            Stars(done, words.size)
        }
        if (word != null) {
            Text(
                "Show the picture and let ${profile.nickname} name it. Don't say the word first. Score what you hear.",
                fontSize = 14.sp, color = Theme.inkSoft, modifier = Modifier.padding(top = 6.dp),
            )
            val side = (LocalConfiguration.current.let { minOf(it.screenWidthDp, it.screenHeightDp) } * if (upright) 0.62f else 0.5f).dp
            Flow(sideways = !upright, modifier = Modifier.weight(1f).fillMaxWidth(), spacing = 24.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Bubble(WHATS_THIS) { app.voice.speak(WHATS_THIS) }
                    Pip("wave", size = if (upright) 96.dp else 120.dp, calm = calm)
                }
                PictureCard(word.image, side.coerceAtMost(360.dp), Modifier.semantics { contentDescription = tr("Picture to name") })
            }
            // Scoring: the same three (or two) choices as in the games.
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CheckScore("check", "Correct", Palette.correct, Modifier.weight(1f)) { score(Result.CORRECT) }
                if (mode == ScoringMode.THREE) CheckScore("thumb", "With help", Palette.help, Modifier.weight(1f)) { score(Result.WITH_HELP) }
                CheckScore("again", "Not yet", Palette.notYet, Modifier.weight(1f)) { score(Result.NOT_YET) }
            }
        } else {
            LaunchedEffect(Unit) { app.voice.speak("Great trying!") }
            Flow(sideways = !upright, modifier = Modifier.weight(1f).fillMaxWidth(), spacing = 24.dp) {
                Pip("cheer", size = 150.dp, calm = calm)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("Great trying!"), fontSize = 34.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                    Text("You earned $done ${if (done == 1) "star" else "stars"}.", fontSize = 20.sp, color = Theme.inkSoft)
                    if (done > 0) Card(
                        Modifier.padding(top = 16.dp).widthIn(max = 420.dp), shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(tr("For grown-ups"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft)
                            Text("${c[0]} of $done correct" + (if (c[1] > 0) ", ${c[1]} with help" else "") + ".", fontSize = 18.sp, color = Theme.ink)
                            Text(tr("Saved in Progress as a new words check. It is kept separate from practice accuracy."), fontSize = 14.sp, color = Theme.inkSoft)
                        }
                    }
                    Button(onClick = { app.back() }, modifier = Modifier.padding(top = 16.dp).heightIn(min = 52.dp)) { Text(tr("Done")) }
                }
            }
        }
    }
}

@Composable
private fun Stars(filled: Int, total: Int) {
    Row(Modifier.semantics { contentDescription = "$filled stars" }, verticalAlignment = Alignment.CenterVertically) {
        Text("⭐", fontSize = 22.sp)
        Text("$filled", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Theme.ink, modifier = Modifier.padding(start = 4.dp))
        if (total > 0) Text("/$total", fontSize = 16.sp, color = Theme.inkSoft)
    }
}

@Composable
private fun Bubble(text: String, onTap: () -> Unit) {
    Box(
        Modifier.background(Color.White, RoundedCornerShape(18.dp)).tapTarget(onTap).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center) }
}

@Composable
private fun CheckScore(icon: String, label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    ChunkyBox(onClick, modifier.heightIn(min = 72.dp).semantics { contentDescription = label }, color = color, radius = 18.dp, depth = 4.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 6.dp)) {
            Icon(iconFor(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            Text(label, fontSize = 17.sp, color = Color.White, fontWeight = FontWeight.Black)
        }
    }
}
