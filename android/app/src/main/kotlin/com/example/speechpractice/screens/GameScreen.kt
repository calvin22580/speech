package com.example.speechpractice.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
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
    val avatar: Avatar,
    val item: String?,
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
    fun prompt(item: PracticeItem? = null, actionLabel: String = "I said it!", actionEmoji: String = "ic:check", onStep: (PracticeItem) -> Unit) =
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
        LaunchedEffect(Unit) { app.voice.speak(S.noTargets) }
        Box(Modifier.fillMaxSize().background(Theme.cream), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Pip("listen", 130.dp)
                Text(S.noTargets, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                BigButton("Back", "ic:back", { app.back() })
            }
        }
        return
    }
    val controller = remember { GameController(host.runner.steps, calm, reward.currentWorld % 3, profile.ageBand, app.avatar(profile.avatarId), reward.equippedItem, host) }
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
        if (host.runner.isFinished) { delay(if (calm) 1500 else 5000); host.endGame(finished = true) }
    }

    val barLeft = app.barOnLeft
    Row(Modifier.fillMaxSize().background(Theme.cream)) {
        if (scored && barLeft) ScoringBar(app, host, profile.settings.scoringButtons)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            GAMES.getValue(gameId).invoke(controller)
            // GAM-04 shell: pause in a corner and progress as a row of stars, never numbers.
            Row(Modifier.align(Alignment.TopStart).systemBarsPadding().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundButton("pause", "Pause", { paused = true })
                RoundButton("help", "How to play", { help = true })
            }
            StarProgress(host.stepsDone, host.runner.steps, Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(top = 20.dp))
            host.prompt?.let { p -> PracticePrompt(app, host, p, profile, scored, calm) }
            if (help) HelpOverlay(gameId, calm) { help = false; app.voice.stop() }
            if (paused) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { paused = false }, contentAlignment = Alignment.Center) {
                Column(Modifier.width(360.dp).card(32.dp).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Paused", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                    BigButton("Keep playing", "ic:play", { paused = false }, Modifier.fillMaxWidth(), color = Theme.brand, height = 60.dp)
                    BigButton("Change game", "ic:grid", { paused = false; scope.launch { quitToHub(app, host) } }, Modifier.fillMaxWidth(), color = Theme.sky, height = 60.dp)
                    BigButton("Finish now", "ic:flag", { paused = false; host.endGame(finished = false) }, Modifier.fillMaxWidth(), height = 60.dp)
                }
            }
        }
        if (scored && !barLeft) ScoringBar(app, host, profile.settings.scoringButtons)
    }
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
fun StarProgress(done: Int, total: Int, modifier: Modifier = Modifier) {
    // Up to 20 stars shown; with more steps each star stands for several.
    val shown = total.coerceIn(1, 20)
    val filled = if (total == 0) 0 else (done * shown) / total
    Row(
        modifier.shadow(4.dp, CircleShape).background(Color.White.copy(alpha = 0.92f), CircleShape).padding(horizontal = 14.dp, vertical = 10.dp)
            .clearAndSetSemantics { contentDescription = "Game progress: $done of $total" },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(shown) { i -> Star(18.dp, filled = i < filled) }
    }
}

