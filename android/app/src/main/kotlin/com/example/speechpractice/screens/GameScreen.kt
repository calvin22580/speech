package com.example.speechpractice.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.GameFinish
import com.example.speechpractice.Screen
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.data.Settings
import com.example.speechpractice.games.GAMES
import com.example.speechpractice.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What a game module sees (GAM-01). Games ask for the shared practice prompt and react when the
 * trial completes; they never touch the engine, the database or reports.
 */
class GameController(
    val steps: Int,
    val calm: Boolean,
    val theme: Int, // 0..2, from the world map (GAM-07)
    val ageBand: AgeBand?,
    val avatarEmoji: String,
    private val host: GameHostState,
) {
    val stepsDone: Int get() = host.stepsDone
    val isLastStep: Boolean get() = host.stepsDone >= steps - 1
    /** True while the practice prompt is showing; games ignore taps then. */
    val busy: Boolean get() = host.prompt != null
    val finished: Boolean get() = host.runner.isFinished

    /**
     * Shows the shared practice prompt. [item] is optional: when null the engine picks the next one.
     * [onStep] runs once the step's trial(s) are complete; the game then plays its reaction.
     */
    fun prompt(item: PracticeItem? = null, actionLabel: String = "I said it!", actionEmoji: String = "🗣️", onStep: (PracticeItem) -> Unit) =
        host.showPrompt(item, actionLabel, actionEmoji, onStep)

    fun drawBoard(n: Int): List<PracticeItem> = host.runner.drawBoard(n)

    /** The game calls this when its ending animation has finished. */
    fun ended() = host.endGame(finished = true)

    fun effect(e: Effect) = host.app.voice.effect(e)
    fun say(text: String) = host.app.voice.speak(text)
}

data class PromptRequest(val item: PracticeItem, val actionLabel: String, val actionEmoji: String, val onStep: (PracticeItem) -> Unit, val shownAt: Long, val key: Int)

class GameHostState(val app: AppState, val runner: SessionRunner, val profile: Profile, private val onEnd: (Boolean) -> Unit) {
    var prompt by mutableStateOf<PromptRequest?>(null)
    var stepsDone by mutableIntStateOf(0)
    var retryOffer by mutableStateOf(false)
    var modelPlayed = false
    private var keys = 0
    private var ending = false

    fun showPrompt(item: PracticeItem?, label: String, emoji: String, onStep: (PracticeItem) -> Unit) {
        if (runner.isFinished || ending) return
        val it2 = if (item != null) { runner.present(item); item } else runner.currentOrNext()
        modelPlayed = false
        prompt = PromptRequest(it2, label, emoji, onStep, System.currentTimeMillis(), ++keys)
    }

    fun complete(result: Result, by: CompletedBy) {
        val p = prompt ?: return
        val out = runner.complete(result, by, modelPlayed, p.shownAt)
        app.voice.effect(Effect.POP) // SCR-06: the same positive reaction whatever the score
        if (out.repeatSameItem) {
            modelPlayed = false
            prompt = p.copy(shownAt = System.currentTimeMillis(), key = ++keys)
            return
        }
        if (runner.canRetry) { retryOffer = true; return }
        closeStep(p)
    }

    fun closeStep(p: PromptRequest) {
        retryOffer = false
        runner.dismissRetry()
        prompt = null
        stepsDone = runner.stepsDone
        p.onStep(p.item)
        if (runner.isFinished) ending = true
    }

    fun retry() {
        val p = prompt ?: return
        runner.requestRetry() ?: return
        retryOffer = false
        modelPlayed = false
        prompt = p.copy(shownAt = System.currentTimeMillis(), key = ++keys)
    }

    var ended = false; private set
    fun endGame(finished: Boolean) {
        if (ended) return
        ended = true
        onEnd(finished)
    }
}

