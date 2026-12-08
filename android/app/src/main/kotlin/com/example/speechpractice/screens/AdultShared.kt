package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.ui.*

/** Shared pieces of the adult area: profile fields, sound grid, level and prompt pickers. */

fun ageLabel(a: AgeBand?) = when (a) { AgeBand.YOUNG -> "4–5"; AgeBand.OLDER -> "6–8"; null -> "Not set" }

fun levelHelp(l: Level) = when (l) {
    Level.ISOLATION -> "The sound on its own, with a picture card (for example \"sss\" like a snake)."
    Level.WORDS -> "Single words."
    Level.TWO_WORD -> "Two words together, like \"red cup\"."
    Level.CARRIER -> "A short carrier phrase, like \"I can see a cup\"."
    Level.SENTENCE -> "A whole sentence."
}

fun modeName(m: PromptMode) = when (m) { PromptMode.LISTEN_AND_COPY -> "Listen and copy"; PromptMode.SAY_IT_YOURSELF -> "Say it yourself" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileFields(
    app: AppState,
    nickname: String, onNick: (String) -> Unit,
    avatar: String, onAvatar: (String) -> Unit,
    group: String, onGroup: (String) -> Unit,
    age: AgeBand?, onAge: (AgeBand?) -> Unit,
) {
    val v = app.version
    val groups = remember(v) { app.repo.profiles(includeArchived = true).mapNotNull { it.group }.distinct().sorted() }
    OutlinedTextField(
        nickname, { onNick(it.take(Profile.MAX_NICKNAME)) },
        label = { Text(tr("First name or nickname")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        supportingText = { Text(trf("{length}/{MAX_NICKNAME}. Avoid full names.", "length" to nickname.length, "MAX_NICKNAME" to Profile.MAX_NICKNAME)) },
    )
    SectionTitle("Picture")
    Help("Children find themselves by this picture, so give each child a different one.")
    FlowRow {
        for (a in app.pack.avatars) {
            val sel = a.id == avatar
            Box(
                Modifier.padding(4.dp).clip(RoundedCornerShape(50))
                    .border(if (sel) 4.dp else 0.dp, if (sel) Palette.primary else Color.Transparent, RoundedCornerShape(50))
                    .clickable(role = Role.RadioButton) { onAvatar(a.id) }
                    .semantics { contentDescription = a.name; selected = sel },
            ) { AvatarBubble(a, 56.dp) }
        }
    }
    SectionTitle("Age")
    Row { for (a in listOf(AgeBand.YOUNG, AgeBand.OLDER, null)) Chip(ageLabel(a), age == a) { onAge(a) } }
    Help("Younger children get shorter words (up to two syllables).")
    SectionTitle("Group (optional)")
    OutlinedTextField(group, { onGroup(it.take(30)) }, label = { Text(tr("For example: Class 2, Tuesday group")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    if (groups.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp)) { for (g in groups) Chip(g, g == group) { onGroup(if (g == group) "" else g) } }
    Spacer(Modifier.height(12.dp))
}

/** A short name for a sound's card in the grown-up's list: "“ee” as in key", "s-clusters". */
fun shortSoundLabel(s: SoundDef) = when {
    s.vowel -> s.label.removePrefix("vowel ")
    s.cluster -> s.label.substringBefore(" (")
    else -> s.label
}

private val soundGroups = listOf("consonant" to "Single sounds", "cluster" to "Clusters (sounds that go together)", "vowel" to "Vowels")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoundGrid(app: AppState, selected: Set<String>, onToggle: (String) -> Unit, targetableOnly: Boolean, disabled: Set<String> = emptySet()) {
    val sounds = if (targetableOnly) app.pack.targetableSounds else app.pack.sounds
    val ent = remember(app.version) { app.entitlements() }
    // Single sounds first, then clusters, then vowels, each under its own heading.
    for ((group, heading) in soundGroups) {
        val inGroup = sounds.filter { it.group == group }
        if (inGroup.isEmpty()) continue
        Text(heading, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.muted, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
        FlowRow {
            for (s in inGroup) {
                val sel = s.id in selected
                val allowed = s.id !in disabled && (!targetableOnly || ent.canTarget(s.id))
                Card(
                    onClick = { if (allowed) onToggle(s.id) },
                    modifier = Modifier.padding(4.dp).size(width = 92.dp, height = 84.dp).semantics { this.selected = sel; contentDescription = s.label },
                    colors = CardDefaults.cardColors(containerColor = if (sel) Palette.primary else Palette.card),
                    border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD2D9)),
                ) {
                    Column(Modifier.fillMaxSize().padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Picture(s.emoji, 34.dp, Modifier.background(Color.White, CircleShape))
                        Text(
                            shortSoundLabel(s) + if (allowed) "" else " (locked)", fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2,
                            color = if (sel) Color.White else if (allowed) Palette.ink else Palette.muted, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/** [noIsolation]: the sound has no sound card (clusters, short vowels), so it cannot be practised on its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LevelPicker(level: Level, noIsolation: Boolean, onChange: (Level) -> Unit) {
    SectionTitle("Level")
    val levels = Level.entries.filter { !(noIsolation && it == Level.ISOLATION) }
    FlowRow { for (l in levels) Chip(ReportHtml.levelName(l), l == level) { onChange(l) } }
    Help(levelHelp(level))
}

@Composable
fun PromptModePicker(mode: PromptMode, onChange: (PromptMode) -> Unit) {
    SectionTitle("How the word is given")
    Row { for (m in PromptMode.entries) Chip(modeName(m), m == mode) { onChange(m) } }
    Help(
        if (mode == PromptMode.LISTEN_AND_COPY) "The app says the word first, then the child copies it."
        else "The child sees the picture and names it. They can tap the ear to hear it.",
    )
}

/** A small "number of trials" style label used in lists. */
@Composable
fun MetaText(text: String) = Text(tr(text), fontSize = 14.sp, color = Palette.muted)

@Composable
fun SliderRow(label: String, value: Float, onChange: (Float) -> Unit) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(tr(label), Modifier.width(120.dp), fontSize = 16.sp)
        Slider(local, { local = it }, onValueChangeFinished = { onChange(local) }, modifier = Modifier.weight(1f).semantics { contentDescription = tr(label) })
        Text("${(local * 100).toInt()}%", Modifier.width(52.dp), textAlign = TextAlign.End)
    }
}
