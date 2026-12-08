package com.example.speechpractice.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.Avatar
import com.example.speechpractice.core.Profile
import com.example.speechpractice.core.VehicleRules
import com.example.speechpractice.core.VehicleSeats
import com.example.speechpractice.ui.*

/**
 * The looks a child can give their map. The first is the everyday one; Beach to Night come once every vehicle is
 * collected; Autumn, Candy and Lavender at 500, 900 and 1300 words (see [VehicleRules.mapLooks]). New looks go on the end,
 * so a saved choice keeps its number.
 */
object MapStyle {
    val names = listOf("Meadow", "Beach", "Snow", "Sunset", "Night", "Autumn", "Candy", "Lavender")
    val ground = listOf(Color(0xFF86D072), Color(0xFFF4DC96), Color(0xFFECF5FB), Color(0xFFF7B07A), Color(0xFF3B3F7A), Color(0xFFE9A15A), Color(0xFFF7B8D2), Color(0xFFC7B3E8))
    val road = listOf(Color(0xFFE9D9B0), Color(0xFFC9B38A), Color(0xFFB9C7D4), Color(0xFF9A6A55), Color(0xFF6F74B8), Color(0xFFF6DDB0), Color(0xFFFFF1F6), Color(0xFFEFE6FA))
    val tree = listOf(Color(0xFF3F9A4B), Color(0xFF4FA36B), Color(0xFF6FA9A0), Color(0xFF8A5A3C), Color(0xFF23265A), Color(0xFFB5522B), Color(0xFFE0559A), Color(0xFF7A5BB5))
    /** The newer looks also wash the sky behind the land and scatter little things over it: leaves, sprinkles, flowers. */
    val sky: List<Color?> = listOf(null, null, null, null, null, Color(0xFFFBE3C4), Color(0xFFFFE3EF), Color(0xFFEDE3FA))
    val sprinkle: List<Color?> = listOf(null, null, null, null, null, Color(0xFFD9682B), Color(0xFF5FC4E0), Color(0xFF9B7BD6))
    /** Every look in the order it is earned, for the garage. */
    val byWords get() = names.indices.sortedBy { VehicleRules.wordsForLook(it) }
    fun lightText(look: Int) = look == 4
}

/** A colour filter that turns a picture's colours round the colour wheel. Paint 0 leaves the picture as drawn. */
private fun paintFilter(paint: Int, grey: Boolean = false): ColorFilter? {
    if (grey) return ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    if (paint <= 0) return null
    val a = Math.toRadians(paint * 55.0)
    val c = kotlin.math.cos(a).toFloat()
    val s = kotlin.math.sin(a).toFloat()
    val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        lr + c * (1 - lr) + s * -lr, lg + c * -lg + s * -lg, lb + c * -lb + s * (1 - lb), 0f, 0f,
        lr + c * -lr + s * 0.143f, lg + c * (1 - lg) + s * 0.140f, lb + c * -lb + s * -0.283f, 0f, 0f,
        lr + c * -lr + s * -(1 - lr), lg + c * -lg + s * lg, lb + c * (1 - lb) + s * lb, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )))
}

/** A vehicle picture, painted and facing the way it is going. The pictures face right, apart from the helicopter. */
@Composable
fun VehicleArt(id: String, paint: Int, modifier: Modifier = Modifier, left: Boolean = false, grey: Boolean = false) {
    val img = remember(id) { Media.image(id) }
    val flip = left != (id == "v_helicopter")
    if (img != null) Image(bitmap = img, contentDescription = null, modifier = modifier.graphicsLayer { scaleX = if (flip) -1f else 1f }, colorFilter = paintFilter(paint, grey))
    else Box(modifier)
}

/** The child's friend on the map: on foot, or riding the vehicle they chose. */
@Composable
fun VehicleRider(avatar: Avatar, item: String?, vehicle: String?, paint: Int, size: Dp, left: Boolean, modifier: Modifier = Modifier) {
    if (vehicle == null) { AvatarBubble(avatar, size * 0.62f, item, modifier); return }
    // The friend sits where the driver would: at the window, on the saddle, or standing on the board.
    val seat = VehicleSeats.seat(vehicle)
    val flip = left != (vehicle == "v_helicopter")
    val x = if (flip) 1f - seat.x else seat.x
    val head = size * seat.size
    Box(modifier.size(size, size * 1.3f)) {
        VehicleArt(vehicle, paint, Modifier.padding(top = size * 0.3f).size(size), left)
        AvatarBubble(avatar, head, item, Modifier.offset(size * x - head / 2, size * (0.3f + seat.y) - head / 2))
    }
}