@Composable
fun GameScreen(app: AppState, profileId: String, gameId: String, scored: Boolean) {
    val profile = remember { app.repo.profile(profileId) } ?: run { app.home(); return }
    val reward = remember { app.repo.rewards(profileId) }
    val targets = remember { app.repo.targets(profileId).filter { it.active } }
    val custom = remember { app.repo.customItems(profileId) }
    val calm = app.calm(profile)
    val scope = rememberCoroutineScope()

    val host = remember {
        val seq = app.engine.sequencer(targets, profile.ageBand, custom)
        if (seq.isEmpty) null else {
            val session = Session(
                id = app.repo.newId(), gameId = gameId, themeId = "$gameId-${reward.currentWorld % 3}", startedAt = System.currentTimeMillis(),
                scored = scored, scoringMode = profile.settings.scoringButtons, appVersion = app.appVersion, contentVersion = app.pack.version,
                players = listOf(profileId),
            )
            app.repo.startSession(session)
            val runner = SessionRunner(session, listOf(Seat(profile, seq)), app.repo, tzOffsetMin = { app.tzOffsetMin() }, newId = app.repo::newId)
            lateinit var h: GameHostState
            h = GameHostState(app, runner, profile) { finished -> finishGame(app, h, finished) }
            h
        }
    }
    if (host == null) {
        Box(Modifier.fillMaxSize().background(Palette.bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🙂 Ask your grown-up to choose your sounds.", fontSize = 26.sp)
                BigButton("Map", "🗺️", { app.back() })
            }
        }
        return
    }
    val controller = remember { GameController(host.runner.steps, calm, reward.currentWorld % 3, profile.ageBand, app.avatar(profile.avatarId).emoji, host) }
    var paused by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(app.repo.setting(Settings.seenGame(profileId, gameId)) == null) }
    LaunchedEffect(help) {
        if (help) {
            app.voice.speak(S.rules.getValue(gameId))
            app.repo.setSetting(Settings.seenGame(profileId, gameId), "1")
        }
    }
    // Fallback in case a game's ending animation never reports back.
    LaunchedEffect(host.stepsDone) {
        if (host.runner.isFinished) { delay(if (calm) 1500 else 4500); host.endGame(finished = true) }
    }

    val barLeft = app.barOnLeft
    Row(Modifier.fillMaxSize().background(Palette.bg).systemBarsPadding()) {
        if (scored && barLeft) ScoringBar(app, host, profile.settings.scoringButtons)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            GAMES.getValue(gameId).invoke(controller)
            // GAM-04 shell: pause in a corner and progress as a row of stars, never numbers.
            Row(Modifier.align(Alignment.TopStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallRound("⏸️", "Pause") { paused = true }
                SmallRound("❓", "How to play") { help = true }
            }
            StarProgress(host.stepsDone, host.runner.steps, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
            host.prompt?.let { p -> PracticePrompt(app, host, p, profile, scored, calm) }
            if (help) HelpOverlay(gameId, calm) { help = false }
        }
        if (scored && !barLeft) ScoringBar(app, host, profile.settings.scoringButtons)
    }
    if (paused) AlertDialog(
        onDismissRequest = { paused = false },
        title = { Text("⏸️ Paused", fontSize = 28.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("Keep playing", "▶️", { paused = false }, Modifier.fillMaxWidth(), color = Palette.correct)
                BigButton("Change game", "🗺️", { paused = false; scope.launch { quitToHub(app, host) } }, Modifier.fillMaxWidth())
                BigButton("Finish now", "🏁", { paused = false; host.endGame(finished = false) }, Modifier.fillMaxWidth(), color = Palette.accent)
            }
        },
        confirmButton = {},
    )
}

/** Quitting keeps the trials already done (GAM-04). */
private fun quitToHub(app: AppState, host: GameHostState) {
    app.voice.stop()
    app.repo.endSession(host.runner.session.id, "quit")
    val before = app.repo.rewards(host.profile.id)
    val today = app.repo.trialsSince(host.profile.id, app.startOfTodayMs())
    val res = app.rewards.applyGame(before, host.runner.countedTrials, finished = false, todayTrials = today, dailyGoal = host.profile.settings.dailyGoal, today = app.today())
    app.repo.saveRewards(res.state)
    app.changed()
    app.back()
}

