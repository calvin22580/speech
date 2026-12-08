package com.example.speechpractice.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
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
    val bg = Theme.paper
    val ink = Theme.ink // contrast > 12:1 on bg (UX-20)
    val muted = Theme.inkSoft
    val primary = Theme.brand
    val accent = Theme.sun
    val card = Color.White
    val correct = Color(0xFF1E7B34)
    val help = Color(0xFF9A5B00)
    val notYet = Color(0xFF6B4FA0) // purple, not red: nothing in the app says "wrong"
    val skip = Color(0xFF52606D)
    val worlds = Theme.worldTint
}

/** The picture on a button: a named icon ("ic:play"), an illustration ("img:..."), or text. */
@Composable
fun ButtonIcon(ref: String, size: Dp, tint: Color = Color.White) {
    when {
        ref.startsWith("ic:") -> Icon(iconFor(ref.substring(3)), contentDescription = null, tint = tint, modifier = Modifier.size(size))
        ref.isNotEmpty() -> Picture(ref, size)
    }
}

/** Child-sized button: at least 64 × 64 (UX-02), chunky and pressable, with an icon so no reading is needed. */
@Composable
fun BigButton(
    label: String, emoji: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Theme.sun,
    enabled: Boolean = true, height: Dp = 72.dp, pad: Dp = 26.dp,
) {
    val face = Theme.buttonFace(if (color == Palette.correct) Theme.brand else color)
    val text = if (face == Theme.sun) Theme.ink else Color.White
    ChunkyBox(onClick, modifier.heightIn(min = height + 6.dp).semantics { contentDescription = label }, color = face, radius = height * 0.36f, enabled = enabled) {
        Row(Modifier.padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            ButtonIcon(emoji, height * (if (pad < 20.dp) 0.36f else 0.46f), text)
            if (emoji.isNotEmpty()) Spacer(Modifier.width(if (pad < 20.dp) 6.dp else 10.dp))
            Text(label, fontSize = (height.value * (if (pad < 20.dp) 0.28f else 0.34f)).sp, fontWeight = FontWeight.Black, color = text, maxLines = 1, softWrap = false)
        }
    }
}

/** Round icon button for the child area (pause, help, hear again). */
@Composable
fun RoundButton(icon: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Color.White, tint: Color = Theme.ink, size: Dp = 64.dp) {
    Box(
        modifier.size(size).squish(onClick = onClick).shadow(5.dp, CircleShape).background(Theme.buttonFace(color), CircleShape).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(iconFor(icon), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f)) }
}