/** Where the child sees every vehicle they have earned, picks the one to ride, and later paints it and changes the map. */
@Composable
fun GarageDialog(app: AppState, profile: Profile, onDismiss: () -> Unit) {
    val v = app.version
    val words = remember(v) { app.totalWords(profile.id) }
    val open = VehicleRules.unlocked(words)
    val chosen = remember(v) { app.vehicle(profile.id) }
    val paint = remember(v) { app.paint(profile.id) }
    val style = remember(v) { app.mapStyle(profile.id) }
    val paints = VehicleRules.paintsUnlocked(words)
    val looks = VehicleRules.mapLooks(words)
    val next = VehicleRules.wordsToNext(words)
    // The next reward may be a vehicle or a new map look (at 500, 900 and 1300 words).
    val prize = when {
        next != null && words + next in VehicleRules.lookWords -> "a new map look"
        open < VehicleRules.ids.size -> "your " + VehicleRules.names[open].lowercase()
        else -> "your next surprise"
    }
    val line = if (next == null) "You have collected everything. Wow!" else "You have said $words words. $next more until $prize."

    @Composable
    fun tile(name: String, on: Boolean, locked: Boolean, label: String?, pick: () -> Unit, art: @Composable () -> Unit) {
        Column(
            Modifier.heightIn(min = 124.dp).clip(RoundedCornerShape(22.dp)).background(Color.White)
                .border(if (on) 5.dp else 2.dp, if (on) Theme.sun else Theme.line, RoundedCornerShape(22.dp))
                .clickable(enabled = !locked) { app.voice.effect(Effect.TAP); pick() }
                .padding(8.dp).semantics { contentDescription = if (locked) "$name, locked" else name },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.TopEnd) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { art() }
                if (locked) Icon(iconFor("lock"), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp).background(Theme.inkSoft, CircleShape).padding(5.dp))
            }
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1, softWrap = false)
            if (label != null) Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft, maxLines = 1)
        }
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp).clip(RoundedCornerShape(30.dp)).background(Theme.cream).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(iconFor("garage"), contentDescription = null, tint = Theme.sky, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Text("My garage", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Theme.ink, modifier = Modifier.weight(1f))
                BigButton("Done", "", onDismiss, color = Theme.brand, height = 58.dp, pad = 20.dp)
            }
            Text(line, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft, modifier = Modifier.padding(vertical = 8.dp))
            LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { tile("Walk", chosen == null, false, null, { app.setVehicle(profile.id, null) }) { AvatarBubble(app.avatar(profile.avatarId), 58.dp) } }
                items(VehicleRules.ids.size) { i ->
                    val id = VehicleRules.ids[i]
                    val locked = i >= open
                    tile(VehicleRules.names[i], chosen == id, locked, if (locked) "${(i + 1) * VehicleRules.WORDS_EACH} words" else null, { app.setVehicle(profile.id, id) }) {
                        VehicleArt(id, if (locked) 0 else paint, Modifier.fillMaxSize().alpha(if (locked) 0.45f else 1f), grey = locked)
                    }
                }
                if (paints > 0) item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Paint", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (p in 0..paints) VehicleArt(
                                chosen ?: VehicleRules.ids.last(), p,
                                Modifier.size(76.dp).clip(RoundedCornerShape(18.dp)).background(Color.White)
                                    .border(if (p == paint) 5.dp else 2.dp, if (p == paint) Theme.sun else Theme.line, RoundedCornerShape(18.dp))
                                    .clickable { app.voice.effect(Effect.TAP); app.setPaint(profile.id, p) }.padding(6.dp)
                                    .semantics { contentDescription = if (p == 0) "First colours" else "Paint $p" },
                            )
                        }
                    }
                }
                // Map looks: the ones earned to choose from, and the ones still to come, greyed with the words they need.
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Map", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (s in MapStyle.byWords) {
                                val locked = s !in looks
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier.size(96.dp, 60.dp).alpha(if (locked) 0.5f else 1f).clip(RoundedCornerShape(18.dp))
                                            .background(MapStyle.sky[s] ?: MapStyle.ground[s])
                                            .border(if (s == style) 5.dp else 2.dp, if (s == style) Theme.sun else Theme.line, RoundedCornerShape(18.dp))
                                            .clickable(enabled = !locked) { app.voice.effect(Effect.TAP); app.setMapStyle(profile.id, s) }
                                            .semantics { contentDescription = if (locked) "${MapStyle.names[s]} map, locked" else "${MapStyle.names[s]} map" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (MapStyle.sky[s] != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(26.dp).background(MapStyle.ground[s]))
                                        Text(MapStyle.names[s], fontSize = 15.sp, fontWeight = FontWeight.Black, color = if (MapStyle.lightText(s)) Color.White else Theme.ink)
                                        if (locked) Icon(iconFor("lock"), contentDescription = null, tint = Color.White,
                                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).background(Theme.inkSoft, CircleShape).padding(4.dp))
                                    }
                                    if (locked) Text("${VehicleRules.wordsForLook(s)} words", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Shown on the map when the child has earned a vehicle they have not seen yet. */
@Composable
fun NewVehicleCard(vehicle: Int, calm: Boolean, onDone: () -> Unit) {
    var big by remember { mutableStateOf(calm) }
    LaunchedEffect(Unit) { big = true }
    val s by animateFloatAsState(if (big) 1f else 0.4f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow), label = "newVehicle")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp).card(34.dp).padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("A new vehicle!", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
            // Smaller on a phone held sideways, so the whole card fits.
            val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
            VehicleArt(VehicleRules.ids[vehicle], 0, Modifier.size(if (short) 96.dp else 170.dp).scale(s))
            Text(VehicleRules.names[vehicle], fontSize = 24.sp, fontWeight = FontWeight.Black, color = Theme.sky)
            Spacer(Modifier.height(10.dp))
            BigButton("Let's go!", "", onDone, height = 60.dp)
        }
    }
}

