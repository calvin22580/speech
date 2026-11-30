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

private val DICE = listOf("⚀", "⚁", "⚂", "⚃", "⚄", "⚅")

/** Reaction pacing (GAM-06): reactions last 3 seconds or less. */
private suspend fun pause(c: GameController, ms: Long) = delay(if (c.calm) ms / 3 else ms)

// ------------------------------------------------------------------ 1. Ladder Climb

@Composable
fun LadderClimb(c: GameController) {
    val plan = remember { LadderPlan.create(c.steps) }
    val themes = listOf(
        Triple(Color(0xFFB8E0A8), "🌿", "💧"), // jungle: vines and waterfalls
        Triple(Color(0xFFD6D3CF), "🪜", "🛝"), // castle: stairs and chutes
        Triple(Color(0xFF283058), "🚀", "☄️"), // space: rocket boosts and comet tails
    )
    val (bg, up, down) = themes[c.theme]
    var pos by remember { mutableIntStateOf(0) }
    var turn by remember { mutableIntStateOf(0) }
    var die by remember { mutableStateOf("🎲") }
    var celebrate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(turn) {
        if (turn < c.steps) {
            pause(c, 400)
            c.prompt(actionLabel = "Roll!", actionEmoji = "🎲") {
                scope.launch {
                    val roll = plan.rolls[turn]
                    if (!c.calm) repeat(6) { die = DICE.random(); delay(80) }
                    die = DICE[roll - 1]
                    c.effect(Effect.TAP)
                    val target = pos + roll
                    while (pos < target) { pos++; delay(if (c.calm) 40 else 160) }
                    val landed = plan.path[turn]
                    if (landed != pos) { delay(250); c.effect(Effect.POP); pos = landed }
                    if (turn == c.steps - 1) {
                        celebrate = true
                        c.effect(Effect.CHEER)
                        pause(c, 2400)
                        c.ended()
                    } else turn++
                }
            }
        }
    }

    val cols = 10
    val rows = (plan.squares + cols - 1) / cols
    Row(Modifier.fillMaxSize().background(bg).padding(top = 64.dp, start = 8.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            for (r in rows - 1 downTo 0) {
                Row(Modifier.weight(1f)) {
                    val order = (0 until cols).map { k -> if (r % 2 == 0) k else cols - 1 - k } // winding path
                    for (k in order) {
                        val sq = r * cols + k + 1
                        if (sq > plan.squares) { Spacer(Modifier.weight(1f)); continue }
                        Box(
                            Modifier.weight(1f).fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(8.dp))
                                .background(if ((sq + r) % 2 == 0) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                sq == plan.squares -> Text("🏁", fontSize = 20.sp)
                                plan.ladders.containsKey(sq) -> Text(up, fontSize = 18.sp)
                                plan.slides.containsKey(sq) -> Text(down, fontSize = 18.sp)
                            }
                            if (sq == pos) Text(c.avatarEmoji, fontSize = 26.sp, modifier = Modifier.scale(if (celebrate) 1.4f else 1f))
                        }
                    }
                }
            }
        }
        Column(Modifier.width(140.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (pos == 0) Text(c.avatarEmoji, fontSize = 40.sp)
            Text(die, fontSize = 72.sp, color = Color.Black, modifier = Modifier.semantics { contentDescription = "Dice" })
            if (celebrate) Text("👑🎉", fontSize = 48.sp)
        }
    }
}

// ------------------------------------------------------------------ 2. Balloon Pop

private data class Balloon(val id: Int, val color: Color, val phase: Float)

