package com.example.speechpractice.screens

import androidx.compose.animation.core.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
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
import androidx.compose.ui.draw.alpha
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
import com.example.speechpractice.GROWN_UP
import com.example.speechpractice.GameFinish
import com.example.speechpractice.MAX_PLAYERS
import com.example.speechpractice.Screen
import androidx.compose.ui.platform.LocalContext
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.audio.Mic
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
/** Someone taking turns in a game: a child with their own sounds, or a grown-up joining in. */
class Player(val name: String, val avatar: Avatar?, val guest: Boolean, val item: String? = null)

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
     * [onStep] runs once the step's trial(s) are complete; the game then plays its reaction. [frame] is a sentence to say
     * with the word ("I found a cat.", talking games): it is shown and modelled instead of the word, and the trial still
     * records the word.
     */
    fun prompt(item: PracticeItem? = null, actionLabel: String = "I said it!", actionEmoji: String = "ic:check", frame: String? = null, onStep: (PracticeItem) -> Unit) =
        host.showPrompt(item, actionLabel, actionEmoji, onStep, frame = frame)

    /** Sound Tower: the next tower for the player whose turn it is, or null when there are no words. */
    fun nextTower(): TowerPlan? = host.nextTower()
    /** The player whose turn it is now (an index into [players]). */
    val playerNow: Int get() = host.runner.seatIndex

    /** A listening step inside a talking game (Sound Tower): the app says [item] and the player picks the sound from [choices]. */
    fun listen(item: PracticeItem, choices: List<String>, onStep: (PracticeItem) -> Unit) =
        host.showPrompt(item, "", "", onStep, choices = choices)

    fun drawBoard(n: Int): List<PracticeItem> = host.runner.drawBoard(n).also { b -> Media.preload(b.map { it.image }) }
    /** Words for the player whose turn it is to choose between. */
    fun drawForTurn(n: Int): List<PracticeItem> = host.runner.drawForTurn(n).also { b -> Media.preload(b.map { it.image }) }
    /** Hands the go to the next player (silly sentences: a go is a whole sentence). */
    fun passTurn() { host.runner.endTurn(); host.turn = host.runner.seatIndex }
    val isGroup: Boolean get() = host.isGroup
    /** True in a listening game, where the player picks the sound they hear instead of saying the word. */
    val listening: Boolean get() = host.listening != null
    /** For the few games that keep something between sessions (the caterpillar) or need the word list's categories. */
    val app: AppState get() = host.app
    val profile: Profile get() = host.profile
    /** Everyone taking turns, in seat order. */
    val players: List<Player> get() = host.players
    /** Whose turn it is now (an index into [players]). */
    val turn: Int get() = host.turn
    /** Who took the step that has just finished (the turn may already have moved on to the next player). */
    val stepPlayer: Int get() = host.stepPlayer
    fun name(i: Int): String = host.players[i.coerceIn(0, host.players.lastIndex)].name
    /** How many steps fill the row of stars, and how many are filled, when a game counts something other than words said. */
    var goal: Int get() = host.goal; set(v) { host.goal = v }
    var shown: Int? get() = host.shown; set(v) { host.shown = v }
    /** Open-ended games (Pairs, the caterpillar) decide for themselves when they are over. */
    fun finishNow() = host.finishNow()

    /** The game calls this when its ending animation has finished. */
    fun ended() = host.endGame(finished = true)
    /** Straight back to the child's home screen, skipping the reward screen (the stars and stickers are still given). */
    fun home() = host.goHome()
    /** True when a grown-up is scoring this game. */
    val scored: Boolean get() = host.runner.session.scored

    fun effect(e: Effect) = host.app.voice.effect(e)
    fun say(text: String) = host.app.voice.speak(text)
    /** Says a line and waits until it has been said in full (or [atMost] ms have passed), so the next thing never talks over it. */
    suspend fun sayAndWait(text: String, atMost: Long = 9000) {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        host.app.voice.speak(text) { done.complete(Unit) }
        kotlinx.coroutines.withTimeoutOrNull(atMost) { done.await() }
    }
}

/** One Sound Tower: the listening step (the word, and the sounds to pick from), then the talking floors, lowest first. */
class TowerPlan(val listen: PracticeItem?, val choices: List<String>, val floors: List<PracticeItem>)

data class PromptRequest(
    val item: PracticeItem, val actionLabel: String, val actionEmoji: String, val onStep: (PracticeItem) -> Unit, val shownAt: Long, val key: Int,
    /** A new word zooms in first; repeats and retries stay docked at the side. */
    val intro: Boolean = true,
    /** A sentence said with the word in a talking game ("I found a cat."), shown and modelled instead of the word. */
    val frame: String? = null,
    /** Set for a listening step in a talking game: the sounds to pick from. */
    val choices: List<String>? = null,
)

class GameHostState(val app: AppState, val runner: SessionRunner, val profile: Profile, val players: List<Player>, private val onEnd: (Boolean) -> Unit) {
    /** Whose turn it is (an index into [players]). */
    var turn by mutableIntStateOf(0)
    /** Set in a listening game: the grown-up's choice of sounds to compare. Null in a talking game. */
    var listening: ListeningPlan? = null
    /** Whether listening answers go into progress, from the grown-up's listening settings (for Sound Tower's listening step). */
    var listenSave = true
    /** True while the card asks which sound the player hears. */
    val listeningStep: Boolean get() = listening != null || prompt?.choices != null
    var stepPlayer = 0; private set
    var goal by mutableIntStateOf(runner.steps)
    var shown by mutableStateOf<Int?>(null)
    fun finishNow() { runner.finishNow(); ending = true }
    val isGroup: Boolean get() = players.size > 1
    val currentPlayer: Player get() = players[turn.coerceAtMost(players.lastIndex)]
    /** True when this turn is not scored or logged: a grown-up joining in, or a card from another child's sounds. */
    val freeTurn: Boolean get() = !runner.turnIsLogged
    /** In these games the player makes their move after saying the word, so the turn banner changes with the next word. */
    private val movesAfterWord = runner.session.gameId in setOf("ladder", "rocket")
    var prompt by mutableStateOf<PromptRequest?>(null)
    var stepsDone by mutableIntStateOf(0)
    var retryOffer by mutableStateOf(false)
    /** The child's own check of their recording for the word on screen (Update Brief 4, 2.3), kept with the trial. */
    var selfCheck by mutableStateOf(SelfCheck.NONE)
    /** Pictures of the words said so far, in order, for the end screen ("Look at all the words you said!"). */
    val said = ArrayList<String>()
    var modelPlayed = false
    private var keys = 0
    private var ending = false

    fun showPrompt(item: PracticeItem?, label: String, emoji: String, onStep: (PracticeItem) -> Unit, frame: String? = null, choices: List<String>? = null) {
        if (runner.isFinished || ending) return
        val it2 = if (item != null) { runner.present(item); item } else runner.currentOrNext()
        turn = runner.seatIndex
        modelPlayed = false
        selfCheck = SelfCheck.NONE
        prompt = PromptRequest(it2, label, emoji, onStep, System.currentTimeMillis(), ++keys, frame = frame, choices = choices)
    }

