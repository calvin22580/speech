package com.example.speechpractice.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.speechpractice.AppState
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.VisitorDef
import com.example.speechpractice.core.World
import com.example.speechpractice.ui.Art
import com.example.speechpractice.ui.squish
import kotlinx.coroutines.launch

// A world that changes (Update Brief 4, 2.4): the season's touches drawn on the map, and the weekly visitor.
// Every touch is still: nothing falls, flashes or moves by itself, so it suits Calm mode too. Mirrors MapExtras.swift.

private val autumnLeaves = listOf(Color(0xFFE8892B), Color(0xFFD9542C), Color(0xFFE9B23A))
private val flowers = listOf(Color(0xFFE85D75), Color(0xFFFFD54F), Color.White)
private val blossom = Color(0xFFF7B6D2)
private val baubles = listOf(Color(0xFFE53935), Color(0xFFFFC107), Color(0xFF42A5F5))
private val ice = Color(0xFFEAF7FF)
private val iceEdge = Color(0xFFB9E2F5)

/** Garden world: snow on the top of a hill in winter, little flowers on it in summer. [hill] is the hill's oval. */
fun DrawScope.seasonHill(look: World.Look?, hill: Rect, dp: Float) {
    when (look?.season) {
        World.WINTER -> clipPath(Path().apply { addOval(hill) }) {
            drawOval(Color.White.copy(alpha = 0.95f), Offset(hill.center.x - hill.width * 0.45f, hill.top - hill.height * 0.3f), Size(hill.width * 0.9f, hill.height * 0.62f))
        }
        World.SUMMER -> listOf(-0.42f to 0.54f, 0.42f to 0.54f, -0.3f to 0.72f, 0.3f to 0.72f).forEachIndexed { j, (fx, fy) ->
            drawCircle(flowers[j % flowers.size], dp * 0.035f, Offset(hill.center.x + fx * hill.width, hill.top + fy * hill.height))
        }
    }
}

/** Garden world: a tree's leaves for the season (autumn colours, spring blossom, winter snow, Christmas baubles). */
fun DrawScope.seasonTree(look: World.Look?, k: Int, x: Float, y: Float, r: Float, everyday: Color) {
    val centre = Offset(x, y - r * 0.3f)
    drawCircle(if (look?.season == World.AUTUMN) autumnLeaves[k % autumnLeaves.size] else everyday, r, centre)
    when (look?.season) {
        World.SPRING -> for ((fx, fy) in listOf(-0.45f to -0.6f, 0.35f to -0.85f, 0.2f to -0.1f)) drawCircle(blossom, r * 0.2f, Offset(x + fx * r, y + fy * r))
        World.WINTER -> {
            clipPath(Path().apply { addOval(Rect(centre, r)) }) { drawOval(Color.White, Offset(x - r, y - r * 1.45f), Size(r * 2, r * 0.95f)) }
            if (look?.christmas == true) for ((j, b) in listOf(-0.45f to -0.05f, 0.4f to -0.25f, 0.05f to 0.35f).withIndex()) {
                drawCircle(baubles[j], r * 0.16f, Offset(x + b.first * r, y + b.second * r))
            }
        }
    }
}

/** Water world: the ring round an island. Frozen in winter; the usual surf otherwise. [isle] is the island's oval. */
fun DrawScope.seasonShore(look: World.Look?, isle: Rect, dp: Float) {
    if (look?.season == World.WINTER) {
        val edge = Rect(isle.left - dp * 0.2f, isle.top - dp * 0.17f, isle.right + dp * 0.2f, isle.bottom + dp * 0.17f)
        drawOval(ice, edge.topLeft, edge.size)
        drawOval(iceEdge, edge.topLeft, edge.size, style = Stroke(width = (dp * 0.02f).coerceAtLeast(2.dp.toPx())))
    } else {
        drawOval(Color.White.copy(alpha = 0.4f), Offset(isle.left - dp * 0.12f, isle.top - dp * 0.1f), Size(isle.width + dp * 0.24f, isle.height + dp * 0.2f))
    }
}

/** Water world: flowers in spring and fallen leaves in autumn, on top of an island. */
fun DrawScope.seasonIsland(look: World.Look?, isle: Rect, dp: Float) {
    val colours = when (look?.season) { World.SPRING -> flowers; World.AUTUMN -> autumnLeaves; else -> return }
    listOf(-0.36f to 0.7f, 0.38f to 0.62f, 0.3f to 0.28f).forEachIndexed { j, (fx, fy) ->
        drawCircle(colours[j % colours.size], dp * 0.04f, Offset(isle.center.x + fx * isle.width, isle.top + fy * isle.height))
    }
}

