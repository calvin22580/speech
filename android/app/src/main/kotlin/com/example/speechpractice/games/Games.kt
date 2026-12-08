package com.example.speechpractice.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import com.example.speechpractice.ui.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.screens.GameController
import com.example.speechpractice.screens.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Icon
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Game modules (GAM-01). Adding a game = adding an entry here; the engine, data and reports don't change. */
val GAMES: Map<String, @Composable (GameController) -> Unit> = mapOf(
    "ladder" to { c -> LadderClimb(c) },
    "balloon" to { c -> BalloonPop(c) },
    "monster" to { c -> FeedTheMonster(c) },
    "dig" to { c -> TreasureDig(c) },
    "rocket" to { c -> RocketBuilder(c) },
    "pairs" to { c -> Pairs(c) },
    "hide" to { c -> HideAndSeek(c) },
    "caterpillar" to { c -> CaterpillarGame(c) },
    "sentences" to { c -> SillySentences(c) },
    // Talking games (Update Brief 4, 2.7)
    "busy" to { c -> BusyPicture(c) },
    "box" to { c -> WhatsInTheBox(c) },
    "describe" to { c -> DescribeAndFind(c) },
    "tower" to { c -> SoundTower(c) },
)

/** Space under the pause button and star row. */
internal val TOP_BAR = 84.dp

/** Tablets have far more room, so the fixed sizes in the games grow there rather than sitting small in a big sky. */
@Composable
internal fun big(): Float = if (androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600) 1.6f else 1f

/** Reaction pacing (GAM-06): reactions last 3 seconds or less. */
internal suspend fun pause(c: GameController, ms: Long) = delay(if (c.calm) ms / 3 else ms)

/** The child's animal friend as a playing piece. */
@Composable
internal fun Token(c: GameController, size: Dp, modifier: Modifier = Modifier) = AvatarBubble(c.avatar, size, item = c.item, modifier = modifier)

/** A dice face drawn with dots. */
@Composable
private fun Die(value: Int, size: Dp = 84.dp) {
    val dots = listOf(
        emptyList(), listOf(0.5f to 0.5f), listOf(0.28f to 0.28f, 0.72f to 0.72f), listOf(0.28f to 0.28f, 0.5f to 0.5f, 0.72f to 0.72f),
        listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.28f to 0.72f, 0.72f to 0.72f),
        listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.5f to 0.5f, 0.28f to 0.72f, 0.72f to 0.72f),
        listOf(0.28f to 0.25f, 0.72f to 0.25f, 0.28f to 0.5f, 0.72f to 0.5f, 0.28f to 0.75f, 0.72f to 0.75f),
    )[value.coerceIn(0, 6)]
    Canvas(Modifier.size(size).card(size * 0.22f).semantics { contentDescription = if (value > 0) "Dice: $value" else "Dice" }) {
        for ((x, y) in dots) drawCircle(Theme.coral, radius = this.size.minDimension * 0.09f, center = Offset(this.size.width * x, this.size.height * y))
    }
}

/** Any player's playing piece: a child's animal friend, or a grown-up joining in. */
@Composable
fun PlayerToken(player: Player, size: Dp, modifier: Modifier = Modifier) {
    if (player.avatar != null) AvatarBubble(player.avatar, size, item = player.item, modifier = modifier)
    else Box(modifier.size(size).background(Theme.inkSoft, CircleShape).border(size * 0.07f, Color.White, CircleShape).semantics { contentDescription = player.name }, contentAlignment = Alignment.Center) {
        Icon(iconFor("person"), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
    }
}

/** One player's line in the end-of-game results. */
class ResultRow(val player: Player, val count: Int, val bonus: Int = 0)

/** The end-of-game cheer shown over the board, with the results when the game has some (who won, how many each player found). */
@Composable
internal fun Finale(c: GameController, art: String, modifier: Modifier = Modifier, title: String? = null, rows: List<ResultRow> = emptyList(), icon: String = "star") {
    val compact = title != null || rows.isNotEmpty()
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ConfettiBurst(1, c.calm, 48)
        Column(
            Modifier.padding(horizontal = 10.dp).then(if (compact) Modifier.widthIn(max = 330.dp) else Modifier).panel(36.dp).padding(if (compact) 16.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pip("cheer", if (compact) 84.dp else 130.dp, c.calm)
                Art(art, Modifier.size(if (compact) 92.dp else 150.dp))
            }
            if (title != null) Text(title, fontSize = 21.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center, maxLines = 2)
            for (r in rows) Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${r.player.name}: ${r.count}" + if (r.bonus > 0) ", bonus ${r.bonus}" else "" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayerToken(r.player, 30.dp)
                Text(r.player.name, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, maxLines = 1, modifier = Modifier.weight(1f))
                if (icon == "star") Star(22.dp) else Art(icon, Modifier.size(26.dp))
                Text("${r.count}", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                if (r.bonus > 0) Text("+${r.bonus}", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Theme.grape)
            }
        }
    }
}

/** A short message that pops up over a game (a present, a bonus). */
@Composable
internal fun GameNote(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp).background(Theme.grape, CircleShape).padding(horizontal = 18.dp, vertical = 10.dp))
    }
}

// ------------------------------------------------------------------ 1. Ladder Climb

private enum class LadderPhase { WORD, ROLL, ROLLING, HOP, MOVING, DONE }

