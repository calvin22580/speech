package com.example.speechpractice.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.PracticeItem
import com.example.speechpractice.screens.GameController
import com.example.speechpractice.ui.*
import kotlinx.coroutines.CompletableDeferred

// ------------------------------------------------------------------ 10. Sound Tower

/** The ground the towers stand on, matching the world: grass in the garden, sand by the water, moon rock in space. */
private val TOWER_GROUND = listOf(Color(0xFF8BCF6E), Color(0xFFF4DC96), Color(0xFFB9B4D0))

private val TOWER_COLOURS = listOf(Color(0xFFFF8FB1), Color(0xFF4AA8FF), Color(0xFF6CCB5F), Color(0xFFFFB627), Color(0xFF7A5CD6), Color(0xFFF5821F))

/** One tower: whose it is, the word it is built on, and the floors built so far. */
private class TowerBuild(val player: Int, val image: String, val floors: Int) {
    val blocks = mutableStateListOf<Int>()
    var done by mutableStateOf(false)
}

/**
 * Sound Tower (opens at 500 words). Each tower is one of the child's words, climbed through every level: first a
 * listening floor (which sound is in the word?), then the sound on its own, the word, two words, a phrase and a sentence,
 * as far as the word allows. Every floor said adds a block; the roof and flag go on at the top. Playing together, each
 * player builds a whole tower on their go. The game ends after a tower once the usual amount of practice is done, and
 * the finished towers stay on the screen with a way home.
 */
@Composable
fun SoundTower(c: GameController) {
    val towers = remember { mutableStateListOf<TowerBuild>() }
    var turn by remember { mutableIntStateOf(0) }
    var finale by remember { mutableStateOf(false) }
    var sparkle by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { c.goal = c.steps }

    LaunchedEffect(turn) {
        if (finale) return@LaunchedEffect
        val plan = c.nextTower()
        if (plan == null || plan.floors.isEmpty()) { c.finishNow(); finale = true; return@LaunchedEffect }
        val steps: List<Pair<PracticeItem, List<String>?>> = listOfNotNull(plan.listen?.let { it to plan.choices }) + plan.floors.map { it to null }
        val build = TowerBuild(c.playerNow, plan.floors.firstOrNull { !it.isSoundCard }?.image ?: plan.floors.first().image, steps.size)
        towers.add(build)
        steps.forEachIndexed { i, (item, choices) ->
            val said = CompletableDeferred<Unit>()
            if (choices != null) c.listen(item, choices) { said.complete(Unit) }
            else c.prompt(item) { said.complete(Unit) }
            said.await()
            build.blocks.add((turn + i) % TOWER_COLOURS.size)
            c.effect(Effect.POP)
            pause(c, 450)
        }
        build.done = true
        sparkle++
        c.effect(Effect.CHEER)
        c.sayAndWait(if (c.isGroup) "${c.name(build.player)}'s tower is finished!" else "Your tower is finished!")
        pause(c, 500)
        if (c.stepsDone >= c.steps) {
            c.finishNow()
            finale = true
            c.say("Look at all your towers!")
        } else {
            c.passTurn()
            turn++
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(c.theme, dim = 0.1f)
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(top = TOP_BAR)) {
            val ground = 34.dp
            val buttons = if (finale) 76.dp else 0.dp
            val roomH = maxHeight - ground - buttons - 12.dp
            // Room for six floors and the roof. The tower being built is big; earlier towers stand smaller beside it.
            val shown = if (finale) towers.toList() else towers.takeLast(3)
            val bigW = if (finale) ((maxWidth - 24.dp) / shown.size.coerceAtLeast(1) - 10.dp) else (maxWidth - 24.dp) / 2.4f
            val blockH = minOf(roomH / 8.4f, 64.dp * big(), bigW / 2.4f).coerceAtLeast(14.dp)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(ground + buttons).background(TOWER_GROUND[c.theme.coerceIn(0, TOWER_GROUND.size - 1)], RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)))
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = ground * 0.55f + buttons).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom,
            ) {
                for (t in shown) key(t) {
                    val current = !finale && t === towers.lastOrNull()
                    TowerView(c, t, if (current || finale) blockH else blockH * 0.62f, current)
                }
            }
            if (finale) Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(buttons).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BigButton("Home", "ic:home", { c.home() }, Modifier.weight(1f), color = Theme.sky, height = 56.dp, pad = 10.dp)
                BigButton("Finish", "ic:flag", { c.ended() }, Modifier.weight(1f), color = Theme.brand, height = 56.dp, pad = 10.dp)
            }
            if (finale) Text(
                if (towers.size == 1) "Look at your tower!" else "Look at all your towers!", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink,
                textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.TopCenter).padding(12.dp).panel(20.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        ConfettiBurst(sparkle, c.calm, 30)
    }
}

