package com.example.speechpractice.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.Avatar
import kotlinx.coroutines.delay

object Palette {
    val bg = Color(0xFFFFF8EC)
    val ink = Color(0xFF1F2933) // contrast > 12:1 on bg (UX-20)
    val muted = Color(0xFF52606D)
    val primary = Color(0xFF2D6CDF)
    val accent = Color(0xFFFFB84D)
    val card = Color.White
    val correct = Color(0xFF1E7B34)
    val help = Color(0xFF9A5B00)
    val notYet = Color(0xFF6B4FA0) // purple, not red: nothing in the app says "wrong"
    val skip = Color(0xFF52606D)
    val worlds = listOf(Color(0xFF7BC67E), Color(0xFF6EC6E8), Color(0xFF9C8CE0))
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Palette.primary, background = Palette.bg, surface = Palette.card, onSurface = Palette.ink),
        content = content,
    )
}

/** Child-sized button: at least 64 × 64 (UX-02), with an emoji icon so no reading is needed. */
@Composable
fun BigButton(
    label: String, emoji: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Palette.primary,
    enabled: Boolean = true, height: Dp = 80.dp,
) {
    val alpha = if (enabled) 1f else 0.4f
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(24.dp), color = color.copy(alpha = alpha),
        modifier = modifier.heightIn(min = height).semantics { contentDescription = label }, shadowElevation = if (enabled) 4.dp else 0.dp,
    ) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(emoji, fontSize = 34.sp)
            Spacer(Modifier.width(12.dp))
            Text(label, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

/** ADL-03: small but always visible. */
@Composable
fun AdultsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), border = BorderStroke(1.dp, Palette.muted)) {
        Text("🔒 Adults", color = Palette.ink, fontSize = 16.sp)
    }
}

@Composable
fun AvatarBubble(avatar: Avatar, size: Dp, item: String? = null, modifier: Modifier = Modifier) {
    val bg = remember(avatar.color) { Color(android.graphics.Color.parseColor(avatar.color)) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(bg.copy(alpha = 0.35f)).border(3.dp, bg, CircleShape), contentAlignment = Alignment.Center) {
            Text(avatar.emoji, fontSize = (size.value * 0.55f).sp)
        }
        if (item != null) Text(item, fontSize = (size.value * 0.32f).sp, modifier = Modifier.align(Alignment.TopEnd))
    }
}

/** RWD-05: a rainbow that fills towards today's goal. Shows a picture, not numbers. */
@Composable
fun RainbowGoal(progress: Float, modifier: Modifier = Modifier) {
    val bands = listOf(Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF8E24AA))
    Canvas(modifier.semantics { contentDescription = "Today's practice rainbow, ${(progress * 100).toInt()} percent full" }) {
        val w = size.width
        val stroke = w / 22
        bands.forEachIndexed { i, c ->
            val inset = stroke * i + stroke / 2
            val arc = Size(w - inset * 2, (w - inset * 2))
            drawArc(c.copy(alpha = 0.18f), 180f, 180f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            drawArc(c, 180f, 180f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = Stroke(stroke))
        }
    }
}

