package com.example.speechpractice.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.speechpractice.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The design system: colour, type, shape and motion shared by every screen.
 * Child screens are bright and tactile; the grown-ups' area uses the same ink and brand green on calm neutral surfaces.
 */
object Theme {
    val brand = Color(0xFF1F9D6B) // Pip green
    val brandDark = Color(0xFF157A52)
    val sun = Color(0xFFFFB627) // main call to action on child screens
    val sunDark = Color(0xFFE08E00)
    val coral = Color(0xFFFF6F59)
    val sky = Color(0xFF3D9BE9)
    val skyDark = Color(0xFF2478C2)
    // Button faces a shade deeper than sky and brand, so white writing on them is at least 4.5:1 (UX-20).
    // Plain sky is 3.0:1 and plain brand 3.5:1 with white. Buttons asked for in sky or brand use these automatically.
    val skyButton = Color(0xFF1778C8)
    val skyButtonDark = Color(0xFF125D9C)
    val brandButton = Color(0xFF1A855B)
    val brandButtonDark = Color(0xFF156847)
    /** Coral deep enough for small writing on white or cream (4.5:1). Plain coral is 2.7:1. */
    val coralText = Color(0xFFBA5141)
    val grape = Color(0xFF7A5CD6)
    val ink = Color(0xFF1B2A3A)
    val inkSoft = Color(0xFF4D5D6E)
    val cream = Color(0xFFFFF6E6)
    val paper = Color(0xFFF5F7FA) // grown-ups' background
    val line = Color(0xFFE3E8EE)
    val worldTint = listOf(Color(0xFF6CC774), Color(0xFF4FB8E0), Color(0xFF8B7BE8))
    val worldDeep = listOf(Color(0xFF3F9A4B), Color(0xFF2389B8), Color(0xFF5A49C2))
    val worldArt = listOf("bg_meadow", "bg_ocean", "bg_space")

    /** Nunito: the app's rounded display face. */
    val brandFont = FontFamily(
        Font(R.font.nunito_semibold, FontWeight.SemiBold),
        Font(R.font.nunito_extrabold, FontWeight.ExtraBold),
        Font(R.font.nunito_black, FontWeight.Black),
    )

    /** Andika: words shown to a child use letter shapes that match how children are taught to write. */
    val wordFont = FontFamily(Font(R.font.andika_regular, FontWeight.Normal), Font(R.font.andika_bold, FontWeight.Bold))

    /** The face to draw for a button asked for in [color]: the deeper sky or green when white writing goes on it. */
    fun buttonFace(color: Color): Color = when (color) {
        sky -> skyButton
        brand -> brandButton
        else -> color
    }

    fun dark(color: Color): Color = when (color) {
        sun -> sunDark
        sky -> skyDark
        brand -> brandDark
        skyButton -> skyButtonDark
        brandButton -> brandButtonDark
        else -> Color(color.red * 0.75f, color.green * 0.75f, color.blue * 0.75f, color.alpha)
    }
}

private fun Typography.withFamily(f: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = f)
    return Typography(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Theme.brand, onPrimary = Color.White, secondary = Theme.sky, tertiary = Theme.sun,
            background = Theme.paper, surface = Color.White, onSurface = Theme.ink, onBackground = Theme.ink,
            surfaceVariant = Theme.paper, outline = Color(0xFFB8C2CC), primaryContainer = Color(0xFFD5F2E5), onPrimaryContainer = Theme.brandDark,
            secondaryContainer = Color(0xFFD5F2E5), onSecondaryContainer = Theme.brandDark,
        ),
        typography = Typography().withFamily(Theme.brandFont),
        content = content,
    )
}

/** Named icons used on buttons ("ic:play" and so on), so screens don't depend on the icon library directly. */
fun iconFor(name: String): ImageVector = when (name) {
    "play" -> Icons.Rounded.PlayArrow
    "check" -> Icons.Rounded.Check
    "back" -> Icons.AutoMirrored.Rounded.ArrowBack
    "next" -> Icons.AutoMirrored.Rounded.ArrowForward
    "pause" -> Icons.Rounded.Pause
    "help" -> Icons.Rounded.QuestionMark
    "speaker" -> Icons.AutoMirrored.Rounded.VolumeUp
    "again" -> Icons.Rounded.Replay
    "lock" -> Icons.Rounded.Lock
    "grid" -> Icons.Rounded.GridView
    "flag" -> Icons.Rounded.Flag
    "thumb" -> Icons.Rounded.ThumbUp
    "dice" -> Icons.Rounded.Casino
    "tap" -> Icons.Rounded.TouchApp
    "food" -> Icons.Rounded.Restaurant
    "build" -> Icons.Rounded.Build
    "switch" -> Icons.Rounded.SwapHoriz
    "book" -> Icons.AutoMirrored.Rounded.MenuBook
    "close" -> Icons.Rounded.Close
    "person" -> Icons.Rounded.Person
    "home" -> Icons.Rounded.Home
    "undo" -> Icons.AutoMirrored.Rounded.Undo
    "hide" -> Icons.Rounded.VisibilityOff
    "people" -> Icons.Rounded.Group
    "eye" -> Icons.Rounded.Visibility
    "me" -> Icons.Rounded.Person
    "point" -> Icons.Rounded.NearMe
    "hold" -> Icons.Rounded.BackHand
    "look" -> Icons.Rounded.RemoveRedEye
    "give" -> Icons.Rounded.CardGiftcard
    "want" -> Icons.Rounded.Favorite
    "gift" -> Icons.Rounded.CardGiftcard
    "mic" -> Icons.Rounded.Mic
    "ear" -> Icons.Rounded.Hearing
    "edit" -> Icons.Rounded.Edit
    "talk" -> Icons.Rounded.ChatBubble
    "stop" -> Icons.Rounded.Stop
    "wave" -> Icons.Rounded.GraphicEq
    "add" -> Icons.Rounded.AddCircle
    "remove" -> Icons.Rounded.RemoveCircle
    "rotate" -> Icons.Rounded.ScreenRotation
    "sparkle" -> Icons.Rounded.AutoAwesome
    "camera" -> Icons.Rounded.PhotoCamera
    "leaf" -> Icons.Rounded.Spa
    "walk" -> Icons.AutoMirrored.Rounded.DirectionsWalk
    "box" -> Icons.Rounded.Inventory2
    "place" -> Icons.Rounded.Place
    "garage" -> Icons.Rounded.DirectionsCar
    else -> Icons.Rounded.Star
}

