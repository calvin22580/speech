package com.example.speechpractice.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Target
import com.example.speechpractice.ui.*

// Update Brief 4, 3.5: the "No therapist yet" path, built switched off (content/no_therapist.json "enabled").
// When on, adding a child asks whether a speech and language therapist has given targets; "Not yet" opens a short guide.

/** True when the question and guide are shown. Off unless the content file switches it on. */
val AppState.noTherapistOn get() = NoTherapist.on(pack, repo.setting(NoTherapist.TRY_SETTING))

/** Starts a child on the guide: one target with the gentle settings, the gentle words per game and goal, and a history line. */
fun AppState.startGentle(profileId: String, soundId: String): Target? {
    val profile = repo.profile(profileId) ?: return null
    val now = System.currentTimeMillis()
    val t = NoTherapist.target(pack, engine, profile, soundId, repo.newId(), now)
    repo.saveTarget(t)
    repo.saveProfile(profile.copy(settings = NoTherapist.settings(profile.settings, pack.noTherapist?.gentle ?: GentleStart())))
    repo.addHistory(NoTherapist.history(pack, profileId, t.id, repo.newId(), now, tzOffsetMin(now)))
    changed()
    return t
}

/** "Has a speech and language therapist given you targets?" with Yes and Not yet. */
@Composable
fun TherapistQuestion(c: NoTherapistContent, answer: Boolean?, onAnswer: (Boolean) -> Unit) {
    SectionTitle(c.question)
    Row {
        Chip(c.yes, answer == true) { onAnswer(true) }
        Chip(c.notYet, answer == false) { onAnswer(false) }
    }
}

/** "This app is for practice…": on every screen of the guide. */
@Composable
fun NoTherapistNotice(c: NoTherapistContent) {
    CardBox(Modifier.padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(iconFor("help"), contentDescription = null, tint = Palette.primary, modifier = Modifier.size(24.dp))
            Text(tr(c.notice), fontSize = 16.sp, color = Palette.ink, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

/** What the app is for, then one sound the grown-up has noticed the child finds hard, and how the child will start. */
@Composable
fun NoTherapistGuide(app: AppState, c: NoTherapistContent, name: String, sound: String?, onSound: (String?) -> Unit) {
    for (line in c.about) Text(NoTherapist.text(line, name), fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(top = 8.dp))
    SectionTitle(NoTherapist.text(c.pick, name))
    Help(c.pickHelp)
    SoundGrid(app, selected = setOfNotNull(sound), onToggle = { onSound(if (sound == it) null else it) }, targetableOnly = true)
    if (sound != null) {
        val preview = remember(sound, name) {
            NoTherapist.target(app.pack, app.engine, Profile("preview", name, "", createdAt = 0, updatedAt = 0), sound, "preview", 0)
        }
        Text(NoTherapist.summary(app.pack, name, preview), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink, modifier = Modifier.padding(top = 10.dp))
    }
}

/** After adding a child: the question, then a setup code, the usual sound choice, or the guide. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GettingStartedScreen(app: AppState, profileId: String, initialAnswer: Boolean?) {
    val v = app.version
    val profile = remember(v) { app.repo.profile(profileId) }
    val c = app.pack.noTherapist
    if (profile == null || c == null) { LaunchedEffect(Unit) { app.back() }; return }
    var answer by remember { mutableStateOf(initialAnswer) }
    var sound by remember { mutableStateOf<String?>(null) }
    AdultScaffold(c.title, onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            // At the top, so it is seen without scrolling.
            NoTherapistNotice(c)
            TherapistQuestion(c, answer) { answer = it }
            when (answer) {
                true -> {
                    Help(NoTherapist.text(c.yesHelp, profile.nickname))
                    FlowRow {
                        Button(onClick = { app.back(); app.go(Screen.SetupCodeScan(profileId)) }, modifier = Modifier.padding(end = 8.dp).heightIn(min = 48.dp)) {
                            Text(tr("Scan or type a setup code"))
                        }
                        OutlinedButton(onClick = { app.back() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Choose the sounds myself")) }
                    }
                }
                false -> {
                    NoTherapistGuide(app, c, profile.nickname, sound) { sound = it }
                    Button(
                        onClick = { sound?.let { app.startGentle(profileId, it) }; app.back() },
                        enabled = sound != null, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp),
                    ) { Text(tr(c.start)) }
                }
                null -> {}
            }
        }
    }
}