/** ENG-06/07: the same practice prompt in every game. Picture on the left, "Say it!" and the buttons on the right. */
@Composable
fun PracticePrompt(app: AppState, host: GameHostState, p: PromptRequest, profile: Profile, scored: Boolean, calm: Boolean) {
    var ready by remember(p.key) { mutableStateOf(false) }
    var speaking by remember(p.key) { mutableStateOf(false) }
    val zoom = remember(p.key) { Animatable(if (calm) 1f else 0.2f) }
    val item = p.item
    val listen = item.promptMode == PromptMode.LISTEN_AND_COPY
    fun playModel(then: (() -> Unit)? = null) {
        host.modelPlayed = true
        speaking = true
        app.voice.speak(item.display) { speaking = false; then?.invoke() }
    }
    LaunchedEffect(p.key) {
        if (!calm) zoom.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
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
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, contentAlignment = Alignment.Center) {
        val side = minOf(maxHeight * 0.58f, maxWidth * 0.34f, 300.dp)
        Row(
            Modifier.scale(zoom.value).card(36.dp, Theme.cream).padding(22.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PictureCard(item.image, side, Modifier.squish { playModel() }.semantics { contentDescription = item.word })
                if (profile.settings.writtenWord || item.level == Level.SENTENCE) {
                    Text(item.display, fontSize = if (item.level == Level.SENTENCE) 20.sp else 28.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, color = Theme.ink, maxLines = 2, modifier = Modifier.widthIn(max = side + 60.dp).padding(top = 6.dp))
                }
            }
            Column(Modifier.widthIn(min = 250.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pip(if (speaking) "wave" else "listen", 72.dp, calm)
                    Text(S.sayIt, fontSize = 32.sp, fontWeight = FontWeight.Black, color = Theme.brand, modifier = Modifier.bounce(calm))
                    RoundButton("speaker", "Hear it again", { playModel() }, color = Theme.sky, tint = Color.White)
                }
                host.runner.repetitionLabel?.let { label ->
                    val (n, of) = label.split('/').map(String::toInt)
                    Row(Modifier.clearAndSetSemantics { contentDescription = "Say it $n of $of" }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(of) { i -> Box(Modifier.size(20.dp).background(if (i < n - 1) Theme.brand else if (i == n - 1) Theme.sun else Theme.line, CircleShape)) }
                    }
                }
                if (!scored) {
                    // SCR-04: with adult scoring on, the child's button is hidden and the game waits for the adult.
                    BigButton(p.actionLabel, p.actionEmoji, { if (ready) host.complete(Result.UNSCORED, CompletedBy.CHILD_TAP) }, enabled = ready, color = Theme.brand, height = 80.dp)
                }
                if (host.retryOffer) {
                    LaunchedEffect(p.key, host.retryOffer) { delay(3000); if (host.retryOffer) host.closeStep(p) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton("Again", "ic:again", { host.retry() }, color = Theme.sky, height = 54.dp)
                        BigButton("Next", "ic:next", { host.closeStep(p) }, height = 54.dp)
                    }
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
    Column(Modifier.width(150.dp).fillMaxHeight().background(Color.White).systemBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Grown-up", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft, modifier = Modifier.align(Alignment.CenterHorizontally))
        ScoreButton("check", "Correct", Palette.correct, active) { host.complete(Result.CORRECT, CompletedBy.ADULT_SCORE) }
        if (mode == ScoringMode.THREE) ScoreButton("thumb", "With help", Palette.help, active) { host.complete(Result.WITH_HELP, CompletedBy.ADULT_SCORE) }
        ScoreButton("again", "Not yet", Palette.notYet, active) { host.complete(Result.NOT_YET, CompletedBy.ADULT_SCORE) }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { host.complete(Result.SKIPPED, CompletedBy.ADULT_SCORE) }, enabled = active, contentPadding = PaddingValues(4.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Skip", fontSize = 13.sp) }
            OutlinedButton(onClick = { undo = true }, enabled = host.runner.lastScored != null, contentPadding = PaddingValues(4.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Undo", fontSize = 13.sp) }
        }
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
    ChunkyBox(onClick, Modifier.fillMaxWidth().heightIn(min = 70.dp).semantics { contentDescription = label }, color = color, radius = 18.dp, depth = 4.dp, enabled = enabled) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(iconFor(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            Text(label, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Black)
        }
    }
}

/** GAM-05: spoken rule plus an animated hand demo, replayable from "?". */
@Composable
fun HelpOverlay(gameId: String, calm: Boolean, onClose: () -> Unit) {
    val t = rememberInfiniteTransition(label = "hand")
    val y by t.animateFloat(0f, if (calm) 0f else 20f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "y")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, contentAlignment = Alignment.Center) {
        Row(Modifier.padding(16.dp).card(36.dp, Theme.cream).padding(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Art("game_$gameId", Modifier.size(180.dp).clip(RoundedCornerShape(30.dp)))
                Icon(iconFor("tap"), contentDescription = null, tint = Color.White, modifier = Modifier.size(60.dp).offset(y = (y - 10f).dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pip("wave", 72.dp, calm)
                    Text(S.rules.getValue(gameId), fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, modifier = Modifier.widthIn(max = 300.dp))
                }
                BigButton("Got it", "ic:thumb", onClose, color = Theme.brand)
            }
        }
    }
}
