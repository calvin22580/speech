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
)

/** Space under the pause button and star row. */
private val TOP_BAR = 84.dp

/** Tablets have far more room, so the fixed sizes in the games grow there rather than sitting small in a big sky. */
@Composable
private fun big(): Float = if (androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600) 1.6f else 1f

/** Reaction pacing (GAM-06): reactions last 3 seconds or less. */
private suspend fun pause(c: GameController, ms: Long) = delay(if (c.calm) ms / 3 else ms)

/** The child's animal friend as a playing piece. */
@Composable
private fun Token(c: GameController, size: Dp, modifier: Modifier = Modifier) = AvatarBubble(c.avatar, size, item = c.item, modifier = modifier)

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

/** The end-of-game cheer shown over the board. */
@Composable
private fun Finale(c: GameController, art: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ConfettiBurst(1, c.calm, 48)
        Row(Modifier.panel(36.dp).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Pip("cheer", 130.dp, c.calm)
            Art(art, Modifier.size(150.dp))
        }
    }
}

// ------------------------------------------------------------------ 1. Ladder Climb

private enum class LadderPhase { WORD, ROLL, ROLLING, HOP, MOVING, DONE }

@Composable
fun LadderClimb(c: GameController) {
    val plan = remember { LadderPlan.create(c.steps) }
    // A few surprise squares that sparkle when landed on (never on a ladder, a slide or the last square).
    val surprises = remember {
        val taken = plan.ladders.keys + plan.ladders.values + plan.slides.keys + plan.slides.values
        (2 until maxOf(plan.squares, 3)).filter { it !in taken }.shuffled().take(maxOf(2, plan.squares / 8)).toSet()
    }
    var pos by remember { mutableIntStateOf(0) }
    var turn by remember { mutableIntStateOf(0) }
    var die by remember { mutableIntStateOf(6) }
    var hopsLeft by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(LadderPhase.WORD) }
    var idle by remember { mutableIntStateOf(0) }
    var riding by remember { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    var celebrate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val beat = rememberInfiniteTransition(label = "pulse")
    val pulse by beat.animateFloat(1f, if (c.calm) 1f else 1.13f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "p")

    fun land() {
        scope.launch {
            val landed = plan.path[turn]
            if (landed != pos) {
                delay(350)
                c.effect(if (landed > pos) Effect.CLIMB else Effect.SLIDE)
                riding = true
                pos = landed
                delay(if (c.calm) 200 else 900)
                riding = false
            } else if (pos in surprises) {
                confetti++
                c.effect(Effect.SPARKLE)
                pause(c, 700)
            }
            if (turn == c.steps - 1) {
                phase = LadderPhase.DONE
                celebrate = true
                c.effect(Effect.CHEER)
                c.say("You made it to the top!")
                pause(c, 2600)
                c.ended()
            } else turn++
        }
    }

    fun hop() {
        if (phase != LadderPhase.HOP || hopsLeft <= 0) return
        hopsLeft--
        pos = minOf(pos + 1, plan.squares)
        c.effect(Effect.STEP)
        if (hopsLeft > 0) { idle++; return }
        phase = LadderPhase.MOVING
        land()
    }

    fun roll() {
        if (phase != LadderPhase.ROLL) return
        phase = LadderPhase.ROLLING
        scope.launch {
            if (!c.calm) repeat(6) { die = Random.nextInt(1, 7); c.effect(Effect.TAP); delay(80) }
            die = plan.rolls[turn] // the dice are quietly steered so the game ends at the top on the last word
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
            delay(7000)
            if (phase == LadderPhase.ROLL) roll() else if (phase == LadderPhase.HOP) hop()
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            val big = big()
            // Upright, the board takes the full width: the die sits above it and the start square below.
            val upright = maxHeight > maxWidth * 1.2f
            val side = if (upright) 0.dp else 96.dp * big
            val head = if (upright) 92.dp * big else 0.dp
            val foot = if (upright) 64.dp * big else 0.dp
            val cols = LadderPlan.columns(plan.squares)
            val rows = (plan.squares + cols - 1) / cols
            // Never below a few points, so a very narrow moment (such as mid-rotation) can't produce a negative size.
            val cell = minOf((maxWidth - side - 16.dp) / cols, (maxHeight - TOP_BAR - head - foot - 12.dp) / rows).coerceAtLeast(6.dp)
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
                    else if (sq in surprises) Icon(iconFor("gift"), contentDescription = null, tint = Theme.grape, modifier = Modifier.size(cell * 0.46f))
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
            val (px, py) = centre(pos)
            val move: AnimationSpec<Dp> = if (riding) tween(if (c.calm) 200 else 900) else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
            val tx by animateDpAsState(px, move, label = "tx")
            val ty by animateDpAsState(py, move, label = "ty")
            val tokenSize = cell * 0.92f
            Token(c, tokenSize, Modifier.offset(tx - tokenSize / 2, ty - tokenSize / 2).scale(if (celebrate) 1.35f else if (phase == LadderPhase.HOP) pulse else 1f))
            // The whole board is the tap target for hopping, so small fingers don't have to hit the counter exactly.
            Box(
                Modifier.offset(side, TOP_BAR + head).size(maxWidth - side, (maxHeight - TOP_BAR - head).coerceAtLeast(1.dp))
                    .clickable(enabled = phase == LadderPhase.HOP, interactionSource = remember { MutableInteractionSource() }, indication = null) { hop() }
                    .semantics { contentDescription = "Tap to hop to the next square" },
            )
            Box(
                Modifier.offset(if (upright) maxWidth / 2 - 39.dp * big else side / 2 + 4.dp - 39.dp * big, TOP_BAR + (if (upright) 4.dp else 11.dp))
                    .scale(if (phase == LadderPhase.ROLL) pulse else 1f)
                    .alpha(if (phase == LadderPhase.ROLL || phase == LadderPhase.HOP || phase == LadderPhase.ROLLING) 1f else 0.55f)
                    .squish(enabled = phase == LadderPhase.ROLL) { roll() },
            ) { Die(if (phase == LadderPhase.HOP) hopsLeft else die, 78.dp * big) }
        }
        ConfettiBurst(confetti, c.calm, 22)
        if (celebrate) Finale(c, "game_ladder")
    }
}

