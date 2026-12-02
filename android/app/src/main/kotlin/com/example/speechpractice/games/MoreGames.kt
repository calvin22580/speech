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
import androidx.compose.material3.Icon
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

/** The whole caterpillar wrapped onto a card, for the picture saved to photos. */
private fun caterpillarPicture(parts: List<Int>, tail: Boolean, name: String): Bitmap {
    val perRow = 12
    val d = 108f
    val step = d * 0.86f
    val all = listOf(HEAD) + parts + (if (tail) listOf(TAIL) else emptyList())
    val rows = (all.size + perRow - 1) / perRow
    val width = (48 + step * perRow + d * 0.2f + 48).toInt()
    val height = (48 + 70 + rows * d * 1.25f + 40).toInt()
    return Photos.draw(width, height) {
        drawRect(Theme.cream)
        val paint = TextPaint().apply { color = Theme.ink.toArgb(); textSize = 50f; isAntiAlias = true; isFakeBoldText = true }
        drawContext.canvas.nativeCanvas.drawText("$name's caterpillar: ${parts.size} legs", 48f, 94f, paint)
        all.forEachIndexed { i, kind ->
            caterpillarPart(kind, 48f + d / 2 + (i % perRow) * step, 48f + 70f + (i / perRow) * d * 1.25f + d * 0.6f, d)
        }
    }
}

/**
 * A caterpillar that starts again from its head every game and grows by one part for every word. The child picks each new
 * part. After the usual number of words, and again at 50, 70 and 100 legs, they can add the tail or keep going; at 150 the
 * tail goes on. It winds down the screen like lines in a book: left to right, then back again.
 */
