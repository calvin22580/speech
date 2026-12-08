package com.example.speechpractice.games

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.*
import com.example.speechpractice.screens.GameController
import com.example.speechpractice.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Three more games: hide and seek, the caterpillar and silly sentences. Like the others they only ask for the shared word
// card and react when a word has been said.

/** Saves a picture to the device's photos (the Pictures folder, in an album called Speech Practice). */
object Photos {
    fun save(context: Context, bitmap: Bitmap, title: String): Boolean = try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$title-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Speech Practice")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) false
        else context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
    } catch (_: Exception) { false }

    /** Draws a picture off screen with the same drawing code the games use. */
    fun draw(width: Int, height: Int, block: DrawScope.() -> Unit): Bitmap {
        val bmp = ImageBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bmp), Size(width.toFloat(), height.toFloat()), block)
        return bmp.asAndroidBitmap()
    }
}

/** The button that saves a picture, and says so once it has. */
@Composable
private fun SaveButton(saved: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    BigButton(if (saved) "Saved to photos" else "Save a picture", if (saved) "ic:check" else "ic:camera", onClick, modifier, color = Theme.sky, enabled = !saved, height = 56.dp, pad = 10.dp)
}

/** A pop-up card over a game. */
@Composable
private fun OverCard(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(horizontal = 10.dp).widthIn(max = 360.dp).card(32.dp, Theme.cream).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
        )
    }
}

// ------------------------------------------------------------------ 7. Hide and Seek

private class HideCard(val id: Int, val item: PracticeItem)

/**
 * The players' animal friends hide behind the picture cards. Tap a card, say the word, and the card lifts to show who (if
 * anyone) is behind it. Playing together, finding someone else's friend wins a point.
 */
@Composable
fun HideAndSeek(c: GameController) {
    var round by remember { mutableIntStateOf(0) }
    val cards = remember(round) { c.drawBoard(if (c.ageBand == AgeBand.OLDER) 8 else 6).mapIndexed { i, it -> HideCard(round * 100 + i, it) } }
    // Which player's friend is behind which card.
    val hiders = remember(round) {
        val spots = cards.map { it.id }.shuffled().toMutableList()
        mutableStateMapOf<Int, Int>().apply { for (p in c.players.indices) if (spots.isNotEmpty()) put(spots.removeAt(spots.lastIndex), p) }
    }
    val lifted = remember(round) { mutableStateListOf<Int>() }
    val found = remember(round) { mutableStateListOf<Int>() }
    val points = remember { mutableStateMapOf<Int, Int>() }
    var looking by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var confetti by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun tap(card: HideCard) {
        if (looking != null || card.id in lifted) return
        looking = card.id
        c.effect(Effect.TAP)
        c.prompt(card.item, actionLabel = "Look!", actionEmoji = "ic:eye") {
            val who = c.stepPlayer
            // On the very last word a friend is always there, so the game ends on a find.
            if (hiders[card.id] == null && c.finished) {
                hiders.entries.firstOrNull { it.value !in found && it.key !in lifted }?.let { e ->
                    val p = e.value
                    hiders.remove(e.key)
                    hiders[card.id] = p
                }
            }
            val hid = hiders[card.id]
            lifted.add(card.id)
            looking = null
            scope.launch {
                if (hid != null) {
                    found.add(hid)
                    confetti++
                    c.effect(Effect.SPARKLE)
                    c.say("You found me!")
                    note = if (!c.isGroup) { points[0] = (points[0] ?: 0) + 1; "You found me!" }
                    else if (hid == who) "${c.name(who)} found their own friend!"
                    else { points[who] = (points[who] ?: 0) + 1; "${c.name(who)} found ${c.name(hid)}! One point!" }
                    pause(c, 1500)
                    note = null
                } else {
                    c.effect(Effect.WHOOSH)
                    pause(c, 300)
                }
                if (c.finished) {
                    ending = true; c.effect(Effect.CHEER); pause(c, if (c.isGroup) 4200 else 3000); c.ended()
                } else if (found.size >= hiders.size || lifted.size >= cards.size) {
                    // Everyone has been found: the friends hide again behind new pictures.
                    pause(c, 600)
                    round++
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.15f)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val gap = 12.dp
                val cap = 170.dp * big()
                // The number of columns that gives the biggest cards in this space.
                val fit = (2..4).map { n ->
                    val rows = ((cards.size + n - 1) / n).coerceAtLeast(1)
                    n to minOf((maxWidth - gap * (n - 1)) / n, (maxHeight - gap * (rows - 1)) / rows, cap)
                }.maxByOrNull { it.second.value } ?: (3 to 48.dp)
                val cols = fit.first
                val side = fit.second.coerceAtLeast(48.dp)
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    cards.chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { card -> key(card.id) {
                                // One hiding place: the picture card, and under it a friend or just a patch of grass.
                                val up = card.id in lifted
                                val lift by animateFloatAsState(if (up) 1f else 0f, tween(if (c.calm) 0 else 450), label = "lift")
                                Box(Modifier.size(side).background(Color.Black.copy(alpha = 0.18f), RoundedCornerShape(side * 0.2f)), contentAlignment = Alignment.Center) {
                                    if (up) {
                                        val p = hiders[card.id]
                                        if (p != null) PlayerToken(c.players[p.coerceAtMost(c.players.lastIndex)], side * 0.74f)
                                        else Icon(iconFor("leaf"), contentDescription = null, tint = Theme.brand.copy(alpha = 0.85f), modifier = Modifier.size(side * 0.42f))
                                    }
                                    if (lift < 1f) Box(
                                        Modifier.offset(y = -side * 0.7f * lift).alpha(1f - lift).rotate(-12f * lift)
                                            .squish(enabled = !up && !c.busy && looking == null && !ending) { tap(card) }
                                            .then(if (looking == card.id) Modifier.border(6.dp, Theme.sun, RoundedCornerShape(side * 0.2f)) else Modifier)
                                            .semantics { contentDescription = card.item.word + ". Tap to look behind this picture" },
                                    ) { PictureCard(card.item.image, side) }
                                }
                            } }
                        }
                    }
                }
            }
            // Friends found so far, as stars.
            Row(Modifier.panel(24.dp).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                c.players.forEachIndexed { i, p ->
                    Row(
                        Modifier.semantics(mergeDescendants = true) { contentDescription = "${p.name}: ${points[i] ?: 0}" },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PlayerToken(p, 34.dp)
                        Star(20.dp)
                        Text("${points[i] ?: 0}", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                    }
                }
            }
        }
        ConfettiBurst(confetti, c.calm, 26)
        note?.let { GameNote(it) }
        if (ending) {
            val results = c.players.mapIndexed { i, p -> ResultRow(p, points[i] ?: 0) }
            val best = results.maxOf { it.count }
            val top = results.filter { it.count == best }
            val n = points[0] ?: 0
            val title = if (!c.isGroup) (if (n == 1) "You found your friend!" else "You found your friend $n times!")
                else if (top.size == 1) "${top[0].player.name} found the most friends!" else "It's a draw!"
            Finale(c, "game_hide", title = title, rows = if (c.isGroup) results else emptyList())
        }
    }
}