// ------------------------------------------------------------------ 2. Balloon Pop

private data class Balloon(val id: Int, val color: Color, val phase: Float)

/** A balloon drawn in any colour, with a shine and a string. */
@Composable
private fun BalloonView(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val string = Path().apply { moveTo(w * 0.5f, h * 0.78f); quadraticTo(w * 0.62f, h * 0.9f, w * 0.5f, h) }
        drawPath(string, Color.White.copy(alpha = 0.9f), style = Stroke(width = 2.dp.toPx()))
        val knot = Path().apply { moveTo(w * 0.5f, h * 0.72f); lineTo(w * 0.42f, h * 0.8f); lineTo(w * 0.58f, h * 0.8f); close() }
        drawPath(knot, color)
        drawOval(color, topLeft = Offset(w * 0.07f, 0f), size = Size(w * 0.86f, h * 0.74f))
        drawOval(Color.White.copy(alpha = 0.5f), topLeft = Offset(w * 0.24f, h * 0.1f), size = Size(w * 0.16f, h * 0.2f))
    }
}

@Composable
fun BalloonPop(c: GameController) {
    val colors = listOf(Theme.coral, Theme.sky, Theme.brand, Theme.sun, Theme.grape, Color(0xFFFF8FB1))
    var popped by remember { mutableIntStateOf(0) }
    val waveSize = minOf(15, c.steps)
    var wave by remember { mutableStateOf(List(waveSize) { Balloon(it, colors[it % colors.size], Random.nextFloat() * 6f) }) }
    val gone = remember { mutableStateListOf<Int>() }
    var confetti by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val t = rememberInfiniteTransition(label = "drift")
    val drift by t.animateFloat(0f, 6.28f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "d")

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Balloons shrink a little on short screens so three rows never overlap.
                val bh = minOf(84.dp * big(), maxHeight / 3 - 6.dp)
                val bw = bh * 0.76f
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                    wave.chunked(5).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { b ->
                                val dy = if (c.calm) 0f else sin(drift + b.phase) * 7f
                                Box(Modifier.size(bw + 4.dp, bh + 2.dp).offset(y = dy.dp), contentAlignment = Alignment.Center) {
                                    if (b.id !in gone) BalloonView(
                                        b.color,
                                        Modifier.size(bw, bh).squish(enabled = !c.busy && !ending) {
                                            c.effect(Effect.TAP)
                                            c.prompt(actionLabel = "Pop!", actionEmoji = "ic:tap") {
                                                gone.add(b.id)
                                                c.effect(Effect.POP)
                                                confetti++
                                                popped++
                                                scope.launch {
                                                    if (popped >= c.steps) {
                                                        ending = true; c.effect(Effect.CHEER); pause(c, 2600); c.ended()
                                                    } else if (gone.size == wave.size) {
                                                        pause(c, 600)
                                                        val n = minOf(waveSize, c.steps - popped)
                                                        gone.clear()
                                                        wave = List(n) { Balloon(1000 * popped + it, colors[it % colors.size], Random.nextFloat() * 6f) }
                                                    }
                                                }
                                            }
                                        }.semantics { contentDescription = "Balloon" },
                                    )
                                }
                            }
                        }
                    }
                }
                ConfettiBurst(confetti, c.calm, 24)
                if (ending) Finale(c, "game_balloon")
            }
        }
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
                fly.animateTo(1f, tween(if (c.calm) 100 else 500))
                flying = null
                for (other in hand) if (other.identity != item.identity) skips[other.identity] = (skips[other.identity] ?: 0) + 1
                skips.remove(item.identity)
                hand.removeAll { it.identity == item.identity }
                picked = null
                munch = true
                hearts++
                c.effect(Effect.MUNCH)
                pause(c, 600)
                munch = false
                fed++
                if (fed >= c.steps || c.finished) {
                    dancing = true; c.effect(Effect.CHEER); c.say("Yum yum!"); pause(c, 2600); c.ended()
                } else deal++
            }
        }
    }

    val grow = 0.8f + 0.35f * fed / c.steps.coerceAtLeast(1)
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
            Art("sp_monster", Modifier.fillMaxSize().rotate(if (dancing && !c.calm) wiggle else 0f).scale(grow * (2f - squash), grow * squash)
                .semantics { contentDescription = "Monster" })
            ConfettiBurst(hearts, c.calm, 14)
        }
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
            val y = h * 0.5f + (h - base * 0.55f - h * 0.5f) * fly.value
            Box(Modifier.offset(x = x - cardSide / 2, y = y - cardSide / 2).scale(1f - 0.75f * fly.value)) { PictureCard(ref, cardSide) }
        }
        if (dancing) Finale(c, "game_monster")
    }
}

