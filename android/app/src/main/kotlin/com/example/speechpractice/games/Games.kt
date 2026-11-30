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
import kotlin.math.sin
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

@Composable
fun LadderClimb(c: GameController) {
    val plan = remember { LadderPlan.create(c.steps) }
    var pos by remember { mutableIntStateOf(0) }
    var turn by remember { mutableIntStateOf(0) }
    var die by remember { mutableIntStateOf(0) }
    var celebrate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(turn) {
        if (turn < c.steps) {
            pause(c, 400)
            c.prompt(actionLabel = "Roll!", actionEmoji = "ic:dice") {
                scope.launch {
                    val roll = plan.rolls[turn]
                    if (!c.calm) repeat(6) { die = Random.nextInt(1, 7); delay(80) }
                    die = roll
                    c.effect(Effect.TAP)
                    val target = pos + roll
                    while (pos < target) { pos++; c.effect(Effect.STEP); delay(if (c.calm) 40 else 170) }
                    val landed = plan.path[turn]
                    if (landed != pos) { delay(250); c.effect(if (landed > pos) Effect.CLIMB else Effect.SLIDE); pos = landed }
                    if (turn == c.steps - 1) {
                        celebrate = true
                        c.effect(Effect.CHEER)
                        c.say("You made it to the top!")
                        pause(c, 2600)
                        c.ended()
                    } else turn++
                }
            }
        }
    }

    val cols = 10
    val rows = (plan.squares + cols - 1) / cols
    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        Row(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Theme.worldDeep[c.theme % 3].copy(alpha = 0.55f)).padding(6.dp)) {
                for (r in rows - 1 downTo 0) {
                    Row(Modifier.weight(1f)) {
                        val order = (0 until cols).map { k -> if (r % 2 == 0) k else cols - 1 - k } // winding path
                        for (k in order) {
                            val sq = r * cols + k + 1
                            if (sq > plan.squares) { Spacer(Modifier.weight(1f)); continue }
                            BoxWithConstraints(
                                Modifier.weight(1f).fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (sq == plan.squares) Theme.sun else if ((sq + r) % 2 == 0) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                val side = minOf(maxWidth, maxHeight)
                                when {
                                    sq == plan.squares -> Star(side * 0.6f)
                                    plan.ladders.containsKey(sq) -> Art("sp_ladder", Modifier.size(side * 0.86f))
                                    plan.slides.containsKey(sq) -> Art("sp_slide", Modifier.size(side * 0.86f))
                                }
                                if (sq == pos) Token(c, side * 0.9f, Modifier.scale(if (celebrate) 1.3f else 1f))
                            }
                        }
                    }
                }
            }
            Column(Modifier.width(124.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (pos == 0) Token(c, 64.dp)
                Die(die)
            }
        }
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
    val strip = remember { mutableStateListOf<String>() }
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
                val bh = minOf(84.dp, maxHeight / 3 - 6.dp)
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
                                            c.prompt(actionLabel = "Pop!", actionEmoji = "ic:tap") { item ->
                                                gone.add(b.id)
                                                c.effect(Effect.POP)
                                                strip.add(item.image)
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
            // What has been popped so far, as pictures (no numbers).
            Row(Modifier.fillMaxWidth().height(60.dp).background(Color.White.copy(alpha = 0.55f)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                strip.takeLast(12).forEach { PictureCard(it, 46.dp) }
            }
        }
    }
}

// ------------------------------------------------------------------ 3. Feed the Monster