    /** Listening games: the player picked the right sound. [firstTry] is false if they needed another listen first. */
    fun completeListening(firstTry: Boolean) {
        val p = prompt ?: return
        if (!listeningStep) return
        if (runner.completeListening(firstTry, listening?.save ?: listenSave, p.shownAt)) closeStep(p)
    }

    fun complete(result: Result, by: CompletedBy) {
        val p = prompt ?: return
        if (listeningStep) {
            // A grown-up scoring a listening game: the same buttons as for talking, and the score is always saved (Undo can
            // change it). A grown-up's own go is not scored: picking the sound moves it on, as without scoring.
            if (by != CompletedBy.ADULT_SCORE) { completeListening(true); return }
            if (freeTurn) return
            if (runner.completeListening(result, CompletedBy.ADULT_SCORE, save = true, presentedAt = p.shownAt)) {
                app.voice.effect(Effect.POP)
                closeStep(p)
            }
            return
        }
        if (freeTurn) {
            // Said, but nobody's practice: the player's own button or any of the grown-up's buttons moves the game on.
            if ((by != CompletedBy.CHILD_TAP && by != CompletedBy.ADULT_SCORE) || !runner.completeUnlogged()) return
            app.voice.effect(Effect.POP)
            closeStep(p)
            return
        }
        val out = runner.complete(result, by, modelPlayed, p.shownAt, selfCheck)
        selfCheck = SelfCheck.NONE
        app.voice.effect(Effect.POP) // SCR-06: the same positive reaction whatever the score
        if (out.repeatSameItem) {
            modelPlayed = false
            prompt = p.copy(shownAt = System.currentTimeMillis(), key = ++keys, intro = false)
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
        stepPlayer = turn
        if (!movesAfterWord) turn = runner.seatIndex
        if (p.item.image !in said) said.add(p.item.image)
        p.onStep(p.item)
        if (runner.isFinished) ending = true
    }

    fun retry() {
        val p = prompt ?: return
        runner.requestRetry() ?: return
        retryOffer = false
        modelPlayed = false
        selfCheck = SelfCheck.NONE
        prompt = p.copy(shownAt = System.currentTimeMillis(), key = ++keys, intro = false)
    }

    /** Sound Tower: a word from the list of the player whose turn it is, climbed through the levels (see [TowerRules]). */
    fun nextTower(): TowerPlan? {
        val seq = runner.seat.sequencer
        if (runner.isFinished || seq.isEmpty) return null
        val drawn = seq.next()
        val target = seq.targets.firstOrNull { it.id == drawn.targetId } ?: return null
        val random = kotlin.random.Random.Default
        val base = TowerRules.baseWord(app.engine, target, drawn, runner.seat.profile.ageBand, random)
        val listen = TowerRules.listenStep(app.pack, target, base, random)
        return TowerPlan(listen?.first, listen?.second ?: emptyList(), TowerRules.floors(app.engine, app.pack, target, base, random))
    }

    /** True when the word on the card is a built-in word an adult could hide (not a sound card or one of their own words). */
    val canHideWord: Boolean get() = prompt?.item?.itemId != null && !freeTurn && runner.seat.sequencer.poolSize > 1

    /** An adult hid the word from the card: it is saved as hidden for this sound, skipped now and not shown again. */
    fun hideCurrentWord() {
        val p = prompt ?: return
        val id = p.item.itemId ?: return
        if (!runner.hideCurrentItem()) return
        app.repo.targets(runner.seat.profile.id).firstOrNull { it.id == p.item.targetId }?.let { app.repo.saveTarget(it.copy(hiddenItemIds = it.hiddenItemIds + id)) }
        var out = runner.complete(Result.SKIPPED, CompletedBy.ADULT_SCORE, modelPlayed, p.shownAt)
        while (out.repeatSameItem) out = runner.complete(Result.SKIPPED, CompletedBy.ADULT_SCORE, modelPlayed, p.shownAt)
        closeStep(p)
    }

    var ended = false; private set
    fun endGame(finished: Boolean) {
        if (ended) return
        ended = true
        onEnd(finished)
    }

    /** Leaves for the home screen. A game that is already over (the caterpillar with its tail on) still counts as finished. */
    fun goHome() {
        if (ended) return
        ended = true
        quitToHub(app, this, finished = runner.isFinished)
    }
}

@Composable
fun GameScreen(app: AppState, profileId: String, gameId: String, scored: Boolean) {
    val saved = remember { app.repo.profile(profileId) } ?: run { app.home(); return }
    // Listening games use the sounds the grown-up chose to compare. With scoring on, the game stays a listening game and
    // the grown-up scores each answer with the usual buttons.
    val plan = remember { ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(profileId))) }
    val listenSeq = remember {
        if (plan.ready && gameId in ListeningRules.games && app.repo.setting(ListeningRules.modeKey(profileId, gameId)) == "listen")
            app.engine.sequencer(ListeningRules.targets(plan, profileId, System.currentTimeMillis()), saved.ageBand, emptyList(), theme = saved.theme).takeIf { !it.isEmpty }
        else null
    }
    val listening = listenSeq != null
    // In a listening game each word is heard once: there is nothing to say three times. In Sound Tower each floor is said
    // once, as the climb already says the word at every level.
    val oneEach = listening || gameId == "tower"
    val profile = remember { if (oneEach) saved.copy(settings = saved.settings.copy(repetitions = 1)) else saved }
    val reward = remember { app.repo.rewards(profileId) }
    val targets = remember { app.repo.targets(profileId).filter { it.active } }
    val custom = remember { app.repo.customItems(profileId) }
    val calm = app.calm(profile)
    val scope = rememberCoroutineScope()

    val host = remember {
        val seq = listenSeq ?: app.engine.sequencer(targets, profile.ageBand, custom, theme = profile.theme)
        if (seq.isEmpty) null else {
            // Seats: this child first, then anyone chosen on the "Who's playing?" row (other children, or a grown-up joining in).
            val seats = arrayListOf(Seat(profile, seq))
            val players = arrayListOf(Player(profile.nickname, app.avatar(profile.avatarId), guest = false, item = reward.equippedItem))
            for (other in app.party(profileId)) {
                if (seats.size >= MAX_PLAYERS) break
                if (other == GROWN_UP) {
                    seats.add(Seat(profile, seq, guest = true))
                    players.add(Player("Grown-up", null, guest = true))
                } else {
                    val theirs = app.repo.profile(other) ?: continue
                    if (seats.any { !it.guest && it.profile.id == theirs.id }) continue
                    val p = if (oneEach) theirs.copy(settings = theirs.settings.copy(repetitions = 1)) else theirs
                    // In a listening game another child listens for their own chosen sounds, or this child's if they have none.
                    val s = if (listening) {
                        val own = ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(p.id)))
                        app.engine.sequencer(ListeningRules.targets(if (own.ready) own else plan, p.id, System.currentTimeMillis()), p.ageBand, emptyList(), theme = p.theme)
                    } else app.engine.sequencer(app.repo.targets(p.id).filter { it.active }, p.ageBand, app.repo.customItems(p.id), theme = p.theme)
                    if (s.isEmpty) continue
                    seats.add(Seat(p, s))
                    players.add(Player(p.nickname, app.avatar(p.avatarId), guest = false, item = app.repo.rewards(p.id).equippedItem))
                }
            }
            // Describe and find takes two: a child on their own gets a grown-up joining in (Update Brief 4, 2.7).
            if (TalkingGames.needsPartner(gameId, seats.size)) {
                seats.add(Seat(profile, seq, guest = true))
                players.add(Player("Grown-up", null, guest = true))
            }
            val session = Session(
                id = app.repo.newId(), gameId = gameId, themeId = "$gameId-${reward.currentWorld % 3}", startedAt = System.currentTimeMillis(),
                scored = scored, scoringMode = profile.settings.scoringButtons, appVersion = app.appVersion, contentVersion = app.pack.version,
                players = seats.filter { !it.guest }.map { it.profile.id },
            )
            app.repo.startSession(session)
            val runner = SessionRunner(session, seats, app.repo, tzOffsetMin = { app.tzOffsetMin() }, newId = app.repo::newId)
            // Pairs: two cards each turn, and the game runs until the board is empty.
            if (gameId == "pairs") { runner.stepsPerTurn = 2; runner.openEnded = true }
            if (gameId == "sentences") runner.stepsPerTurn = 9999
            // Sound Tower: a whole tower each turn, and the game says when it is over (after a tower, never half-way up).
            if (gameId == "tower") { runner.stepsPerTurn = 9999; runner.openEnded = true }
            // Caterpillar: it grows until the child gives it a tail.
            if (gameId == "caterpillar") runner.openEnded = true
            lateinit var h: GameHostState
            h = GameHostState(app, runner, profile, players) { finished -> finishGame(app, h, finished) }
            if (listening) h.listening = plan
            h.listenSave = plan.save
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
    // The "First, then" board comes before everything else, the first-time "how to play" card included (Update Brief 4, 2.9).
    var board by remember { mutableStateOf(profile.settings.firstThen) }
    // Listen first (Update Brief 4, 2.8), after the board: words to hear for each child here whose targets have it on,
    // unless they heard it in the last 20 minutes. Talking games only.
    val hearing = remember {
        if (listening) emptyList<String>() to emptyList<PackItem>() else {
            val now = System.currentTimeMillis()
            val due = host.runner.session.players.filter { ListenFirst.due(app.repo.setting(ListenFirst.heardKey(it))?.toLongOrNull(), now) }
            val theirs = due.flatMap { id -> app.repo.targets(id).filter { it.active } }
            due.filter { id -> theirs.any { it.profileId == id && it.listenFirst } } to ListenFirst.words(app.pack, app.engine, theirs, profile.ageBand)
        }
    }
    var hear by remember { mutableStateOf(hearing.second.isNotEmpty()) }
    LaunchedEffect(Unit) { app.applyVolumes(profile) }
    LaunchedEffect(help, board, hear) {
        if (help && !board && !hear) {
            app.voice.speak(S.rules.getValue(gameId))
            app.repo.setSetting(Settings.seenGame(profileId, gameId), "1")
        }
    }
    // Safety net in case a game's ending never reports back. Long, because the child may still be taking their last turn.
    LaunchedEffect(host.stepsDone) {
        if (host.runner.isFinished) { delay(45_000); host.endGame(finished = true) }
    }
    val gated = rememberGated(app)
    // Handover notes (Update Brief 4, 3.2): each playing child's pinned notes, on the scoring screen until dismissed for
    // this session. After the "First, then" board, listen first and the first-time "how to play" card.
    val handover = remember {
        Handover.forSession(scored, host.runner.session.players.map { id -> (app.repo.profile(id)?.nickname ?: "") to app.repo.handoverNotes(id) })
    }
    var noteOpen by remember { mutableStateOf(handover.isNotEmpty()) }
    // Coaching card for the grown-up (Update Brief 4, 1.3): the sound, and whether it opened by itself.
    var coaching by remember { mutableStateOf(app.coachOnOpen?.let { it to false }.also { app.coachOnOpen = null }) }
    var lastSound by remember { mutableStateOf(targets.firstOrNull()?.soundId) }
    LaunchedEffect(host.prompt?.key, help, board, hear, noteOpen) {
        val p = host.prompt ?: return@LaunchedEffect
        if (host.listening != null) return@LaunchedEffect
        lastSound = p.item.soundId
        // By itself just before the grown-up scores a sound for the first time (after the first-time "how to play" card).
        if (!scored || help || board || hear || noteOpen || host.freeTurn || coaching != null) return@LaunchedEffect
        if (Coaching.showAutomatically(app.pack, p.item.soundId, app.coachingAutomatic(), app.coachingShown(p.item.soundId))) coaching = p.item.soundId to true
    }
    val onHelp: (() -> Unit)? = if (host.listening == null && app.pack.coachingCards.isNotEmpty()) {
        { (host.prompt?.item?.soundId ?: lastSound)?.let { coaching = it to false } }
    } else null

    val barLeft = app.barOnLeft
    // Held upright, the word card sits under the game and the grown-up's buttons run along the bottom.
    val upright = isUpright()
    val play: @Composable (Modifier, Boolean) -> Unit = { mod, below ->
        BoxWithConstraints(mod) {
            // The word card lives in a panel at the side (or underneath when upright), so the game stays in view while a word is up.
            val dock = if (below) (maxHeight * 0.32f).coerceIn(240.dp, 340.dp) else (maxWidth * 0.27f).coerceIn(if (scored) 156.dp else 172.dp, 230.dp)
            val gameW = if (below) maxWidth else (maxWidth - dock).coerceAtLeast(80.dp)
            if (below) Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().consumeWindowInsets(WindowInsets.navigationBars)) { GAMES.getValue(gameId).invoke(controller) }
                DockIdle(host, calm, Modifier.height(dock).fillMaxWidth(), below = true)
            } else Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) { GAMES.getValue(gameId).invoke(controller) }
                DockIdle(host, calm, Modifier.width(dock).fillMaxHeight())
            }
            host.prompt?.let { p ->
                key(p.key) {
                    if (host.listening != null || p.choices != null) ListeningPrompt(app, host, p, calm, dock, below, scored)
                    else PracticePrompt(app, host, p, profile, scored, calm, dock, gated, below)
                }
            }
            // GAM-04 shell: pause in a corner and progress as a row of stars, never numbers.
            // Drawn above the word card so pausing and going home always work, even while a word is showing.
            Row(Modifier.width(gameW).systemBarsPadding().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundButton("pause", "Pause", { paused = true })
                RoundButton("help", "How to play", { help = true })
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { StarProgress(host.shown ?: host.stepsDone, host.goal, star = if (below && gameW < 420.dp) 12.dp else 17.dp) }
            }
            if (help && !board && !hear) HelpOverlay(gameId, calm) { help = false; app.voice.stop() }
            else if (noteOpen && !board && !hear) HandoverCard(handover) { noteOpen = false }
            if (paused) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { paused = false }, contentAlignment = Alignment.Center) {
                Column(Modifier.padding(horizontal = 12.dp).widthIn(max = 360.dp).card(32.dp).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Paused", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                    BigButton("Keep playing", "ic:play", { paused = false }, Modifier.fillMaxWidth(), color = Theme.brand, height = 60.dp)
                    BigButton("Home", "ic:home", { paused = false; scope.launch { quitToHub(app, host) } }, Modifier.fillMaxWidth(), color = Theme.sky, height = 60.dp)
                    BigButton("Finish now", "ic:flag", { paused = false; host.endGame(finished = false) }, Modifier.fillMaxWidth(), height = 60.dp)
                }
            }
        }
    }
    // Held upright, the grown-up's buttons run along the top or the bottom, whichever was chosen.
    if (upright) Column(Modifier.fillMaxSize().background(Theme.cream)) {
        if (scored && barLeft) ScoringBar(app, host, profile.settings.scoringButtons, wide = true, top = true, onHelp = onHelp)
        play(Modifier.weight(1f).fillMaxWidth(), true)
        if (scored && !barLeft) ScoringBar(app, host, profile.settings.scoringButtons, wide = true, onHelp = onHelp)
    } else Row(Modifier.fillMaxSize().background(Theme.cream)) {
        if (scored && barLeft) ScoringBar(app, host, profile.settings.scoringButtons, onHelp = onHelp)
        play(Modifier.weight(1f).fillMaxHeight(), false)
        if (scored && !barLeft) ScoringBar(app, host, profile.settings.scoringButtons, onHelp = onHelp)
    }
    if (board) FirstThenBoard(app, gameId, profile) { board = false; app.voice.stop() }
    else if (hear) ListenFirstOverlay(app, hearing.second, calm) {
        hear = false
        // Heard (or skipped by a grown-up): not again for these children for a while, so "Again" goes straight in.
        val now = System.currentTimeMillis().toString()
        for (id in hearing.first) app.repo.setSetting(ListenFirst.heardKey(id), now)
    }
    gated.Host()
    // The game waits underneath while the card is open.
    coaching?.let { (sound, automatic) -> CoachingDialog(app, sound, automatic) { coaching = null } }
}