/** ADL-03: small but always visible. */
@Composable
fun AdultsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.heightIn(min = 48.dp).shadow(4.dp, CircleShape).background(Color.White.copy(alpha = 0.95f), CircleShape).clip(CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(iconFor("lock"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Grown-ups", color = Theme.inkSoft, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** A child's animal friend in a coloured ring, wearing the item they chose (the item is stored as its emoji). */
@Composable
fun AvatarBubble(avatar: Avatar, size: Dp, item: String? = null, modifier: Modifier = Modifier) {
    val ring = remember(avatar.color) { Color(android.graphics.Color.parseColor(avatar.color)) }
    Box(modifier.size(size).semantics { contentDescription = avatar.name }, contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxSize().shadow(size * 0.05f, CircleShape).background(Color.White, CircleShape).border(size * 0.07f, ring, CircleShape).clip(CircleShape), contentAlignment = Alignment.Center) {
            Picture(avatar.emoji, size * 0.86f, Modifier.clip(CircleShape))
        }
        // Worn, not balanced on top: glasses over the eyes, hats on the head, the bow by one ear.
        if (item != null) {
            val spot = com.example.speechpractice.core.AvatarFit.spot(avatar.id, item)
            val pic = size * 0.86f
            val edge = size * 0.07f
            val side = pic * spot.width
            WearableItem(item, side, Modifier.align(Alignment.TopStart).offset(edge + pic * spot.x - side / 2, edge + pic * spot.y - side / 2).rotate(spot.tilt))
        }
    }
}

/** A hat, bow or crown: drawn from its cut-out picture when there is one. */
@Composable
fun WearableItem(emoji: String, size: Dp, modifier: Modifier = Modifier) {
    val app = LocalAppState.current
    val id = remember(emoji) { app?.pack?.avatarItems?.firstOrNull { it.emoji == emoji }?.id }
    if (id != null && Media.has("item_$id")) Art("item_$id", modifier.size(size))
    else Box(modifier.size(size), contentAlignment = Alignment.Center) { Text(emoji, fontSize = (size.value * 0.6f).sp) }
}

/** The app state for small shared pieces that need the content pack (set once in MainActivity). */
val LocalAppState = staticCompositionLocalOf<AppState?> { null }
val LocalStore = staticCompositionLocalOf<com.example.speechpractice.data.Store?> { null }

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
    // Once a PIN is set it is the only thing asked; the question is kept for first use and for "Forgot PIN".
    var stage by remember { mutableIntStateOf(if (app.hasPin && !forPinRecovery) 1 else 0) } // 0 gate, 1 pin, 2 recovery
    var recovering by remember { mutableStateOf(false) }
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
                        if (forPinRecovery || recovering) stage = 2 else { app.unlockAdult(); onPass() }
                    } else {
                        answer = ""
                        wait = app.gate.secondsLocked
                        error = if (wait > 0) null else "That's not it. Try again."
                    }
                    // The PIN shares the three-tries-then-wait rule with the question.
                    1 -> if (app.gate.attempt(app.checkPin(pin))) { app.unlockAdult(); onPass() } else {
                        pin = ""
                        wait = app.gate.secondsLocked
                        error = if (wait > 0) null else "That PIN doesn't match."
                    }
                    else -> if (app.checkRecovery(pin.replace("-", ""))) { app.clearPin(); app.unlockAdult(); onPass() } else error = "That code doesn't match."
                }
            }) { Text("Continue") }
        },
        dismissButton = {
            Row {
                if (stage == 1) TextButton(onClick = { recovering = true; stage = 0; pin = ""; answer = ""; error = null }) { Text("Forgot PIN") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Wraps an action in the adult gate unless the adult area is already unlocked. */
class Gated(private val app: AppState) {
    var pending by mutableStateOf<(() -> Unit)?>(null)
    fun run(action: () -> Unit) {
        if (app.adultUnlocked) { app.adultInput(); action() } else {
            // A child who taps a grown-up button hears what to do instead of meeting a silent keypad.
            app.voice.speak(S.askGrownUp)
            pending = action
        }
    }

    @Composable
    fun Host() {
        pending?.let { action -> AdultGateDialog(app, onDismiss = { pending = null }, onPass = { pending = null; action() }) }
    }
}

@Composable
fun rememberGated(app: AppState) = remember { Gated(app) }

@Composable
fun SectionTitle(text: String) {
    Text(tr(text), fontSize = 20.sp, fontWeight = FontWeight.Black, color = Palette.ink, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}

@Composable
fun Help(text: String) {
    Text(tr(text), fontSize = 14.sp, color = Palette.muted, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
fun ConfirmTypedDialog(title: String, body: String, word: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(title)) },
        text = {
            Column {
                Text(tr(body))
                Spacer(Modifier.height(8.dp))
                Text(trf("Type {word} to confirm.", "word" to word), fontWeight = FontWeight.Bold)
                OutlinedTextField(typed, { typed = it }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = typed.trim().equals(word, ignoreCase = true), colors = ButtonDefaults.buttonColors(containerColor = Palette.notYet)) { Text(tr("Delete")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(tr(label), fontSize = 16.sp) }, modifier = Modifier.padding(end = 6.dp).heightIn(min = 40.dp))
}

@Composable
fun StepperRow(label: String, value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit, help: String? = null) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(label), Modifier.weight(1f), fontSize = 16.sp)
            OutlinedButton(onClick = { onChange((value - step).coerceIn(range)) }, enabled = value > range.first, modifier = Modifier.semantics { contentDescription = trf("Decrease {label}", "label" to tr(label)) }) { Text("–") }
            Text("$value", Modifier.width(56.dp), textAlign = TextAlign.Center, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { onChange((value + step).coerceIn(range)) }, enabled = value < range.last, modifier = Modifier.semantics { contentDescription = trf("Increase {label}", "label" to tr(label)) }) { Text("+") }
        }
        help?.let { Help(it) }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, help: String? = null) {
    Column(Modifier.padding(vertical = 4.dp)) {
        // The whole row is the switch, so TalkBack reads the label with it and tapping the words works too.
        Row(Modifier.heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(label), Modifier.weight(1f), fontSize = 16.sp)
            Switch(checked, onCheckedChange = null)
        }
        help?.let { Help(it) }
    }
}

@Composable
fun AdultScaffold(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    // Update Brief 4, 3.4: grown-ups' screens follow the language picked in Settings; Arabic and Urdu are mirrored.
    // With English picked, the layout follows the device as before.
    if (AdultLanguage.code == com.example.speechpractice.core.AdultText.ENGLISH.code) AdultScaffoldBody(title, onBack, actions, content)
    else androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides if (AdultLanguage.rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) { AdultScaffoldBody(title, onBack, actions, content) }
}

@Composable
private fun AdultScaffoldBody(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.bg).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().background(Color.White).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(iconFor("back"), contentDescription = tr("Back"), tint = Theme.ink) }
            Text(tr(title), fontSize = 24.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp), color = Palette.ink)
            actions()
        }
        HorizontalDivider(color = Theme.line)
        // Readable line length on tablets: content is centred and at most 820 dp wide, as on iPad.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 820.dp).fillMaxSize().padding(horizontal = 16.dp), content = content)
        }
    }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().padding(vertical = 6.dp)
    if (onClick != null) Card(onClick = onClick, modifier = m, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Theme.line), colors = CardDefaults.cardColors(containerColor = Palette.card)) { Column(Modifier.padding(14.dp), content = content) }
    else Card(modifier = m, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Theme.line), colors = CardDefaults.cardColors(containerColor = Palette.card)) { Column(Modifier.padding(14.dp), content = content) }
}

fun Modifier.tapTarget(onClick: () -> Unit) = this.sizeIn(minWidth = 64.dp, minHeight = 64.dp).clickable(onClick = onClick)

/** True when the screen is held upright (taller than it is wide). */
@Composable
fun isUpright(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp }

/** Lays its children side by side when [sideways], otherwise stacked, centred both ways. Lets a screen rearrange itself when the device turns. */
@Composable
fun Flow(sideways: Boolean, modifier: Modifier = Modifier, spacing: androidx.compose.ui.unit.Dp = 12.dp, content: @Composable () -> Unit) {
    if (sideways) androidx.compose.foundation.layout.Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing, Alignment.CenterHorizontally)) { content() }
    else androidx.compose.foundation.layout.Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing, Alignment.CenterVertically)) { content() }
}