// ------------------------------------------------------------------ 8. Caterpillar

private val CATERPILLAR_COLOURS = listOf(Color(0xFF6CCB5F), Color(0xFFF5821F), Color(0xFF4AA8FF), Color(0xFFFF8FB1), Color(0xFF7A5CD6), Color(0xFFFFB627))
private const val HEAD = -1
private const val TAIL = -2
private val CATERPILLAR_DARK = Color(0xFF3F5B2A)

/**
 * One piece of the caterpillar, drawn rather than painted so every part can be a different colour and pattern.
 * [kind] is HEAD, TAIL or the style of a body part. The piece is [d] across, centred on ([cx], [cy]).
 */
private fun DrawScope.caterpillarPart(kind: Int, cx: Float, cy: Float, d: Float) {
    val r = d / 2
    fun ball(colour: Color, centre: Offset, rad: Float) {
        drawCircle(colour, rad, centre)
        drawCircle(Color.White.copy(alpha = 0.22f), rad * 0.45f, centre + Offset(-rad * 0.3f, -rad * 0.35f))
        drawCircle(Color.Black.copy(alpha = 0.15f), rad, centre, style = Stroke(width = d * 0.03f))
    }
    when (kind) {
        HEAD -> {
            val green = CATERPILLAR_COLOURS[0]
            // Antennae
            for (m in listOf(-1f, 1f)) {
                drawLine(CATERPILLAR_DARK, Offset(cx + m * d * 0.12f, cy - d * 0.3f), Offset(cx + m * d * 0.24f, cy - d * 0.52f), d * 0.05f, StrokeCap.Round)
                drawCircle(Theme.coral, d * 0.065f, Offset(cx + m * d * 0.24f, cy - d * 0.52f))
            }
            ball(green, Offset(cx, cy), r)
            for (m in listOf(-1f, 1f)) {
                drawCircle(Color.White, d * 0.12f, Offset(cx + m * d * 0.17f, cy - d * 0.1f))
                drawCircle(Color.Black, d * 0.05f, Offset(cx + m * d * 0.17f - d * 0.02f, cy - d * 0.08f))
            }
            val smile = Path().apply { moveTo(cx - d * 0.18f, cy + d * 0.12f); quadraticTo(cx, cy + d * 0.32f, cx + d * 0.18f, cy + d * 0.12f) }
            drawPath(smile, CATERPILLAR_DARK, style = Stroke(width = d * 0.05f, cap = StrokeCap.Round))
        }
        TAIL -> {
            val green = CATERPILLAR_COLOURS[0]
            val tip = Path().apply { moveTo(cx, cy - d * 0.2f); lineTo(cx + d * 0.48f, cy - d * 0.08f); lineTo(cx, cy + d * 0.24f); close() }
            drawPath(tip, green)
            ball(green, Offset(cx - d * 0.1f, cy), r * 0.72f)
        }
        else -> {
            val s = ((kind % 6) + 6) % 6
            for (m in listOf(-1f, 1f)) {
                drawRoundRect(CATERPILLAR_DARK, Offset(cx + m * d * 0.185f - d * 0.075f, cy + d * 0.31f), Size(d * 0.15f, d * 0.3f), CornerRadius(d * 0.075f))
            }
            ball(CATERPILLAR_COLOURS[s], Offset(cx, cy), r)
            when (listOf(0, 1, 2, 3, 1, 2)[s]) {
                1 -> { // spots
                    drawCircle(Color.White.copy(alpha = 0.75f), d * 0.1f, Offset(cx - d * 0.16f, cy - d * 0.12f))
                    drawCircle(Color.White.copy(alpha = 0.75f), d * 0.075f, Offset(cx + d * 0.16f, cy + d * 0.02f))
                    drawCircle(Color.White.copy(alpha = 0.75f), d * 0.06f, Offset(cx - d * 0.04f, cy + d * 0.22f))
                }
                2 -> drawRoundRect(Color.White.copy(alpha = 0.6f), Offset(cx - d * 0.1f, cy - d * 0.41f), Size(d * 0.2f, d * 0.82f), CornerRadius(d * 0.1f)) // stripe
                3 -> { // star
                    val big = d * 0.21f
                    val star = Path()
                    for (k in 0 until 10) {
                        val a = -PI / 2 + k * PI / 5
                        val rad = if (k % 2 == 0) big else big * 0.48f
                        val x = cx + (cos(a) * rad).toFloat()
                        val y = cy + (sin(a) * rad).toFloat()
                        if (k == 0) star.moveTo(x, y) else star.lineTo(x, y)
                    }
                    star.close()
                    drawPath(star, Theme.sun)
                }
            }
        }
    }
}