@Composable
fun FeedTheMonster(c: GameController) {
    var fed by remember { mutableIntStateOf(0) }
    var card by remember { mutableStateOf<String?>(null) }
    var munch by remember { mutableStateOf(false) }
    var dancing by remember { mutableStateOf(false) }
    var hearts by remember { mutableIntStateOf(0) }
    val arrive = remember { Animatable(1f) }
    val fly = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val t = rememberInfiniteTransition(label = "dance")
    val wiggle by t.animateFloat(-7f, 7f, infiniteRepeatable(tween(300), RepeatMode.Reverse), label = "w")
    val squash by animateFloatAsState(if (munch) 0.9f else 1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium), label = "munch")

    LaunchedEffect(fed) {
        if (fed < c.steps) {
            fly.snapTo(0f)
            card = ""
            arrive.snapTo(1f)
            arrive.animateTo(0f, tween(if (c.calm) 0 else 700))
            c.prompt(actionLabel = "Feed!", actionEmoji = "ic:food") { item ->
                scope.launch {
                    card = item.image
                    c.effect(Effect.WHOOSH)
                    fly.animateTo(1f, tween(if (c.calm) 100 else 500))
                    card = null
                    munch = true
                    hearts++
                    c.effect(Effect.MUNCH)
                    pause(c, 600)
                    munch = false
                    if (fed + 1 >= c.steps) {
                        dancing = true; c.effect(Effect.CHEER); c.say("Yum yum!"); pause(c, 2600); c.ended()
                    } else fed++
                }
            }
        }
    }
    val grow = 0.8f + 0.35f * fed / c.steps.coerceAtLeast(1)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        val base = minOf(h * 0.62f, 260.dp)
        WorldBackground(c.theme, dim = 0.1f)
        // The monster sits on the left and grows a little with every word.
        Box(Modifier.offset(x = w * 0.27f - base / 2, y = h - base - 24.dp).size(base), contentAlignment = Alignment.Center) {
            Art("sp_monster", Modifier.fillMaxSize().rotate(if (dancing && !c.calm) wiggle else 0f).scale(grow * (2f - squash), grow * squash)
                .semantics { contentDescription = "Monster" })
            ConfettiBurst(hearts, c.calm, 14)
        }
        card?.let { ref ->
            val startX = w * 0.72f + w * 0.4f * arrive.value
            val endX = w * 0.27f
            val y0 = h * 0.56f
            val y1 = h - base * 0.55f
            val x = startX + (endX - startX) * fly.value
            val y = y0 + (y1 - y0) * fly.value
            Box(Modifier.offset(x = x - 60.dp, y = y - 60.dp).scale(1f - 0.75f * fly.value)) {
                if (ref.isEmpty()) Box(Modifier.size(120.dp).card(24.dp, Theme.grape), contentAlignment = Alignment.Center) { Star(54.dp) }
                else PictureCard(ref, 120.dp)
            }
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

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        Row(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (r in 0 until rows) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    for (k in 0 until cols) {
                        val idx = r * cols + k
                        if (idx >= moundsHere) { Spacer(Modifier.size(72.dp)); continue }
                        val key = beach * 100 + idx
                        Box(
                            Modifier.sizeIn(minWidth = 64.dp, minHeight = 64.dp, maxWidth = 96.dp, maxHeight = 96.dp).fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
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
            Spacer(Modifier.width(12.dp))
            Column(Modifier.width(140.dp).panel().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Art(if (chest) "sp_chest_open" else "sp_chest", Modifier.size(110.dp))
                // The chest fills as a picture, not a number (GAM-04).
                Row(Modifier.height(32.dp)) {
                    repeat((bag * 5 / c.steps.coerceAtLeast(1)).coerceAtMost(5)) { Art("sp_coin", Modifier.size(24.dp)) }
                }
            }
        }
        if (chest) Finale(c, "sp_chest_open")
    }
}

// ------------------------------------------------------------------ 5. Rocket Builder

@Composable
fun RocketBuilder(c: GameController) {
    var built by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<String?>(null) }
    var sparkle by remember { mutableIntStateOf(0) }
    val lift = remember { Animatable(0f) }
    var turn by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val shown by animateFloatAsState(built.toFloat() / RocketRules.PARTS_PER_ROCKET, spring(dampingRatio = 0.6f), label = "built")

    LaunchedEffect(turn) {
        if (turn < c.steps) c.prompt(actionLabel = "Build!", actionEmoji = "ic:build") {
            scope.launch {
                built++
                sparkle++
                c.effect(Effect.SPARKLE)
                val lastStep = turn == c.steps - 1
                if (built == RocketRules.PARTS_PER_ROCKET || lastStep) {
                    pause(c, 500)
                    for ((n, line) in listOf("3" to "Three.", "2" to "Two.", "1" to "One.")) { countdown = n; c.say(line); c.effect(Effect.DING); pause(c, 800) }
                    countdown = "Blast off!"
                    c.say("Blast off!")
                    c.effect(Effect.WHOOSH)
                    lift.animateTo(1f, tween(if (c.calm) 200 else 1600, easing = FastOutLinearInEasing))
                    c.effect(Effect.CHEER)
                    countdown = null
                    if (lastStep) { c.ended(); return@launch }
                    built = 0
                    lift.snapTo(0f)
                }
                turn++
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = minOf(maxHeight - TOP_BAR - 20.dp, 330.dp)
        val full = maxHeight
        WorldBackground(2)
        // The rocket appears from the bottom up, one slice for every word; the faint outline shows the goal.
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).offset(y = -(full + h) * lift.value).size(h), contentAlignment = Alignment.Center) {
            Art("sp_rocket", Modifier.fillMaxSize().alpha(0.22f))
            Art("sp_rocket", Modifier.fillMaxSize().drawWithContent {
                clipRect(top = size.height * (1f - shown.coerceIn(0f, 1f))) { this@drawWithContent.drawContent() }
            })
            ConfettiBurst(sparkle, c.calm, 12)
        }
        // Build meter: one light per part.
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 28.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.3f)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (i in RocketRules.PARTS_PER_ROCKET - 1 downTo 0) Box(Modifier.size(34.dp, 12.dp).background(if (i < built) Theme.sun else Color.White.copy(alpha = 0.3f), CircleShape))
        }
        Token(c, 76.dp, Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 24.dp))
        countdown?.let {
            Text(it, fontSize = if (it.length > 1) 60.sp else 104.sp, fontWeight = FontWeight.Black, color = Theme.sun, modifier = Modifier.align(Alignment.Center))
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
    val cols = if (cards.size <= 8) 4 else 6
    val rowCount = ((cards.size + cols - 1) / cols).coerceAtLeast(1)

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.2f)
        Row(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val side = minOf((maxWidth - 10.dp * (cols - 1)) / cols, (maxHeight - 10.dp * (rowCount - 1)) / rowCount, 150.dp).coerceAtLeast(56.dp)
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
            Spacer(Modifier.width(12.dp))
            Column(Modifier.width(126.dp).panel().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Token(c, 70.dp)
                Spacer(Modifier.height(8.dp))
                // Matched pairs stack up as stars, not a number.
                for (line in (0 until pile.coerceAtMost(12)).chunked(3)) Row { line.forEach { _ -> Star(22.dp, modifier = Modifier.padding(2.dp)) } }
            }
        }
        ConfettiBurst(confetti, c.calm, 20)
        if (revealAll) Finale(c, "game_pairs")
    }
}