/** One tower: the blocks built so far (the first shows the word's picture), the space for the next one, and the roof once done. */
@Composable
private fun TowerView(c: GameController, t: TowerBuild, blockH: Dp, current: Boolean) {
    val w = blockH * 2.4f
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics { contentDescription = if (t.done) "A finished tower" else "A tower being built" },
    ) {
        if (t.done) {
            if (c.isGroup) c.players.getOrNull(t.player)?.avatar?.let { AvatarBubble(it, blockH * 0.9f, c.players[t.player].item) }
            Canvas(Modifier.size(w * 1.1f, blockH * 1.7f)) {
                val pole = size.width / 2
                drawLine(Color(0xFF7A5438), Offset(pole, size.height * 0.02f), Offset(pole, size.height * 0.5f), strokeWidth = size.height * 0.05f)
                val flag = Path().apply { moveTo(pole, size.height * 0.03f); lineTo(pole + size.width * 0.22f, size.height * 0.13f); lineTo(pole, size.height * 0.24f); close() }
                drawPath(flag, Theme.sun)
                val roof = Path().apply { moveTo(0f, size.height); lineTo(size.width / 2, size.height * 0.42f); lineTo(size.width, size.height); close() }
                drawPath(roof, Color(0xFFD9584A))
                val light = Path().apply { moveTo(size.width * 0.12f, size.height * 0.96f); lineTo(size.width / 2, size.height * 0.5f); lineTo(size.width / 2, size.height * 0.96f); close() }
                drawPath(light, Color(0xFFEC7262))
            }
        } else if (current && t.blocks.size < t.floors) {
            // Where the next floor will go.
            Canvas(Modifier.padding(bottom = 3.dp).size(w, blockH)) {
                drawRoundRect(Color.White, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height * 0.25f),
                    style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
            }
        }
        for (i in t.blocks.indices.reversed()) key(i) {
            TowerBlock(t.blocks[i], w * (1f - 0.03f * i), blockH, if (i == 0) t.image else null, c.calm)
        }
    }
}

@Composable
private fun TowerBlock(colour: Int, w: Dp, h: Dp, picture: String?, calm: Boolean) {
    val drop = remember { Animatable(if (calm) 0f else -2.5f) }
    LaunchedEffect(Unit) { drop.animateTo(0f, spring(dampingRatio = 0.55f)) }
    val c = TOWER_COLOURS[colour % TOWER_COLOURS.size]
    Box(
        Modifier.offset(y = h * drop.value).padding(bottom = 3.dp).size(w, h).background(c, RoundedCornerShape(h * 0.25f))
            .border(2.dp, Color.Black.copy(alpha = 0.12f), RoundedCornerShape(h * 0.25f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = h * 0.1f).fillMaxWidth(0.8f).height(h * 0.14f).background(Color.White.copy(alpha = 0.35f), CircleShape))
        if (picture != null) PictureCard(picture, h * 0.78f)
        else Row(horizontalArrangement = Arrangement.spacedBy(w * 0.12f)) {
            repeat(if (w > h * 2f) 3 else 2) { Box(Modifier.padding(top = h * 0.12f).size(h * 0.34f).background(Color(0xFFFFF9E6), RoundedCornerShape(h * 0.1f))) }
        }
    }
}