/** Shown on the map when the child has earned a new map look (at 500, 900 and 1300 words). */
@Composable
fun NewMapLookCard(look: Int, calm: Boolean, onDone: () -> Unit) {
    var big by remember { mutableStateOf(calm) }
    LaunchedEffect(Unit) { big = true }
    val s by animateFloatAsState(if (big) 1f else 0.4f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow), label = "newLook")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp).card(34.dp).padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("A new map!", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
            val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
            MapLookPicture(look, Modifier.padding(vertical = 10.dp).size(if (short) 150.dp else 220.dp, if (short) 84.dp else 124.dp).scale(s))
            Text(MapStyle.names[look], fontSize = 24.sp, fontWeight = FontWeight.Black, color = Theme.sky)
            Spacer(Modifier.height(10.dp))
            BigButton("Let's see!", "", onDone, height = 60.dp)
        }
    }
}

/** A little picture of a map look: its sky, a hill, the road and a tree, with leaves, sprinkles or flowers on the newer ones. */
@Composable
fun MapLookPicture(look: Int, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.clip(RoundedCornerShape(22.dp)).background(MapStyle.sky[look] ?: Color(0xFFBFE6FF))) {
        val w = size.width
        val h = size.height
        drawOval(MapStyle.ground[look], androidx.compose.ui.geometry.Offset(-w * 0.2f, h * 0.45f), androidx.compose.ui.geometry.Size(w * 1.4f, h))
        val road = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, h * 0.9f); cubicTo(w * 0.3f, h * 0.6f, w * 0.6f, h * 1.0f, w, h * 0.7f)
        }
        drawPath(road, MapStyle.road[look], style = androidx.compose.ui.graphics.drawscope.Stroke(width = h * 0.1f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawRect(Color(0xFF8A5A3C), androidx.compose.ui.geometry.Offset(w * 0.74f, h * 0.42f), androidx.compose.ui.geometry.Size(w * 0.03f, h * 0.16f))
        drawCircle(MapStyle.tree[look], h * 0.12f, androidx.compose.ui.geometry.Offset(w * 0.755f, h * 0.4f))
        MapStyle.sprinkle[look]?.let { c -> for (k in 0 until 14) drawCircle(c, h * 0.025f, androidx.compose.ui.geometry.Offset(((k * 0.618f + 0.1f) % 1f) * w, ((k * 0.382f + 0.05f) % 0.6f) * h)) }
    }
}