@Composable
private fun CaterpillarPart(kind: Int, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size, size * 1.2f)) { caterpillarPart(kind, this.size.width / 2, this.size.height / 2, this.size.width) }
}

/** Where one piece of the caterpillar sits: its centre, and a little tilt. */
private class CatSpot(val x: Float, val y: Float, val tilt: Float)

/** Room between pieces, and between rows, as parts of a piece's width. The pieces no longer overlap. */
private const val CAT_STEP = 1.12f
private const val CAT_ROW = 1.6f

/** How many pieces fit across [width] at piece size [seg]. */
private fun caterpillarPerRow(width: Float, seg: Float) = (((width - seg) / (seg * CAT_STEP)).toInt() + 1).coerceAtLeast(3)

/**
 * Where every piece goes: rows that snake left to right, then right to left, down the page, with a gentle wave up and
 * down and a slight tilt so the caterpillar looks alive rather than lined up in a grid.
 */
private fun caterpillarSpots(count: Int, width: Float, seg: Float): List<CatSpot> {
    val perRow = caterpillarPerRow(width, seg)
    val left = (width - (seg * CAT_STEP * (perRow - 1) + seg)) / 2 + seg / 2
    return List(count) { i ->
        val row = i / perRow
        val k = i % perRow
        val col = if (row % 2 == 0) k else perRow - 1 - k
        CatSpot(left + col * seg * CAT_STEP, seg * 0.75f + row * seg * CAT_ROW + sin(i * 1.15f) * seg * 0.13f, if (i == 0) 0f else sin(i * 0.8f) * 8f)
    }
}

/** The height the caterpillar needs for [count] pieces. */
private fun caterpillarHeight(count: Int, width: Float, seg: Float): Float {
    val rows = (count + caterpillarPerRow(width, seg) - 1) / caterpillarPerRow(width, seg)
    return seg * 0.75f + (rows - 1).coerceAtLeast(0) * seg * CAT_ROW + seg * 0.9f
}