@Composable
fun LadderClimb(c: GameController) {
    val count = c.players.size.coerceAtLeast(1)
    // Everyone gets the same number of rolls where they can. One player, picked at random, is steered to the star.
    val turns = remember { List(count) { i -> (c.steps - i + count - 1) / count } }
    val winner = remember { (0 until count).filter { turns[it] > 0 }.randomOrNull() ?: 0 }
    // One plan for each player, all on the same board.
    val plans = remember { LadderPlan.createShared(turns, winner) }
    val plan = plans[0]
    val pos = remember { mutableStateListOf<Int>().apply { repeat(count) { add(0) } } }
    var turn by remember { mutableIntStateOf(0) }
    var die by remember { mutableIntStateOf(6) }
    var hopsLeft by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(LadderPhase.WORD) }
    var idle by remember { mutableIntStateOf(0) }
    var riding by remember { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    var celebrate by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val beat = rememberInfiniteTransition(label = "pulse")
    val pulse by beat.animateFloat(1f, if (c.calm) 1f else 1.13f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "p")
    // Whose counter moves on this turn, and which of their rolls it is.
    val who = turn % count
    val rollIndex = turn / count

    fun land(w: Int, k: Int) {
        val mine = plans[w]
        scope.launch {
            val landed = if (mine.path.isEmpty()) pos[w] else mine.path[k.coerceAtMost(mine.path.lastIndex)]
            if (landed != pos[w]) {
                delay(350)
                if (pos[w] in mine.presents) {
                    // A present: a few squares on, or now and then a square or two back.
                    val d = landed - pos[w]
                    confetti++
                    c.effect(Effect.SPARKLE)
                    c.say("A present!")
                    note = if (d > 0) "A present! Jump on $d!" else "A present! Hop back ${-d}."
                    pause(c, 1100)
                } else c.effect(if (landed > pos[w]) Effect.CLIMB else Effect.SLIDE)
                riding = true
                pos[w] = landed
                delay(if (c.calm) 200 else 900)
                riding = false
                note = null
            }
            if (turn >= c.steps - 1) {
                phase = LadderPhase.DONE
                celebrate = true
                c.effect(Effect.CHEER)
                c.say(if (c.isGroup) "First to the star!" else "You made it to the top!")
                pause(c, if (c.isGroup) 4200 else 2600)
                c.ended()
            } else {
                if (landed >= mine.squares) {
                    // Someone is on the star while the others still have a roll to take.
                    confetti++
                    c.effect(Effect.CHEER)
                    pause(c, 700)
                }
                turn++
            }
        }
    }

    fun hop() {
        if (phase != LadderPhase.HOP || hopsLeft <= 0) return
        hopsLeft--
        pos[who] = minOf(pos[who] + 1, plan.squares)
        c.effect(Effect.STEP)
        if (hopsLeft > 0) { idle++; return }
        phase = LadderPhase.MOVING
        land(who, rollIndex)
    }

    fun roll() {
        if (phase != LadderPhase.ROLL) return
        phase = LadderPhase.ROLLING
        val rolls = plans[who].rolls
        val k = rollIndex
        scope.launch {
            if (!c.calm) repeat(6) { die = Random.nextInt(1, 7); c.effect(Effect.TAP); delay(80) }
            die = if (rolls.isEmpty()) 1 else rolls[k.coerceAtMost(rolls.lastIndex)] // the dice are quietly steered so one player ends on the star
            hopsLeft = die
            c.effect(Effect.DING)
            phase = LadderPhase.HOP
            idle++
        }
    }

    LaunchedEffect(turn) {
        if (turn < c.steps) {
            phase = LadderPhase.WORD
            pause(c, 400)
            c.prompt { phase = LadderPhase.ROLL; idle++ }
        }
    }
    // If nobody taps for a while the game takes the next step itself, so it can never get stuck.
    LaunchedEffect(idle) {
        if (phase == LadderPhase.ROLL || phase == LadderPhase.HOP) {
            delay(9000)
            if (phase == LadderPhase.ROLL) roll() else if (phase == LadderPhase.HOP) hop()
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            val big = big()
            // Upright, the board takes the full width: the die sits above it and the start square below.
            val upright = maxHeight > maxWidth * 1.2f
            // With the grown-up's buttons at the side there is less room, so the die strip slims down and the board grows.
            val tight = !upright && maxWidth < 430.dp
            val dieSize = (if (tight) 62.dp else 78.dp) * big
            val side = if (upright) 0.dp else dieSize + 16.dp
            val head = if (upright) 92.dp * big else 0.dp
            val foot = if (upright) 64.dp * big else 0.dp
            val cols = LadderPlan.columns(plan.squares)
            val rows = (plan.squares + cols - 1) / cols
            // Never below a few points, so a very narrow moment (such as mid-rotation) can't produce a negative size.
            val cell = minOf((maxWidth - side - 12.dp) / cols, (maxHeight - TOP_BAR - head - foot - 12.dp) / rows).coerceAtLeast(6.dp)
            val ox = side + (maxWidth - side - cell * cols) / 2
            val oy = TOP_BAR + head + (maxHeight - TOP_BAR - head - foot - 8.dp - cell * rows) / 2
            fun centre(sq: Int): Pair<Dp, Dp> {
                if (sq <= 0) return if (upright) (ox + cell / 2) to (oy + cell * rows + foot / 2 + 4.dp) else (side / 2 + 4.dp) to (oy + cell * (rows - 0.5f))
                val i = sq - 1
                val r = i / cols
                val k = i % cols
                val col = if (r % 2 == 0) k else cols - 1 - k // the path winds up the board
                return (ox + cell * (col + 0.5f)) to (oy + cell * (rows - 1 - r + 0.5f))
            }
            Box(Modifier.offset(ox - 5.dp, oy - 5.dp).size(cell * cols + 10.dp, cell * rows + 10.dp).background(Theme.worldDeep[c.theme % 3].copy(alpha = 0.5f), RoundedCornerShape(22.dp)))
            for (sq in 1..plan.squares) {
                val (x, y) = centre(sq)
                Box(
                    Modifier.offset(x - cell / 2 + 2.dp, y - cell / 2 + 2.dp).size(cell - 4.dp)
                        .background(if (sq == plan.squares) Theme.sun else Color.White.copy(alpha = if (sq % 2 == 0) 0.94f else 0.76f), RoundedCornerShape(cell * 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (sq == plan.squares) Star(cell * 0.62f)
                    else if (sq in plan.presents) Icon(iconFor("gift"), contentDescription = null, tint = Theme.grape, modifier = Modifier.size(cell * 0.46f))
                }
            }
            // Slides and ladders join the two squares they link, so the child can see where they lead.
            Canvas(Modifier.fillMaxSize()) {
                fun pt(sq: Int): Offset { val (x, y) = centre(sq); return Offset(x.toPx(), y.toPx()) }
                val cp = cell.toPx()
                for ((a, b) in plan.slides) {
                    val from = pt(a)
                    val to = pt(b)
                    val path = Path().apply {
                        moveTo(from.x, from.y)
                        quadraticTo(from.x + (to.x - from.x) * 0.15f, to.y - (to.y - from.y) * 0.1f, to.x, to.y)
                    }
                    drawPath(path, Theme.coral, style = Stroke(width = cp * 0.3f, cap = StrokeCap.Round))
                    drawPath(path, Color.White.copy(alpha = 0.55f), style = Stroke(width = cp * 0.1f, cap = StrokeCap.Round))
                }
                val wood = Color(0xFF9A5A1E)
                for ((a, b) in plan.ladders) {
                    val from = pt(a)
                    val to = pt(b)
                    val dx = to.x - from.x
                    val dy = to.y - from.y
                    val len = maxOf(sqrt(dx * dx + dy * dy), 1f)
                    val width = cp * 0.34f
                    val n = Offset(-dy / len * width / 2, dx / len * width / 2)
                    val stroke = cp * 0.085f
                    drawLine(wood, from + n, to + n, stroke, StrokeCap.Round)
                    drawLine(wood, from - n, to - n, stroke, StrokeCap.Round)
                    val rungs = maxOf((len / (width * 0.9f)).toInt(), 2)
                    for (i in 1 until rungs) {
                        val mid = Offset(from.x + dx * i / rungs, from.y + dy * i / rungs)
                        drawLine(wood, mid + n, mid - n, stroke, StrokeCap.Round)
                    }
                }
            }
            // Everyone's counter. The player whose turn it is sits on top and a little bigger.
            val move: AnimationSpec<Dp> = if (riding) tween(if (c.calm) 200 else 900) else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
            val tokenSize = cell * (if (count > 1) 0.74f else 0.92f)
            for (i in (0 until count).sortedBy { it == who }) key(i) {
                val (px, py) = centre(pos[i])
                val spread = if (count > 1) cell * 0.2f * (i - (count - 1) / 2f) else 0.dp
                val tx by animateDpAsState(px + spread, move, label = "tx")
                val ty by animateDpAsState(py - (if (i == who && count > 1) cell * 0.08f else 0.dp), move, label = "ty")
                val m = Modifier.offset(tx - tokenSize / 2, ty - tokenSize / 2).scale(if (celebrate && i == winner) 1.35f else if (i == who && phase == LadderPhase.HOP) pulse else 1f)
                if (count > 1) PlayerToken(c.players[i], tokenSize, m) else Token(c, tokenSize, m)
            }
            if (phase == LadderPhase.HOP) {
                // The square to hop to next lights up, and that is the one to tap.
                val (nx, ny) = centre(minOf(pos[who] + 1, plan.squares))
                val hit = maxOf(cell, 58.dp)
                Box(
                    Modifier.offset(nx - hit / 2, ny - hit / 2).size(hit).squish { hop() }.semantics { contentDescription = "Next square. Tap to hop" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(cell - 2.dp).background(Theme.sun.copy(alpha = if (c.calm) 0.4f else 0.3f + (pulse - 1f) * 2.3f), RoundedCornerShape(cell * 0.22f))
                            .border(4.dp, Theme.sunDark, RoundedCornerShape(cell * 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(iconFor("tap"), contentDescription = null, tint = Theme.ink.copy(alpha = 0.75f), modifier = Modifier.size(cell * 0.5f)) }
                }
            }
            val dieX = if (upright) maxWidth / 2 else side / 2 + 4.dp
            val dieY = TOP_BAR + (if (upright) 44.dp * big else dieSize / 2 + 8.dp)
            Box(
                Modifier.offset(dieX - dieSize / 2, dieY - dieSize / 2)
                    .scale(if (phase == LadderPhase.ROLL) pulse else 1f)
                    .alpha(if (phase == LadderPhase.ROLL || phase == LadderPhase.HOP || phase == LadderPhase.ROLLING) 1f else 0.55f)
                    .squish(enabled = phase == LadderPhase.ROLL) { roll() },
            ) { Die(if (phase == LadderPhase.HOP) hopsLeft else die, dieSize) }
            if (phase == LadderPhase.ROLL) {
                // An arrow points at the dice when it is time to roll.
                val nudge = if (c.calm) 0.dp else 90.dp * (1.13f - pulse)
                val a = 34.dp * big
                Icon(
                    iconFor("back"), contentDescription = null, tint = Theme.sun,
                    modifier = if (upright) Modifier.offset(dieX + dieSize / 2 + 8.dp + nudge, dieY - a / 2).size(a)
                    else Modifier.offset(dieX - a / 2, dieY + dieSize / 2 + 6.dp + nudge).size(a).rotate(90f),
                )
            }
        }
        ConfettiBurst(confetti, c.calm, 22)
        note?.let { GameNote(it) }
        if (celebrate) Finale(c, "game_ladder", title = if (c.isGroup) "${c.name(winner)} got to the star first!" else null)
    }
}

// ------------------------------------------------------------------ 2. Balloon Pop

private class Balloon(
    val id: Int, val color: Color, val lane: Float, val speed: Float, val phase: Float, val scale: Float, val gold: Boolean,
    /** Where it started (a share of the way up) and when. */
    val start: Float, val born: Float,
)

/** A balloon drawn in any colour, with a shine and a string. A golden one carries a star. */
@Composable
private fun BalloonView(color: Color, modifier: Modifier = Modifier, gold: Boolean = false) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val string = Path().apply { moveTo(w * 0.5f, h * 0.78f); quadraticTo(w * 0.62f, h * 0.9f, w * 0.5f, h) }
            drawPath(string, Color.White.copy(alpha = 0.9f), style = Stroke(width = 2.dp.toPx()))
            val knot = Path().apply { moveTo(w * 0.5f, h * 0.72f); lineTo(w * 0.42f, h * 0.8f); lineTo(w * 0.58f, h * 0.8f); close() }
            drawPath(knot, color)
            drawOval(color, topLeft = Offset(w * 0.07f, 0f), size = Size(w * 0.86f, h * 0.74f))
            drawOval(Color.White.copy(alpha = 0.5f), topLeft = Offset(w * 0.24f, h * 0.1f), size = Size(w * 0.16f, h * 0.2f))
        }
        if (gold) BoxWithConstraints { Star(maxWidth * 0.36f, modifier = Modifier.offset(y = -maxHeight * 0.12f)) }
    }
}

/**
 * Balloons float up the screen and sway, so the child has to catch one. Each pop drops a prize into the tray, and a golden
 * balloon now and then sets off a shower of stars.
 */
@Composable
fun BalloonPop(c: GameController) {
    val colors = listOf(Theme.coral, Theme.sky, Theme.brand, Theme.grape, Color(0xFFFF8FB1), Color(0xFF21B8B0))
    val prizeArt = listOf("sp_gem", "sp_coin", "sp_shell", "star")
    var popped by remember { mutableIntStateOf(0) }
    var made by remember { mutableIntStateOf(0) }
    // The balloons hold still while a word is up: the clock only runs between words.
    var clock by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf<Int?>(null) }
    val live = remember { mutableStateListOf<Balloon>() }
    val prizes = remember { mutableStateListOf<String>() }
    var confetti by remember { mutableIntStateOf(0) }
    var shower by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun make(fresh: Boolean): Balloon {
        val n = made++
        val gold = n % 5 == 4
        return Balloon(
            n, if (gold) Theme.sun else colors[n % colors.size], (n % 5 + 0.5f) / 5f + (Random.nextFloat() - 0.5f) * 0.1f, 24f + Random.nextFloat() * 16f,
            Random.nextFloat() * 6f, listOf(0.85f, 1f, 1.15f).random(), gold, if (fresh && !c.calm) 0f else 0.2f + Random.nextFloat() * 0.6f, clock,
        )
    }
    LaunchedEffect(Unit) { if (live.isEmpty()) repeat(minOf(7, c.steps)) { live.add(make(false)) } }
    LaunchedEffect(held, c.calm) {
        if (held != null || c.calm) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clock += (now - last) / 1e9f
            last = now
        }
    }

    fun pop(b: Balloon) {
        if (held != null) return
        held = b.id
        c.effect(Effect.TAP)
        c.prompt(actionLabel = "Pop!", actionEmoji = "ic:tap") {
            live.removeAll { it.id == b.id }
            held = null
            c.effect(Effect.POP)
            confetti++
            popped++
            if (b.gold) { repeat(3) { prizes.add("star") }; shower++; c.effect(Effect.SPARKLE); c.say("Wow!") } else prizes.add(prizeArt.random())
            scope.launch {
                if (popped >= c.steps || c.finished) {
                    ending = true; c.effect(Effect.CHEER); pause(c, 2600); c.ended()
                } else if (made < c.steps) live.add(make(true))
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            val big = big()
            val fullW = maxWidth
            val fullH = maxHeight
            for (b in live) key(b.id) {
                val bh = minOf(96.dp * big * b.scale, (fullH - TOP_BAR) * 0.42f)
                val bw = bh * 0.76f
                val d = (fullH - TOP_BAR + bh).value.coerceAtLeast(1f)
                val prog = ((clock - b.born).coerceAtLeast(0f) * b.speed + b.start * d) % d
                val sway = if (c.calm) 0f else sin(clock * 0.9f + b.phase) * 16f
                val x = (fullW * b.lane + sway.dp).coerceIn(bw / 2, (fullW - bw / 2).coerceAtLeast(bw / 2))
                BalloonView(
                    b.color,
                    Modifier.offset(x - bw / 2, fullH - prog.dp).size(bw, bh).scale(if (held == b.id) 1.2f else 1f)
                        .squish(enabled = !c.busy && !ending) { pop(b) }
                        .semantics { contentDescription = if (b.gold) "Golden balloon. Tap to catch it" else "Balloon. Tap to catch it" },
                    gold = b.gold,
                )
            }
            // The prize tray: something drops in with every pop.
            if (prizes.isNotEmpty()) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).panel(20.dp).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (p in prizes.takeLast(10)) { if (p == "star") Star(24.dp) else Art(p, Modifier.size(26.dp)) }
            }
        }
        ConfettiBurst(confetti, c.calm, 24)
        ConfettiBurst(shower, c.calm, 60)
        if (ending) Finale(c, "game_balloon")
    }
}