/** Quitting keeps the trials already done (GAM-04). */
private fun quitToHub(app: AppState, host: GameHostState, finished: Boolean = false) {
    app.voice.stop()
    app.repo.endSession(host.runner.session.id, if (finished) "finished" else "quit")
    applyRewards(app, host, finished)
    app.changed()
    app.back()
}

/**
 * Stars, stickers and the daily goal for every child who played, each from their own words. Returns the result for the
 * child whose game it is, for the reward screen.
 */
private fun applyRewards(app: AppState, host: GameHostState, finished: Boolean): RewardRules.GameReward {
    var mine: RewardRules.GameReward? = null
    for (id in host.runner.session.players) {
        val p = (if (id == host.profile.id) host.profile else app.repo.profile(id)) ?: continue
        val before = app.repo.rewards(id)
        val today = app.repo.trialsSince(id, app.startOfTodayMs())
        val res = app.rewards.applyGame(before, host.runner.countedFor(id), finished, today, p.settings.dailyGoal, app.today())
        app.repo.saveRewards(res.state)
        if (id == host.profile.id) mine = res
    }
    return mine ?: app.rewards.applyGame(app.repo.rewards(host.profile.id), 0, false, 0, host.profile.settings.dailyGoal, app.today())
}

private fun finishGame(app: AppState, host: GameHostState, finishedAllTrials: Boolean) {
    app.voice.stop()
    val finished = finishedAllTrials && host.runner.isFinished
    app.repo.endSession(host.runner.session.id, if (finished) "finished" else "quit")
    val res = applyRewards(app, host, finished)
    app.changed()
    app.replace(
        Screen.Reward(
            host.profile.id,
            GameFinish(
                host.runner.session.id, host.runner.session.gameId, host.runner.countedTrials, finished, host.runner.session.scored,
                host.runner.summary(), res.sticker, res.goalSticker, res.newWorld, res.goalSticker != null, host.said.toList(),
            ),
        ),
    )
}