@Composable
fun BalloonPop(c: GameController) {
    val themes = listOf(Color(0xFFFFF1D6) to "🎈", Color(0xFFCDE9FF) to "🎈", Color(0xFFB9E3EA) to "🫧")
    val (bg, icon) = themes[c.theme]
    val colors = listOf(Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFFFDD835), Color(0xFF8E24AA), Color(0xFFFB8C00))
    var popped by remember { mutableIntStateOf(0) }
    val waveSize = minOf(20, c.steps)
    var wave by remember { mutableStateOf(List(minOf(waveSize, c.steps)) { Balloon(it, colors[it % colors.size], Random.nextFloat() * 6f) }) }
    val gone = remember { mutableStateListOf<Int>() }
    val strip = remember { mutableStateListOf<String>() }
    var confetti by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val t = rememberInfiniteTransition(label = "drift")
    val drift by t.animateFloat(0f, 6.28f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "d")

    Column(Modifier.fillMaxSize().background(bg).padding(top = 64.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val perRow = 5
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                wave.chunked(perRow).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { b ->
                            val dy = if (c.calm) 0f else sin(drift + b.phase) * 8f
                            Box(Modifier.size(72.dp).offset(y = dy.dp), contentAlignment = Alignment.Center) {
                                if (b.id !in gone) Box(
                                    Modifier.size(68.dp).clip(CircleShape).background(b.color.copy(alpha = 0.85f))
                                        .clickable(enabled = !c.busy && !ending, onClickLabel = "pop it", role = Role.Button) {
                                            c.effect(Effect.TAP)
                                            c.prompt(actionLabel = "Pop!", actionEmoji = icon) { item ->
                                                gone.add(b.id)
                                                strip.add(item.image)
                                                confetti++
                                                popped++
                                                scope.launch {
                                                    if (popped >= c.steps) {
                                                        ending = true; c.effect(Effect.CHEER); pause(c, 2500); c.ended()
                                                    } else if (gone.size == wave.size) {
                                                        pause(c, 600)
                                                        val n = minOf(waveSize, c.steps - popped)
                                                        gone.clear()
                                                        wave = List(n) { Balloon(1000 * popped + it, colors[it % colors.size], Random.nextFloat() * 6f) }
                                                    }
                                                }
                                            }
                                        }.semantics { contentDescription = "Balloon" },
                                    contentAlignment = Alignment.Center,
                                ) { Text(icon, fontSize = 34.sp) }
                            }
                        }
                    }
                }
            }
            if (confetti > 0) Confetti(confetti, c.calm)
            if (ending) Text("🎈🎁", fontSize = 96.sp, modifier = Modifier.align(Alignment.Center))
        }
        Row(Modifier.fillMaxWidth().height(56.dp).background(Color.White.copy(alpha = 0.6f)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            strip.takeLast(18).forEach { Text(it, fontSize = 28.sp) }
        }
    }
}

@Composable
private fun Confetti(key: Int, calm: Boolean) {
    if (calm) return // UX-08/09: no flashing or bursts in calm mode
    val anim = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { anim.snapTo(0f); anim.animateTo(1f, tween(900)) }
    if (anim.value in 0.01f..0.99f) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("🎉", fontSize = (40 + 80 * anim.value).sp, modifier = Modifier.scale(1f - anim.value * 0.3f))
    }
}

// ------------------------------------------------------------------ 3. Feed the Monster

@Composable
fun FeedTheMonster(c: GameController) {
    val monsters = listOf(Color(0xFF7CB342), Color(0xFF5C6BC0), Color(0xFFEF6C00)) // three monster friends
    val body = monsters[c.theme]
    var fed by remember { mutableIntStateOf(0) }
    var card by remember { mutableStateOf<String?>(null) }
    var munch by remember { mutableStateOf(false) }
    var dancing by remember { mutableStateOf(false) }
    val arrive = remember { Animatable(1f) }
    val fly = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val t = rememberInfiniteTransition(label = "dance")
    val wiggle by t.animateFloat(-8f, 8f, infiniteRepeatable(tween(300), RepeatMode.Reverse), label = "w")

    LaunchedEffect(fed) {
        if (fed < c.steps) {
            fly.snapTo(0f)
            card = "🃏"
            arrive.snapTo(1f)
            arrive.animateTo(0f, tween(if (c.calm) 0 else 700))
            c.prompt(actionLabel = "Feed!", actionEmoji = "🍴") { item ->
                scope.launch {
                    card = item.image
                    fly.animateTo(1f, tween(if (c.calm) 100 else 500))
                    card = null
                    munch = true
                    c.effect(Effect.POP)
                    pause(c, 600)
                    munch = false
                    if (fed + 1 >= c.steps) {
                        dancing = true; c.effect(Effect.CHEER); pause(c, 2500); c.ended()
                    } else fed++
                }
            }
        }
    }
    val grow = 1f + 0.5f * fed / c.steps.coerceAtLeast(1)
    Box(Modifier.fillMaxSize().background(Color(0xFFFFF4E0)).padding(top = 64.dp)) {
        // Conveyor belt
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).background(Color(0xFF8D6E63)))
        Box(Modifier.align(Alignment.CenterStart).padding(start = 60.dp)
            .rotate(if (dancing && !c.calm) wiggle else 0f).scale(grow), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(200.dp).semantics { contentDescription = "Monster" }) {
                drawCircle(body, radius = size.minDimension / 2)
                drawCircle(Color.White, radius = 26f, center = Offset(size.width * 0.35f, size.height * 0.32f))
                drawCircle(Color.White, radius = 26f, center = Offset(size.width * 0.65f, size.height * 0.32f))
                drawCircle(Color.Black, radius = 11f, center = Offset(size.width * 0.37f, size.height * 0.34f))
                drawCircle(Color.Black, radius = 11f, center = Offset(size.width * 0.63f, size.height * 0.34f))
                val mouthH = if (munch) size.height * 0.08f else size.height * 0.28f
                drawOval(Color(0xFF5D1F1F), topLeft = Offset(size.width * 0.27f, size.height * 0.55f), size = Size(size.width * 0.46f, mouthH))
                // Spots appear as the monster eats ("changes pattern")
                repeat((fed / 3).coerceAtMost(8)) { i ->
                    drawCircle(Color.White.copy(alpha = 0.35f), radius = 12f, center = Offset(size.width * (0.2f + 0.08f * i), size.height * (0.85f - (i % 2) * 0.08f)))
                }
            }
            if (dancing) Text("🎁", fontSize = 48.sp, modifier = Modifier.align(Alignment.TopEnd))
        }
        card?.let {
            Text(it, fontSize = 72.sp, modifier = Modifier.align(Alignment.BottomEnd)
                .padding(end = (40 + 600 * arrive.value).dp.coerceAtMost(600.dp), bottom = 30.dp)
                .offset(x = (-400 * fly.value).dp, y = (-120 * fly.value).dp))
        }
    }
}