/** A chunky, pressable surface: a coloured face on a darker base that sinks when pressed. */
@Composable
fun ChunkyBox(
    onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Theme.sun, dark: Color = Theme.dark(color),
    radius: Dp = 26.dp, depth: Dp = 6.dp, enabled: Boolean = true, content: @Composable BoxScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val dy by animateDpAsState(if (pressed && enabled) depth else 0.dp, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh), label = "press")
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(radius)
    Box(
        modifier.clickable(interactionSource = src, indication = null, enabled = enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        propagateMinConstraints = true,
    ) {
        Box(Modifier.matchParentSize().padding(top = depth).background(if (enabled) dark else Color(0xFFA3ACB8), shape))
        Box(
            Modifier.padding(bottom = depth).offset(y = dy).background(if (enabled) color else Color(0xFFC5CCD5), shape),
            contentAlignment = Alignment.Center, content = content,
        )
    }
}

/** A tile that squashes a little when pressed. */
@Composable
fun Modifier.squish(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && enabled) 0.94f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "squish")
    val haptic = LocalHapticFeedback.current
    return this.scale(s).clickable(interactionSource = src, indication = null, enabled = enabled) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
}

/** White rounded card with a soft shadow. */
fun Modifier.card(radius: Dp = 28.dp, fill: Color = Color.White): Modifier =
    this.shadow(8.dp, RoundedCornerShape(radius)).background(fill, RoundedCornerShape(radius))

/** Frosted panel for controls drawn over an illustrated background. */
fun Modifier.panel(radius: Dp = 28.dp): Modifier = this.clip(RoundedCornerShape(radius)).background(Color.White.copy(alpha = 0.88f))

/** Full-bleed illustrated background for a world, softened so foreground content stays readable. */
@Composable
fun WorldBackground(world: Int, dim: Float = 0f) {
    val w = ((world % 3) + 3) % 3
    Box(Modifier.fillMaxSize().background(Theme.worldTint[w]).clearAndSetSemantics {}) {
        Art(Theme.worldArt[w], Modifier.fillMaxSize(), ContentScale.Crop)
        if (dim > 0f) Box(Modifier.fillMaxSize().background((if (w == 2) Color.Black else Color.White).copy(alpha = dim)))
    }
}

/** Pip the parrot, the app's guide. Bobs gently unless calm mode is on. */
@Composable
fun Pip(pose: String = "wave", size: Dp = 120.dp, calm: Boolean = false, modifier: Modifier = Modifier) {
    val m = if (calm) modifier else {
        val t = rememberInfiniteTransition(label = "pip")
        val a by t.animateFloat(-2f, 2f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "tilt")
        modifier.rotate(a).offset(y = size * (-a * 0.015f))
    }
    Art("pip_$pose", m.size(size).clearAndSetSemantics {})
}

/** A burst of coloured confetti pieces; a new [key] restarts it. Draws nothing in calm mode or while key is 0. */
@Composable
fun ConfettiBurst(key: Int, calm: Boolean = false, count: Int = 36, modifier: Modifier = Modifier) {
    if (calm || key <= 0) return
    val t = remember { Animatable(0f) }
    LaunchedEffect(key) { t.snapTo(0f); t.animateTo(1f, tween(1300, easing = LinearOutSlowInEasing)) }
    val colors = remember { listOf(Theme.sun, Theme.coral, Theme.sky, Theme.brand, Theme.grape, Color(0xFFFF8FB1)) }
    Canvas(modifier.fillMaxSize().clearAndSetSemantics {}) {
        val p = t.value
        if (p >= 1f) return@Canvas
        val reach = min(size.width, size.height) * 0.6f
        for (i in 0 until count) {
            val a = i.toDouble() / count * 2 * PI + key
            val r = (0.25f + 0.75f * ((i * 37 + key * 11) % 100) / 100f) * reach
            val x = center.x + (cos(a) * r).toFloat() * p
            val y = center.y + (sin(a) * r).toFloat() * p + 140.dp.toPx() * p * p
            rotate(i * 47f + p * 360f, Offset(x, y)) {
                drawRect(colors[i % colors.size].copy(alpha = 1f - p * p), Offset(x - 4.dp.toPx(), y - 7.dp.toPx()), Size(9.dp.toPx(), 14.dp.toPx()))
            }
        }
    }
}

/** A five-point star (rewards, progress dots). */
@Composable
fun Star(size: Dp = 28.dp, filled: Boolean = true, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val big = min(this.size.width, this.size.height) / 2f * 0.92f
        val small = big * 0.48f
        val path = Path()
        for (i in 0 until 10) {
            val a = -PI / 2 + i * PI / 5
            val rad = if (i % 2 == 0) big else small
            val x = center.x + (cos(a) * rad).toFloat()
            val y = center.y + (sin(a) * rad).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, if (filled) Theme.sun else Theme.line)
        drawPath(path, if (filled) Theme.sunDark else Color(0xFFC5CCD5), style = Stroke(width = this.size.minDimension * 0.08f))
    }
}
