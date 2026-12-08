package com.example.speechpractice.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.BusyScene
import com.example.speechpractice.core.PracticeItem
import com.example.speechpractice.core.SceneShape
import com.example.speechpractice.core.TalkingGames
import com.example.speechpractice.screens.GameController
import com.example.speechpractice.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

// Talking games (Update Brief 4, 2.7): saying words in sentences. Never offered in Listening mode.

/** Draws busy picture shapes, given in scene units, at [k] pixels per unit. */
internal fun DrawScope.sceneShapes(shapes: List<SceneShape>, k: Float) {
    for (s in shapes) {
        val p = s.p
        val c = Color(s.colour)
        when (s.kind) {
            "rect" -> if (p.size > 4 && p[4] > 0f) drawRoundRect(c, Offset(p[0] * k, p[1] * k), Size(p[2] * k, p[3] * k), CornerRadius(p[4] * k))
                else drawRect(c, Offset(p[0] * k, p[1] * k), Size(p[2] * k, p[3] * k))
            "oval" -> drawOval(c, Offset((p[0] - p[2]) * k, (p[1] - p[3]) * k), Size(p[2] * 2 * k, p[3] * 2 * k))
            "grad" -> drawRect(
                Brush.verticalGradient(listOf(c, Color(s.colour2)), startY = p[1] * k, endY = (p[1] + p[3]) * k),
                Offset(p[0] * k, p[1] * k), Size(p[2] * k, p[3] * k),
            )
            "poly", "line" -> {
                val path = Path()
                path.moveTo(p[0] * k, p[1] * k)
                var i = 2
                while (i + 1 < p.size) { path.lineTo(p[i] * k, p[i + 1] * k); i += 2 }
                if (s.kind == "poly") { path.close(); drawPath(path, c) }
                else drawPath(path, c, style = Stroke(width = s.width * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** A word picture as a round sticker, the way pictures hide in a busy picture. */
@Composable
private fun SceneSticker(item: PracticeItem, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).shadow(size * 0.06f, CircleShape).background(Color.White, CircleShape).border(size * 0.03f, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        Picture(item.image, size * 0.8f, Modifier.clip(CircleShape))
    }
}

private class Hidden(val spot: Int, val item: PracticeItem)

// ------------------------------------------------------------------ Busy picture

/**
 * Busy picture: pictures with the child's sounds hide around a big scene (the park, the kitchen, the beach). The child
 * scrolls, finds one, taps it and says a sentence about it ("I found a cat."), and the grown-up scores as usual. When
 * every picture is found the next scene opens. Players take turns finding, and everyone's finds count together.
 */
@Composable
fun BusyPicture(c: GameController) {
    val pack = c.app.pack
    var round by remember { mutableIntStateOf(0) }
    val scene = remember(round) { TalkingGames.scene(pack, round) }
    val hidden = remember(round) {
        val sc = scene ?: return@remember emptyList()
        val items = c.drawBoard(TalkingGames.busyCount(c.ageBand, sc.spots.size))
        TalkingGames.hidingPlaces(sc, items.size, Random.Default).zip(items) { spot, item -> Hidden(spot, item) }
    }
    val bySpot = remember(round) { hidden.associateBy { it.spot } }
    val found = remember(round) { mutableStateListOf<Int>() }
    val finds = remember { mutableStateMapOf<Int, Int>() }
    var looking by remember { mutableStateOf<Int?>(null) }
    var hint by remember(round) { mutableStateOf<Int?>(null) }
    var quietSince by remember(round) { mutableLongStateOf(System.currentTimeMillis()) }
    var note by remember { mutableStateOf<String?>(null) }
    var confetti by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val hs = rememberScrollState()
    val vs = rememberScrollState()

    LaunchedEffect(round) {
        if (round > 0) { hs.scrollTo(0); vs.scrollTo(0) }
        // The first scene is introduced by the how-to-play card; later ones get a line of their own.
        if (round > 0) scene?.let { c.say("Let's explore ${it.name}!") }
    }
    // A gentle hint when nothing has been found for a while: one hidden picture wiggles.
    LaunchedEffect(round, found.size, looking) {
        while (true) {
            delay(1000)
            if (looking != null || c.busy || ending) { quietSince = System.currentTimeMillis(); continue }
            if (hint == null && System.currentTimeMillis() - quietSince > 12_000) {
                hint = hidden.filter { it.spot !in found }.randomOrNull()?.spot
            }
        }
    }

    fun tap(h: Hidden) {
        if (looking != null || h.spot in found || c.busy || ending) return
        looking = h.spot
        hint = null
        c.effect(Effect.TAP)
        val frame = TalkingGames.foundSentence(h.item, TalkingGames.article(pack, h.item))
        c.prompt(h.item, frame = frame) {
            val who = c.stepPlayer
            found.add(h.spot)
            finds[who] = (finds[who] ?: 0) + 1
            looking = null
            quietSince = System.currentTimeMillis()
            scope.launch {
                c.effect(Effect.SPARKLE)
                if (c.finished) {
                    ending = true; c.effect(Effect.CHEER); pause(c, 3000); c.ended()
                } else if (found.size >= hidden.size) {
                    // Everything here is found: on to the next place.
                    confetti++
                    note = "You found them all!"
                    c.say("You found them all!")
                    pause(c, 1800)
                    note = null
                    round++
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Theme.cream)) {
        val sc = scene
        if (sc == null) Text("No busy pictures in this version.", Modifier.align(Alignment.Center), fontSize = 18.sp, color = Theme.inkSoft)
        else Column(Modifier.fillMaxSize().systemBarsPadding().padding(bottom = 6.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // The scene fills the height (or the width, if that is bigger) and scrolls to show the rest.
                val unit = maxOf(maxHeight / 100f, maxWidth / sc.width)
                val sceneW = unit * sc.width
                val sceneH = unit * 100f
                Box(Modifier.fillMaxSize().horizontalScroll(hs).verticalScroll(vs)) {
                    BusySceneView(c, sc, bySpot, found, looking, hint, sceneW, sceneH, unit) { tap(it) }
                }
                // Arrows for children who find swiping hard. The one towards a hinted picture glows. Only these
                // yes/no answers are read while scrolling, so the scene itself is not redrawn as it moves.
                val density = LocalDensity.current
                val viewW = with(density) { maxWidth.toPx() }
                val hintX = hint?.let { with(density) { (unit * sc.spots[it].x).toPx() } }
                val canLeft by remember { derivedStateOf { hs.value > 0 } }
                val canRight by remember { derivedStateOf { hs.value < hs.maxValue } }
                val glowLeft by remember(hintX) { derivedStateOf { hintX != null && hintX < hs.value } }
                val glowRight by remember(hintX, viewW) { derivedStateOf { hintX != null && hintX > hs.value + viewW } }
                if (canLeft) ScrollArrow(left = true, glow = glowLeft, calm = c.calm, Modifier.align(Alignment.CenterStart)) {
                    scope.launch { hs.animateScrollTo((hs.value - viewW * 0.7f).toInt().coerceAtLeast(0)) }
                }
                if (canRight) ScrollArrow(left = false, glow = glowRight, calm = c.calm, Modifier.align(Alignment.CenterEnd)) {
                    scope.launch { hs.animateScrollTo((hs.value + viewW * 0.7f).toInt().coerceAtMost(hs.maxValue)) }
                }
            }
            FoundTray(hidden, found)
        }
        ConfettiBurst(confetti, c.calm, 26)
        note?.let { GameNote(it) }
        if (ending) {
            val total = finds.values.sum()
            val title = if (c.isGroup) "Together you found $total pictures!" else if (total == 1) "You found a picture!" else "You found $total pictures!"
            val rows = if (c.isGroup) c.players.mapIndexed { i, p -> ResultRow(p, finds[i] ?: 0) } else emptyList()
            Finale(c, "game_busy", title = title, rows = rows)
        }
    }
}

/** The scene itself: scenery, then each hiding place's picture under its cover, then pictures that have been found on top. */
@Composable
private fun BusySceneView(
    c: GameController, sc: BusyScene, bySpot: Map<Int, Hidden>, found: List<Int>, looking: Int?, hint: Int?,
    sceneW: Dp, sceneH: Dp, unit: Dp, onTap: (Hidden) -> Unit,
) {
    Box(Modifier.size(sceneW, sceneH)) {
        Canvas(Modifier.fillMaxSize()) { sceneShapes(sc.back, size.height / 100f) }
        sc.spots.forEachIndexed { i, sp ->
            val h = bySpot[i]
            val up = i in found || i == looking
            if (h != null && !up) key("pic$i") {
                val side = unit * sp.size
                HiddenSticker(h.item, side, sp.turn, hinted = i == hint, calm = c.calm, Modifier.offset(unit * sp.x - side / 2, unit * sp.y - side / 2))
            }
            Canvas(Modifier.fillMaxSize()) { sceneShapes(sp.cover, size.height / 100f) }
        }
        // Found pictures (and the one being said) rise out of their hiding place.
        for (h in bySpot.values) {
            val up = h.spot in found || h.spot == looking
            if (!up) continue
            key("up${h.spot}") {
                val sp = sc.spots[h.spot]
                val side = unit * sp.size
                RisenSticker(h.item, side, saying = h.spot == looking, done = h.spot in found, calm = c.calm, Modifier.offset(unit * sp.x - side / 2, unit * sp.y - side / 2))
            }
        }
        // Taps: a little bigger than the picture, so touching the bush in front of it counts too.
        for (h in bySpot.values) {
            if (h.spot in found) continue
            val sp = sc.spots[h.spot]
            val side = unit * sp.size * 1.3f
            Box(
                Modifier.offset(unit * sp.x - side / 2, unit * sp.y - side / 2).size(side)
                    .squish(enabled = looking == null && !c.busy) { onTap(h) }
                    .semantics { contentDescription = "Something is hiding here"; role = Role.Button },
            )
        }
    }
}

/** A picture in its hiding place. The hinted one wiggles (calm mode: a soft glow behind it instead). */
@Composable
private fun HiddenSticker(item: PracticeItem, side: Dp, turn: Float, hinted: Boolean, calm: Boolean, modifier: Modifier) {
    if (!hinted) { SceneSticker(item, side, modifier.rotate(turn)); return }
    val t = rememberInfiniteTransition(label = "hint")
    val v by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(if (calm) 1400 else 260), RepeatMode.Reverse), label = "wiggle")
    Box(modifier.graphicsLayer { rotationZ = turn + if (calm) 0f else 9f * v }) {
        if (calm) Box(Modifier.size(side).graphicsLayer { scaleX = 1.3f; scaleY = 1.3f; alpha = 0.45f + 0.25f * v }.background(Theme.sun, CircleShape))
        SceneSticker(item, side)
    }
}

/** A found picture (or the one being said, ringed in yellow), risen above its hiding place, with a tick once it is done. */
@Composable
private fun RisenSticker(item: PracticeItem, side: Dp, saying: Boolean, done: Boolean, calm: Boolean, modifier: Modifier) {
    var shown by remember { mutableStateOf(calm) }
    LaunchedEffect(Unit) { shown = true }
    val k by animateFloatAsState(if (shown) 1f else 0f, if (calm) snap() else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), label = "rise")
    Box(modifier.graphicsLayer { translationY = -side.toPx() * 0.45f * k; scaleX = 1f + 0.12f * k; scaleY = 1f + 0.12f * k }) {
        SceneSticker(item, side, if (saying) Modifier.border(side * 0.06f, Theme.sun, CircleShape) else Modifier)
        if (done) Box(
            Modifier.align(Alignment.BottomEnd).size(side * 0.34f).background(Theme.brand, CircleShape).border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(iconFor("check"), contentDescription = null, tint = Color.White, modifier = Modifier.size(side * 0.22f)) }
    }
}

@Composable
private fun ScrollArrow(left: Boolean, glow: Boolean, calm: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bob = if (glow && !calm) {
        val t = rememberInfiniteTransition(label = "arrow")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "bob").value
    } else 0f
    Box(
        modifier.padding(horizontal = 6.dp).offset(x = (if (left) -6 else 6).dp * bob).size(64.dp)
            .shadow(4.dp, CircleShape).background(if (glow) Theme.sun else Color.White.copy(alpha = 0.9f), CircleShape)
            .squish(onClick = onClick).semantics { contentDescription = if (left) "Look left" else "Look right" },
        contentAlignment = Alignment.Center,
    ) { Icon(iconFor(if (left) "back" else "next"), contentDescription = null, tint = Theme.ink, modifier = Modifier.size(32.dp)) }
}

/** This scene's pictures along the bottom: the ones found so far, and a question mark for each still hiding. */
@Composable
private fun FoundTray(hidden: List<Hidden>, found: List<Int>) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(46.dp), contentAlignment = Alignment.Center) {
        val left = hidden.count { it.spot !in found }
        val pic = ((maxWidth - 60.dp) / hidden.size.coerceAtLeast(1) - 4.dp).coerceIn(18.dp, 30.dp)
        Row(
            Modifier.panel(23.dp).padding(horizontal = 8.dp, vertical = 4.dp).semantics(mergeDescendants = true) {
                contentDescription = if (left == 0) "All found" else "$left still hiding"
            },
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(iconFor("look"), contentDescription = null, tint = Theme.brand, modifier = Modifier.size(22.dp))
            for (h in hidden.sortedBy { if (it.spot in found) found.indexOf(it.spot) else Int.MAX_VALUE }) {
                if (h.spot in found) SceneSticker(h.item, pic)
                else Box(Modifier.size(pic).background(Theme.line, CircleShape), contentAlignment = Alignment.Center) {
                    Text("?", fontSize = (pic.value * 0.5f).sp, fontWeight = FontWeight.Black, color = Theme.inkSoft)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ What's in the box?

/** Box and ribbon colours, a different pair for each box. */
private val BOX_LOOKS = listOf(
    Color(0xFFE85D75) to Color(0xFFFFD23F),
    Color(0xFF4AA8FF) to Color(0xFFFFFFFF),
    Color(0xFF7A5CD6) to Color(0xFF6CCB5F),
    Color(0xFFF5821F) to Color(0xFF4AA8FF),
    Color(0xFF1F9D6B) to Color(0xFFFF8FB1),
)

/**
 * What's in the box?: a present box shakes and rattles. The child guesses what is inside from 2 or 3 pictures by tapping
 * one and saying it ("Is it a cat?"), the grown-up scores as usual, and the box opens. Whatever is inside is a nice
 * surprise: a right guess gets "You guessed it!", any other "Surprise!", never a wrong answer. Players take turns, a box each.
 */
@Composable
fun WhatsInTheBox(c: GameController) {
    val pack = c.app.pack
    var box by remember { mutableIntStateOf(0) }
    val choices = remember(box) { TalkingGames.distinctChoices(c.drawForTurn(TalkingGames.boxChoices(c.ageBand))) }
    val inside = remember(box) { choices.indices.randomOrNull() ?: 0 }
    var guess by remember(box) { mutableStateOf<Int?>(null) }
    var open by remember(box) { mutableStateOf(false) }
    val opened = remember { mutableStateMapOf<Int, Int>() }
    var note by remember { mutableStateOf<String?>(null) }
    var confetti by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val tilt = remember(box) { Animatable(0f) }
    val scope = rememberCoroutineScope()

    /** Three shakes in time with the rattle. Calm mode: smaller shakes. */
    suspend fun rattle() {
        c.effect(Effect.RATTLE)
        val a = if (c.calm) 3f else 9f
        repeat(3) { k ->
            for (to in listOf(a, -a, 0f)) tilt.animateTo(to * (1f - 0.2f * k), tween(70))
            delay(90)
        }
    }
    LaunchedEffect(box) { delay(500); rattle() }

    fun pick(i: Int) {
        if (guess != null || open || c.busy || ending || i !in choices.indices) return
        guess = i
        c.effect(Effect.TAP)
        val item = choices[i]
        c.prompt(item, frame = TalkingGames.guessSentence(item, TalkingGames.article(pack, item))) {
            val who = c.stepPlayer
            opened[who] = (opened[who] ?: 0) + 1
            scope.launch {
                open = true
                c.effect(Effect.POP)
                pause(c, 500)
                val surprise = choices[inside]
                if (i == inside) { confetti++; c.effect(Effect.SPARKLE); note = "You guessed it!" } else { c.effect(Effect.DING); note = "Surprise!" }
                c.sayAndWait(TalkingGames.revealLine(surprise, TalkingGames.article(pack, surprise)), atMost = 3000)
                pause(c, 900)
                note = null
                if (c.finished) { ending = true; c.effect(Effect.CHEER); pause(c, 3000); c.ended() } else box++
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 10.dp)) {
            val wide = maxWidth > maxHeight * 1.15f
            val n = choices.size.coerceAtLeast(1)
            val look = BOX_LOOKS[box % BOX_LOOKS.size]
            val present: @Composable (Dp) -> Unit = { side ->
                PresentBox(look, side, tilt.value, open, choices.getOrNull(inside), c.calm) { if (!open && !c.busy) scope.launch { rattle() } }
            }
            val cards: @Composable (Dp) -> Unit = { side ->
                choices.forEachIndexed { i, item ->
                    key(box * 10 + i) {
                        Box(
                            Modifier.squish(enabled = guess == null && !open && !c.busy && !ending) { pick(i) }
                                .then(if (guess == i) Modifier.border(6.dp, Theme.sun, RoundedCornerShape(side * 0.2f)) else Modifier)
                                .semantics { contentDescription = item.word + ". Is it this?" },
                        ) { PictureCard(item.image, side) }
                    }
                }
            }
            if (wide) {
                val side = minOf(maxHeight * 0.72f, maxWidth * 0.4f, 300.dp * big())
                val card = minOf((maxHeight - 12.dp * (n - 1)) / n, maxWidth * 0.26f, 150.dp * big())
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    present(side)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { cards(card) }
                }
            } else {
                val side = minOf(maxWidth * 0.62f, maxHeight * 0.46f, 300.dp * big())
                val card = minOf((maxWidth - 12.dp * (n - 1)) / n, maxHeight * 0.26f, 150.dp * big())
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                    present(side)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { cards(card) }
                }
            }
            note?.let {
                Text(it, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopCenter).background(Theme.grape, CircleShape).padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
        ConfettiBurst(confetti, c.calm, 30)
        if (ending) {
            val total = opened.values.sum()
            val title = if (c.isGroup) "Together you opened $total boxes!" else if (total == 1) "You opened a box!" else "You opened $total boxes!"
            val rows = if (c.isGroup) c.players.mapIndexed { i, p -> ResultRow(p, opened[i] ?: 0) } else emptyList()
            Finale(c, "game_box", title = title, rows = rows)
        }
    }
}

/** The present: a box with a ribbon and a bow. Tapping it shakes it again. Opening lifts the lid and what's inside rises out. */
@Composable
private fun PresentBox(look: Pair<Color, Color>, side: Dp, tilt: Float, open: Boolean, inside: PracticeItem?, calm: Boolean, onTap: () -> Unit) {
    val lift by animateFloatAsState(if (open) 1f else 0f, if (calm) tween(300) else spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow), label = "lid")
    val (paper, ribbon) = look
    Box(
        Modifier.size(side, side * 1.25f)
            .graphicsLayer { rotationZ = tilt; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
            .squish(enabled = !open, onClick = onTap)
            .semantics { contentDescription = if (open) "The box is open" else "A box with something inside. Tap to shake it" },
        contentAlignment = Alignment.BottomCenter,
    ) {
        // What's inside rises out from behind the front of the box.
        if (inside != null && lift > 0.01f) PictureCard(inside.image, side * 0.62f, Modifier.offset(y = -side * (0.2f + 0.6f * lift)))
        Canvas(Modifier.size(side, side * 0.78f)) {
            val w = size.width; val h = size.height
            drawOval(Color.Black.copy(alpha = 0.12f), Offset(w * 0.02f, h * 0.9f), Size(w * 0.96f, h * 0.12f))
            drawRoundRect(paper, Offset(w * 0.04f, 0f), Size(w * 0.92f, h * 0.96f), CornerRadius(w * 0.05f))
            drawRect(Color.Black.copy(alpha = 0.08f), Offset(w * 0.7f, 0f), Size(w * 0.26f, h * 0.96f))
            drawRect(ribbon, Offset(w * 0.42f, 0f), Size(w * 0.16f, h * 0.96f))
            drawRect(Color.Black.copy(alpha = 0.1f), Offset(w * 0.04f, 0f), Size(w * 0.92f, h * 0.05f))
        }
        if (!open) Box(
            Modifier.offset(y = -side * 0.3f).size(side * 0.26f).shadow(3.dp, CircleShape).background(Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("?", fontSize = (side.value * 0.18f).sp, fontWeight = FontWeight.Black, color = paper) }
        // The lid and bow.
        Canvas(
            Modifier.offset(y = -side * 0.72f).size(side * 1.04f, side * 0.3f).graphicsLayer {
                translationY = -side.toPx() * 0.55f * lift
                translationX = if (calm) 0f else side.toPx() * 0.25f * lift
                rotationZ = if (calm) 0f else 22f * lift
            },
        ) {
            val w = size.width; val h = size.height
            drawRoundRect(paper, Offset(0f, h * 0.45f), Size(w, h * 0.55f), CornerRadius(w * 0.04f))
            drawRect(Color.White.copy(alpha = 0.18f), Offset(0f, h * 0.45f), Size(w, h * 0.12f))
            drawRect(ribbon, Offset(w * 0.42f, h * 0.45f), Size(w * 0.16f, h * 0.55f))
            drawOval(ribbon, Offset(w * 0.22f, h * 0.02f), Size(w * 0.27f, h * 0.5f))
            drawOval(ribbon, Offset(w * 0.51f, h * 0.02f), Size(w * 0.27f, h * 0.5f))
            drawOval(paper.copy(alpha = 0.35f), Offset(w * 0.29f, h * 0.15f), Size(w * 0.12f, h * 0.24f))
            drawOval(paper.copy(alpha = 0.35f), Offset(w * 0.59f, h * 0.15f), Size(w * 0.12f, h * 0.24f))
            drawCircle(ribbon, w * 0.07f, Offset(w * 0.5f, h * 0.38f))
        }
    }
}

// ------------------------------------------------------------------ Describe and find

private enum class Describe { HANDOVER, PEEK, FIND, FOUND }

private const val MORE = "Not that one. Tell them a bit more!"

/**
 * Describe and find (2 players): the describer peeks at a secret picture while the finder closes their eyes, and tells
 * them about it without saying its name. The finder picks it from 4 pictures; a wrong pick just fades ("Tell them a bit
 * more!") until it is found, never a fail. The describer then says the word ("It's a cat!") and the grown-up scores it as
 * usual. The next player along finds, so two players swap each go. A go belongs to the describer: their words, their
 * turn, so only a child's own goes are scored and logged.
 */
@Composable
fun DescribeAndFind(c: GameController) {
    val pack = c.app.pack
    var round by remember { mutableIntStateOf(0) }
    val describer = remember(round) { c.turn }
    val finder = TalkingGames.finder(describer, c.players.size)
    val choices = remember(round) { TalkingGames.distinctChoices(c.drawForTurn(TalkingGames.DESCRIBE_CHOICES)) }
    val secret = remember(round) { choices.indices.randomOrNull() ?: 0 }
    var phase by remember(round) { mutableStateOf(Describe.HANDOVER) }
    val tried = remember(round) { mutableStateListOf<Int>() }
    val found = remember { mutableStateMapOf<Int, Int>() }
    var note by remember { mutableStateOf<String?>(null) }
    var confetti by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shown = phase == Describe.PEEK || phase == Describe.FOUND
    val flip by animateFloatAsState(if (shown) 180f else 0f, if (c.calm) tween(200) else tween(450), label = "flip")

    LaunchedEffect(round) { pause(c, 400); c.say("Close your eyes, no peeking!") }
    // "Not that one" shows for a moment, then the finder's question comes back.
    LaunchedEffect(note) { if (note == MORE) { delay(2500); if (note == MORE) note = null } }

    fun peek() {
        if (phase != Describe.HANDOVER || c.busy || ending) return
        c.effect(Effect.FLIP)
        phase = Describe.PEEK
        c.say("Tell them about it, but don't say its name!")
    }

    /** The describer forgot: back to eyes closed, then another peek. */
    fun peekAgain() {
        if (phase != Describe.FIND || c.busy || ending) return
        phase = Describe.HANDOVER
        c.say("Close your eyes, no peeking!")
    }

    fun ready() {
        if (phase != Describe.PEEK || c.busy || ending) return
        c.effect(Effect.FLIP)
        phase = Describe.FIND
        c.say("Which one is it?")
    }

    fun pick(i: Int) {
        if (phase != Describe.FIND || c.busy || ending || i in tried || i !in choices.indices) return
        if (i != secret) {
            tried.add(i)
            c.effect(Effect.TAP)
            note = MORE
            c.say(MORE)
            return
        }
        phase = Describe.FOUND
        confetti++
        c.effect(Effect.SPARKLE)
        note = "You found it!"
        scope.launch {
            c.sayAndWait("You found it!", atMost = 2000)
            pause(c, 400)
            note = null
            val item = choices[secret]
            c.prompt(item, frame = TalkingGames.describeSentence(item, TalkingGames.article(pack, item))) {
                found[finder] = (found[finder] ?: 0) + 1
                scope.launch {
                    pause(c, 700)
                    if (c.finished) { ending = true; c.effect(Effect.CHEER); pause(c, 3000); c.ended() } else round++
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 10.dp)) {
            val w = maxWidth
            val h = maxHeight
            val wide = w > h * 1.15f
            val describerName = c.name(describer)
            val finderName = c.name(finder)
            // Phones held sideways have little height: smaller words so everything fits.
            val compact = h < 420.dp
            val secretCard: @Composable (Dp, Boolean) -> Unit = { side, tappable ->
                Box(
                    Modifier.size(side)
                        .graphicsLayer { rotationY = flip; cameraDistance = 14f * density }
                        .squish(enabled = tappable && !c.busy && !ending) { if (phase == Describe.HANDOVER) peek() else peekAgain() }
                        .semantics { contentDescription = if (shown) choices.getOrNull(secret)?.word ?: "" else "The secret picture" },
                ) {
                    if (flip <= 90f) SecretBack(side)
                    else Box(Modifier.graphicsLayer { rotationY = 180f }) { choices.getOrNull(secret)?.let { PictureCard(it.image, side) } }
                }
            }
            if (phase == Describe.HANDOVER || phase == Describe.PEEK) {
                // Only the describer looks: a big card, what to do, and help getting started.
                val title = if (phase == Describe.HANDOVER) "$describerName, it's your turn to describe!" else "Tell $finderName about it. Don't say its name!"
                val sub = if (phase == Describe.HANDOVER) "$finderName, close your eyes!" else null
                val words: @Composable () -> Unit = {
                    DescribeLabel(title, if (compact) 20 else 24)
                    if (sub != null) DescribeLabel(sub, if (compact) 18 else 20, Theme.grape, Color.White)
                    if (phase == Describe.PEEK) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (clue in TalkingGames.clues) {
                                Text(clue, fontSize = if (compact) 15.sp else 18.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, maxLines = 1,
                                    modifier = Modifier.squish { c.say(clue) }.shadow(2.dp, CircleShape).background(Color.White, CircleShape)
                                        .padding(horizontal = 16.dp, vertical = if (compact) 5.dp else 8.dp).semantics { role = Role.Button })
                            }
                        }
                    }
                    val tall = if (compact) 60.dp else 72.dp
                    if (phase == Describe.HANDOVER) BigButton("Peek", "ic:eye", { peek() }, enabled = !c.busy, height = tall)
                    else BigButton("Ready", "ic:check", { ready() }, color = Theme.brand, enabled = !c.busy, height = tall)
                }
                if (wide) {
                    val side = minOf(h * 0.86f, w * 0.42f, 300.dp * big())
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        secretCard(side, phase == Describe.HANDOVER)
                        Column(
                            Modifier.widthIn(max = w * 0.5f).verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                        ) { words() }
                    }
                } else {
                    val side = minOf(w * 0.66f, h * (if (phase == Describe.PEEK) 0.36f else 0.46f), 300.dp * big())
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                        secretCard(side, phase == Describe.HANDOVER)
                        words()
                    }
                }
            } else {
                // The finder looks at the 4 pictures. The face-down card can be peeked at again (eyes closed first).
                val n = choices.size.coerceAtLeast(1)
                val gap = 12.dp
                val title = if (phase == Describe.FIND) "$finderName, which one is it?" else "$describerName, say it!"
                val small = minOf(if (wide) h * 0.4f else w * 0.24f, 120.dp * big())
                val cols2 = if (n > 2) 2 else n
                val rows2 = (n + 1) / 2
                val gridArea = if (wide) DpSize(w - small - gap * 3, h - 56.dp) else DpSize(w, h - small - 56.dp - gap * 2)
                val inGrid = minOf((gridArea.width - gap * (cols2 - 1)) / cols2, (gridArea.height - gap * (rows2 - 1)) / rows2)
                val inRow = minOf((gridArea.width - gap * (n - 1)) / n, gridArea.height)
                val oneRow = wide && inRow >= inGrid
                val card = minOf(if (oneRow) inRow else inGrid, 200.dp * big())
                val option: @Composable (Int) -> Unit = { i ->
                    val item = choices[i]
                    val faded = i in tried || (phase == Describe.FOUND && i != secret)
                    key(round * 10 + i) {
                        Box(
                            Modifier.alpha(if (faded) 0.3f else 1f)
                                .squish(enabled = phase == Describe.FIND && i !in tried && !c.busy && !ending) { pick(i) }
                                .then(if (phase == Describe.FOUND && i == secret) Modifier.border(6.dp, Theme.sun, RoundedCornerShape(card * 0.2f)) else Modifier)
                                .semantics { contentDescription = item.word + ". Is it this one?" },
                        ) { PictureCard(item.image, card) }
                    }
                }
                val grid: @Composable () -> Unit = {
                    if (oneRow) Row(horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in choices.indices) option(i) }
                    else Column(verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
                        for (r in 0 until rows2) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (i in r * 2 until minOf(r * 2 + 2, n)) option(i)
                        }
                    }
                }
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    DescribeLabel(title, 22)
                    if (wide) {
                        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            secretCard(small, phase == Describe.FIND)
                            grid()
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                            secretCard(small, phase == Describe.FIND)
                            grid()
                        }
                    }
                }
            }
            note?.let {
                Text(it, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.TopCenter).background(Theme.grape, RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
        ConfettiBurst(confetti, c.calm, 30)
        if (ending) {
            val total = found.values.sum()
            val title = if (total == 1) "Together you found a picture!" else "Together you found $total pictures!"
            Finale(c, "game_describe", title = title, rows = c.players.mapIndexed { i, p -> ResultRow(p, found[i] ?: 0) })
        }
    }
}

/** A line of instructions on a rounded label, readable over the background. */
@Composable
private fun DescribeLabel(text: String, size: Int, back: Color = Color.White, ink: Color = Theme.ink) {
    Text(
        text, fontSize = size.sp, fontWeight = FontWeight.Black, color = ink, textAlign = TextAlign.Center, maxLines = 2,
        modifier = Modifier.shadow(2.dp, RoundedCornerShape(22.dp)).background(back, RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

/** The back of the secret card: purple stripes and a question mark. */
@Composable
private fun SecretBack(side: Dp) {
    val shape = RoundedCornerShape(side * 0.2f)
    Box(Modifier.size(side).shadow(6.dp, shape).clip(shape).background(Theme.grape).border(side * 0.03f, Color.White, shape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val step = size.width / 6f
            var x = -size.height
            while (x < size.width) {
                drawLine(Color(0xFF8C72E0), Offset(x, 0f), Offset(x + size.height, size.height), strokeWidth = step * 0.35f)
                x += step
            }
        }
        Text("?", fontSize = (side.value * 0.5f).sp, fontWeight = FontWeight.Black, color = Color.White)
    }
}