private fun finishGame(app: AppState, host: GameHostState, finishedAllTrials: Boolean) {
    app.voice.stop()
    val finished = finishedAllTrials && host.runner.isFinished
    app.repo.endSession(host.runner.session.id, if (finished) "finished" else "quit")
    val before = app.repo.rewards(host.profile.id)
    val today = app.repo.trialsSince(host.profile.id, app.startOfTodayMs())
    val res = app.rewards.applyGame(before, host.runner.countedTrials, finished, today, host.profile.settings.dailyGoal, app.today())
    app.repo.saveRewards(res.state)
    app.changed()
    app.replace(
        Screen.Reward(
            host.profile.id,
            GameFinish(
                host.runner.session.id, host.runner.session.gameId, host.runner.countedTrials, finished, host.runner.session.scored,
                host.runner.summary(), res.sticker, res.goalSticker, res.newWorld, res.goalSticker != null,
            ),
        ),
    )
}

@Composable
private fun SmallRound(emoji: String, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.White, shadowElevation = 2.dp, modifier = Modifier.padding(4.dp).size(64.dp).semantics { contentDescription = label }) {
        Box(contentAlignment = Alignment.Center) { Text(emoji, fontSize = 30.sp) }
    }
}

@Composable
fun StarProgress(done: Int, total: Int, modifier: Modifier = Modifier) {
    // Up to 25 stars shown; with more steps each star stands for several.
    val shown = total.coerceAtMost(25)
    val filled = if (total == 0) 0 else (done * shown) / total
    Row(modifier.clearAndSetSemantics { contentDescription = "Game progress: $done of $total" }) {
        repeat(shown) { i -> Text(if (i < filled) "⭐" else "☆", fontSize = 18.sp, color = Palette.accent) }
    }
}