/** Water world in summer: sunshine sparkling on the water, away from the islands. */
fun DrawScope.seasonWater(look: World.Look?, places: List<Offset>, dp: Float) {
    if (look?.season != World.SUMMER) return
    for (k in 0 until 36) {
        val p = Offset(((k * 0.618034f + 0.29f) % 1f) * size.width, ((k * 0.381966f + 0.53f) % 1f) * size.height)
        if (places.any { (it - p).getDistance() < dp * 1.05f }) continue
        drawCircle(Color.White.copy(alpha = 0.65f), dp * 0.025f, p)
    }
}

/** Space world in winter: extra stars, away from the planets. */
fun DrawScope.seasonSky(look: World.Look?, places: List<Offset>, dp: Float) {
    if (look?.season != World.WINTER) return
    for (k in 0 until 48) {
        val p = Offset(((k * 0.618034f + 0.43f) % 1f) * size.width, ((k * 0.381966f + 0.71f) % 1f) * size.height)
        if (places.any { (it - p).getDistance() < dp * 0.7f }) continue
        drawCircle(Color.White.copy(alpha = if (k % 3 == 0) 0.95f else 0.7f), dp * (if (k % 4 == 0) 0.03f else 0.018f), p)
    }
}

/**
 * This week's visitor. It looks at home in every world (a pond, a rubber ring or a space bubble, see World.dress) and
 * bobs gently. Tapped, it hops and wiggles while the bird says hello; in Calm mode it just rises a little, slowly.
 */
@Composable
fun MapVisitor(app: AppState, visitor: VisitorDef, world: Int, side: Dp, calm: Boolean, modifier: Modifier = Modifier) {
    val dress = World.dress(visitor, world)
    val scope = rememberCoroutineScope()
    val lift = remember(visitor.id) { Animatable(0f) }
    val turn = remember(visitor.id) { Animatable(0f) }
    val bob = if (calm) 0f else rememberInfiniteTransition(label = "visitor").animateFloat(
        -0.02f, 0.02f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "bob",
    ).value
    Box(
        modifier.size(side)
            .graphicsLayer { translationY = (bob - lift.value) * side.toPx(); rotationZ = turn.value }
            .squish {
                app.voice.effect(Effect.POP)
                app.voice.speak(visitor.says)
                scope.launch {
                    if (calm) {
                        lift.animateTo(0.12f, tween(500)); lift.animateTo(0f, tween(500))
                    } else {
                        launch { turn.animateTo(-12f, tween(120)); turn.animateTo(12f, tween(160)); turn.animateTo(-8f, tween(140)); turn.animateTo(0f, tween(120)) }
                        lift.animateTo(0.35f, tween(220, easing = FastOutSlowInEasing))
                        lift.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 300f))
                    }
                }
            }
            .semantics { contentDescription = "Visitor: ${visitor.id}" },
        contentAlignment = Alignment.Center,
    ) {
        // Under the visitor: a shadow, a pond or ripples.
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.width
            when (dress) {
                World.POND -> {
                    drawOval(Color(0xFF5DB3E3), Offset(-s * 0.04f, s * 0.7f), Size(s * 1.08f, s * 0.34f))
                    drawOval(Color(0xFF8FD0F2), Offset(s * 0.06f, s * 0.74f), Size(s * 0.88f, s * 0.24f))
                }
                World.SWIM -> for (i in 0..1) drawOval(Color.White.copy(alpha = 0.8f - i * 0.3f), Offset(s * (0.06f - i * 0.1f), s * (0.78f - i * 0.03f)), Size(s * (0.88f + i * 0.2f), s * (0.2f + i * 0.08f)), style = Stroke(width = s * 0.025f))
                World.PLAIN -> drawOval(Color.Black.copy(alpha = 0.12f), Offset(s * 0.16f, s * 0.86f), Size(s * 0.68f, s * 0.12f))
            }
        }
        Art(visitor.picture, Modifier.fillMaxSize().padding(if (dress == World.BUBBLE) side * 0.12f else 0.dp))
        // Over the visitor: a rubber ring or a space bubble.
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.width
            when (dress) {
                World.RING -> {
                    val at = Offset(s * 0.06f, s * 0.7f)
                    val ring = Size(s * 0.88f, s * 0.24f)
                    drawOval(Color(0xFFFF6F61), at, ring, style = Stroke(width = s * 0.09f))
                    drawOval(Color.White, at, ring, style = Stroke(width = s * 0.09f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 0.12f, s * 0.12f))))
                }
                World.BUBBLE -> {
                    drawCircle(Color.White.copy(alpha = 0.15f), s * 0.5f)
                    drawCircle(Color.White.copy(alpha = 0.85f), s * 0.5f - s * 0.015f, style = Stroke(width = s * 0.03f))
                    drawOval(Color.White.copy(alpha = 0.6f), Offset(s * 0.2f, s * 0.12f), Size(s * 0.22f, s * 0.12f))
                }
            }
        }
    }
}