/** A gentle bounce used for "Say it!" and demo hands; still in calm mode (UX-08). */
@Composable
fun Modifier.bounce(calm: Boolean): Modifier {
    if (calm) return this
    val t = rememberInfiniteTransition(label = "bounce")
    val s by t.animateFloat(1f, 1.08f, infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    return this.scale(s)
}

/**
 * The adult gate (ADL-01/02), followed by the PIN when one is set (ADL-05).
 * Calls [onPass] only when both pass. A new question each time it opens (AC-07).
 */
@Composable
fun AdultGateDialog(app: AppState, onDismiss: () -> Unit, onPass: () -> Unit, forPinRecovery: Boolean = false) {
    val question = remember { app.gate.newQuestion() }
    var answer by remember { mutableStateOf("") }
    var stage by remember { mutableIntStateOf(0) } // 0 gate, 1 pin, 2 recovery
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(0L) }
    LaunchedEffect(wait) { if (wait > 0) { delay(1000); wait = app.gate.secondsLocked } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (stage == 0) "For grown-ups" else if (stage == 1) "Enter the adult PIN" else "Enter your recovery code") },
        text = {
            Column {
                when (stage) {
                    0 -> {
                        Text(question.text, fontSize = 20.sp)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(answer, { answer = it.filter(Char::isDigit).take(3) }, label = { Text("Answer") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    }
                    1 -> OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(4) }, label = { Text("4-digit PIN") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
                    else -> {
                        Text("Resetting the PIN never deletes any data.")
                        OutlinedTextField(pin, { pin = it.take(9) }, label = { Text("Recovery code") }, singleLine = true)
                    }
                }
                if (wait > 0) Text("Please wait $wait seconds and try again.", color = Palette.notYet)
                error?.let { Text(it, color = Palette.notYet) }
            }
        },
        confirmButton = {
            Button(onClick = {
                when (stage) {
                    0 -> if (app.gate.check(question, answer)) {
                        error = null
                        if (forPinRecovery) stage = 2 else if (app.hasPin) stage = 1 else { app.unlockAdult(); onPass() }
                    } else {
                        answer = ""
                        wait = app.gate.secondsLocked
                        error = if (wait > 0) null else "That's not it. Try again."
                    }
                    1 -> if (app.checkPin(pin)) { app.unlockAdult(); onPass() } else { pin = ""; error = "That PIN doesn't match." }
                    else -> if (app.checkRecovery(pin.replace("-", ""))) { app.clearPin(); app.unlockAdult(); onPass() } else error = "That code doesn't match."
                }
            }) { Text("Continue") }
        },
        dismissButton = {
            Row {
                if (stage == 1) TextButton(onClick = { stage = 2; pin = ""; error = null }) { Text("Forgot PIN") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Wraps an action in the adult gate unless the adult area is already unlocked. */
class Gated(private val app: AppState) {
    var pending by mutableStateOf<(() -> Unit)?>(null)
    fun run(action: () -> Unit) { if (app.adultUnlocked) { app.adultInput(); action() } else pending = action }

    @Composable
    fun Host() {
        pending?.let { action -> AdultGateDialog(app, onDismiss = { pending = null }, onPass = { pending = null; action() }) }
    }
}

@Composable
fun rememberGated(app: AppState) = remember { Gated(app) }

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}

@Composable
fun Help(text: String) {
    Text(text, fontSize = 14.sp, color = Palette.muted, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
fun ConfirmTypedDialog(title: String, body: String, word: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(body)
                Spacer(Modifier.height(8.dp))
                Text("Type $word to confirm.", fontWeight = FontWeight.Bold)
                OutlinedTextField(typed, { typed = it }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = typed.trim().equals(word, ignoreCase = true), colors = ButtonDefaults.buttonColors(containerColor = Palette.notYet)) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, fontSize = 16.sp) }, modifier = Modifier.padding(end = 6.dp).heightIn(min = 40.dp))
}

@Composable
fun StepperRow(label: String, value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit, help: String? = null) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 16.sp)
            OutlinedButton(onClick = { onChange((value - step).coerceIn(range)) }, enabled = value > range.first, modifier = Modifier.semantics { contentDescription = "Decrease $label" }) { Text("–") }
            Text("$value", Modifier.width(56.dp), textAlign = TextAlign.Center, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { onChange((value + step).coerceIn(range)) }, enabled = value < range.last, modifier = Modifier.semantics { contentDescription = "Increase $label" }) { Text("+") }
        }
        help?.let { Help(it) }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, help: String? = null) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 16.sp)
            Switch(checked, onChange)
        }
        help?.let { Help(it) }
    }
}

@Composable
fun AdultScaffold(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.bg).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Back", fontSize = 18.sp) }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp), color = Palette.ink)
            actions()
        }
        HorizontalDivider()
        // Readable line length on tablets: content is centred and at most 820 dp wide, as on iPad.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 820.dp).fillMaxSize().padding(horizontal = 16.dp), content = content)
        }
    }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().padding(vertical = 6.dp)
    if (onClick != null) Card(onClick = onClick, modifier = m, colors = CardDefaults.cardColors(containerColor = Palette.card)) { Column(Modifier.padding(14.dp), content = content) }
    else Card(modifier = m, colors = CardDefaults.cardColors(containerColor = Palette.card)) { Column(Modifier.padding(14.dp), content = content) }
}

fun Modifier.tapTarget(onClick: () -> Unit) = this.sizeIn(minWidth = 64.dp, minHeight = 64.dp).clickable(onClick = onClick)