@Composable
fun StarProgress(done: Int, total: Int, modifier: Modifier = Modifier, star: Dp = 17.dp) {
    // One star for every word, so a star fills each time a word is practised. More than twelve go on two rows. A very
    // long game shows the count and ten stars that fill and start again.
    val few = total <= 30
    val shown = if (few) total.coerceAtLeast(1) else 10
    val filled = if (few) done.coerceAtMost(shown) else if (done > 0 && done % 10 == 0) 10 else done % 10
    val perRow = if (shown > 12) (shown + 1) / 2 else shown
    val size = if (shown > 12) minOf(star, 11.dp) else star
    Row(
        modifier.shadow(4.dp, CircleShape).background(Color.White.copy(alpha = 0.92f), CircleShape).padding(horizontal = 12.dp, vertical = if (shown > 12) 6.dp else 10.dp)
            .clearAndSetSemantics { contentDescription = "Game progress: $done of $total" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!few) Text("$done", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Theme.ink)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            for (r in 0 until (shown + perRow - 1) / perRow) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in r * perRow until minOf((r + 1) * perRow, shown)) Star(size, filled = i < filled)
            }
        }
    }
}

/** The side panel between words: Pip waits there, so the panel never jumps in and out. */
@Composable
fun DockIdle(host: GameHostState, calm: Boolean, modifier: Modifier = Modifier, below: Boolean = false) {
    Box(
        modifier.background(Theme.cream).drawBehind { drawRect(Theme.line, size = if (below) Size(size.width, 1.dp.toPx()) else Size(1.dp.toPx(), size.height)) }
            .then(if (below) Modifier.navigationBarsPadding() else Modifier.systemBarsPadding()),
        contentAlignment = Alignment.Center,
    ) {
        if (host.prompt == null) {
            val done = host.runner.isFinished
            Flow(below, spacing = if (below) 14.dp else 6.dp) {
                if (host.isGroup && !done) TurnBanner(host.currentPlayer)
                Pip(if (done) "cheer" else "wave", if (host.isGroup) 84.dp else 110.dp, calm)
                Text(if (done) "You did it!" else "Your go!", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Theme.brand)
            }
        }
    }
}

