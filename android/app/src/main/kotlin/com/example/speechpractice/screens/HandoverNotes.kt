package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.Handover
import com.example.speechpractice.core.HandoverNote
import com.example.speechpractice.core.Profile
import com.example.speechpractice.ui.*

// Handover notes (Update Brief 4, 3.2): "Notes for the next adult", pinned on the child's profile and shown at the start of
// every scored session with that child until dismissed for that session. Taking a note down keeps it in the history.

/** The pinned box on the child's profile page (adult area). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandoverSection(app: AppState, profile: Profile) {
    val v = app.version
    val notes = remember(v, profile.id) { app.repo.handoverNotes(profile.id) }
    var adding by remember { mutableStateOf(false) }
    var takingDown by remember { mutableStateOf<HandoverNote?>(null) }
    SectionTitle("Notes for the next adult")
    Help(trf("Pinned notes show at the start of every scored session with {name}, beside the scoring buttons, until they are dismissed for that session. Notes taken down stay in the History on the Progress page.", "name" to profile.nickname))
    for (n in notes) CardBox {
        HandoverNoteRow(n)
        TextButton(onClick = { takingDown = n }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Take down")) }
    }
    OutlinedButton(onClick = { adding = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (notes.isEmpty()) "Add a note" else "Add another note") }
    if (adding) HandoverDialog(app, profile) { adding = false }
    takingDown?.let { n ->
        AlertDialog(
            onDismissRequest = { takingDown = null },
            title = { Text(tr("Take this note down?")) },
            text = { Text(trf("It will stop showing at the start of sessions. It stays in {name}'s History on the Progress page.", "name" to profile.nickname)) },
            confirmButton = {
                TextButton(onClick = {
                    app.repo.saveHandoverNote(n.copy(archivedAt = System.currentTimeMillis()))
                    takingDown = null
                    app.changed()
                }) { Text(tr("Take down")) }
            },
            dismissButton = { TextButton(onClick = { takingDown = null }) { Text(tr("Cancel")) } },
        )
    }
}

/** One note: who wrote it (their initial as a little badge), what it says and when. */
@Composable
fun HandoverNoteRow(n: HandoverNote, textSize: Int = 17) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AuthorBadge(n.author, 36.dp)
        Column(Modifier.weight(1f)) {
            Text(n.text, fontSize = textSize.sp, color = Theme.ink)
            MetaText(Handover.signature(n))
        }
    }
}

/** The note writer's "icon": their initial in a coloured circle, or a person for an unsigned note. */
@Composable
private fun AuthorBadge(author: String, size: Dp) {
    val letter = Handover.initial(author)
    val colours = listOf(Theme.brand, Theme.sky, Theme.grape, Theme.coral, Theme.sunDark)
    val colour = if (letter.isEmpty()) Theme.inkSoft else colours[Math.floorMod(letter[0].code, colours.size)]
    Box(Modifier.size(size).background(colour, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        if (letter.isEmpty()) Icon(iconFor("person"), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
        else Text(letter, fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Black, color = Color.White)
    }
}

/** Writing a note: the text (up to 300 characters) and who is writing it, remembered for next time on this device. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HandoverDialog(app: AppState, profile: Profile, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var author by remember { mutableStateOf(app.repo.setting(Handover.AUTHOR_KEY).orEmpty()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Note for the next adult")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { text = it.take(HandoverNote.MAX_TEXT) }, label = { Text(tr("Note")) },
                    placeholder = { Text(tr("For example: He needs the mirror cue for /f/")) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    supportingText = { Text(trf("{length}/{MAX_TEXT}. Never shown to {name}.", "length" to text.length, "MAX_TEXT" to HandoverNote.MAX_TEXT, "name" to profile.nickname)) },
                )
                OutlinedTextField(
                    author, { author = it.take(Handover.MAX_AUTHOR) }, label = { Text(tr("Who's writing? (optional)")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                FlowRow { for (s in Handover.suggestions) Chip(s, author == s) { author = s } }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val now = System.currentTimeMillis()
                Handover.newNote(app.repo.newId(), profile.id, text, author, now, app.tzOffsetMin(now))?.let {
                    app.repo.saveHandoverNote(it)
                    app.repo.setSetting(Handover.AUTHOR_KEY, it.author)
                    app.changed()
                }
                onClose()
            }, enabled = text.isNotBlank()) { Text(tr("Pin note")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } },
    )
}

/**
 * The card at the start of a scored session, over the game and beside the scoring buttons: each playing child's pinned
 * notes. "Got it" puts it away for this session; it shows again next session until the note is taken down.
 */
@Composable
fun HandoverCard(groups: List<Handover.Group>, onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 520.dp).card(28.dp).padding(20.dp).verticalScroll(rememberScrollState())
                .semantics { contentDescription = tr("Notes for the next adult") },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr("Notes for the next adult"), fontSize = 22.sp, fontWeight = FontWeight.Black, color = Theme.ink)
            for (g in groups) {
                if (groups.size > 1) Text(g.name, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft)
                for (n in g.notes) HandoverNoteRow(n, textSize = 19)
            }
            BigButton("Got it", "ic:check", onDismiss, Modifier.align(Alignment.CenterHorizontally), color = Theme.brand, height = 60.dp)
        }
    }
}