@Composable
fun CaterpillarGame(c: GameController) {
    val context = LocalContext.current
    val parts = remember { mutableStateListOf<Int>() }
    // The lengths at which the child is asked whether to carry on.
    val askAt = remember { (listOf(c.steps) + CaterpillarRules.askAt).filter { it < CaterpillarRules.TAIL_AT } }
    // A long game: the star row shows the count of words said.
    LaunchedEffect(Unit) { c.goal = 999 }
    var tail by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<List<Int>>(emptyList()) }
    var turn by remember { mutableIntStateOf(0) }
    var choosing by remember { mutableIntStateOf(0) }
    // The "do you want to make it longer?" pop-up, with the number of legs.
    var ask by remember { mutableStateOf<Int?>(null) }
    var endTitle by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    var sparkle by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    fun savePicture() {
        if (saved) return
        saved = Photos.save(context, caterpillarPicture(parts.toList(), tail, c.profile.nickname), "caterpillar")
        if (saved) c.effect(Effect.STICKER)
    }
    /** The tail goes on: this caterpillar is finished, and so is the game. */
    fun addTail() {
        tail = true
        c.finishNow()
        c.effect(Effect.CHEER)
        c.say("Your caterpillar is finished!")
        endTitle = "Wow, your caterpillar has ${parts.size} legs! Here is its tail. It is finished!"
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
            parts.size in askAt -> {
                c.effect(Effect.CHEER)
                c.say("Wow! What a long caterpillar! Do you want to make it longer?")
                ask = parts.size
            }
            else -> turn++
        }
    }

    LaunchedEffect(turn) {
        if (!tail && ask == null && endTitle == null && !c.finished) c.prompt {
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
    LaunchedEffect(parts.size, options.size, tail) { delay(60); scroll.animateScrollTo(scroll.maxValue) }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.1f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR)) {
            val seg = minOf((maxWidth - 32.dp) / 6.2f, 92.dp * big()).coerceAtLeast(40.dp)
            val perRow = ((maxWidth - 32.dp - seg * 0.14f) / (seg * 0.86f)).toInt().coerceAtLeast(4)
            // Everything in order: head, parts, then the tail or the space where the next part will go (-9).
            val all = listOf(HEAD) + parts + (if (tail) listOf(TAIL) else if (options.isNotEmpty()) listOf(-9) else emptyList())
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (parts.size == 1) "1 leg" else "${parts.size} legs", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Theme.ink,
                        modifier = Modifier.panel(20.dp).padding(horizontal = 14.dp, vertical = 8.dp))
                    Spacer(Modifier.weight(1f))
                    RoundButton(if (saved) "check" else "camera", "Save a picture to photos", { savePicture() }, size = 48.dp)
                }
                // The caterpillar winds down the screen: one row left to right, the next right to left.
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(-seg * 0.1f)) {
                    all.chunked(perRow).forEachIndexed { r, chunk ->
                        val row = if (r % 2 == 0) chunk else chunk.reversed()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(-seg * 0.14f, if (r % 2 == 0) Alignment.Start else Alignment.End)) {
                            for (kind in row) {
                                if (kind == -9) Canvas(Modifier.padding(seg * 0.1f).size(seg * 0.8f)) {
                                    drawCircle(Color.White, style = Stroke(width = 4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
                                } else CaterpillarPart(kind, seg)
                            }
                        }
                    }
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
        ConfettiBurst(sparkle, c.calm, 18)
        ask?.let { legs ->
            OverCard {
                Pip("cheer", 76.dp, c.calm)
                Text("Wow, your caterpillar has $legs legs! Do you want to make it longer?", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
                BigButton("Yes, let's keep going", "ic:next", { ask = null; turn++ }, Modifier.fillMaxWidth(), color = Theme.brand, height = 58.dp, pad = 10.dp)
                BigButton("Add its tail", "ic:check", { ask = null; addTail() }, Modifier.fillMaxWidth(), height = 58.dp, pad = 10.dp)
            }
        }
        endTitle?.let { title ->
            OverCard {
                Pip("cheer", 76.dp, c.calm)
                Text(title, fontSize = 21.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
                SaveButton(saved, Modifier.fillMaxWidth()) { savePicture() }
                BigButton("Finish", "ic:flag", { c.ended() }, Modifier.fillMaxWidth(), height = 58.dp, pad = 10.dp)
            }
        }
    }
}

// ------------------------------------------------------------------ 9. Silly Sentences

/** One word card in silly sentences: a target word with its picture, or a filler in words only. [slot]: 0 who, 1 doing, 2 what, 3 where. */
private class SillyTile(val id: Int, val slot: Int, val text: String, val item: PracticeItem?)

private object Silly {
    val labels = listOf("Who?", "Doing what?", "What?", "Where?")
    val icons = listOf("person", "walk", "box", "place")
    val colours = listOf(Theme.coral, Theme.sky, Theme.sun, Theme.brand)
    val who = listOf("a pirate", "my teacher", "a monkey", "the queen", "a dinosaur", "a clown", "a robot", "grandma")
    val doing = listOf("is tickling", "is washing", "is hugging", "is chasing", "is painting", "is kissing", "is juggling", "is hiding", "is carrying", "is licking", "is tidying")
    val what = listOf("a wobbly jelly", "a smelly sock", "a giant pie", "a pink wig", "a squeaky toy")
    val place = listOf("on the moon", "in the bath", "under the bed", "at the zoo", "on a bus", "in the jungle")

    fun sentence(placed: List<SillyTile?>): String = placed.filterNotNull().joinToString(" ") { it.text }.replaceFirstChar { it.uppercase() } + "."
}

/** The finished sentence with its pictures, for the picture saved to photos. */
private fun sentencePicture(placed: List<SillyTile?>): Bitmap {
    val width = 900
    val pics = placed.filterNotNull().mapNotNull { t -> t.item?.let { Media.assetName(it.image) }?.let { Media.image(it) } }
    val paint = TextPaint().apply { color = Theme.ink.toArgb(); textSize = 58f; isAntiAlias = true; isFakeBoldText = true }
    val text = StaticLayout.Builder.obtain(Silly.sentence(placed), 0, Silly.sentence(placed).length, paint, width - 160).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    val picSide = 200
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
 * Four boxes of words (who, doing what, what, where). The child picks one from each to build a silly sentence, saying each
 * of their target words as it goes in, then says the whole sentence.
 */
@Composable
fun SillySentences(c: GameController) {
    val context = LocalContext.current
    var round by remember { mutableIntStateOf(0) }
    val trays = remember(round) {
        val seen = HashSet<String>()
        val items = c.drawBoard(9).filter { !it.isSoundCard && seen.add(it.identity) }
        fun category(it: PracticeItem) = it.itemId?.let { id -> c.app.pack.itemById[id]?.category } ?: ""
        fun article(it: PracticeItem) = (it.itemId?.let { id -> c.app.pack.itemById[id]?.article } ?: "").let { a -> if (a in listOf("a", "an", "some")) a else "the" }
        val who = items.filter { category(it) in listOf("animals", "people", "fantasy") }.toMutableList()
        val place = items.filter { category(it) in listOf("places", "nature") }.toMutableList()
        val what = items.filter { it !in who && it !in place }.toMutableList()
        // Share the words out so every box has some of the child's own words where it can.
        while (what.size > 3 && who.size < 2) who.add(what.removeAt(what.lastIndex))
        while (what.size > 3 && place.size < 2) place.add(what.removeAt(what.lastIndex))
        while (what.isEmpty() && who.size > 1) what.add(who.removeAt(who.lastIndex))
        var id = round * 100
        fun tile(slot: Int, text: String, item: PracticeItem?) = SillyTile(++id, slot, text, item)
        fun fill(slot: Int, mine: List<SillyTile>, extra: List<String>): List<SillyTile> {
            val out = mine.take(3).toMutableList()
            for (text in extra.shuffled()) if (out.size < 3) out.add(tile(slot, text, null))
            return out.shuffled()
        }
        listOf(
            fill(0, who.map { tile(0, "the " + it.word, it) }, Silly.who),
            fill(1, emptyList(), Silly.doing),
            fill(2, what.map { tile(2, article(it) + " " + it.word, it) }, Silly.what),
            fill(3, place.map { tile(3, "next to the " + it.word, it) }, Silly.place),
        )
    }
    val placed = remember(round) { mutableStateListOf<SillyTile?>(null, null, null, null) }
    var pending by remember { mutableStateOf<Int?>(null) }
    var saved by remember(round) { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    val done = placed.none { it == null }

    fun place(t: SillyTile) {
        pending = null
        placed[t.slot] = t
        c.effect(Effect.POP)
        if (placed.none { it == null }) {
            confetti++
            c.effect(Effect.CHEER)
            c.say("Now say your silly sentence!")
        }
    }
    fun tap(t: SillyTile) {
        if (pending != null || done) return
        c.effect(Effect.TAP)
        // One of the child's own words is said before it goes in. Fillers, and anything after the words run out, go straight in.
        val item = t.item
        if (item != null && !c.finished) {
            pending = t.id
            c.prompt(item, actionLabel = "I said it!", actionEmoji = "ic:check") { place(t) }
        } else place(t)
    }

    @Composable
    fun TileFace(t: SillyTile, narrow: Boolean, modifier: Modifier = Modifier) {
        Flow(!narrow, modifier, spacing = if (narrow) 2.dp else 5.dp) {
            t.item?.let { Picture(it.image, if (narrow) 30.dp else 34.dp) }
            Text(t.text, fontSize = if (narrow) 12.sp else 14.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold, color = Theme.ink, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = if (narrow) 14.sp else 16.sp)
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.3f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR, start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            val colW = (maxWidth - 18.dp) / 4
            val narrow = colW < 104.dp
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The page: four spaces that fill up to make the sentence.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (s in 0 until 4) {
                        val t = placed[s]
                        Box(
                            Modifier.width(colW).height(if (narrow) 86.dp else 80.dp).background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(16.dp))
                                .border(3.dp, Silly.colours[s], RoundedCornerShape(16.dp))
                                .semantics(mergeDescendants = true) { contentDescription = Silly.labels[s] + " " + (t?.text ?: "Empty") },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (t != null) TileFace(t, true, Modifier.padding(4.dp))
                            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(iconFor(Silly.icons[s]), contentDescription = null, tint = Silly.colours[s], modifier = Modifier.size(24.dp))
                                Text(Silly.labels[s], fontSize = if (narrow) 12.sp else 14.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft, maxLines = 1)
                            }
                        }
                    }
                }
                // The four boxes of words.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (s in 0 until 4) Column(
                        Modifier.width(colW).fillMaxHeight().background(Silly.colours[s].copy(alpha = 0.28f), RoundedCornerShape(16.dp)).padding(4.dp),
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
                    }
                }
            }
        }
        ConfettiBurst(confetti, c.calm, 24)
        if (done) OverCard {
            // The finished sentence, big, with what to do next.
            Text("Now say your silly sentence!", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.brand, textAlign = TextAlign.Center)
            Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(24.dp)).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in placed) t?.item?.let { PictureCard(it.image, 76.dp) } }
                Text(Silly.sentence(placed), fontSize = 24.sp, fontFamily = Theme.wordFont, fontWeight = FontWeight.Bold, color = Theme.ink, textAlign = TextAlign.Center, lineHeight = 30.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SaveButton(saved, Modifier.weight(1f)) {
                    saved = Photos.save(context, sentencePicture(placed.toList()), "silly-sentence")
                    if (saved) c.effect(Effect.STICKER)
                }
                if (c.finished) BigButton("Finish", "ic:flag", { c.ended() }, Modifier.weight(1f), height = 56.dp, pad = 10.dp)
                else BigButton("Another one", "ic:next", { round++ }, Modifier.weight(1f), height = 56.dp, pad = 10.dp)
            }
        }
    }
}