/** The whole caterpillar on a card, for the picture saved to photos. */
private fun caterpillarPicture(parts: List<Int>, tail: Boolean, name: String): Bitmap {
    val d = 108f
    val inner = d * CAT_STEP * 11 + d
    val all = listOf(HEAD) + parts + (if (tail) listOf(TAIL) else emptyList())
    val width = (48 + inner + 48).toInt()
    val height = (48 + 70 + caterpillarHeight(all.size, inner, d) + 40).toInt()
    val spots = caterpillarSpots(all.size, inner, d)
    return Photos.draw(width, height) {
        drawRect(Theme.cream)
        val paint = TextPaint().apply { color = Theme.ink.toArgb(); textSize = 50f; isAntiAlias = true; isFakeBoldText = true }
        drawContext.canvas.nativeCanvas.drawText("$name's caterpillar: ${parts.size} legs", 48f, 94f, paint)
        all.forEachIndexed { i, kind ->
            val sp = spots[i]
            rotate(sp.tilt, Offset(48f + sp.x, 48f + 70f + sp.y)) { caterpillarPart(kind, 48f + sp.x, 48f + 70f + sp.y, d) }
        }
    }
}

/** The caterpillar drawn at piece size [seg] across [width]; [next] marks where the next part will go. */
@Composable
private fun CaterpillarBody(all: List<Int>, seg: Dp, width: Dp, modifier: Modifier = Modifier) {
    val spots = caterpillarSpots(all.size, width.value, seg.value)
    Box(modifier.size(width, caterpillarHeight(all.size, width.value, seg.value).dp)) {
        all.forEachIndexed { i, kind ->
            val sp = spots[i]
            val m = Modifier.offset((sp.x - seg.value / 2).dp, (sp.y - seg.value * 0.6f).dp).rotate(sp.tilt)
            if (kind == -9) Canvas(m.size(seg, seg * 1.2f)) {
                drawCircle(Color.White, size.width * 0.4f, style = Stroke(width = 4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
            } else CaterpillarPart(kind, seg, m)
        }
    }
}

/**
 * A caterpillar that starts again from its head every game and grows by one part for every word. The child picks each new
 * part. Every twenty parts they can add the tail or keep going; at 150 the tail goes on. It winds down the screen like
 * lines in a book: left to right, then back again. Once the tail is on, the whole caterpillar is shown, with a way home.
 */
@Composable
fun CaterpillarGame(c: GameController) {
    val context = LocalContext.current
    val parts = remember { mutableStateListOf<Int>() }
    // A long game: the star row shows the count of words said.
    LaunchedEffect(Unit) { c.goal = 999 }
    var tail by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<List<Int>>(emptyList()) }
    var turn by remember { mutableIntStateOf(0) }
    var choosing by remember { mutableIntStateOf(0) }
    // The "do you want to make it longer?" pop-up, with the number of legs.
    var ask by remember { mutableStateOf<Int?>(null) }
    var saved by remember { mutableStateOf(false) }
    var sparkle by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    fun savePicture() {
        if (saved) return
        saved = Photos.save(context, caterpillarPicture(parts.toList(), tail, c.profile.nickname), "caterpillar")
        if (saved) c.effect(Effect.STICKER)
    }
    /** The tail goes on: this caterpillar is finished, and so is the game. The whole caterpillar stays on the screen. */
    fun addTail() {
        tail = true
        c.finishNow()
        c.effect(Effect.CHEER)
        sparkle++
        c.say("Your caterpillar is finished!")
    }
    fun choose(style: Int) {
        if (options.isEmpty()) return
        parts.add(style)
        options = emptyList()
        saved = false
        sparkle++
        c.effect(Effect.SPARKLE)
        when {
            parts.size >= CaterpillarRules.TAIL_AT -> addTail()
            CaterpillarRules.asksAt(parts.size) -> {
                c.effect(Effect.CHEER)
                c.say("Wow! What a long caterpillar! Do you want to make it longer?")
                ask = parts.size
            }
            else -> turn++
        }
    }

    LaunchedEffect(turn) {
        if (!tail && ask == null && !c.finished) c.prompt {
            options = (0 until CaterpillarRules.STYLES).shuffled().take(2)
            choosing++
        }
    }
    // The child's turn: if they wait, a part is picked for them so the game keeps moving.
    LaunchedEffect(choosing) {
        if (options.isNotEmpty()) {
            delay(6000)
            options.firstOrNull()?.let { choose(it) }
        }
    }
    // The view follows the newest part down the page.
    LaunchedEffect(parts.size, options.size) { delay(60); scroll.animateScrollTo(scroll.maxValue) }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.1f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR)) {
            val inner = maxWidth - 32.dp
            // Everything in order: head, parts, then the tail or the space where the next part will go (-9).
            val all = listOf(HEAD) + parts + (if (tail) listOf(TAIL) else if (options.isNotEmpty()) listOf(-9) else emptyList())
            if (tail) {
                // Finished: the whole caterpillar, made small enough to fit, with buttons underneath that never cover it.
                val buttonsH = 76.dp
                val roomH = (maxHeight - 64.dp - buttonsH).value
                var seg = minOf(inner.value / 6.8f, 92f * big())
                while (seg > 14f && caterpillarHeight(all.size, inner.value, seg) > roomH) seg *= 0.94f
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Finished! Your caterpillar has ${parts.size} legs", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp).panel(20.dp).padding(horizontal = 14.dp, vertical = 8.dp))
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CaterpillarBody(all, seg.dp, inner) }
                    Row(Modifier.fillMaxWidth().height(buttonsH).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SaveButton(saved, Modifier.weight(1f)) { savePicture() }
                        BigButton("Home", "ic:home", { c.home() }, Modifier.weight(1f), color = Theme.sky, height = 56.dp, pad = 10.dp)
                        BigButton("Finish", "ic:flag", { c.ended() }, Modifier.weight(1f), color = Theme.brand, height = 56.dp, pad = 10.dp)
                    }
                }
            } else {
                val seg = minOf(inner / 6.8f, 92.dp * big()).coerceAtLeast(40.dp)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (parts.size == 1) "1 leg" else "${parts.size} legs", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Theme.ink,
                            modifier = Modifier.panel(20.dp).padding(horizontal = 14.dp, vertical = 8.dp))
                        Spacer(Modifier.weight(1f))
                        RoundButton(if (saved) "check" else "camera", "Save a picture to photos", { savePicture() }, size = 48.dp)
                    }
                    // The caterpillar winds down the screen: one row left to right, the next right to left.
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp)) {
                        CaterpillarBody(all, seg, inner)
                        Spacer(Modifier.height(10.dp))
                    }
                    // The child's turn: two parts to choose from.
                    Row(Modifier.fillMaxWidth().height(minOf(seg * 0.9f, 84.dp) + 28.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        for (style in options) key(style) {
                            Box(
                                Modifier.squish { choose(style) }.background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(24.dp)).border(4.dp, Theme.sun, RoundedCornerShape(24.dp))
                                    .padding(horizontal = 18.dp, vertical = 6.dp).semantics { contentDescription = "Caterpillar part. Tap to add this one" },
                            ) { CaterpillarPart(style, minOf(seg * 0.8f, 84.dp)) }
                        }
                    }
                }
            }
        }
        ConfettiBurst(sparkle, c.calm, 18)
        ask?.let { legs ->
            OverCard {
                Pip("cheer", 76.dp, c.calm)
                Text("Wow, your caterpillar has $legs legs! Do you want to make it longer?", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
                BigButton("Yes, let's keep going", "ic:next", { ask = null; turn++ }, Modifier.fillMaxWidth(), color = Theme.brand, height = 58.dp, pad = 10.dp)
                BigButton("Add its tail", "ic:check", { ask = null; addTail() }, Modifier.fillMaxWidth(), height = 58.dp, pad = 10.dp)
            }
        }
    }
}