/** ENG-06/07: the same practice prompt in every game. */
@Composable
fun PracticePrompt(app: AppState, host: GameHostState, p: PromptRequest, profile: Profile, scored: Boolean, calm: Boolean) {
    var ready by remember(p.key) { mutableStateOf(false) }
    val zoom = remember(p.key) { Animatable(if (calm) 1f else 0.2f) }
    val item = p.item
    val listen = item.promptMode == PromptMode.LISTEN_AND_COPY
    fun playModel(then: (() -> Unit)? = null) {
        host.modelPlayed = true
        app.voice.speak(item.display, then)
    }
    LaunchedEffect(p.key) {
        if (!calm) zoom.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
        if (listen) {
            var done = false
            playModel { done = true }
            var waited = 0
            while (!done && waited < 8000) { delay(100); waited += 100 }
            delay(1000) // ENG-07: active 1 s after the model ends
        } else {
            delay(1500) // or 1.5 s after the picture appears in "Say it yourself"
        }
        ready = true
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.scale(zoom.value).clip(RoundedCornerShape(32.dp)).background(Color.White).padding(24.dp).widthIn(min = 300.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(item.image, fontSize = 120.sp, modifier = Modifier.semantics { contentDescription = item.word })
            if (profile.settings.writtenWord || item.level == Level.SENTENCE) {
                Text(item.display, fontSize = 26.sp, textAlign = TextAlign.Center, color = Palette.ink)
            }
            host.runner.repetitionLabel?.let { label ->
                val (n, of) = label.split('/').map(String::toInt)
                Row(Modifier.clearAndSetSemantics { contentDescription = "Say it $n of $of" }) { repeat(of) { i -> Text(if (i < n - 1) "🟢" else if (i == n - 1) "🔵" else "⚪", fontSize = 22.sp) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(S.sayIt, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Palette.primary, modifier = Modifier.bounce(calm))
                Spacer(Modifier.width(16.dp))
                Surface(onClick = { playModel() }, shape = CircleShape, color = Palette.accent, modifier = Modifier.size(64.dp).semantics { contentDescription = "Hear it again" }) {
                    Box(contentAlignment = Alignment.Center) { Text("👂", fontSize = 32.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (!scored) {
                // SCR-04: with adult scoring on, the child's button is hidden and the game waits for the adult.
                BigButton(p.actionLabel, p.actionEmoji, { if (ready) host.complete(Result.UNSCORED, CompletedBy.CHILD_TAP) }, enabled = ready, color = Palette.correct, height = 88.dp)
            }
            if (host.retryOffer) {
                LaunchedEffect(p.key, host.retryOffer) { delay(3000); if (host.retryOffer) host.closeStep(p) }
                Row(Modifier.padding(top = 8.dp)) {
                    AssistChip(onClick = { host.retry() }, label = { Text("🔁 Try again", fontSize = 18.sp) })
                    Spacer(Modifier.width(8.dp))
                    AssistChip(onClick = { host.closeStep(p) }, label = { Text("Next ▶", fontSize = 18.sp) })
                }
            }
        }
    }
}

/** SCR-02: on the left or right edge, three buttons at least 64 points tall, each with icon, word and colour. */
@Composable
fun ScoringBar(app: AppState, host: GameHostState, mode: ScoringMode) {
    var undo by remember { mutableStateOf(false) }
    val active = host.prompt != null && !host.retryOffer
    Column(Modifier.width(150.dp).fillMaxHeight().background(Color(0xFFEDEFF2)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Adult scoring", fontSize = 13.sp, color = Palette.muted)
        ScoreButton("✔", "Correct", Palette.correct, active) { host.complete(Result.CORRECT, CompletedBy.ADULT_SCORE) }
        if (mode == ScoringMode.THREE) ScoreButton("🤝", "With help", Palette.help, active) { host.complete(Result.WITH_HELP, CompletedBy.ADULT_SCORE) }
        ScoreButton("↻", "Not yet", Palette.notYet, active) { host.complete(Result.NOT_YET, CompletedBy.ADULT_SCORE) }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { host.complete(Result.SKIPPED, CompletedBy.ADULT_SCORE) }, enabled = active, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("⏭ Skip") }
        OutlinedButton(onClick = { undo = true }, enabled = host.runner.lastScored != null, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("↩ Undo") }
    }
    if (undo) {
        val last = host.runner.lastScored
        AlertDialog(
            onDismissRequest = { undo = false },
            title = { Text("Change the last score") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("“${last?.itemText}” was marked ${last?.result?.code?.replace('_', ' ')}.")
                    for ((r, label) in listOfNotNull(Result.CORRECT to "Correct", if (mode == ScoringMode.THREE) Result.WITH_HELP to "With help" else null, Result.NOT_YET to "Not yet", Result.SKIPPED to "Skipped")) {
                        OutlinedButton(onClick = { host.runner.undoLast(r); undo = false }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { undo = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ScoreButton(icon: String, label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, colors = ButtonDefaults.buttonColors(containerColor = color),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp), shape = RoundedCornerShape(16.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(icon, fontSize = 24.sp, color = Color.White)
            Text(label, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

/** GAM-05: spoken rule plus an animated hand demo, replayable from "?". */
@Composable
fun HelpOverlay(gameId: String, calm: Boolean, onClose: () -> Unit) {
    val t = rememberInfiniteTransition(label = "hand")
    val y by t.animateFloat(0f, if (calm) 0f else 30f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "y")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
        Column(Modifier.clip(RoundedCornerShape(32.dp)).background(Color.White).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(GAME_EMOJI.getValue(gameId), fontSize = 80.sp)
                Text("👆", fontSize = 64.sp, modifier = Modifier.offset(y = y.dp))
            }
            Text(S.rules.getValue(gameId), fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
            Spacer(Modifier.height(12.dp))
            BigButton("Got it", "👍", onClose, color = Palette.correct)
        }
    }
}