// ------------------------------------------------------------------ 3. Feed the Monster

@Composable
fun FeedTheMonster(c: GameController) {
    var fed by remember { mutableIntStateOf(0) }
    // The cards on the table. The child chooses which one the monster eats next.
    val hand = remember { mutableStateListOf<PracticeItem>() }
    val skips = remember { HashMap<String, Int>() }
    var picked by remember { mutableStateOf<PracticeItem?>(null) }
    var flying by remember { mutableStateOf<String?>(null) }
    var munch by remember { mutableStateOf(false) }
    var dancing by remember { mutableStateOf(false) }
    var hearts by remember { mutableIntStateOf(0) }
    var deal by remember { mutableIntStateOf(0) }
    // True while the monster's mouth is shut on a bite.
    var chew by remember { mutableStateOf(false) }
    var crumbs by remember { mutableIntStateOf(0) }
    var tickled by remember { mutableStateOf(false) }
    val fly = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val t = rememberInfiniteTransition(label = "dance")
    val wiggle by t.animateFloat(-7f, 7f, infiniteRepeatable(tween(300), RepeatMode.Reverse), label = "w")
    val squash by animateFloatAsState(if (munch) 0.9f else 1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium), label = "munch")
    val handSize = if (c.ageBand == AgeBand.OLDER) 3 else 2

    LaunchedEffect(deal) {
        if (fed < c.steps && !c.finished) {
            delay(if (c.calm) 0 else 250)
            // A card passed over twice comes back on its own, so every word gets its turn.
            val due = if (c.isGroup) null else hand.firstOrNull { (skips[it.identity] ?: 0) >= 2 }
            if (due != null) {
                hand.clear(); hand.add(due)
            } else {
                // When taking turns, each player gets fresh cards from their own sounds.
                if (c.isGroup) hand.clear()
                var tries = 0
                while (hand.size < handSize && tries < 8) {
                    tries++
                    val item = c.drawForTurn(1).firstOrNull() ?: break
                    if (hand.none { it.identity == item.identity }) hand.add(item)
                }
            }
        }
    }

    fun pick(item: PracticeItem) {
        if (picked != null) return
        picked = item
        c.effect(Effect.TAP)
        c.prompt(item, actionLabel = "Feed!", actionEmoji = "ic:food") {
            scope.launch {
                fly.snapTo(0f)
                flying = item.image
                c.effect(Effect.WHOOSH)
                fly.animateTo(1f, tween(if (c.calm) 100 else 600))
                flying = null
                for (other in hand) if (other.identity != item.identity) skips[other.identity] = (skips[other.identity] ?: 0) + 1
                skips.remove(item.identity)
                hand.removeAll { it.identity == item.identity }
                picked = null
                c.effect(Effect.MUNCH)
                // Chomp, chomp, chomp: the mouth shuts and opens three times and crumbs fly out.
                repeat(if (c.calm) 1 else 3) {
                    crumbs++
                    chew = true; munch = true
                    delay(170)
                    chew = false; munch = false
                    delay(150)
                }
                hearts++
                pause(c, 350)
                fed++
                if (fed >= c.steps || c.finished) {
                    dancing = true; c.effect(Effect.CHEER); c.say("Yum yum!"); pause(c, 2600); c.ended()
                } else deal++
            }
        }
    }

    val grow = 0.8f + 0.35f * fed / c.steps.coerceAtLeast(1)
    // Waiting for its food, the monster leans towards the card the child chose. A tap tickles it.
    val lean by animateFloatAsState(if (tickled) -8f else if (picked != null && !dancing) 6f else 0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "lean")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val big = big()
        val w = maxWidth
        val h = maxHeight
        val base = minOf(h * 0.6f, w * 0.42f, 250.dp * big).coerceAtLeast(60.dp)
        val cardSide = minOf((h - TOP_BAR - 30.dp) / maxOf(hand.size, 2) - 10.dp, w * 0.3f, 132.dp * big).coerceAtLeast(56.dp)
        val tableX = w * 0.74f
        WorldBackground(c.theme, dim = 0.1f)
        // The monster sits on the left and grows a little with every word.
        Box(Modifier.offset(x = w * 0.26f - base / 2, y = h - base - 20.dp).size(base), contentAlignment = Alignment.Center) {
            Art("sp_monster", Modifier.fillMaxSize().rotate(if (dancing && !c.calm) wiggle else lean).scale(grow * (2f - squash), grow * squash)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Tickle") {
                    if (!tickled && !dancing && !c.busy) {
                        c.effect(Effect.POP); tickled = true; hearts++
                        scope.launch { delay(350); tickled = false }
                    }
                }
                .semantics { contentDescription = "Monster" })
            ConfettiBurst(hearts, c.calm, 14)
        }
        // The mouth is just above the middle of the monster's picture, and moves up as the monster grows.
        val mouthX = w * 0.26f
        val mouthY = h - 20.dp - base * 0.5f + base * grow * 0.02f
        if (chew) {
            // Mouth shut: a patch of fur over the open mouth, with a smile line, so the monster is seen to chew.
            val mw = base * grow * 0.4f
            val mh = base * grow * 0.25f
            Box(Modifier.offset(mouthX - mw / 2, mouthY - mh / 2).size(mw, mh).background(Color(0xFF8FB862), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(mw * 0.6f, (mh * 0.1f).coerceAtLeast(4.dp)).background(Color(0xFF4E7A3A), CircleShape))
            }
        }
        Box(Modifier.offset(mouthX - 55.dp, mouthY - 45.dp).size(110.dp)) { ConfettiBurst(crumbs, c.calm, 7) }
        if (!dancing) Column(
            Modifier.offset(x = tableX - cardSide / 2).fillMaxHeight().padding(top = TOP_BAR, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            for (item in hand) key(item.identity) {
                val chosen = picked?.identity == item.identity
                Box(
                    Modifier.size(cardSide)
                        .alpha(if (picked != null && !chosen) 0.45f else if (flying == item.image && chosen) 0f else 1f)
                        .squish(enabled = !c.busy && picked == null) { pick(item) }
                        .then(if (chosen) Modifier.border(6.dp, Theme.sun, RoundedCornerShape(cardSide * 0.2f)) else Modifier)
                        .semantics { contentDescription = item.word + ". Tap to choose this one for the monster" },
                ) { PictureCard(item.image, cardSide) }
            }
        }
        flying?.let { ref ->
            val x = tableX + (w * 0.26f - tableX) * fly.value
            val y = h * 0.5f + (mouthY - h * 0.5f) * fly.value
            // The food shrinks right down as it reaches the mouth, so it goes in.
            Box(Modifier.offset(x = x - cardSide / 2, y = y - cardSide / 2).scale(1f - 0.86f * fly.value).rotate(-40f * fly.value)) { PictureCard(ref, cardSide) }
        }
        if (dancing) Finale(c, "game_monster")
    }
}