// ------------------------------------------------------------------ 9. Silly Sentences

/**
 * One word card in silly sentences: a target word with its picture, a ready-made word with its own picture, or a word
 * somebody typed in. [slot]: 0 who, 1 doing, 2 what, 3 where, 4 describing word.
 */
private class SillyTile(val id: Int, val slot: Int, val text: String, val item: PracticeItem?, val picture: String? = null) {
    /** The picture to draw, if there is one. */
    val ref: String? get() = item?.image ?: picture?.let { "img:$it" }
}

private object Silly {
    val labels = listOf("Who?", "Doing what?", "What?", "Where?", "What kind?")
    val icons = listOf("person", "walk", "box", "place", "sparkle")
    val colours = listOf(Theme.coral, Theme.sky, Theme.sun, Theme.brand, Color(0xFFB583E6))
    /** What to type in each box, shown as an example. */
    val hints = listOf("the cat", "is eating", "a hat", "in the park", "sparkly")
    val who = listOf("a pirate" to "ss_pirate", "my teacher" to "ss_teacher", "a monkey" to "ss_monkey", "the queen" to "ss_queen",
        "a dinosaur" to "ss_dinosaur", "a clown" to "ss_clown", "a robot" to "ss_robot", "grandma" to "ss_grandma")
    val doing = listOf("is tickling" to "ss_tickling", "is washing" to "ss_washing", "is hugging" to "ss_hugging", "is chasing" to "ss_chasing",
        "is painting" to "ss_painting", "is kissing" to "ss_kissing", "is juggling" to "ss_juggling", "is hiding" to "ss_hiding",
        "is carrying" to "ss_carrying", "is licking" to "ss_licking", "is tidying" to "ss_tidying")
    val what = listOf("a jelly" to "ss_jelly", "a sock" to "ss_sock", "a pie" to "ss_pie", "a wig" to "ss_wig", "a toy" to "ss_toy")
    val place = listOf("on the moon" to "ss_moon", "in the bath" to "ss_bath", "under the bed" to "ss_bed", "at the zoo" to "ss_zoo",
        "on a bus" to "ss_bus", "in the jungle" to "ss_jungle")
    /** The boxes a describing word can sit in front of. */
    val describable = listOf(0, 2, 3)