// ------------------------------------------------------------------ 4. Treasure Dig

@Composable
fun TreasureDig(c: GameController) {
    val treasures = listOf("sp_coin", "sp_shell", "sp_gem")
    val beaches = remember { DigLayout.beaches(c.steps) }
    var beach by remember { mutableIntStateOf(0) }
    val found = remember { mutableStateMapOf<Int, String>() }
    var digging by remember { mutableStateOf<Int?>(null) }
    var bag by remember { mutableIntStateOf(0) }
    var chest by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val (rows, cols) = beaches[beach]
    val count = if (beach == beaches.lastIndex) c.steps - beaches.dropLast(1).sumOf { it.first * it.second }.coerceAtMost(c.steps) else rows * cols
    val moundsHere = minOf(count, rows * cols)
    val big = big()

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
                                .squish(enabled = !c.busy && key !in found && digging == null && !chest) {
                                    digging = key
                                    c.effect(Effect.TAP)
                                    scope.launch {
                                        pause(c, 400)
                                        c.prompt(actionLabel = "Dig!", actionEmoji = "ic:tap") {
                                            found[key] = treasures.random()
                                            digging = null
                                            bag++
                                            c.effect(Effect.COIN)
                                            scope.launch {
                                                if (bag >= c.steps) {
                                                    chest = true; c.effect(Effect.CHEER); c.say("You found the treasure!"); pause(c, 2600); c.ended()
                                                } else if (found.keys.count { it / 100 == beach } >= moundsHere) {
                                                    pause(c, 700); beach++
                                                }
                                            }
                                        }
                                    }
                                }.semantics { contentDescription = if (key in found) "Treasure found" else "Sand hill, row ${r + 1}, column ${k + 1}" },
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
            Flow(upright, Modifier.width(if (upright) 220.dp else 140.dp).panel().padding(10.dp), spacing = 6.dp) {
                Art(if (chest) "sp_chest_open" else "sp_chest", Modifier.size(if (upright) 72.dp else 110.dp))
                // The chest fills as a picture, not a number (GAM-04).
                Row(Modifier.height(32.dp)) {
                    repeat((bag * 5 / c.steps.coerceAtLeast(1)).coerceAtMost(5)) { Art("sp_coin", Modifier.size(24.dp)) }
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
        if (chest) Finale(c, "sp_chest_open")
    }
}

// ------------------------------------------------------------------ 5. Rocket Builder

/** The rocket is drawn from ten parts so the child can choose the colour of each one as they build it. */
val ROCKET_PALETTE = listOf(Theme.coral, Theme.sky, Theme.sun, Theme.brand, Theme.grape, Color(0xFFFF8FB1), Color(0xFFF5821F), Color(0xFF21B8B0))

/** Part [i] in a box of [s] (built from the bottom up: engine, fins, body, window, stripe, nose, star). */
private fun rocketPart(i: Int, s: Size): Path {
    val w = s.width
    val h = s.height
    val p = Path()
    fun box(x0: Float, y0: Float, x1: Float, y1: Float) { p.moveTo(x0 * w, y0 * h); p.lineTo(x1 * w, y0 * h); p.lineTo(x1 * w, y1 * h); p.lineTo(x0 * w, y1 * h); p.close() }
    when (i) {
        0 -> { p.moveTo(0.34f * w, 0.84f * h); p.lineTo(0.66f * w, 0.84f * h); p.lineTo(0.6f * w, 0.93f * h); p.lineTo(0.4f * w, 0.93f * h); p.close() } // engine
        1 -> { p.moveTo(0.29f * w, 0.6f * h); p.quadraticTo(0.08f * w, 0.66f * h, 0.05f * w, 0.9f * h); p.lineTo(0.29f * w, 0.83f * h); p.close() } // left fin
        2 -> { p.moveTo(0.71f * w, 0.6f * h); p.quadraticTo(0.92f * w, 0.66f * h, 0.95f * w, 0.9f * h); p.lineTo(0.71f * w, 0.83f * h); p.close() } // right fin
        3 -> box(0.28f, 0.64f, 0.72f, 0.84f) // lower body
        4 -> box(0.28f, 0.44f, 0.72f, 0.64f) // middle body
        5 -> { val d = 0.26f * w; p.addOval(Rect(w / 2 - d / 2, 0.54f * h - d / 2, w / 2 + d / 2, 0.54f * h + d / 2)) } // window
        6 -> box(0.28f, 0.24f, 0.72f, 0.44f) // upper body
        7 -> box(0.28f, 0.3f, 0.72f, 0.36f) // stripe
        8 -> { p.moveTo(0.28f * w, 0.24f * h); p.quadraticTo(0.3f * w, 0.1f * h, 0.5f * w, 0.03f * h); p.quadraticTo(0.7f * w, 0.1f * h, 0.72f * w, 0.24f * h); p.close() } // nose cone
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
fun RocketView(colors: Map<Int, Color>, modifier: Modifier = Modifier, preview: Pair<Int, Color>? = null) {
    Canvas(modifier) {
        // Draw order keeps the window and stripe on top of the body.
        for (i in listOf(1, 2, 0, 3, 4, 6, 8, 7, 5, 9)) {
            val path = rocketPart(i, size)
            val col = if (preview != null && preview.first == i) preview.second else colors[i]
            if (col != null) {
                drawPath(path, col)
                drawPath(path, Color.Black.copy(alpha = 0.18f), style = Stroke(width = 1.5.dp.toPx()))
                if (i == 5) drawCircle(Color.White.copy(alpha = 0.75f), radius = 0.13f * size.width * 0.62f, center = Offset(size.width / 2, 0.54f * size.height))
            } else {
                drawPath(path, Color.White.copy(alpha = 0.16f))
                drawPath(path, Color.White.copy(alpha = 0.45f), style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
            }
        }
    }
}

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
                if (lastStep) { c.ended(); return@launch }
                colors.clear()
                lift.snapTo(0f)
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
        val rocketX by animateDpAsState(maxWidth * (if (options.isEmpty()) 0.5f else 0.34f), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "rx")
        WorldBackground(2)
        // Launch pad
        Box(Modifier.offset(x = rocketX - w * 0.75f, y = full - 26.dp).size(w * 1.5f, 24.dp).background(Color.White.copy(alpha = 0.25f), CircleShape))
        Box(Modifier.offset(x = rocketX - w / 2, y = full - h - 16.dp - (full + h) * lift.value).size(w, h), contentAlignment = Alignment.Center) {
            if (lift.value > 0f) Box(Modifier.align(Alignment.BottomCenter).offset(y = h * 0.12f).size(w * 0.3f, h * 0.22f).background(Theme.sun, CircleShape))
            RocketView(colors, Modifier.fillMaxSize())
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
                ) { RocketView(colors, Modifier.size(62.dp * big, 110.dp * big), preview = colors.size to col) }
            }
        }
        countdown?.let {
            Text(it, fontSize = if (it.length > 1) 56.sp else 104.sp, fontWeight = FontWeight.Black, color = Theme.sun, modifier = Modifier.align(Alignment.Center))
        }
    }
}