/** Whose turn it is, when more than one person is playing: their animal friend and name. */
@Composable
fun TurnBanner(player: Player, modifier: Modifier = Modifier) {
    Row(
        modifier.background(if (player.guest) Theme.inkSoft else Theme.grape, CircleShape).padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
            .clearAndSetSemantics { contentDescription = "${player.name}'s turn" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (player.avatar != null) AvatarBubble(player.avatar, 34.dp)
        else Box(Modifier.size(34.dp).background(Color.White.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(iconFor("person"), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(player.name, fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
    }
}

/**
 * A word picture that acts out its two-word phrase: recoloured for "red", bigger or smaller for "big" and "little",
 * moving for "jumping" or "spinning". Plain words are drawn as they are.
 */
@Composable
fun WordPicture(item: PracticeItem, size: Dp, calm: Boolean, modifier: Modifier = Modifier) {
    val kind = item.effect?.substringBefore(':') ?: ""
    val value = item.effect?.substringAfter(':', "") ?: ""
    val shape = RoundedCornerShape(size * 0.2f)
    val inner = size * 0.86f
    val t = rememberInfiniteTransition(label = "word")
    val swing by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(450, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "swing")
    val turn by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "turn")
    val grown = remember(item) { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(item) { if (!calm) { delay(250); grown.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) } }
    val s = if (calm) 0f else swing
    Box(modifier.size(size).shadow(size * 0.04f, shape).background(Color.White, shape).border(1.dp, Theme.line, shape).clip(shape), contentAlignment = Alignment.Center) {
        when (kind) {
            "color" -> {
                // Greyscale picture with the colour screened over it: white stays white, everything else takes the colour.
                val tint = remember(value) { runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(Theme.coral) }
                val img = remember(item.image) { Media.assetName(item.image)?.let { Media.image(it) } }
                if (img != null) {
                    val grey = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
                    Image(
                        bitmap = img, contentDescription = null, contentScale = ContentScale.Fit, colorFilter = grey,
                        modifier = Modifier.size(inner).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = 0.08f), blendMode = BlendMode.Multiply); drawRect(tint, blendMode = BlendMode.Screen) },
                    )
                } else Picture(item.image, inner)
            }
            "scale" -> {
                val k = value.toFloatOrNull() ?: 1f
                val now = 1f + (k - 1f) * grown.value
                Picture(item.image, inner, Modifier.graphicsLayer { scaleX = now; scaleY = now; transformOrigin = TransformOrigin(0.5f, if (k < 1f) 1f else 0.5f) })
            }
            "anim" -> {
                val px = with(LocalDensity.current) { inner.toPx() }
                val pic = inner * 0.8f
                when (value) {
                    "jump" -> Picture(item.image, pic, Modifier.graphicsLayer { translationY = -px * 0.11f * (s + 0.45f) })
                    "bounce" -> Picture(item.image, pic, Modifier.graphicsLayer { translationY = -px * 0.07f * (s + 0.4f); scaleX = 1f - 0.06f * s; scaleY = 1f + 0.09f * s; transformOrigin = TransformOrigin(0.5f, 1f) })
                    "spin" -> Picture(item.image, pic, Modifier.graphicsLayer { rotationZ = if (calm) 30f else 360f * turn })
                    "wobble" -> Picture(item.image, pic, Modifier.graphicsLayer { rotationZ = 12f * s; transformOrigin = TransformOrigin(0.5f, 1f) })
                    "dance" -> Picture(item.image, pic, Modifier.graphicsLayer { rotationZ = 10f * s; translationX = px * 0.08f * s })
                    "run" -> Picture(item.image, pic, Modifier.graphicsLayer { rotationZ = 8f; translationX = px * 0.2f * s })
                    "fly" -> Picture(item.image, pic, Modifier.graphicsLayer { translationX = px * 0.08f * s; translationY = -px * (0.1f + 0.08f * s) })
                    "fall" -> Picture(item.image, pic, Modifier.graphicsLayer { rotationZ = if (calm) 70f else 100f * turn; translationY = if (calm) 0f else px * (0.4f * turn - 0.2f) })
                    "hide" -> Box(Modifier.size(inner), contentAlignment = Alignment.BottomCenter) {
                        // Peeps out from behind a bush drawn in front of it.
                        Picture(item.image, pic, Modifier.align(Alignment.Center).graphicsLayer { translationY = if (calm) px * 0.3f else px * 0.17f * (s + 1f) })
                        Box(Modifier.offset(y = inner * 0.2f).size(inner, inner * 0.42f)) {
                            repeat(3) { i -> Box(Modifier.offset(x = inner * (0.05f + 0.24f * i)).size(inner * 0.42f).background(Theme.brand, CircleShape)) }
                        }
                    }
                    "sleep" -> Box(Modifier.size(inner), contentAlignment = Alignment.Center) {
                        Picture(item.image, pic, Modifier.graphicsLayer { rotationZ = 80f * grown.value; translationY = px * 0.08f })
                        Text("z z z", fontSize = (size.value * 0.13f).sp, fontWeight = FontWeight.Black, color = Theme.sky,
                            modifier = Modifier.align(Alignment.TopEnd).padding(end = inner * 0.08f).graphicsLayer { translationY = -px * 0.03f * s; alpha = 0.7f + 0.3f * s })
                    }
                    else -> Picture(item.image, pic)
                }
            }
            else -> Picture(item.image, inner)
        }
        if (kind == "sparkle") {
            val spots = listOf(-0.3f to -0.28f, 0.28f to -0.3f, -0.12f to 0.3f, 0.32f to 0.18f, 0.02f to -0.36f)
            spots.forEachIndexed { i, (x, y) ->
                val k = if (calm) 1f else 0.65f + 0.35f * (if (i % 2 == 0) s else -s)
                Box(Modifier.offset(x = size * x, y = size * y).graphicsLayer { scaleX = k; scaleY = k; alpha = 0.5f + 0.5f * k }) { Star(size * (if (i % 2 == 0) 0.16f else 0.11f)) }
            }
        }
        // A small symbol for the carrier phrase ("I can see a…" shows an eye), so the child has a cue for the opener.
        item.stemIcon?.let { icon ->
            Box(Modifier.align(Alignment.TopStart).padding(size * 0.04f).size(size * 0.22f).background(Theme.sky, CircleShape), contentAlignment = Alignment.Center) {
                Icon(iconFor(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.14f))
            }
        }
    }
}

/**
 * The listening version of the word card: the app says a word or a sound, and the player taps the sound they heard.
 * The right sound glows green. A wrong one glows blue, and the word is said again for another go.
 */
@Composable
fun ListeningPrompt(app: AppState, host: GameHostState, p: PromptRequest, calm: Boolean, dock: Dp, below: Boolean = false, scored: Boolean = false) {
    val item = p.item
    val options = remember { p.choices ?: host.listening?.let { ListeningRules.options(it, item.soundId, kotlin.random.Random.Default) } ?: listOf(item.soundId) }
    // With a grown-up scoring, the right sound lights up and waits for their score; otherwise the game moves straight on.
    val waitForScore = scored && !host.freeTurn
    var right by remember { mutableStateOf<String?>(null) }
    var wrong by remember { mutableStateOf<String?>(null) }
    var firstTry by remember { mutableStateOf(true) }
    var again by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Where in the word to listen, shown under the ear.
    val hint = if (item.isSoundCard) "Which sound is it?" else when (item.position) {
        Position.INITIAL -> "Which sound is at the start?"
        Position.MEDIAL -> "Which sound is in the middle?"
        Position.FINAL -> "Which sound is at the end?"
    }

    /** Says the word or sound, after an opening line if there is one. */
    fun say(opener: String? = null) {
        speaking = true
        val done = { speaking = false }
        if (item.isSoundCard) {
            if (opener != null) app.voice.speak(opener) { app.voice.speakSound(item.soundId, item.display, done) }
            else app.voice.speakSound(item.soundId, item.display, done)
        } else app.voice.speak(listOfNotNull(opener, item.display), done)
    }
    fun pick(sound: String) {
        if (right != null || wrong != null) return
        if (sound == item.soundId) {
            right = sound
            app.voice.effect(Effect.STICKER)
            if (!waitForScore) scope.launch { delay(if (calm) 500 else 900); if (host.prompt?.key == p.key) host.completeListening(firstTry) }
        } else {
            wrong = sound
            firstTry = false
            again = true
            app.voice.effect(Effect.TAP)
            say("Let's have another listen.")
            scope.launch { delay(1500); wrong = null }
        }
    }
    LaunchedEffect(Unit) {
        delay(350)
        // Feed the Monster asks for its food by name.
        say(if (host.runner.session.gameId == "monster" && !item.isSoundCard) "The monster wants to eat" else null)
    }

    @Composable
    fun Option(sound: String, side: Dp) {
        val isRight = right == sound
        val isWrong = wrong == sound
        val glow = if (isRight) Color(0xFF2FBF5B) else if (isWrong) Theme.sky else Theme.line
        val grow by animateFloatAsState(if (isRight) 1.08f else 1f, spring(dampingRatio = 0.6f), label = "right")
        Box(
            Modifier.size(side).scale(grow).squish { pick(sound) }
                .shadow(if (isRight || isWrong) 12.dp else 3.dp, RoundedCornerShape(side * 0.26f), ambientColor = glow, spotColor = glow)
                .background(Color.White, RoundedCornerShape(side * 0.26f))
                .border(if (isRight || isWrong) 6.dp else 2.dp, glow, RoundedCornerShape(side * 0.26f))
                .semantics { contentDescription = app.pack.soundById[sound]?.label ?: sound },
            contentAlignment = Alignment.Center,
        ) {
            // Clusters show two examples, one above the other ("sp" / "st"); longer vowels ("igh") a little smaller.
            val symbol = app.pack.symbol(sound)
            val lines = symbol.split(" ")
            val longest = lines.maxOf { it.length }
            val fit = if (lines.size > 1) 0.27f else if (longest >= 3) 0.3f else 0.4f
            Text(lines.joinToString("\n"), fontSize = (side.value * fit).sp, lineHeight = (side.value * fit * 1.05f).sp, fontFamily = Theme.wordFont,
                fontWeight = FontWeight.Bold, color = Theme.ink, maxLines = lines.size, textAlign = TextAlign.Center)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val count = options.size.coerceAtLeast(2)
        val fullW = maxWidth
        val fullH = maxHeight
        val heard: @Composable () -> Unit = {
            if (host.isGroup) TurnBanner(host.currentPlayer)
            Box(Modifier.squish { say() }.scale(if (speaking && !calm) 1.06f else 1f).semantics { contentDescription = "Hear it again" }) {
                if (item.isSoundCard) Box(Modifier.size(78.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(iconFor("ear"), contentDescription = null, tint = Theme.sky, modifier = Modifier.size(44.dp))
                } else PictureCard(item.image, 78.dp)
                Icon(iconFor("speaker"), contentDescription = null, tint = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(30.dp).background(Theme.sky, CircleShape).padding(6.dp))
            }
            Text(if (again) "Let's have another listen" else hint, fontSize = 15.sp, fontWeight = FontWeight.Black, color = if (again) Theme.sky else Theme.brand,
                textAlign = TextAlign.Center, maxLines = 2, lineHeight = 17.sp)
        }
        if (below) Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(dock).navigationBarsPadding().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(0.38f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { heard() }
            // Underneath: the sounds in one row.
            val side = minOf((fullW * 0.58f - 8.dp * (count - 1)) / count, dock - 60.dp, 92.dp).coerceAtLeast(44.dp)
            Row(Modifier.weight(0.62f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { for (o in options) Option(o, side) }
        } else Column(
            Modifier.align(Alignment.TopEnd).width(dock).fillMaxHeight().systemBarsPadding().padding(start = 10.dp, end = 10.dp, top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            heard()
            // At the side: the sounds two to a row.
            val rows = (count + 1) / 2
            val side = minOf((dock - 28.dp) / 2, fullH * 0.5f / rows - 8.dp, 86.dp).coerceAtLeast(44.dp)
            for (pair in options.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (o in pair) Option(o, side) }
        }
    }
}

/**
 * Who is talking, shown on the corner of the word picture: Pip while the app says the word, the child when it is their go,
 * each with a speech bubble that moves while they speak.
 */
@Composable
fun TalkerBadge(bird: Boolean, player: Player, size: Dp, lively: Boolean, recording: Boolean, calm: Boolean, modifier: Modifier = Modifier) {
    val beat = if (lively && !calm) {
        val t = rememberInfiniteTransition(label = "talk")
        val v by t.animateFloat(1f, 1.18f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "beat")
        v
    } else 1f
    Row(modifier.clearAndSetSemantics { contentDescription = if (bird) "Pip is saying the word" else "Your turn to talk" }, verticalAlignment = Alignment.Top) {
        val avatar = player.avatar
        if (bird) Box(Modifier.size(size).shadow(3.dp, CircleShape).background(Color.White, CircleShape)) { Art("pip_wave", Modifier.fillMaxSize()) }
        else if (avatar != null) AvatarBubble(avatar, size, player.item)
        else Box(Modifier.size(size).shadow(3.dp, CircleShape).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(iconFor("person"), contentDescription = null, tint = Theme.sky, modifier = Modifier.size(size * 0.6f))
        }
        Box(
            Modifier.offset(x = -size * 0.1f, y = -size * 0.2f).scale(beat).alpha(if (lively) 1f else 0.55f).size(size * 0.62f)
                .shadow(2.dp, RoundedCornerShape(50, 50, 50, 10)).background(Color.White, RoundedCornerShape(50, 50, 50, 10)),
            contentAlignment = Alignment.Center,
        ) { Icon(iconFor(if (recording) "mic" else "wave"), contentDescription = null, tint = if (bird) Theme.sky else Theme.coral, modifier = Modifier.size(size * 0.36f)) }
    }
}

/**
 * ENG-06/07: the same practice prompt in every game. A new word zooms up in the middle while it is said, then docks in the
 * side panel with "Say it!" and the child's button, leaving the game in view. Tapping the docked picture zooms it again.
 */
@Composable
fun PracticePrompt(app: AppState, host: GameHostState, p: PromptRequest, profile: Profile, scored: Boolean, calm: Boolean, dock: Dp, gated: Gated, below: Boolean = false) {
    var ready by remember { mutableStateOf(false) }
    var big by remember { mutableStateOf(p.intro) }
    var speaking by remember { mutableStateOf(false) }
    val item = p.item
    val listen = item.promptMode == PromptMode.LISTEN_AND_COPY
    // What the child says: the word, or the sentence a talking game asks for ("I found a cat.").
    val line = p.frame ?: item.display
    val sentence = item.level == Level.SENTENCE || p.frame != null
    val showText = profile.settings.writtenWord || sentence
    val context = LocalContext.current
    val mic = remember { Mic(context) }
    DisposableEffect(Unit) { onDispose { mic.cancel() } }
    // The settings of the child whose turn it is. Voice trigger is for independent play only: with scoring on, the grown-up's tap moves the game on.
    val turnSettings = host.runner.seat.profile.settings
    val micAllowed = remember { Mic.allowed(context) }
    val voiceOn = turnSettings.voiceTrigger && !scored && !host.freeTurn && micAllowed
    val recordOn = turnSettings.recordPlayback && !host.freeTurn && micAllowed
    // Child self-check (Update Brief 4, 2.3): after hearing their recording, the child says whether it sounded right.
    val selfCheckOn = ChildSelfCheck.on(turnSettings, recordOn, host.listening != null)
    var asking by remember { mutableStateOf(app.selfCheckOnOpen.also { app.selfCheckOnOpen = false }) }
    var starKey by remember { mutableIntStateOf(0) }

    /** Voice trigger: when the child says something and stops, it counts as pressing their button. Nothing is judged or kept. */
    fun listenForVoice() {
        if (!voiceOn || !ready || host.retryOffer) return
        mic.listen { if (ready && host.prompt?.key == p.key && !host.retryOffer) host.complete(Result.UNSCORED, CompletedBy.VOICE) }
    }
    fun playModel(then: (() -> Unit)? = null) {
        // The microphone is closed while the app talks, so it never mistakes its own voice for the child's.
        val wasListening = mic.state == Mic.State.LISTENING
        mic.stop()
        host.modelPlayed = true
        speaking = true
        val after = { speaking = false; then?.invoke(); if (wasListening) listenForVoice() }
        // A sound on its own is the pure sound, said once.
        if (item.isSoundCard) app.voice.speakSound(item.soundId, item.display, after) else app.voice.speak(line, after)
    }
    /** Pip asks "Did that sound right?" once the child has heard their recording. The voice trigger waits for the answer. */
    fun askSelfCheck() {
        asking = true
        app.voice.speak(ChildSelfCheck.QUESTION)
    }
    /** Thumbs up or try again: a star either way, and the answer goes with the grown-up's score. */
    fun answerSelfCheck(c: SelfCheck) {
        host.selfCheck = c
        asking = false
        starKey++
        app.voice.effect(Effect.SPARKLE)
        listenForVoice()
    }
    /** The record button: one press starts recording, the next stops it and plays it straight back. */
    fun recordPressed() {
        when (mic.state) {
            Mic.State.RECORDING -> mic.stopRecording()
            Mic.State.PLAYING -> mic.stop()
            else -> if (ready) {
                app.voice.stop(); speaking = false
                // A new recording gets a new answer.
                asking = false; host.selfCheck = SelfCheck.NONE
                mic.startRecording { mic.playTake { if (selfCheckOn) askSelfCheck() else listenForVoice() } }
            }
        }
    }
    // Who is talking, at the top left of the picture: Pip while the app says the word, the child while it is their go.
    val showTalker = (turnSettings.voiceTrigger || turnSettings.recordPlayback) && !host.freeTurn && micAllowed
    val talker: @Composable (Dp) -> Unit = { size ->
        if (showTalker && (speaking || ready)) TalkerBadge(
            speaking, host.currentPlayer, size, lively = speaking || mic.state == Mic.State.RECORDING || mic.loud,
            recording = mic.state == Mic.State.RECORDING, calm = calm, modifier = Modifier.offset(x = -size * 0.3f, y = -size * 0.3f),
        )
    }
    LaunchedEffect(Unit) {
        if (listen) {
            var done = false
            playModel { done = true }
            var waited = 0
            while (!done && waited < 8000) { delay(100); waited += 100 }
            if (big) { delay(350); big = false }
            delay(800) // ENG-07: active about 1 s after the model ends
        } else {
            delay(1500) // or 1.5 s after the picture appears in "Say it yourself"
            big = false
        }
        ready = true
        listenForVoice()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullW = maxWidth
        val gameW = if (below) maxWidth else (maxWidth - dock).coerceAtLeast(80.dp)
        val gameH = if (below) (maxHeight - dock).coerceAtLeast(80.dp) else maxHeight
        val bigSide = minOf(gameH * 0.66f, gameW * (if (below) 0.8f else 0.62f), 320.dp).coerceAtLeast(48.dp)
        val small = (if (below) minOf(maxWidth * 0.4f, dock - (if (showText) 120.dp else 80.dp) - (if (host.isGroup) 44.dp else 0.dp))
            else minOf(dock - 28.dp, maxHeight * (if (showText) 0.36f else 0.42f) - (if (host.isGroup) 30.dp else 0.dp))).coerceAtLeast(48.dp)
        // Zoomed: over the game, lightly dimmed. A tap sends it to the side straight away.
        AnimatedVisibility(big, Modifier.width(gameW).height(gameH), enter = if (calm) EnterTransition.None else fadeIn() + scaleIn(initialScale = 0.3f),
            exit = if (calm) ExitTransition.None else fadeOut() + scaleOut(targetScale = 0.3f, transformOrigin = TransformOrigin(1f, 0.5f))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { big = false },
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box { WordPicture(item, bigSide, calm); talker(minOf(bigSide * 0.3f, 84.dp)) }
                    if (showText) Text(line, fontSize = if (sentence) 22.sp else 32.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, color = Theme.ink, maxLines = 2,
                        modifier = Modifier.widthIn(max = gameW * 0.8f).background(Color.White.copy(alpha = 0.92f), CircleShape).padding(horizontal = 14.dp, vertical = 2.dp))
                }
            }
        }
        val picturePart: @Composable () -> Unit = {
            if (host.isGroup) TurnBanner(host.currentPlayer)
            if (!big) {
                Box {
                    WordPicture(item, small, calm, Modifier.squish { big = true; playModel { big = false } }.semantics { contentDescription = item.word })
                    talker((small * 0.42f).coerceIn(34.dp, 56.dp))
                }
                if (showText) Text(line, fontSize = if (sentence) 14.sp else 20.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, color = Theme.ink, maxLines = 2)
            } else {
                Pip("listen", minOf(small, 120.dp), calm)
            }
        }
        val controlsPart: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (big && listen) "Listen!" else S.sayIt, fontSize = 23.sp, fontWeight = FontWeight.Black, color = Theme.brand, maxLines = 1)
                RoundButton("speaker", "Hear it again", { playModel() }, color = Theme.sky, tint = Color.White, size = 46.dp)
            }
            if (recordOn) {
                // Press to start recording, press again to stop. "Listen back" stays until the word is finished.
                val recording = mic.state == Mic.State.RECORDING
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    RoundButton(
                        if (recording) "stop" else "mic", if (recording) "Stop recording" else if (mic.hasTake) "Record again" else "Record",
                        { recordPressed() }, Modifier.scale(if (recording && mic.loud) 1.12f else 1f),
                        color = if (recording) Theme.coral else Color.White, tint = if (recording) Color.White else Theme.coral, size = 62.dp,
                    )
                    if (recording) Text("Press to stop", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Theme.coralText, maxLines = 2)
                    else if (mic.hasTake) BigButton("Listen back", if (mic.state == Mic.State.PLAYING) "ic:speaker" else "ic:ear",
                        { app.voice.stop(); speaking = false; mic.playTake { if (!asking) listenForVoice() } }, Modifier.weight(1f), color = Theme.grape, height = 50.dp, pad = 6.dp)
                }
            }
            // Only a recording opens the question (or the smoke test's screenshot).
            if (asking) {
                Text(ChildSelfCheck.QUESTION, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Theme.brand, textAlign = TextAlign.Center, maxLines = 2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(ChildSelfCheck.YES, "ic:thumb", { answerSelfCheck(SelfCheck.THUMBS_UP) }, Modifier.weight(1f), color = Theme.brand, height = 58.dp, pad = 6.dp)
                    BigButton(ChildSelfCheck.TRY_AGAIN, "ic:ear", { answerSelfCheck(SelfCheck.TRY_AGAIN) }, Modifier.weight(1f), color = Theme.sky, height = 58.dp, pad = 6.dp)
                }
            }
            if (starKey > 0) SelfCheckStar(starKey, calm)
            if (mic.state == Mic.State.LISTENING) {
                // Voice trigger is listening: a small microphone that grows when it hears something.
                Icon(iconFor("mic"), contentDescription = "Listening", tint = if (mic.loud) Theme.coral else Theme.inkSoft,
                    modifier = Modifier.size(18.dp).scale(if (mic.loud) 1.4f else 1f))
            }
            host.runner.repetitionLabel?.let { label ->
                val (n, of) = label.split('/').map(String::toInt)
                Row(Modifier.clearAndSetSemantics { contentDescription = "Say it $n of $of" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(of) { i -> Box(Modifier.size(16.dp).background(if (i < n - 1) Theme.brand else if (i == n - 1) Theme.sun else Theme.line, CircleShape)) }
                }
            }
            if (host.retryOffer) {
                LaunchedEffect(host.retryOffer) { delay(3000); if (host.retryOffer) host.closeStep(p) }
                BigButton("Again", "ic:again", { host.retry() }, Modifier.fillMaxWidth(), color = Theme.sky, height = 44.dp, pad = 8.dp)
                BigButton("Next", "ic:next", { host.closeStep(p) }, Modifier.fillMaxWidth(), height = 44.dp, pad = 8.dp)
            } else if (!scored || host.freeTurn) {
                // SCR-04: with adult scoring on, the child's button is hidden and the game waits for the adult.
                BigButton(p.actionLabel, p.actionEmoji, { if (ready) host.complete(Result.UNSCORED, CompletedBy.CHILD_TAP) }, Modifier.fillMaxWidth(),
                    enabled = ready, color = Theme.brand, height = 62.dp, pad = 8.dp)
            }
        }
        if (below) Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(dock).navigationBarsPadding().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.widthIn(max = fullW * 0.46f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { picturePart() }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { controlsPart() }
        } else Column(
            Modifier.align(Alignment.TopEnd).width(dock).fillMaxHeight().systemBarsPadding().padding(start = 10.dp, end = 10.dp, top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            picturePart()
            controlsPart()
        }
        if (host.canHideWord) {
            // For the grown-up: hide a word the child doesn't know, straight from the card (behind the adult gate).
            Box(Modifier.align(Alignment.BottomEnd).systemBarsPadding().size(48.dp).clip(CircleShape).clickable { gated.run { host.hideCurrentWord() } }
                .semantics { contentDescription = "Grown-ups: hide this word" }, contentAlignment = Alignment.Center) {
                Icon(iconFor("hide"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** The star a child gets for checking their own word, whichever button they pressed. Calm mode shows it without movement. */
@Composable
private fun SelfCheckStar(key: Int, calm: Boolean) {
    var show by remember(key) { mutableStateOf(true) }
    LaunchedEffect(key) { delay(1400); show = false }
    AnimatedVisibility(show, enter = if (calm) EnterTransition.None else fadeIn() + scaleIn(initialScale = 0.2f),
        exit = if (calm) ExitTransition.None else fadeOut() + scaleOut(targetScale = 1.4f)) {
        Icon(iconFor("star"), contentDescription = "A star for checking", tint = Theme.sun, modifier = Modifier.size(52.dp))
    }
}

/** SCR-02: on the left or right edge, three buttons at least 64 points tall, each with icon, word and colour. */
@Composable
fun ScoringBar(app: AppState, host: GameHostState, mode: ScoringMode, wide: Boolean = false, top: Boolean = false, onHelp: (() -> Unit)? = null) {
    var undo by remember { mutableStateOf(false) }
    // Scoring is only for a child's own practice. On a grown-up's turn the buttons fade and rest.
    val active = host.prompt != null && !host.retryOffer && !host.freeTurn
    val scores: @Composable (Modifier) -> Unit = { m ->
        ScoreButton("check", "Correct", Palette.correct, active, m) { host.complete(Result.CORRECT, CompletedBy.ADULT_SCORE) }
        if (mode == ScoringMode.THREE) ScoreButton("thumb", "With help", Palette.help, active, m) { host.complete(Result.WITH_HELP, CompletedBy.ADULT_SCORE) }
        ScoreButton("again", "Not yet", Palette.notYet, active, m) { host.complete(Result.NOT_YET, CompletedBy.ADULT_SCORE) }
    }
    val minis: @Composable (Modifier) -> Unit = { m ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { host.complete(Result.SKIPPED, CompletedBy.ADULT_SCORE) }, enabled = active, contentPadding = PaddingValues(4.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Skip", fontSize = 13.sp) }
            OutlinedButton(onClick = { undo = true }, enabled = host.runner.lastScored != null, contentPadding = PaddingValues(4.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Undo", fontSize = 13.sp) }
            // Held upright there is room for Help beside Skip and Undo; sideways it sits by the "Grown-up" label.
            if (wide && onHelp != null) OutlinedButton(onClick = onHelp, contentPadding = PaddingValues(4.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics { contentDescription = "Help: how to help with this sound" }) { Text("Help", fontSize = 13.sp) }
        }
    }
    if (wide) Row(
        Modifier.fillMaxWidth().background(Color.White).then(if (top) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding()).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        scores(Modifier.weight(1f))
        minis(Modifier.width(if (onHelp != null) 156.dp else 124.dp))
    } else Column(Modifier.width(if (androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600) 150.dp else 118.dp).fillMaxHeight().background(Color.White).systemBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onHelp != null) Row(
            Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp)).clickable(onClick = onHelp)
                .semantics(mergeDescendants = true) { contentDescription = "Help: how to help with this sound" }.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Grown-up", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft)
            Box(Modifier.size(22.dp).background(Theme.brand, CircleShape), contentAlignment = Alignment.Center) {
                Icon(iconFor("help"), contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
        } else Text("Grown-up", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft, modifier = Modifier.align(Alignment.CenterHorizontally))
        scores(Modifier.fillMaxWidth())
        Spacer(Modifier.weight(1f))
        minis(Modifier)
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
private fun ScoreButton(icon: String, label: String, color: Color, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ChunkyBox(onClick, modifier.heightIn(min = 70.dp).semantics { contentDescription = label }, color = color, radius = 18.dp, depth = 4.dp, enabled = enabled) {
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
        val upright = isUpright()
        Flow(!upright, Modifier.padding(16.dp).card(36.dp, Theme.cream).padding(if (upright) 16.dp else 22.dp), spacing = if (upright) 14.dp else 20.dp) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Art("game_$gameId", Modifier.size(if (upright) 150.dp else 180.dp).clip(RoundedCornerShape(30.dp)))
                Icon(iconFor("tap"), contentDescription = null, tint = Color.White, modifier = Modifier.size(60.dp).offset(y = (y - 10f).dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pip("wave", 72.dp, calm)
                    Text(S.rules.getValue(gameId), fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, modifier = Modifier.widthIn(max = 260.dp))
                }
                BigButton("Got it", "ic:thumb", onClose, color = Theme.brand)
            }
        }
    }
}