    fun sentence(placed: List<SillyTile?>, at: Int): String = SillyRules.sentence((0 until 4).map { placed[it]?.text }, placed.getOrNull(4)?.text, at)
    fun ownKey(slot: Int, profileId: String) = "silly_own_${slot}_$profileId"
}

/** The finished sentence with its pictures, for the picture saved to photos. */
private fun sentencePicture(placed: List<SillyTile?>, at: Int): Bitmap {
    val width = 900
    val pics = placed.take(4).filterNotNull().mapNotNull { t -> t.ref?.let { Media.assetName(it) }?.let { Media.image(it) } }
    val paint = TextPaint().apply { color = Theme.ink.toArgb(); textSize = 58f; isAntiAlias = true; isFakeBoldText = true }
    val words = Silly.sentence(placed, at)
    val text = StaticLayout.Builder.obtain(words, 0, words.length, paint, width - 160).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    val picSide = if (pics.size > 3) 170 else 200
    val top = 80 + (if (pics.isEmpty()) 0 else picSide + 30)
    val height = top + text.height + 80
    return Photos.draw(width, height) {
        drawRect(Theme.cream)
        drawRoundRect(Color.White, Offset(40f, 40f), Size(width - 80f, height - 80f), CornerRadius(40f))
        val startX = (width - pics.size * picSide - (pics.size - 1).coerceAtLeast(0) * 20) / 2
        pics.forEachIndexed { i, img ->
            drawImage(img, dstOffset = IntOffset(startX + i * (picSide + 20), 80), dstSize = IntSize(picSide, picSide))
        }
        val canvas = drawContext.canvas.nativeCanvas
        canvas.save()
        canvas.translate(80f, top.toFloat())
        text.draw(canvas)
        canvas.restore()
    }
}

/**
 * Four boxes of words (who, doing what, what, where) and, if wanted, a fifth of describing words. The child picks one from
 * each to build a silly sentence, saying each of their target words as it goes in, then says the whole sentence. When
 * people play together, one player builds a whole sentence before the next player has a go.
 */
