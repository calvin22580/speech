package com.example.speechpractice.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.speechpractice.AppState
import com.example.speechpractice.core.*
import com.example.speechpractice.data.Settings
import com.example.speechpractice.ui.*

/*
 * Coaching cards for the grown-up (Update Brief 4, 1.3): how a sound is made, cues to try, how to respond when a word
 * doesn't sound right yet, and when to press With help rather than Correct. Opened from the Help button on the scoring
 * bar (the game waits underneath), by itself the first time a sound is scored, and from Settings, Help for adults.
 * Everything here is for adults only: games show it on the grown-up's bar, and the list sits behind the adult gate.
 */

/** True when cards should open by themselves the first time a sound is scored (on unless "Don't show again" was pressed). */
fun AppState.coachingAutomatic() = repo.setting(Settings.COACH_AUTO) != "off"

/** True once a sound's card has been shown on this device. */
fun AppState.coachingShown(soundId: String) = repo.setting(Settings.coachShown(soundId)) != null

fun AppState.markCoachingShown(soundId: String) = repo.setSetting(Settings.coachShown(soundId), "1")

/** The card, filling the screen on a phone and as a wide panel on a tablet. [automatic] adds "Don't show again". */
@Composable
fun CoachingDialog(app: AppState, soundId: String, automatic: Boolean, closeLabel: String = "Back to the game", onClose: () -> Unit) {
    val card = remember(soundId) { Coaching.card(app.pack, soundId) } ?: run { LaunchedEffect(Unit) { onClose() }; return }
    LaunchedEffect(soundId) { app.voice.stop(); app.markCoachingShown(soundId) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(12.dp).widthIn(max = 640.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Palette.bg),
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(20.dp)) {
                CoachingCardBody(app, card)
            }
            Column(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(closeLabel, fontSize = 18.sp) }
                if (automatic) TextButton(onClick = { app.repo.setSetting(Settings.COACH_AUTO, "off"); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(tr("Don't show cards by themselves again"))
                }
            }
        }
    }
}

@Composable
fun CoachingCardBody(app: AppState, card: Coaching.Card) {
    val sound = app.pack.soundById[card.soundId]
    Text(trf("How to help with {sound}", "sound" to (sound?.label ?: card.soundId)), fontSize = 24.sp, fontWeight = FontWeight.Black, color = Palette.ink)
    if (card.general) MetaText("General tips: this sound has no card of its own yet.")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = maxWidth >= 480.dp
        val mouth: @Composable (Modifier) -> Unit = { m -> MouthPicture(card.mouth, sound?.card?.emoji ?: sound?.emoji, m) }
        val made: @Composable ColumnScope.() -> Unit = {
            CoachHeading("How it's made")
            Text(tr(card.howMade), fontSize = 17.sp, color = Palette.ink)
        }
        if (side) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            mouth(Modifier.width(200.dp))
            Column(Modifier.weight(1f), content = made)
        } else Column(Modifier.padding(top = 10.dp)) {
            mouth(Modifier.fillMaxWidth())
            made()
        }
    }
    CoachHeading("Cues to try")
    for (c in card.cues) Text("• " + tr(c), fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(vertical = 2.dp))
    CoachHeading("If it doesn't sound right yet")
    Text(tr(card.respond), fontSize = 17.sp, color = Palette.ink)
    CoachHeading("Correct or With help?")
    Text(tr(card.scoring), fontSize = 17.sp, color = Palette.ink)
    if (card.draft) Text(
        "Draft wording, waiting for review by a speech and language therapist.", fontSize = 13.sp, color = Palette.muted,
        modifier = Modifier.padding(top = 14.dp),
    )
}

@Composable
private fun CoachHeading(text: String) =
    Text(tr(text), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Palette.ink, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))

/** The side-view mouth picture, or an empty frame until the speech and language therapy lead supplies it. */
@Composable
private fun MouthPicture(ref: String?, emoji: String?, modifier: Modifier) {
    val img = remember(ref) { ref?.let { Media.assetName(it) }?.let { Media.image(it) } }
    val shape = RoundedCornerShape(20.dp)
    if (img != null) {
        androidx.compose.foundation.Image(img, contentDescription = tr("Side view of the mouth making this sound"), contentScale = ContentScale.Fit,
            modifier = modifier.height(200.dp).clip(shape).background(Color.White))
    } else Column(
        modifier.height(150.dp).clip(shape).background(Color.White).border(BorderStroke(1.dp, Theme.line), shape).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (emoji != null) Picture(emoji, 56.dp)
        Text(tr("Mouth picture coming soon"), fontSize = 14.sp, color = Palette.muted, textAlign = TextAlign.Center)
    }
}

/** Settings, Help for adults: every sound's card, and whether cards open by themselves the first time. */
@Composable
fun CoachingCardsScreen(app: AppState) {
    val v = app.version
    var open by remember { mutableStateOf(app.coachOnOpen.also { app.coachOnOpen = null }) }
    val auto = remember(v) { app.coachingAutomatic() }
    AdultScaffold("Help for adults", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Help("A short card for each sound: how it's made, cues to try, what to say when a word doesn't sound right yet, and when to press With help. In a game, tap Help on the grown-up's buttons to see the card for the word on screen.")
            SwitchRow("Show a card the first time you score a sound", auto, {
                app.repo.setSetting(Settings.COACH_AUTO, if (it) null else "off"); app.changed()
            }, help = "The game waits while the card is open.")
            SectionTitle("Sounds")
            for (s in remember { Coaching.listed(app.pack) }) CardBox(onClick = { open = s.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picture(s.emoji, 40.dp)
                    Text(s.label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    Text("›", fontSize = 28.sp, color = Palette.muted)
                }
            }
        }
    }
    open?.let { CoachingDialog(app, it, automatic = false, closeLabel = "Close") { open = null } }
}