// ------------------------------------------------------------------ 4. Treasure Dig

@Composable
fun TreasureDig(c: GameController) {
    val themes = listOf(Color(0xFFF6E0A8) to "⛰️", Color(0xFFB5D99C) to "🟫", Color(0xFFEAF4FB) to "🏔️") // beach, garden, snowy hill
    val (bg, mound) = themes[c.theme]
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

    Row(Modifier.fillMaxSize().background(bg).padding(top = 64.dp, start = 8.dp, end = 8.dp, bottom = 8.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
            for (r in 0 until rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (k in 0 until cols) {
                    val idx = r * cols + k
                    if (idx >= moundsHere) { Spacer(Modifier.size(64.dp)); continue }
                    val key = beach * 100 + idx
                    Box(
                        Modifier.size(72.dp).clickable(enabled = !c.busy && key !in found && digging == null && !chest, onClickLabel = "dig", role = Role.Button) {
                            digging = key
                            c.effect(Effect.TAP)
                            scope.launch {
                                pause(c, 400)
                                c.prompt(actionLabel = "Dig!", actionEmoji = "⛏️") { item ->
                                    found[key] = listOf("🪙", "🐚", "💎").random()
                                    digging = null
                                    bag++
                                    c.effect(Effect.POP)
                                    scope.launch {
                                        if (bag >= c.steps) {
                                            chest = true; c.effect(Effect.CHEER); pause(c, 2500); c.ended()
                                        } else if (found.keys.count { it / 100 == beach } >= moundsHere) {
                                            pause(c, 700); beach++
                                        }
                                    }
                                }
                            }
                        }.semantics { contentDescription = if (key in found) "Treasure found" else "Sand hill, row ${r + 1}, column ${k + 1}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(found[key] ?: if (digging == key) "⛏️" else mound, fontSize = 40.sp)
                    }
                }
            }
        }
        Column(Modifier.width(130.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(if (chest) "🧰🎁" else "👜", fontSize = 64.sp)
            // The bag fills as a picture, not a number (GAM-04).
            Text("🪙".repeat((bag * 6 / c.steps.coerceAtLeast(1)).coerceAtMost(6)), fontSize = 18.sp, textAlign = TextAlign.Center)
            Text("🗺️", fontSize = 40.sp)
        }
    }
}

// ------------------------------------------------------------------ 5. Rocket Builder

@Composable
fun RocketBuilder(c: GameController) {
    // Bottom to top: one part per word, 10 parts per build.
    val themes = listOf(
        listOf("🔥🔥", "◀️🟥▶️", "⬜⬜", "🔵", "⬜⬜", "🔵", "⬜⬜", "🟥", "⬜", "🔺"),
        listOf("🦿🦿", "🟦🟦", "🦾🟦🦾", "🔋", "🟦🟦", "⚙️", "🟦", "🤖", "📡", "💡"),
        listOf("🟨🟨🟨🟨", "🟨🚪🟨", "🟨🟨🟨", "🐚", "🟨🟨", "🟨🟨", "🟨", "🟨", "🏰", "🚩"),
    )
    val parts = themes[c.theme]
    val bgs = listOf(Color(0xFF1B2440), Color(0xFFE3E8EE), Color(0xFFF6E0A8))
    var built by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<String?>(null) }
    val lift = remember { Animatable(0f) }
    var turn by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(turn) {
        if (turn < c.steps) c.prompt(actionLabel = "Build!", actionEmoji = "🔧") {
            scope.launch {
                built++
                c.effect(Effect.POP)
                val lastStep = turn == c.steps - 1
                if (built == RocketRules.PARTS_PER_ROCKET || lastStep) {
                    for (n in listOf("3", "2", "1")) { countdown = n; c.say(n); pause(c, 700) }
                    countdown = if (c.theme == 0) "Blast off!" else "Hooray!"
                    c.say(countdown!!)
                    c.effect(Effect.CHEER)
                    lift.animateTo(1f, tween(if (c.calm) 200 else 1500))
                    countdown = null
                    if (lastStep) { c.ended(); return@launch }
                    built = 0
                    lift.snapTo(0f)
                }
                turn++
            }
        }
    }
    Box(Modifier.fillMaxSize().background(bgs[c.theme]).padding(top = 64.dp)) {
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).offset(y = (-700 * lift.value).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            for (i in (built - 1) downTo 0) Text(parts[i % parts.size], fontSize = 34.sp)
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(Color(0xFF616161)))
        countdown?.let { Text(it, fontSize = 72.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFB84D), modifier = Modifier.align(Alignment.Center)) }
        // Ghost of the parts still to come, so children see the goal.
        Column(Modifier.align(Alignment.BottomEnd).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            for (i in parts.indices.reversed()) Text(parts[i], fontSize = 14.sp, color = Color.White, modifier = Modifier.scale(if (i < built) 1f else 0.9f))
        }
    }
}

