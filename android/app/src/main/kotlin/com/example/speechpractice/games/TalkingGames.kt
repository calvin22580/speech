package com.example.speechpractice.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.Dp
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
        modifier.padding(horizontal = 6.dp).offset(x = (if (left) -6 else 6).dp * bob).size(48.dp)
            .shadow(4.dp, CircleShape).background(if (glow) Theme.sun else Color.White.copy(alpha = 0.9f), CircleShape)
            .squish(onClick = onClick).semantics { contentDescription = if (left) "Look left" else "Look right" },
        contentAlignment = Alignment.Center,
    ) { Icon(iconFor(if (left) "back" else "next"), contentDescription = null, tint = Theme.ink, modifier = Modifier.size(26.dp)) }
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