@Composable
fun SillySentences(c: GameController) {
    val context = LocalContext.current
    var round by remember { mutableIntStateOf(0) }
    var ids by remember { mutableIntStateOf(10_000) }
    fun own(slot: Int): List<String> = (c.app.repo.setting(Silly.ownKey(slot, c.profile.id)) ?: "").split("\n").filter { it.isNotBlank() }
    val trays = remember(round) {
        val seen = HashSet<String>()
        // Playing together, the sentence is made from the words of the player whose go it is.
        val items = (if (c.isGroup) c.drawForTurn(9) else c.drawBoard(9)).filter { !it.isSoundCard && seen.add(it.identity) }
        fun info(it: PracticeItem) = it.itemId?.let { id -> c.app.pack.itemById[id] }
        // Only real people, animals and things go in the sentence, each in a box where it makes sense.
        fun box(it: PracticeItem): Int? = info(it).let { i -> if (i == null) SillyRules.WHAT else SillyRules.box(it.word, i.category, i.plural) }
        fun article(it: PracticeItem) = (info(it)?.article ?: "").let { a -> if (a in listOf("a", "an", "some")) a else "the" }
        var id = round * 100
        fun tile(slot: Int, text: String, item: PracticeItem?, picture: String? = null) = SillyTile(++id, slot, text, item, picture)
        fun fill(slot: Int, mine: List<SillyTile>, extra: List<Pair<String, String>>): List<SillyTile> {
            val out = mine.take(3).toMutableList()
            for (e in extra.shuffled()) if (out.size < 3) out.add(tile(slot, e.first, null, e.second))
            out.shuffle()
            // Words typed in earlier come back, two at a time.
            for (text in own(slot).shuffled().take(2)) out.add(tile(slot, text, null))
            return out
        }
        val who = items.filter { box(it) == SillyRules.WHO }
        val what = items.filter { box(it) == SillyRules.WHAT }
        val place = items.filter { box(it) == SillyRules.WHERE }
        val kinds = c.app.pack.describingWords.map { it.text }.shuffled().take(3).map { tile(4, it, null) } + own(4).shuffled().take(2).map { tile(4, it, null) }
        listOf(
            fill(0, who.map { tile(0, "the " + it.word, it) }, Silly.who),
            fill(1, emptyList(), Silly.doing),
            fill(2, what.map { tile(2, article(it) + " " + it.word, it) }, Silly.what),
            fill(3, place.map { tile(3, "next to the " + it.word, it) }, Silly.place),
            kinds,
        ).map { it.toMutableStateList() }
    }
    val placed = remember(round) { mutableStateListOf<SillyTile?>(null, null, null, null, null) }
    var pending by remember { mutableStateOf<Int?>(null) }
    var saved by remember(round) { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    var describing by remember { mutableStateOf(false) }
    // The box the describing word sits in front of.
    var at by remember { mutableIntStateOf(2) }
    var typeSlot by remember { mutableStateOf<Int?>(null) }
    var typed by remember { mutableStateOf("") }
    fun isDone() = (0 until 4).none { placed[it] == null } && (!describing || placed[4] != null)
    val done = isDone()
    val order = if (describing) listOf(0, 1, 2, 3).toMutableList().also { it.add(it.indexOf(at), 4) } else listOf(0, 1, 2, 3)

    fun place(t: SillyTile) {
        pending = null
        placed[t.slot] = t
        c.effect(Effect.POP)
        if (isDone()) {
            confetti++
            c.effect(Effect.CHEER)
            c.say("Now say your silly sentence!")
        }
    }
    fun tap(t: SillyTile) {
        if (pending != null || done) return
        c.effect(Effect.TAP)
        // One of the child's own words is said before it goes in. Other words, and anything after the words run out, go straight in.
        val item = t.item
        if (item != null && !c.finished) {
            pending = t.id
            c.prompt(item, actionLabel = "I said it!", actionEmoji = "ic:check") { place(t) }
        } else place(t)
    }
    fun addOwn() {
        val slot = typeSlot ?: return
        val text = typed.replace("\n", " ").trim().take(30)
        typeSlot = null; typed = ""
        if (text.isEmpty()) return
        // The last six typed words for each box are kept for next time.
        val all = own(slot).filter { !it.equals(text, ignoreCase = true) } + text
        c.app.repo.setSetting(Silly.ownKey(slot, c.profile.id), all.takeLast(6).joinToString("\n"))
        ids++
        trays[slot].add(SillyTile(ids, slot, text, null))
    }

    @Composable
    fun TileFace(t: SillyTile, narrow: Boolean, modifier: Modifier = Modifier) {
        Flow(!narrow, modifier, spacing = if (narrow) 2.dp else 5.dp) {
            t.ref?.let { Picture(it, if (narrow) 30.dp else 34.dp) }
            Text(t.text, fontSize = if (narrow) 12.sp else 14.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold, color = Theme.ink, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = if (narrow) 14.sp else 16.sp)
        }
    }
    @Composable
    fun MoveButton(by: Int) {
        val to = Silly.describable.indexOf(at) + by
        val ok = to in Silly.describable.indices
        Icon(
            iconFor(if (by < 0) "back" else "next"), contentDescription = if (by < 0) "Move the describing word left" else "Move the describing word right",
            tint = Color.White,
            modifier = Modifier.alpha(if (ok) 1f else 0.25f).size(30.dp).squish(enabled = ok && !done) { c.effect(Effect.TAP); at = Silly.describable[to] }
                .background(Silly.colours[4], CircleShape).padding(5.dp),
        )
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.3f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            val colW = (maxWidth - 6.dp * (order.size - 1)) / order.size
            val narrow = colW < 104.dp
            val upright = maxHeight > maxWidth
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The page: the spaces that fill up to make the sentence.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (s in order) key(s) {
                        val t = placed[s]
                        Column(
                            Modifier.width(colW).height(if (narrow) 92.dp else 86.dp).background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(16.dp))
                                .border(3.dp, Silly.colours[s], RoundedCornerShape(16.dp))
                                .semantics { contentDescription = Silly.labels[s] + " " + (t?.text ?: "Empty") },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            if (t != null) TileFace(t, true, Modifier.padding(horizontal = 4.dp))
                            else {
                                Icon(iconFor(Silly.icons[s]), contentDescription = null, tint = Silly.colours[s], modifier = Modifier.size(24.dp))
                                Text(Silly.labels[s], fontSize = if (narrow) 12.sp else 14.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft, maxLines = 1)
                            }
                            // The describing word can go in front of who, what or where.
                            if (s == 4) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { MoveButton(-1); MoveButton(1) }
                        }
                    }
                }
                // The boxes of words.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (s in order) key(s) {
                        Column(
                            Modifier.width(colW).fillMaxHeight().background(Silly.colours[s].copy(alpha = 0.28f), RoundedCornerShape(16.dp)).padding(4.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (t in trays[s]) key(t.id) {
                                val used = placed[t.slot]?.id == t.id
                                Box(
                                    Modifier.fillMaxWidth().heightIn(min = if (narrow) 58.dp else 48.dp).alpha(if (used) 0.35f else 1f)
                                        .squish(enabled = !used && !done && !c.busy && pending == null) { tap(t) }
                                        .background(Color.White, RoundedCornerShape(12.dp))
                                        .then(if (pending == t.id) Modifier.border(4.dp, Theme.sun, RoundedCornerShape(12.dp)) else Modifier)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .semantics { contentDescription = t.text + ". Tap to put this in the sentence" },
                                    contentAlignment = Alignment.Center,
                                ) { TileFace(t, narrow) }
                            }
                            // The pencil at the bottom of each box: type a word of your own.
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 40.dp).squish(enabled = !done && pending == null) { c.effect(Effect.TAP); typed = ""; typeSlot = s }
                                    .border(2.dp, Theme.inkSoft.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                    .semantics(mergeDescendants = true) { contentDescription = "Type your own word for " + Silly.labels[s] },
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(iconFor("edit"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(18.dp))
                                if (!narrow) Text(" My word", fontSize = 13.sp, fontWeight = FontWeight.Black, color = Theme.inkSoft, maxLines = 1)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.heightIn(min = 44.dp).squish(enabled = !done && pending == null) {
                            c.effect(Effect.TAP)
                            describing = !describing
                            if (!describing) placed[4] = null
                        }.background(Silly.colours[4], RoundedCornerShape(50)).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(iconFor(if (describing) "remove" else "add"), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text(if (describing) "No describing word" else "Add a describing word", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
                    }
                    if (describing && upright) Row(
                        Modifier.weight(1f).background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(iconFor("rotate"), contentDescription = null, tint = Theme.ink, modifier = Modifier.size(18.dp))
                        Text("Turn your screen sideways for more room", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Theme.ink, maxLines = 2, lineHeight = 15.sp)
                    }
                }
            }
        }
        ConfettiBurst(confetti, c.calm, 24)
        if (done) OverCard {
            // The finished sentence, big, with what to do next.
            Text("Now say your silly sentence!", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.brand, textAlign = TextAlign.Center)
            Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(24.dp)).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in placed.take(4)) t?.ref?.let { PictureCard(it, 66.dp) } }
                Text(Silly.sentence(placed, at), fontSize = 24.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold, color = Theme.ink, textAlign = TextAlign.Center, lineHeight = 30.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SaveButton(saved, Modifier.weight(1f)) {
                    saved = Photos.save(context, sentencePicture(placed.toList(), at), "silly-sentence")
                    if (saved) c.effect(Effect.STICKER)
                }
                if (c.finished) BigButton("Finish", "ic:flag", { c.ended() }, Modifier.weight(1f), height = 56.dp, pad = 10.dp)
                // A go is a whole sentence: then it is the next player's.
                else BigButton(if (c.isGroup) "Next player" else "Another one", "ic:next", { c.passTurn(); round++ }, Modifier.weight(1f), height = 56.dp, pad = 10.dp)
            }
        }
        typeSlot?.let { s ->
            AlertDialog(
                onDismissRequest = { typeSlot = null },
                title = { Text("Type your own word") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(Silly.labels[s] + " For example: " + Silly.hints[s])
                        OutlinedTextField(typed, { typed = it.take(30) }, singleLine = true, placeholder = { Text(Silly.hints[s]) })
                    }
                },
                confirmButton = { TextButton(onClick = { addOwn() }) { Text("Add") } },
                dismissButton = { TextButton(onClick = { typeSlot = null }) { Text("Cancel") } },
            )
        }
    }
}