// ------------------------------------------------------------------ 6. Pairs

private data class PairCard(val id: Int, val item: PracticeItem)

@Composable
fun Pairs(c: GameController) {
    val backs = listOf("🐄", "🐟", "🚀") // farm, ocean, space card backs
    val back = backs[c.theme]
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
    var flips by remember { mutableIntStateOf(0) }
    var revealAll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cols = if (cards.size <= 8) 4 else 6

    Row(Modifier.fillMaxSize().background(Color(0xFFE8F5E9)).padding(top = 64.dp, start = 12.dp, end = 12.dp, bottom = 12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
            cards.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { card ->
                        val faceUp = card.id in up || card.id in matched || revealAll
                        Box(
                            Modifier.size(width = 84.dp, height = 104.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (card.id in matched) Color.White.copy(alpha = 0.3f) else if (faceUp) Color.White else Color(0xFF7E57C2))
                                .border(2.dp, Color(0xFF4527A0), RoundedCornerShape(14.dp))
                                .clickable(enabled = !faceUp && !c.busy && !c.finished && up.size < 2, onClickLabel = "turn over", role = Role.Button) {
                                    up.add(card.id)
                                    c.effect(Effect.TAP)
                                    c.prompt(card.item, actionLabel = "I said it!", actionEmoji = "🗣️") {
                                        flips++
                                        scope.launch {
                                            val f = first
                                            if (f == null) first = card
                                            else {
                                                first = null
                                                if (f.item.identity == card.item.identity) {
                                                    pause(c, 400); matched.add(f.id); matched.add(card.id); pile++; c.effect(Effect.POP)
                                                } else pause(c, 900) // both flip back gently
                                                up.remove(f.id); up.remove(card.id)
                                            }
                                            if (c.finished) {
                                                revealAll = true; c.effect(Effect.CHEER); pause(c, 2500); c.ended()
                                            } else if (matched.size == cards.size) {
                                                pause(c, 600); deal++ // a cleared board deals a new one
                                            }
                                        }
                                    }
                                }.semantics { contentDescription = if (card.id in matched) "Matched: ${card.item.word}" else if (faceUp) card.item.word else "Face-down card" },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (card.id !in matched) Text(if (faceUp) card.item.image else back, fontSize = 44.sp)
                        }
                    }
                }
            }
        }
        Column(Modifier.width(110.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("🗂️", fontSize = 56.sp)
            Text("🟪".repeat(pile.coerceAtMost(8)), fontSize = 16.sp, textAlign = TextAlign.Center)
            if (revealAll) Text("🎉", fontSize = 56.sp)
        }
    }
}