// ------------------------------------------------------------------ 4. Treasure Dig

/** Points for three diamonds in a line. */
private const val LINE_BONUS = 3

@Composable
fun TreasureDig(c: GameController) {
    val beaches = remember { DigLayout.beaches(c.steps) }
    var beach by remember { mutableIntStateOf(0) }
    val found = remember { mutableStateMapOf<Int, String>() }
    var digging by remember { mutableStateOf<Int?>(null) }
    var bag by remember { mutableIntStateOf(0) }
    var chest by remember { mutableStateOf(false) }
    // Diamonds found and lines of three made, for each player.
    val gems = remember { mutableStateMapOf<Int, Int>() }
    val lines = remember { mutableStateMapOf<Int, Int>() }
    var note by remember { mutableStateOf<String?>(null) }
    var sparkle by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val (rows, cols) = beaches[beach]
    val count = if (beach == beaches.lastIndex) c.steps - beaches.dropLast(1).sumOf { it.first * it.second }.coerceAtMost(c.steps) else rows * cols
    val moundsHere = minOf(count, rows * cols)
    val big = big()

    // How rich this beach is: between three and six diamonds in every ten finds, different each game, so scores vary.
    val gemOdds = remember { Random.nextInt(3, 7) }
    fun treasure(): String { val r = Random.nextInt(10); return if (r < gemOdds) "sp_gem" else if (r < gemOdds + 2) "sp_coin" else "sp_shell" }

    /** How many new lines of three diamonds (across, down or slanting) the diamond at [idx] has just finished. */
    fun newLines(idx: Int, b: Int): Int {
        val (rs, cs) = beaches[b]
        fun gem(r: Int, k: Int) = r in 0 until rs && k in 0 until cs && found[b * 100 + r * cs + k] == "sp_gem"
        val r = idx / cs
        val k = idx % cs
        var n = 0
        for ((dr, dk) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) for (s in -2..0) if ((0..2).all { gem(r + (s + it) * dr, k + (s + it) * dk) }) n++
        return n
    }

    fun dig(key: Int, idx: Int) {
        digging = key
        c.effect(Effect.TAP)
        scope.launch {
            pause(c, 400)
            c.prompt(actionLabel = "Dig!", actionEmoji = "ic:tap") {
                val t = treasure()
                val who = c.stepPlayer
                found[key] = t
                digging = null
                bag++
                c.effect(Effect.COIN)
                var bonus = 0
                if (t == "sp_gem") {
                    gems[who] = (gems[who] ?: 0) + 1
                    bonus = newLines(idx, key / 100)
                    if (bonus > 0) lines[who] = (lines[who] ?: 0) + bonus
                }
                scope.launch {
                    if (bonus > 0) {
                        sparkle++
                        c.effect(Effect.SPARKLE)
                        c.say("Three in a line!")
                        note = "Three diamonds in a line! Bonus!"
                        pause(c, 1400)
                        note = null
                    }
                    if (bag >= c.steps || c.finished) {
                        chest = true; c.effect(Effect.CHEER); c.say("You found the treasure!"); pause(c, 4200); c.ended()
                    } else if (found.keys.count { it / 100 == beach } >= moundsHere) {
                        pause(c, 700); beach++
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        // Upright, the chest sits in a strip under the beach.
        val upright = isUpright()
        val beachGrid: @Composable (Modifier) -> Unit = { gridMod ->
            Column(gridMod, verticalArrangement = Arrangement.SpaceEvenly) {
                for (r in 0 until rows) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    for (k in 0 until cols) {
                        val idx = r * cols + k
                        if (idx >= moundsHere) { Spacer(if (upright) Modifier.weight(1f) else Modifier.size(72.dp)); continue }
                        val key = beach * 100 + idx
                        Box(
                            (if (upright) Modifier.weight(1f).padding(horizontal = 2.dp).sizeIn(maxWidth = 96.dp * big, maxHeight = 96.dp * big).aspectRatio(1f)
                            else Modifier.sizeIn(minWidth = 64.dp, minHeight = 64.dp, maxWidth = 96.dp * big, maxHeight = 96.dp * big).fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
                                .squish(enabled = !c.busy && key !in found && digging == null && !chest) { dig(key, idx) }
                                .semantics { contentDescription = if (key in found) "Treasure found" else "Sand hill, row ${r + 1}, column ${k + 1}" },
                            contentAlignment = Alignment.Center,
                        ) {
                            val t = found[key]
                            if (t != null) {
                                Art("sp_hole", Modifier.fillMaxSize())
                                Art(t, Modifier.fillMaxSize().padding(14.dp))
                            } else {
                                Art("sp_mound", Modifier.fillMaxSize().scale(if (digging == key) 0.86f else 1f))
                            }
                        }
                    }
                }
            }
        }
        val chestPanel: @Composable () -> Unit = {
            Flow(upright, Modifier.width(if (upright) 230.dp else 136.dp).panel().padding(10.dp), spacing = 6.dp) {
                Art(if (chest) "sp_chest_open" else "sp_chest", Modifier.size(if (upright) 64.dp else 92.dp))
                // Diamonds found so far, for each player.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    c.players.forEachIndexed { i, p ->
                        Row(
                            Modifier.semantics(mergeDescendants = true) { contentDescription = "${p.name}: ${gems[i] ?: 0} diamonds" },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (c.isGroup) PlayerToken(p, 24.dp)
                            Art("sp_gem", Modifier.size(24.dp))
                            Text("${gems[i] ?: 0}", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                            if ((lines[i] ?: 0) > 0) Text("+${(lines[i] ?: 0) * LINE_BONUS}", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Theme.grape)
                        }
                    }
                }
            }
        }
        val pad = Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 10.dp)
        if (upright) Column(pad, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            beachGrid(Modifier.weight(1f).fillMaxWidth())
            chestPanel()
        } else Row(pad, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            beachGrid(Modifier.weight(1f).fillMaxHeight())
            chestPanel()
        }
        ConfettiBurst(sparkle, c.calm, 26)
        note?.let { GameNote(it) }
        if (chest) {
            val results = c.players.mapIndexed { i, p -> ResultRow(p, gems[i] ?: 0, (lines[i] ?: 0) * LINE_BONUS) }
            val best = results.maxOf { it.count + it.bonus }
            val top = results.filter { it.count + it.bonus == best }
            val n = results.first().count
            val title = if (!c.isGroup) (if (n == 1) "You found 1 diamond!" else "You found $n diamonds!")
                else if (top.size == 1) "${top[0].player.name} found the most!" else "It's a draw!"
            Finale(c, "sp_chest_open", title = title, rows = results, icon = "sp_gem")
        }
    }
}

// ------------------------------------------------------------------ 5. Rocket Builder

/** The rocket is drawn from ten parts so the child can choose the colour of each one as they build it. */
val ROCKET_PALETTE = listOf(Theme.coral, Theme.sky, Theme.sun, Theme.brand, Theme.grape, Color(0xFFFF8FB1), Color(0xFFF5821F), Color(0xFF21B8B0))

/**
 * Part [i] in a box of [s] (built from the bottom up: engine, fins, body, window, stripe, nose, star). Each new rocket in a
 * game has a different shape ([style] 0, 1 or 2).
 */
private fun rocketPart(i: Int, s: Size, style: Int = 0): Path {
    val st = ((style % 3) + 3) % 3
    val w = s.width
    val h = s.height
    // Half the width of the body: classic, slim or chunky.
    val bw = floatArrayOf(0.22f, 0.17f, 0.26f)[st]
    val l = 0.5f - bw
    val rt = 0.5f + bw
    val p = Path()
    fun box(x0: Float, y0: Float, x1: Float, y1: Float) { p.moveTo(x0 * w, y0 * h); p.lineTo(x1 * w, y0 * h); p.lineTo(x1 * w, y1 * h); p.lineTo(x0 * w, y1 * h); p.close() }
    /** A fin on the left ([m] = 1) or mirrored to the right ([m] = -1). */
    fun fin(m: Float) {
        fun fx(x: Float) = (0.5f + m * (x - 0.5f)) * w
        when (st) {
            1 -> { p.moveTo(fx(l), 0.5f * h); p.lineTo(fx(0.1f), 0.93f * h); p.lineTo(fx(l), 0.8f * h) } // swept back
            2 -> { p.moveTo(fx(l), 0.62f * h); p.lineTo(fx(0.04f), 0.7f * h); p.lineTo(fx(0.04f), 0.9f * h); p.lineTo(fx(l), 0.84f * h) } // square and sturdy
            else -> { p.moveTo(fx(l + 0.01f), 0.6f * h); p.quadraticTo(fx(0.08f), 0.66f * h, fx(0.05f), 0.9f * h); p.lineTo(fx(l + 0.01f), 0.83f * h) }
        }
        p.close()
    }
    when (i) {
        0 -> { p.moveTo((l + 0.06f) * w, 0.84f * h); p.lineTo((rt - 0.06f) * w, 0.84f * h); p.lineTo((rt - 0.12f) * w, 0.93f * h); p.lineTo((l + 0.12f) * w, 0.93f * h); p.close() } // engine
        1 -> fin(1f)
        2 -> fin(-1f)
        3 -> box(l, 0.64f, rt, 0.84f) // lower body
        4 -> box(l, 0.44f, rt, 0.64f) // middle body
        5 -> { val d = floatArrayOf(0.26f, 0.2f, 0.3f)[st] * w; p.addOval(Rect(w / 2 - d / 2, 0.54f * h - d / 2, w / 2 + d / 2, 0.54f * h + d / 2)) } // window
        6 -> box(l, 0.24f, rt, 0.44f) // upper body
        7 -> box(l, 0.3f, rt, 0.36f) // stripe
        8 -> { // nose cone: rounded, pointed or a dome
            p.moveTo(l * w, 0.24f * h)
            when (st) {
                1 -> { p.lineTo(0.5f * w, 0.02f * h); p.lineTo(rt * w, 0.24f * h) }
                2 -> { p.quadraticTo(l * w, 0.09f * h, 0.5f * w, 0.09f * h); p.quadraticTo(rt * w, 0.09f * h, rt * w, 0.24f * h) }
                else -> { p.quadraticTo((l + 0.02f) * w, 0.1f * h, 0.5f * w, 0.03f * h); p.quadraticTo((rt - 0.02f) * w, 0.1f * h, rt * w, 0.24f * h) }
            }
            p.close()
        }
        else -> { // star on top
            val big = 0.12f * w
            val small = big * 0.48f
            for (k in 0 until 10) {
                val a = -PI / 2 + k * PI / 5
                val rad = if (k % 2 == 0) big else small
                val x = w / 2 + (cos(a) * rad).toFloat()
                val y = big + (sin(a) * rad).toFloat()
                if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
        }
    }
    return p
}

/** The rocket so far: chosen parts in their colours, the rest as a faint outline to show what is still to come. */
@Composable
fun RocketView(colors: Map<Int, Color>, modifier: Modifier = Modifier, preview: Pair<Int, Color>? = null, style: Int = 0) {
    Canvas(modifier) {
        val window = floatArrayOf(0.26f, 0.2f, 0.3f)[((style % 3) + 3) % 3]
        // Draw order keeps the window and stripe on top of the body.
        for (i in listOf(1, 2, 0, 3, 4, 6, 8, 7, 5, 9)) {
            val path = rocketPart(i, size, style)
            val col = if (preview != null && preview.first == i) preview.second else colors[i]
            if (col != null) {
                drawPath(path, col)
                drawPath(path, Color.Black.copy(alpha = 0.18f), style = Stroke(width = 1.5.dp.toPx()))
                if (i == 5) drawCircle(Color.White.copy(alpha = 0.75f), radius = window / 2 * size.width * 0.62f, center = Offset(size.width / 2, 0.54f * size.height))
            } else {
                drawPath(path, Color.White.copy(alpha = 0.16f))
                drawPath(path, Color.White.copy(alpha = 0.45f), style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
            }
        }
    }
}

/** The places a rocket flies to, one after another. */
private class Planet(val name: String, val color: Color, val ring: Boolean = false)
private val PLANETS = listOf(
    Planet("the Moon", Color(0xFFD9DEE8)), Planet("the red planet", Color(0xFFE2603F)), Planet("the ringed planet", Color(0xFFF2C14E), ring = true),
    Planet("the ice planet", Color(0xFF7FD3F7)), Planet("the green planet", Color(0xFF6CCB5F)),
)
private fun planet(i: Int) = PLANETS[((i % PLANETS.size) + PLANETS.size) % PLANETS.size]

@Composable
private fun PlanetView(index: Int, modifier: Modifier = Modifier) {
    val p = planet(index)
    Canvas(modifier.semantics { contentDescription = p.name }) {
        val d = size.minDimension * (if (p.ring) 0.72f else 0.96f)
        drawCircle(p.color, radius = d / 2)
        drawCircle(Color.White.copy(alpha = 0.22f), radius = d * 0.2f, center = center + Offset(-d * 0.16f, -d * 0.18f))
        // Craters and patches
        drawCircle(Color.Black.copy(alpha = 0.12f), radius = d * 0.12f, center = center + Offset(-d * 0.16f, d * 0.1f))
        drawCircle(Color.Black.copy(alpha = 0.1f), radius = d * 0.075f, center = center + Offset(d * 0.2f, -d * 0.14f))
        drawCircle(Color.Black.copy(alpha = 0.1f), radius = d * 0.05f, center = center + Offset(d * 0.12f, d * 0.24f))
        if (p.ring) drawOval(Color.White.copy(alpha = 0.85f), topLeft = center - Offset(d * 0.68f, d * 0.17f), size = Size(d * 1.36f, d * 0.34f), style = Stroke(width = d * 0.07f))
    }
}

/** Build a rocket and fly it to a planet. Land, and the next rocket (a new shape each time) is built there to fly on to the next one. */
@Composable
fun RocketBuilder(c: GameController) {
    val appState = com.example.speechpractice.ui.LocalAppState.current
    val colors = remember { mutableStateMapOf<Int, Color>() }
    var options by remember { mutableStateOf<List<Color>>(emptyList()) }
    var countdown by remember { mutableStateOf<String?>(null) }
    var sparkle by remember { mutableIntStateOf(0) }
    var choosing by remember { mutableIntStateOf(0) }
    val lift = remember { Animatable(0f) }
    var turn by remember { mutableIntStateOf(0) }
    // Which rocket of this game is being built: it sets the shape, where it stands and where it is going.
    var rocket by remember { mutableIntStateOf(0) }
    var landed by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    fun choose(col: Color) {
        if (options.isEmpty()) return
        colors[colors.size] = col
        options = emptyList()
        sparkle++
        c.effect(Effect.SPARKLE)
        scope.launch {
            val lastStep = turn == c.steps - 1
            if (colors.size == RocketRules.PARTS_PER_ROCKET || lastStep) {
                pause(c, 500)
                for ((n, line) in listOf("3" to "Three.", "2" to "Two.", "1" to "One.")) { countdown = n; c.say(line); c.effect(Effect.DING); pause(c, 800) }
                countdown = "Blast off!"
                c.say("Blast off!")
                c.effect(Effect.WHOOSH)
                lift.animateTo(1f, tween(if (c.calm) 200 else 1600, easing = FastOutLinearInEasing))
                c.effect(Effect.CHEER)
                countdown = null
                // A finished rocket is parked on the child's map.
                if (colors.size == RocketRules.PARTS_PER_ROCKET) {
                    val playing = (appState?.screen as? com.example.speechpractice.Screen.Play)?.profileId
                    if (playing != null) appState?.parkRocket(playing, (0 until RocketRules.PARTS_PER_ROCKET).map { ROCKET_PALETTE.indexOf(colors[it]).coerceAtLeast(0) })
                }
                // Touch down on the planet, and say what comes next.
                landed = rocket
                // The whole line is heard before anything else happens.
                c.sayAndWait(if (lastStep) "You landed on a new planet!" else "You landed! Now build a new rocket to fly even further.")
                pause(c, if (lastStep) 4200 else 900)
                if (lastStep) { c.ended(); return@launch }
                landed = null
                colors.clear()
                lift.snapTo(0f)
                rocket++
            }
            turn++
        }
    }

    LaunchedEffect(turn) {
        if (turn < c.steps) c.prompt {
            options = ROCKET_PALETTE.shuffled().take(2)
            choosing++
        }
    }
    // The child's turn: if they wait, a part is picked for them so the game keeps moving.
    LaunchedEffect(choosing) {
        if (options.isNotEmpty()) {
            delay(5000)
            options.firstOrNull()?.let { choose(it) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val big = big()
        val h = minOf(maxHeight - TOP_BAR - 24.dp, 320.dp * big).coerceAtLeast(80.dp)
        val w = h * 0.56f
        val full = maxHeight
        val fullW = maxWidth
        val rocketX by animateDpAsState(maxWidth * (if (options.isEmpty()) 0.5f else 0.34f), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "rx")
        WorldBackground(2)
        // Where the rocket is heading, up in the sky.
        Column(
            Modifier.systemBarsPadding().padding(start = 10.dp, top = TOP_BAR + 6.dp).semantics(mergeDescendants = true) { contentDescription = "Flying to ${planet(rocket).name}" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlanetView(rocket, Modifier.size(64.dp * big))
            Text("Fly to\n${planet(rocket).name}", fontSize = 13.sp * big, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center, lineHeight = 15.sp * big)
        }
        // The ground: a launch pad at home, then the planet the last rocket landed on.
        if (rocket == 0) Box(Modifier.offset(x = rocketX - w * 0.75f, y = full - 26.dp).size(w * 1.5f, 24.dp).background(Color.White.copy(alpha = 0.25f), CircleShape))
        else Box(Modifier.offset(x = -fullW * 0.25f, y = full - 33.dp).requiredSize(fullW * 1.5f, 110.dp).background(planet(rocket - 1).color, CircleShape))
        Box(Modifier.offset(x = rocketX - w / 2, y = full - h - 16.dp - (full + h) * lift.value).size(w, h), contentAlignment = Alignment.Center) {
            if (lift.value > 0f) Box(Modifier.align(Alignment.BottomCenter).offset(y = h * 0.12f).size(w * 0.3f, h * 0.22f).background(Theme.sun, CircleShape))
            RocketView(colors, Modifier.fillMaxSize(), style = rocket)
            ConfettiBurst(sparkle, c.calm, 12)
        }
        if (options.isNotEmpty()) {
            // Two big choices for the next part.
            Column(
                Modifier.offset(x = maxWidth * 0.74f - (31.dp * big + 30.dp)).fillMaxHeight().padding(top = TOP_BAR, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                for (col in options) Box(
                    Modifier.squish { choose(col) }
                        .background(Color(0x8C1B2A3A), RoundedCornerShape(26.dp)).border(5.dp, col, RoundedCornerShape(26.dp))
                        .padding(horizontal = 30.dp, vertical = 10.dp)
                        .semantics { contentDescription = "Rocket part. Tap to add this one" },
                ) { RocketView(colors, Modifier.size(62.dp * big, 110.dp * big), preview = colors.size to col, style = rocket) }
            }
        }
        countdown?.let {
            Text(it, fontSize = if (it.length > 1) 56.sp else 104.sp, fontWeight = FontWeight.Black, color = Theme.sun, modifier = Modifier.align(Alignment.Center))
        }
        landed?.let { at ->
            // The rocket has landed: the planet, where it is, and what happens next.
            val last = c.finished || turn >= c.steps - 1
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = 10.dp).widthIn(max = 330.dp).panel(32.dp).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (last && !c.calm) {
                    // At the end of the game the finished rocket flies round and round its new planet.
                    val spin by rememberInfiniteTransition(label = "orbit").animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "orbitAngle")
                    Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
                        PlanetView(at, Modifier.size(120.dp))
                        RocketView(colors, Modifier.size(30.dp, 52.dp).rotate(spin).offset(y = (-86).dp).rotate(90f), style = rocket)
                    }
                } else Box(Modifier.padding(top = 22.dp), contentAlignment = Alignment.TopCenter) {
                    PlanetView(at, Modifier.size(130.dp))
                    RocketView(colors, Modifier.offset(y = (-22).dp).size(34.dp, 60.dp), style = rocket)
                }
                Text("You landed on ${planet(at).name}!", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
                if (!last) Text("Now build a new rocket to fly to ${planet(at + 1).name}.", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft, textAlign = TextAlign.Center)
            }
        }
    }
}

// ------------------------------------------------------------------ 6. Pairs

private data class PairCard(val id: Int, val item: PracticeItem)

/** Pairs starts by asking how many cards to play with: easy (8), medium (16) or hard (20). */
@Composable
fun Pairs(c: GameController) {
    var pairs by remember { mutableStateOf<Int?>(null) }
    val chosen = pairs
    if (chosen != null) { PairsBoard(c, chosen); return }
    LaunchedEffect(Unit) { c.say("How many cards? Choose easy, medium or hard.") }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        WorldBackground(c.theme)
        Column(
            Modifier.padding(top = TOP_BAR / 2).padding(horizontal = 12.dp).widthIn(max = 320.dp).panel(32.dp).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("How many cards?", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Theme.ink)
            for ((name, n, colour) in listOf(Triple("Easy", 4, Theme.brand), Triple("Medium", 8, Theme.sun), Triple("Hard", 10, Theme.coral))) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).squish { c.effect(Effect.TAP); pairs = n }
                        .shadow(4.dp, RoundedCornerShape(22.dp)).background(Theme.buttonFace(colour), RoundedCornerShape(22.dp)).padding(horizontal = 22.dp)
                        .semantics { contentDescription = "$name, ${n * 2} cards" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // White only on the green; dark writing on yellow and coral keeps it readable (UX-20).
                    val ink = if (colour == Theme.brand) Color.White else Theme.ink
                    Text(name, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Black, color = ink)
                    Text("${n * 2} cards", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = ink)
                }
            }
        }
    }
}

/** Each player turns over two cards, then the turn passes on. The game runs until every pair has been found. */
@Composable
private fun PairsBoard(c: GameController, pairs: Int) {
    val cards = remember {
        val deck = ArrayList<PracticeItem>()
        if (c.listening) {
            // Listening: a pair is two cards with the same sound, such as two different pictures that both start with "k".
            val bySound = sortedMapOf<String, MutableList<PracticeItem>>()
            for (it in c.drawBoard(pairs * 8)) {
                val list = bySound.getOrPut(it.soundId) { mutableListOf() }
                if (it.isSoundCard || list.none { other -> other.identity == it.identity }) list.add(it)
            }
            var found = true
            while (deck.size < pairs * 2 && found) {
                found = false
                for (list in bySound.values) if (deck.size < pairs * 2 && list.size >= 2) {
                    deck.add(list.removeAt(0)); deck.add(list.removeAt(0))
                    found = true
                }
            }
        }
        if (deck.isEmpty()) c.drawBoard(pairs).let { deck.addAll(it); deck.addAll(it) }
        deck.mapIndexed { i, it -> PairCard(i, it) }.shuffled()
    }
    // The game runs until the board is empty: the star row shows the count of words said.
    LaunchedEffect(Unit) { c.goal = 999 }
    val up = remember { mutableStateListOf<Int>() }
    val matched = remember { mutableStateListOf<Int>() }
    var first by remember { mutableStateOf<PairCard?>(null) }
    // Pairs found by each player.
    val piles = remember { mutableStateMapOf<Int, Int>() }
    var confetti by remember { mutableIntStateOf(0) }
    var revealAll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Upright, the cards use the full width and the star pile sits in a strip underneath.
    val upright = isUpright()
    val gap = 8.dp

    fun flip(card: PairCard) {
        up.add(card.id)
        c.effect(Effect.FLIP)
        c.prompt(card.item, actionLabel = "I said it!", actionEmoji = "ic:check") {
            val who = c.stepPlayer
            scope.launch {
                val f = first
                if (f == null) first = card
                else {
                    first = null
                    if (if (c.listening) f.item.soundId == card.item.soundId else f.item.identity == card.item.identity) {
                        pause(c, 400); matched.add(f.id); matched.add(card.id); confetti++
                        piles[who] = (piles[who] ?: 0) + 1
                        c.effect(Effect.MATCH)
                    } else { pause(c, 900); c.effect(Effect.FLIP) } // both flip back gently
                    up.remove(f.id); up.remove(card.id)
                }
                if (matched.size == cards.size && cards.isNotEmpty()) {
                    // The board is empty: that is the end of the game.
                    c.finishNow()
                    revealAll = true; c.effect(Effect.CHEER); pause(c, if (c.isGroup) 4200 else 2600); c.ended()
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.2f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            val cap = 150.dp * big()
            /** The number of columns that gives the biggest cards in this space. */
            fun layout(panel: Boolean): Pair<Int, Dp> {
                var best = 4 to 0.dp
                for (cols in 3..7) {
                    val rows = ((cards.size + cols - 1) / cols).coerceAtLeast(1)
                    val w = maxWidth - (if (panel && !upright) 138.dp else 0.dp) - gap * (cols - 1)
                    val h = maxHeight - gap * (rows - 1) - (if (panel && upright) 104.dp else 0.dp)
                    val side = minOf(w / cols, h / rows, cap)
                    if (side > best.second) best = cols to side
                }
                return best
            }
            val roomy = layout(true)
            // With lots of cards on a small screen the pile makes way, so the cards stay big enough to tap.
            val showPile = roomy.second >= 64.dp
            val (cols, fitSide) = if (showPile) roomy else layout(false)
            val side = fitSide.coerceAtLeast(44.dp)
            val cardGrid: @Composable (Modifier) -> Unit = { gridMod ->
                Column(gridMod, verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                    cards.chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { card ->
                                val faceUp = card.id in up || card.id in matched || revealAll
                                Box(
                                    Modifier.size(side).squish(enabled = !faceUp && !c.busy && !c.finished && up.size < 2) { flip(card) }
                                        .semantics { contentDescription = if (card.id in matched) "Matched: ${card.item.word}" else if (faceUp) card.item.word else "Face-down card" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (faceUp) {
                                        PictureCard(card.item.image, side, Modifier.alpha(if (card.id in matched && !revealAll) 0.45f else 1f))
                                    } else {
                                        Box(Modifier.fillMaxSize().card(side * 0.2f, Theme.worldDeep[c.theme % 3]).padding(5.dp).border(4.dp, Color.White, RoundedCornerShape(side * 0.17f)),
                                            contentAlignment = Alignment.Center) { Star(side * 0.4f) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Pairs found so far, as stars: one row for each player.
            val pilePanel: @Composable () -> Unit = {
                Column(Modifier.width(if (upright) 260.dp else 126.dp).panel().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    c.players.forEachIndexed { i, p ->
                        Row(
                            Modifier.semantics(mergeDescendants = true) { contentDescription = "${p.name}: ${piles[i] ?: 0} pairs" },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (c.isGroup) PlayerToken(p, 30.dp) else Token(c, if (upright) 48.dp else 56.dp)
                            Column { for (line in (0 until (piles[i] ?: 0).coerceAtMost(12)).chunked(if (upright) 8 else if (c.isGroup) 4 else 3)) Row { line.forEach { _ -> Star(15.dp, modifier = Modifier.padding(1.dp)) } } }
                        }
                    }
                }
            }
            if (upright) Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                cardGrid(Modifier.weight(1f).fillMaxWidth())
                if (showPile) pilePanel()
            } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                cardGrid(Modifier.weight(1f).fillMaxHeight())
                if (showPile) pilePanel()
            }
        }
        ConfettiBurst(confetti, c.calm, 20)
        if (revealAll) {
            val results = c.players.mapIndexed { i, p -> ResultRow(p, piles[i] ?: 0) }
            val best = results.maxOf { it.count }
            val top = results.filter { it.count == best }
            val title = if (!c.isGroup) null else if (top.size == 1) "${top[0].player.name} found the most pairs!" else "It's a draw!"
            Finale(c, "game_pairs", title = title, rows = if (c.isGroup) results else emptyList())
        }
    }
}