// ------------------------------------------------------------------ 6. Pairs

private data class PairCard(val id: Int, val item: PracticeItem)

@Composable
fun Pairs(c: GameController) {
    val pairCount = PairsRules.pairsFor(c.ageBand)
    var deal by remember { mutableIntStateOf(0) }
    val cards = remember(deal) {
        val items = c.drawBoard(pairCount)
        (items + items).mapIndexed { i, it -> PairCard(deal * 100 + i, it) }.shuffled()
    }
    val up = remember(deal) { mutableStateListOf<Int>() }
    val matched = remember(deal) { mutableStateListOf<Int>() }
    var first by remember(deal) { mutableStateOf<PairCard?>(null) }
    var pile by remember { mutableIntStateOf(0) }
    var confetti by remember { mutableIntStateOf(0) }
    var revealAll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Upright, the cards use the full width and the star pile sits in a strip underneath.
    val upright = isUpright()
    val cols = if (cards.size <= 8 || upright) 4 else 6
    val rowCount = ((cards.size + cols - 1) / cols).coerceAtLeast(1)

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.2f)
        val cardGrid: @Composable (Modifier) -> Unit = { gridMod ->
            BoxWithConstraints(gridMod) {
                val side = minOf((maxWidth - 10.dp * (cols - 1)) / cols, (maxHeight - 10.dp * (rowCount - 1)) / rowCount, 150.dp * big()).coerceAtLeast(56.dp)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                    cards.chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { card ->
                                val faceUp = card.id in up || card.id in matched || revealAll
                                Box(
                                    Modifier.size(side).squish(enabled = !faceUp && !c.busy && !c.finished && up.size < 2) {
                                        up.add(card.id)
                                        c.effect(Effect.FLIP)
                                        c.prompt(card.item, actionLabel = "I said it!", actionEmoji = "ic:check") {
                                            scope.launch {
                                                val f = first
                                                if (f == null) first = card
                                                else {
                                                    first = null
                                                    if (f.item.identity == card.item.identity) {
                                                        pause(c, 400); matched.add(f.id); matched.add(card.id); pile++; confetti++; c.effect(Effect.MATCH)
                                                    } else { pause(c, 900); c.effect(Effect.FLIP) } // both flip back gently
                                                    up.remove(f.id); up.remove(card.id)
                                                }
                                                if (c.finished) {
                                                    revealAll = true; c.effect(Effect.CHEER); pause(c, 2600); c.ended()
                                                } else if (matched.size == cards.size) {
                                                    pause(c, 600); deal++ // a cleared board deals a new one
                                                }
                                            }
                                        }
                                    }.semantics { contentDescription = if (card.id in matched) "Matched: ${card.item.word}" else if (faceUp) card.item.word else "Face-down card" },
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
        }
        val pilePanel: @Composable () -> Unit = {
            Flow(upright, Modifier.width(if (upright) 260.dp else 126.dp).panel().padding(10.dp), spacing = 8.dp) {
                Token(c, if (upright) 56.dp else 70.dp)
                // Matched pairs stack up as stars, not a number.
                Column { for (line in (0 until pile.coerceAtMost(12)).chunked(if (upright) 6 else 3)) Row { line.forEach { _ -> Star(22.dp, modifier = Modifier.padding(2.dp)) } } }
            }
        }
        val pad = Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 8.dp)
        if (upright) Column(pad, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cardGrid(Modifier.weight(1f).fillMaxWidth())
            pilePanel()
        } else Row(pad, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            cardGrid(Modifier.weight(1f).fillMaxHeight())
            pilePanel()
        }
        ConfettiBurst(confetti, c.calm, 20)
        if (revealAll) Finale(c, "game_pairs")
    }
}
