package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import android.app.Activity
import com.example.speechpractice.audio.Mic
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.data.Settings
import com.example.speechpractice.data.Reminder
import androidx.compose.foundation.horizontalScroll
import com.example.speechpractice.data.addDemoChild
import com.example.speechpractice.ui.*

// ---------------------------------------------------------------- adult home (ADL-01, PRF-01..03)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdultHomeScreen(app: AppState) {
    val v = app.version
    var showArchived by remember { mutableStateOf(false) }
    val profiles = remember(v, showArchived) { app.repo.profiles(includeArchived = showArchived) }
    val groups = profiles.mapNotNull { it.group }.distinct().sorted()
    var search by remember { mutableStateOf("") }
    var groupFilter by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val ent = remember(v) { app.entitlements() }
    val shown = profiles.filter {
        (groupFilter == null || it.group == groupFilter) && (search.isBlank() || it.nickname.contains(search.trim(), ignoreCase = true))
    }

    AdultScaffold("Grown-ups", onBack = null, actions = {
        Button(onClick = { app.lockAdult(); app.home() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back to games") }
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            if (!app.pack.release) Text(S.draftContent, fontSize = 14.sp, color = Palette.help, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { adding = true }, enabled = ent.canAddProfile(profiles.size)) { Text("Add a child") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { app.go(Screen.BulkAdd) }, enabled = ent.isTherapist) { Text("Add several") }
            }
            if (!ent.canAddProfile(profiles.size)) Help(if (ent.plan == Plan.FAMILY) "The Family plan has up to ${Plans.FAMILY_MAX_PROFILES} children. The Therapist plan has no limit. See Settings, Purchases."
                else "The free version has one child. See Settings, Purchases for the full version.")
            if (profiles.size > 4) OutlinedTextField(search, { search = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            if (groups.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp)) {
                Chip("Everyone", groupFilter == null) { groupFilter = null }
                for (g in groups) Chip(g, groupFilter == g) { groupFilter = g }
            }
            SectionTitle("Children")
            if (shown.isEmpty()) Help("No children yet. Add one to get started.")
            for (p in shown) {
                val targets = remember(v, p.id) { app.repo.targets(p.id).filter { it.active } }
                CardBox(onClick = { app.go(Screen.ProfileDetail(p.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarBubble(app.avatar(p.avatarId), 48.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(p.nickname + if (p.archivedAt != null) " (archived)" else "", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            MetaText(
                                listOfNotNull(
                                    p.group,
                                    if (targets.isEmpty()) "No sounds chosen" else targets.joinToString(", ") { ReportHtml.targetLabel(app.pack, it) },
                                ).joinToString(" · "),
                            )
                            MetaText(p.lastPlayedAt?.let { "Last played " + Dates.localDay(it, app.tzOffsetMin(it)) } ?: "Not played yet")
                        }
                        Text("›", fontSize = 28.sp, color = Palette.muted)
                    }
                }
            }
            SwitchRow("Show archived children", showArchived, { showArchived = it })
            if (groups.isNotEmpty()) OutlinedButton(onClick = { app.go(Screen.GroupOverview) }, modifier = Modifier.padding(top = 8.dp)) { Text("Group overview") }
            SectionTitle("This device")
            Row {
                OutlinedButton(onClick = { app.go(Screen.DeviceSettings) }) { Text("Settings") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { app.go(Screen.About) }) { Text("About and privacy") }
            }
        }
    }
    if (adding) AddChildDialog(app, onDismiss = { adding = false }) { p -> adding = false; app.go(Screen.ProfileDetail(p.id)) }
}

@Composable
fun AddChildDialog(app: AppState, onDismiss: () -> Unit, onAdded: (Profile) -> Unit) {
    var nickname by remember { mutableStateOf("") }
    val used = remember { app.repo.profiles(includeArchived = true).map { it.avatarId }.toSet() }
    var avatar by remember { mutableStateOf(app.pack.avatars.firstOrNull { it.id !in used }?.id ?: app.pack.avatars.first().id) }
    var group by remember { mutableStateOf("") }
    var age by remember { mutableStateOf<AgeBand?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a child") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ProfileFields(app, nickname, { nickname = it }, avatar, { avatar = it }, group, { group = it }, age, { age = it }) } },
        confirmButton = {
            Button(onClick = {
                val p = app.repo.createProfile(nickname, avatar, group.ifBlank { null }, age)
                app.changed(); onAdded(p)
            }, enabled = nickname.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- profile detail (PRF-04..07, TGT-01..04, SET-01..07)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileDetailScreen(app: AppState, profileId: String) {
    val v = app.version
    val profile = remember(v) { app.repo.profile(profileId) }
    if (profile == null) { LaunchedEffect(Unit) { app.back() }; return }
    val targets = remember(v) { app.repo.targets(profileId) }
    val active = targets.filter { it.active }
    val others = remember(v) { app.repo.profiles().filter { it.id != profileId } }
    val lockedHere = remember(v) { app.lockedProfileId == profileId }

    var nickname by remember(profile.id) { mutableStateOf(profile.nickname) }
    var avatar by remember(profile.id) { mutableStateOf(profile.avatarId) }
    var group by remember(profile.id) { mutableStateOf(profile.group.orEmpty()) }
    var age by remember(profile.id) { mutableStateOf(profile.ageBand) }
    var notes by remember(profile.id) { mutableStateOf(profile.notes) }
    var editing by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var scoredPicker by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var sendPlan by remember { mutableStateOf(false) }
    var addPlan by remember { mutableStateOf(false) }

    fun saveSettings(s: ProfileSettings) { app.repo.saveProfile(profile.copy(settings = s)); app.changed() }
    val s = profile.settings

    val practice = remember(v) {
        val now = System.currentTimeMillis()
        PracticeDays.summary(app.repo.trials(profileId).map { it.localDay }.toSet(), now, app.tzOffsetMin(now), app.weeklyAim(profileId))
    }

    AdultScaffold(profile.nickname, onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarBubble(app.avatar(profile.avatarId), 64.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(profile.nickname, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    MetaText(listOfNotNull(profile.group, "Age " + ageLabel(profile.ageBand)).joinToString(" · "))
                }
                OutlinedButton(onClick = { editing = !editing }) { Text(if (editing) "Close" else "Edit") }
            }
            if (editing) {
                ProfileFields(app, nickname, { nickname = it }, avatar, { avatar = it }, group, { group = it }, age, { age = it })
                OutlinedTextField(
                    notes, { notes = it.take(Profile.MAX_NOTES) }, label = { Text("Notes for adults (optional)") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp), supportingText = { Text("${notes.length}/${Profile.MAX_NOTES}. Never shown to the child.") },
                )
                Button(onClick = {
                    app.repo.saveProfile(profile.copy(nickname = nickname, avatarId = avatar, group = group.ifBlank { null }, ageBand = age, notes = notes))
                    editing = false; app.changed()
                }, enabled = nickname.isNotBlank()) { Text("Save") }
            }

            Text(practice, fontSize = 16.sp, color = Theme.inkSoft, modifier = Modifier.padding(top = 10.dp))
            app.programmeNote(profileId)?.let { Text("From your therapist: $it", fontSize = 16.sp, color = Theme.ink, modifier = Modifier.padding(top = 4.dp)) }
            Row(Modifier.padding(top = 12.dp)) {
                Button(onClick = { app.go(Screen.Progress(profileId)) }) { Text("Progress") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { scoredPicker = true }, enabled = active.isNotEmpty()) { Text("Scored session") }
            }
            Help("In a scored session you mark each word as Correct, With help or Not yet. Children never see a score.")

            SectionTitle("Sounds – Production (${active.size} of ${Target.MAX_ACTIVE} active)")
            if (targets.isEmpty()) Help("No sounds yet. Add one so ${profile.nickname} can play.")
            for (t in targets) {
                CardBox(onClick = { app.go(Screen.TargetEditor(profileId, t.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ReportHtml.targetLabel(app.pack, t), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = if (t.active) Palette.ink else Palette.muted)
                            MetaText(ReportHtml.levelName(t.level) + " · " + modeName(t.promptMode) + if (t.weight > 1) " · extra practice" else "")
                        }
                        Switch(t.active, { on ->
                            if (on && active.size >= Target.MAX_ACTIVE) message = "A child can have up to ${Target.MAX_ACTIVE} active sounds. Turn one off first."
                            else { app.repo.setTargetActive(t, on); app.changed() }
                        })
                    }
                }
            }
            Row {
                Button(onClick = { app.go(Screen.TargetEditor(profileId, null)) }, enabled = active.size < Target.MAX_ACTIVE) { Text("Add a sound") }
                Spacer(Modifier.width(8.dp))
                if (active.isNotEmpty() && others.isNotEmpty()) OutlinedButton(onClick = { copying = true }) { Text("Copy sounds to…") }
            }
            OutlinedButton(onClick = { app.go(Screen.CustomWords(profileId)) }, modifier = Modifier.padding(top = 8.dp)) { Text("Own words and pictures") }

            ListeningSettings(app, profile)

            SectionTitle("Home programme")
            Help("A therapist can send these sounds and settings to a family as a short code. The family adds the code here on their own device. The code holds no name and nothing about the child.")
            Row {
                OutlinedButton(onClick = { sendPlan = true }, enabled = active.isNotEmpty()) { Text("Send to a family") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { addPlan = true }) { Text("Add a code") }
            }

            SectionTitle("Practice settings")
            StepperRow("Words per game", s.trialsPerGame, 10..50, 5, { saveSettings(s.copy(trialsPerGame = it)) })
            Text("Say each word", fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Row {
                for (n in listOf(1, 3, 5)) Chip(if (n == 1) "Once" else "$n times", s.repetitions == n || (n == 3 && (s.repetitions == 2 || s.repetitions == 4))) { saveSettings(s.copy(repetitions = n)) }
            }
            Help("How many times the child says a word before their turn in the game.")
            StepperRow("Daily goal", s.dailyGoal, 20..200, 10, { saveSettings(s.copy(dailyGoal = it)) }, help = "Words per day. It fills the rainbow on the child's home screen.")
            Text("Scoring buttons", fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Row {
                Chip("Correct / With help / Not yet", s.scoringButtons == ScoringMode.THREE) { saveSettings(s.copy(scoringButtons = ScoringMode.THREE)) }
                Chip("Correct / Not yet", s.scoringButtons == ScoringMode.TWO) { saveSettings(s.copy(scoringButtons = ScoringMode.TWO)) }
            }
            SwitchRow("Show the written word", s.writtenWord, { saveSettings(s.copy(writtenWord = it)) }, help = "For children who are reading.")
            SwitchRow("Calm mode", s.calmMode, { saveSettings(s.copy(calmMode = it)) }, help = "Less movement and quieter effects.")
            // The two microphone features ask for the microphone when switched on; if that is refused the switch stays off.
            val micContext = LocalContext.current
            var micWanted by remember { mutableStateOf("") }
            var micRefused by remember { mutableStateOf(false) }
            val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                micRefused = !ok
                if (ok) {
                    val now = app.repo.profile(profileId)?.settings ?: s
                    saveSettings(if (micWanted == "voice") now.copy(voiceTrigger = true) else now.copy(recordPlayback = true))
                }
            }
            val micOk = Mic.allowed(micContext)
            SwitchRow("Move on when the child speaks", s.voiceTrigger && micOk, { on ->
                if (!on) saveSettings(s.copy(voiceTrigger = false)) else if (micOk) saveSettings(s.copy(voiceTrigger = true)) else { micWanted = "voice"; askMic.launch(Manifest.permission.RECORD_AUDIO) }
            }, help = "The game moves on when it hears the child say something, so they don't need to press the button. It only listens for a voice. It does not check the word, and nothing is recorded or sent anywhere. Works best in a quiet room.")
            SwitchRow("Record and listen back", s.recordPlayback && micOk, { on ->
                if (!on) saveSettings(s.copy(recordPlayback = false)) else if (micOk) saveSettings(s.copy(recordPlayback = true)) else { micWanted = "record"; askMic.launch(Manifest.permission.RECORD_AUDIO) }
            }, help = "Adds a microphone button so the child can hear themselves, then the model again. The recording is dropped as soon as it has played.")
            if (micRefused) Text("The microphone is switched off for this app. Turn it on in the device's Settings, under Apps.", color = Palette.help, fontSize = 15.sp)
            SliderRow("Voice", s.voiceVolume) { saveSettings(s.copy(voiceVolume = it)) }
            SliderRow("Effects", s.effectsVolume) { saveSettings(s.copy(effectsVolume = it)) }
            SliderRow("Music", s.musicVolume) { saveSettings(s.copy(musicVolume = it)) }
            StepperRow("Review flag at", s.reviewThreshold, 50..100, 5, { saveSettings(s.copy(reviewThreshold = it)) },
                help = "Progress shows a \"ready for review\" note after 3 scored sessions in a row at or above this % Correct. It's only a prompt to check with the therapist.")

            SectionTitle("This device")
            SwitchRow("Only ${profile.nickname} can play on this device", lockedHere, {
                app.repo.setSetting(Settings.LOCKED_PROFILE, if (it) profileId else null); app.changed()
            }, help = "Skips \"Who's playing?\". Useful on a child's own tablet.")

            SectionTitle("History and profile")
            Row {
                OutlinedButton(onClick = { clearing = true }) { Text("Clear old history") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    app.repo.saveProfile(profile.copy(archivedAt = if (profile.archivedAt == null) System.currentTimeMillis() else null)); app.changed()
                    if (profile.archivedAt == null) app.back()
                }) { Text(if (profile.archivedAt == null) "Archive" else "Unarchive") }
            }
            Help("Archived children are hidden from \"Who's playing?\" but keep their history.")
            OutlinedButton(onClick = { deleting = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.notYet), modifier = Modifier.padding(top = 8.dp)) {
                Text("Delete ${profile.nickname} and all their data")
            }
        }
    }

    if (sendPlan) SendProgrammeDialog(app, profile, onClose = { sendPlan = false })
    if (addPlan) AddProgrammeDialog(app, profile, onClose = { addPlan = false }) { count ->
        addPlan = false
        message = "Done. $count sound${if (count == 1) "" else "s"} set from the programme."
    }
    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }

    if (deleting) ConfirmTypedDialog(
        "Delete ${profile.nickname}?", "This removes the profile, sounds, rewards and all practice history from this device. It can't be undone.",
        profile.nickname, onDismiss = { deleting = false },
    ) {
        app.repo.deleteProfile(profileId)
        if (lockedHere) app.repo.setSetting(Settings.LOCKED_PROFILE, null)
        deleting = false; app.changed(); app.back()
    }

    if (clearing) {
        var days by remember { mutableIntStateOf(90) }
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear old history") },
            text = {
                Column {
                    Text("Delete practice records older than:")
                    Row { for (d in listOf(30, 90, 365)) Chip(if (d == 365) "1 year" else "$d days", days == d) { days = d } }
                    Help("Rewards and sounds are kept.")
                }
            },
            confirmButton = {
                Button(onClick = { app.repo.clearHistoryBefore(profileId, Dates.addDays(app.today(), -days)); clearing = false; app.changed() }) { Text("Delete records") }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel") } },
        )
    }

    if (copying) {
        var chosen by remember { mutableStateOf(setOf<String>()) }
        AlertDialog(
            onDismissRequest = { copying = false },
            title = { Text("Copy sounds") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Copy ${profile.nickname}'s active sounds (with their settings) to:")
                    for (o in others) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(o.id in chosen, { chosen = if (it) chosen + o.id else chosen - o.id })
                        Text(o.nickname + (o.group?.let { " · $it" } ?: ""))
                    }
                    Help("Sounds a child already has are skipped. A child can have up to ${Target.MAX_ACTIVE} active sounds.")
                }
            },
            confirmButton = {
                Button(onClick = {
                    var skipped = 0
                    for (id in chosen) {
                        val theirs = app.repo.targets(id).filter { it.active }
                        var count = theirs.size
                        for (t in active) {
                            if (theirs.any { it.soundId == t.soundId && it.position == t.position }) continue
                            if (count >= Target.MAX_ACTIVE) { skipped++; continue }
                            app.repo.saveTarget(t.copy(id = app.repo.newId(), profileId = id, hiddenItemIds = emptySet(), startedAt = System.currentTimeMillis(), endedAt = null))
                            count++
                        }
                    }
                    copying = false; app.changed()
                    message = if (skipped > 0) "Copied. $skipped sound(s) were skipped because a child already had ${Target.MAX_ACTIVE} active sounds." else "Copied."
                }, enabled = chosen.isNotEmpty()) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { copying = false }) { Text("Cancel") } },
        )
    }

    if (scoredPicker) {
        val ent = remember(v) { app.entitlements() }
        AlertDialog(
            onDismissRequest = { scoredPicker = false },
            title = { Text("Scored session: pick a game") },
            text = {
                FlowRow {
                    for ((id, name) in Games.names) {
                        OutlinedButton(onClick = { scoredPicker = false; app.go(Screen.Play(profileId, id, scored = true)) }, enabled = ent.canPlay(id), modifier = Modifier.padding(4.dp)) {
                            Text(name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { scoredPicker = false }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- target editor (TGT-01..12)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TargetEditorScreen(app: AppState, profileId: String, targetId: String?) {
    val v = app.version
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val all = remember(v) { app.repo.targets(profileId) }
    val existing = all.firstOrNull { it.id == targetId }
    val custom = remember(v) { app.repo.customItems(profileId) }

    var sound by remember { mutableStateOf(existing?.soundId) }
    var positions by remember { mutableStateOf(existing?.let { setOf(it.position) } ?: setOf(Position.INITIAL)) }
    var level by remember { mutableStateOf(existing?.level ?: Level.WORDS) }
    var mode by remember { mutableStateOf(existing?.promptMode ?: PromptMode.LISTEN_AND_COPY) }
    var stem by remember { mutableStateOf(existing?.carrierStemId) }
    var excluded by remember { mutableStateOf(existing?.excludedSounds ?: emptySet()) }
    var weight by remember { mutableIntStateOf(existing?.weight ?: 1) }
    var hidden by remember { mutableStateOf(existing?.hiddenItemIds ?: emptySet()) }
    // Start from what was saved, or from the ticks for the child's age (4–5: one and two syllables).
    var lengths by remember { mutableStateOf(existing?.syllables?.ifEmpty { null } ?: if (profile.ageBand == AgeBand.YOUNG) setOf(1, 2) else setOf(1, 2, 3, 4)) }
    var confirmReplace by remember { mutableStateOf(false) }
    var showExcluded by remember { mutableStateOf(existing?.excludedSounds?.isNotEmpty() == true) }

    val def = sound?.let { app.pack.soundById[it] }
    // A sound with one place only (clusters, "ng", some vowels) always uses that place.
    val validPositions = if (def == null) emptySet() else if (def.positionList.size == 1) def.positionList.toSet() else positions.filter { it in def.positionList }.toSet()
    val activeOthers = all.count { it.active && it.id != existing?.id }
    val duplicates = validPositions.filter { p -> all.any { it.active && it.id != existing?.id && it.soundId == sound && it.position == p } }
    val tooMany = activeOthers + validPositions.size > Target.MAX_ACTIVE
    val previews = validPositions.map { p ->
        val base = existing ?: Target("preview", profileId, sound ?: "", p, level, mode, startedAt = 0)
        base.copy(soundId = sound ?: "", position = p, level = level, promptMode = mode, carrierStemId = stem, excludedSounds = excluded, hiddenItemIds = hidden, syllables = lengths)
    }
    val identityChanged = existing != null && (existing.soundId != sound || existing.position != validPositions.firstOrNull() || existing.level != level)

    fun save() {
        if (existing == null) {
            for (t in previews) app.repo.saveTarget(t.copy(id = app.repo.newId(), weight = weight, startedAt = System.currentTimeMillis()))
        } else {
            val p = validPositions.first()
            val base = if (identityChanged) app.repo.replaceTarget(existing, sound!!, p, level) else existing
            app.repo.saveTarget(base.copy(promptMode = mode, carrierStemId = stem, excludedSounds = excluded, weight = weight, hiddenItemIds = hidden, syllables = lengths))
        }
        app.changed(); app.back()
    }

    AdultScaffold(if (existing == null) "Add a sound" else "Edit sound", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            SectionTitle("Sound")
            SoundGrid(app, setOfNotNull(sound), { id ->
                sound = id
                val d = app.pack.soundById.getValue(id)
                if (d.card == null && level == Level.ISOLATION) level = Level.WORDS
                positions = positions.filter { it in d.positionList }.toSet().ifEmpty { setOf(d.positionList.first()) }
            }, targetableOnly = true)
            if (def != null) {
                if (def.positionList.size > 1) {
                    SectionTitle("Word position")
                    Help(S.positionHelp + if (existing == null) " Pick more than one to add a sound for each." else "")
                    Row {
                        for (p in def.positionList) Chip(kPositionShort(p), p in positions) {
                            positions = if (existing != null) setOf(p) else if (p in positions) positions - p else positions + p
                        }
                    }
                }
                LevelPicker(level, noIsolation = def.card == null) { level = it }
                PromptModePicker(mode) { mode = it }

                if (level != Level.ISOLATION && previews.isNotEmpty()) {
                    val counts = app.engine.syllableCounts(previews.first())
                    SectionTitle("Word length")
                    Row {
                        for (n in PracticeEngine.SYLLABLE_BUCKETS) {
                            val have = counts[n] ?: 0
                            Box(Modifier.alpha(if (have == 0) 0.4f else 1f)) {
                                Chip(if (n == 1) "1 syllable" else if (n == 4) "4+ syllables" else "$n syllables", n in lengths && have > 0) {
                                    if (have > 0) lengths = if (n in lengths) (if (lengths.size > 1) lengths - n else lengths) else lengths + n
                                }
                            }
                        }
                    }
                    val total = previews.sumOf { app.engine.poolSize(it, profile.ageBand, custom) }
                    Text(if (total == 1) "1 word matches" else "$total words match", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (total < 5) Palette.help else Palette.primary)
                    Help("Tick the word lengths to practise. Greyed-out lengths have no words for this sound and position.")
                }

                if (level == Level.CARRIER && previews.isNotEmpty()) {
                    SectionTitle("Carrier phrase")
                    val suitable = app.engine.carrierStems(previews.first())
                    FlowRow {
                        Chip("Mixed", stem == null) { stem = null }
                        for (c in app.pack.carrierStems) Chip("\"${c.text.replace("___", "…")}\"", stem == c.id) { stem = c.id }
                    }
                    Help(
                        if (stem != null) "The same phrase every time."
                        else "Mixed changes the phrase every time and never uses one twice in a row: " + suitable.joinToString(", ") { "\"" + it.text.replace("___", "…") + "\"" } +
                            ". Phrases with the target sound, its partner sound (like k and g) or a left-out sound are not used.",
                    )
                }
                if (level == Level.TWO_WORD && previews.isNotEmpty()) {
                    val mods = app.engine.modifiers(previews.first())
                    val before = mods.firstOrNull { !it.after }?.text ?: "big"
                    val after = mods.firstOrNull { it.after }?.text ?: "jumping"
                    SectionTitle("Two-word phrases")
                    Help("A describing word before (\"$before …\") or an action word after (\"… $after\"), changing every time. The picture acts the phrase out. Words used: " + mods.joinToString(", ") { it.text } + ".")
                }

                SwitchRow("Practise this sound more often", weight > 1, { weight = if (it) 2 else 1 }, help = "Comes up about twice as often as the others.")
                SwitchRow("Leave out words with other sounds", showExcluded, { showExcluded = it; if (!it) excluded = emptySet() },
                    help = "For example, leave out words with \"r\" if the child can't say it yet.")
                if (showExcluded) SoundGrid(app, excluded, { id -> excluded = if (id in excluded) excluded - id else excluded + id }, targetableOnly = false, disabled = setOfNotNull(sound))

                for (t in previews) {
                    val items = remember(t, profile.ageBand) { app.engine.itemsFor(t, profile.ageBand, includeHidden = true) }
                    val usable = app.engine.poolSize(t, profile.ageBand, custom)
                    SectionTitle("Words: ${ReportHtml.targetLabel(app.pack, t)} ($usable)")
                    if (level == Level.ISOLATION) Help("Uses the sound card: ${def.card?.name ?: def.label}.")
                    else {
                        if (usable < 5) Text("Only $usable words fit these choices. Try a different level, fewer left-out sounds, or add your own words.", color = Palette.help, fontSize = 15.sp)
                        Help("Tap a word to hide it (for example, if the child doesn't know it). Tap again to bring it back.")
                        FlowRow {
                            for (item in items) {
                                val isHidden = item.id in hidden
                                FilterChip(
                                    selected = !isHidden, onClick = { hidden = if (isHidden) hidden - item.id else hidden + item.id },
                                    label = { Text(item.text + if (isHidden) " (hidden)" else "", fontSize = 15.sp) },
                                    modifier = Modifier.padding(end = 6.dp),
                                )
                            }
                        }
                        if (items.isNotEmpty()) MetaText("Example: " + app.engine.phrase(t, items.first().text, items.first().article, items.first().sentence, 0))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (duplicates.isNotEmpty()) Text("${profile.nickname} already has this sound in that position.", color = Palette.help)
            if (tooMany) Text("A child can have up to ${Target.MAX_ACTIVE} active sounds. Turn one off first.", color = Palette.help)
            if (identityChanged) Help("Changing the sound, position or level starts a new target so progress stays accurate. The old one is kept in history.")
            Button(
                onClick = { if (identityChanged) confirmReplace = true else save() },
                enabled = def != null && validPositions.isNotEmpty() && duplicates.isEmpty() && !tooMany,
                modifier = Modifier.heightIn(min = 52.dp),
            ) { Text(if (existing == null) "Add" else "Save", fontSize = 18.sp) }
            if (existing != null) OutlinedButton(onClick = {
                if (existing.active) { app.repo.setTargetActive(existing, false); app.changed() }; app.back()
            }, modifier = Modifier.padding(top = 8.dp)) { Text("Stop practising this sound") }
        }
    }
    if (confirmReplace) AlertDialog(
        onDismissRequest = { confirmReplace = false },
        title = { Text("Start a new target?") },
        text = { Text("The old target ends today and keeps its history. Progress for the new one starts from zero.") },
        confirmButton = { Button(onClick = { confirmReplace = false; save() }) { Text("Start new target") } },
        dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- bulk add (PRF-08)

@Composable
fun BulkAddScreen(app: AppState) {
    var text by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var age by remember { mutableStateOf<AgeBand?>(null) }
    val names = text.lines().map { it.trim().take(Profile.MAX_NICKNAME) }.filter { it.isNotEmpty() }.distinct()
    AdultScaffold("Add several children", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Help("One first name or nickname per line. Each child gets a different picture, which you can change later.")
            OutlinedTextField(text, { text = it }, label = { Text("Names") }, modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp))
            OutlinedTextField(group, { group = it.take(30) }, label = { Text("Group (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            SectionTitle("Age")
            Row { for (a in listOf(AgeBand.YOUNG, AgeBand.OLDER, null)) Chip(ageLabel(a), age == a) { age = a } }
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                val used = app.repo.profiles(includeArchived = true).map { it.avatarId }.toMutableSet()
                for (n in names) {
                    val av = app.pack.avatars.firstOrNull { it.id !in used } ?: app.pack.avatars.random()
                    used += av.id
                    app.repo.createProfile(n, av.id, group.ifBlank { null }, age)
                }
                app.changed(); app.back()
            }, enabled = names.isNotEmpty()) { Text("Add ${names.size} children") }
            Help("Then open each child to choose their sounds, or set one child up and use \"Copy sounds to…\".")
        }
    }
}

// ---------------------------------------------------------------- group overview (RPT-07)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupOverviewScreen(app: AppState) {
    val v = app.version
    val profiles = remember(v) { app.repo.profiles() }
    val groups = profiles.mapNotNull { it.group }.distinct().sorted()
    var group by remember { mutableStateOf(groups.firstOrNull()) }
    val today = app.today()
    val weekStart = Dates.weekStart(today)
    AdultScaffold("Group overview", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            FlowRow(Modifier.padding(top = 8.dp)) {
                for (g in groups) Chip(g, g == group) { group = g }
                Chip("No group", group == null) { group = null }
            }
            Help("This week is from Monday $weekStart. Accuracy uses scored trials in the last 30 days.")
            Row(Modifier.fillMaxWidth().background(Color0).padding(8.dp)) {
                Text("Child", Modifier.weight(2f), fontWeight = FontWeight.Bold)
                Text("Words this week", Modifier.weight(1.2f), fontWeight = FontWeight.Bold)
                Text("Days this week", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text("% Correct", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            }
            for (p in profiles.filter { it.group == group }) {
                val trials = remember(v, p.id) { app.repo.trials(p.id) }
                val week = trials.filter { it.localDay >= weekStart }
                val recent = trials.filter { it.localDay >= Dates.addDays(today, -29) && it.result.isScored }
                val targets = remember(v, p.id) { app.repo.targets(p.id).filter { it.active } }
                val review = targets.any { t -> Stats.readyForReview(trials.filter { it.targetId == t.id }, p.settings.reviewThreshold) }
                CardBox(onClick = { app.go(Screen.Progress(p.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(2f), verticalAlignment = Alignment.CenterVertically) {
                            AvatarBubble(app.avatar(p.avatarId), 36.dp)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(p.nickname, fontWeight = FontWeight.SemiBold)
                                if (review) MetaText("Ready for review")
                                if (targets.isEmpty()) MetaText("No sounds chosen")
                            }
                        }
                        Text("${week.size}", Modifier.weight(1.2f))
                        Text("${Stats.practiceDays(week)}", Modifier.weight(1f))
                        Text(Stats.whole(Stats.counts(recent).pctCorrect()), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private val Color0 = androidx.compose.ui.graphics.Color(0xFFEDE6D8)

// ---------------------------------------------------------------- device settings (SET-08..12, ADL-05)

@Composable
fun DeviceSettingsScreen(app: AppState) {
    val v = app.version
    var pinDialog by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var plans by remember { mutableStateOf(app.showPlansOnOpen.also { app.showPlansOnOpen = false }) }
    val backupsOn = remember(v) { app.repo.setting(Settings.BACKUPS) != "off" }
    val ent = remember(v) { app.entitlements() }

    AdultScaffold("Settings", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            SectionTitle("Scoring buttons")
            Help("Which side of the screen the adult's scoring buttons sit, so they're easy to reach.")
            Row {
                Chip("Left or top", app.barOnLeft) { app.barOnLeft = true }
                Chip("Right or bottom", !app.barOnLeft) { app.barOnLeft = false }
            }

            SectionTitle("Daily practice reminder")
            Help("One quiet reminder a day for the grown-up. It never names a child and is skipped on days when someone has already practised.")
            val context = LocalContext.current
            val reminderHour = remember(v) { Reminder.hour(app.repo) }
            var reminderRefused by remember { mutableStateOf(false) }
            var wantedHour by remember { mutableStateOf<Int?>(null) }
            fun setReminder(hour: Int?) {
                app.repo.setSetting(Settings.REMINDER_HOUR, hour?.toString()); Reminder.schedule(context, hour); app.changed()
            }
            val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) setReminder(wantedHour) else reminderRefused = true
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Chip("Off", reminderHour == null) { reminderRefused = false; setReminder(null) }
                for ((hour, label) in Reminder.hours) Chip(label, reminderHour == hour) {
                    if (Reminder.allowed(context)) setReminder(hour) else { wantedHour = hour; askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }
                }
            }
            if (reminderRefused) Help("Notifications are switched off for this app. Allow them in the device's Settings, then choose a time again.")

            SectionTitle("Switching player")
            Row {
                Chip("Children can switch", !app.adultsSwitch) { app.repo.setSetting(Settings.SWITCHING, null); app.changed() }
                Chip("Only adults can switch", app.adultsSwitch) { app.repo.setSetting(Settings.SWITCHING, "adults"); app.changed() }
            }
            Help("In a classroom, \"only adults\" stops children playing as each other.")

            SectionTitle("Adult PIN")
            if (app.hasPin) {
                Text("A PIN is set.", fontSize = 16.sp)
                Row {
                    OutlinedButton(onClick = { pinDialog = true }) { Text("Change PIN") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { app.clearPin() }) { Text("Remove PIN") }
                }
            } else {
                Help("Optional. Adds a 4-digit PIN after the grown-up question.")
                Button(onClick = { pinDialog = true }) { Text("Set a PIN") }
            }

            SectionTitle("Backups")
            SwitchRow("Include in device backups", backupsOn, { app.repo.setSetting(Settings.BACKUPS, if (it) null else "off"); app.changed() },
                help = "When on, the app's data is included in your own Android backup (to your Google account) if you use it. Nothing is sent to us.")

            SectionTitle("Purchases")
            if (ent.selling) {
                Text("${Plans.name(ent.plan)} plan", fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { plans = true }) { Text(if (ent.isFull) "See plans" else "See plans and start a free week") }
                    if (ent.isFull) {
                        val uri = LocalUriHandler.current
                        OutlinedButton(onClick = { runCatching { uri.openUri("https://play.google.com/store/account/subscriptions") } }) { Text("Manage or cancel") }
                    }
                }
            } else {
                Text("Everything is unlocked in this test version.", fontSize = 16.sp)
                OutlinedButton(onClick = { plans = true }) { Text("See the plans that will be on sale") }
            }

            if (!app.pack.release) {
                SectionTitle("Testing")
                Help("Development builds only. Adds a child called Demo with about four weeks of made-up practice, so you can try progress, the review note and exports straight away. Delete it like any other child.")
                OutlinedButton(onClick = { val p = app.addDemoChild(); app.go(Screen.Progress(p.id)) }) { Text("Add a demo child") }
            }

            SectionTitle("Delete all data")
            Help("Removes every child, all history and all settings from this device.")
            OutlinedButton(onClick = { deleting = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.notYet)) { Text("Delete all data") }
        }
    }

    if (plans) PlansDialog(app, ent, onClose = { plans = false })
    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text("New PIN") },
            text = {
                Column {
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(4) }, label = { Text("4 digits") }, singleLine = true)
                    OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(4) }, label = { Text("Type it again") }, singleLine = true)
                }
            },
            confirmButton = { Button(onClick = { recovery = app.setPin(pin); pinDialog = false }, enabled = pin.length == 4 && pin == pin2) { Text("Set PIN") } },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("Cancel") } },
        )
    }
    recovery?.let { code ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Recovery code") },
            text = {
                Column {
                    Text("Write this down. It's shown only once and lets you reset the PIN if you forget it.")
                    Text(code, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { Button(onClick = { recovery = null }) { Text("I've written it down") } },
        )
    }
    if (deleting) ConfirmTypedDialog("Delete all data?", "Every child, all practice history, rewards and settings will be removed from this device. This can't be undone.", "DELETE", onDismiss = { deleting = false }) {
        app.repo.deleteEverything()
        deleting = false
        app.lockAdult(); app.changed()
        app.resetTo(Screen.Welcome)
    }
}

// ---------------------------------------------------------------- about (ADL-06, TEC-13)

@Composable
fun AboutScreen(app: AppState) {
    AdultScaffold("About", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            SectionTitle("Privacy")
            Text(S.privacy, fontSize = 16.sp)
            Help("The app has no internet permission. Reports leave the device only when you share or print them.")
            SectionTitle("What this app is for")
            Text(S.intendedPurpose, fontSize = 16.sp)
            SectionTitle("Version")
            Text("App ${app.appVersion} · Word list ${app.pack.version}${if (app.pack.release) "" else " (draft)"}", fontSize = 16.sp)
            if (!app.pack.release) Text(S.draftContent, fontSize = 14.sp, color = Palette.help)
            SectionTitle("Licences")
            Text("Built with Android Jetpack libraries (Apache License 2.0). Fonts: Nunito and Andika (SIL Open Font License). Pictures and recorded voice were made for this app; words without a recording use your device's voice.", fontSize = 14.sp)
            SectionTitle("Help and contact")
            Text("Support contact: to be added before release.", fontSize = 14.sp, color = Palette.muted)
        }
    }
}

// ---------------------------------------------------------------- own words (TGT-10)

@Composable
fun CustomWordsScreen(app: AppState, profileId: String) {
    val v = app.version
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val items = remember(v) { app.repo.customItems(profileId) }
    var text by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("") }
    var sound by remember { mutableStateOf<String?>(null) }
    var position by remember { mutableStateOf(Position.INITIAL) }
    var everyone by remember { mutableStateOf(false) }
    val def = sound?.let { app.pack.soundById[it] }

    AdultScaffold("Own words", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Help("Add words that matter to ${profile.nickname}, like a pet's name. Own words stay on this device and are never included in reports or exports.")
            for (c in items) CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.image, fontSize = 30.sp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(c.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        MetaText((app.pack.soundById[c.soundId]?.label ?: c.soundId) + ", " + kPositionShort(c.position).lowercase() + if (c.profileId == null) " · all children" else "")
                    }
                    TextButton(onClick = { app.repo.deleteCustomItem(c.id); app.changed() }) { Text("Remove") }
                }
            }
            SectionTitle("Add a word")
            OutlinedTextField(text, { text = it.take(30) }, label = { Text("Word") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(emoji, { emoji = it.take(8) }, label = { Text("Picture (an emoji, optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            SectionTitle("Which sound does it practise?")
            SoundGrid(app, setOfNotNull(sound), { sound = it; position = app.pack.soundById.getValue(it).positionList.first() }, targetableOnly = true)
            if (def != null && def.positionList.size > 1) Row(Modifier.padding(top = 6.dp)) { for (p in def.positionList) Chip(kPositionShort(p), p == position) { position = p } }
            SwitchRow("Use for all children on this device", everyone, { everyone = it })
            Button(onClick = {
                app.repo.saveCustomItem(CustomItem(app.repo.newId(), if (everyone) null else profileId, text.trim(), sound!!, if (def!!.positionList.size == 1) def.positionList.first() else position, emoji.ifBlank { "⭐" }))
                text = ""; emoji = ""; app.changed()
            }, enabled = text.isNotBlank() && def != null) { Text("Add word") }
            Help("Own words show up when the child practises that sound at word level or above.")
        }
    }
}


// ---- Plans and purchases (LIC-01..03). Always behind the grown-ups' gate, never shown to a child.

@Composable
fun PlansDialog(app: AppState, ent: Entitlements, onClose: () -> Unit) {
    val store = LocalStore.current
    val activity = LocalContext.current as? Activity
    val uri = LocalUriHandler.current
    LaunchedEffect(Unit) { store?.load() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Theme.paper) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Choose a plan", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Theme.ink, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onClose) { Text("Close") }
                    }
                    Text("Try everything free for ${Plans.TRIAL_DAYS} days. Cancel any time in that week and you pay nothing.", fontSize = 16.sp, color = Theme.inkSoft)
                    if (!ent.selling) Help("This is a test version, so everything is already unlocked and buying is switched off.")

                    @Composable
                    fun card(plan: Plan, owned: Boolean, canBuy: Boolean, points: List<String>) {
                        Surface(shape = RoundedCornerShape(18.dp), color = androidx.compose.ui.graphics.Color.White,
                            border = BorderStroke(if (owned) 2.dp else 1.dp, if (owned) Theme.brand else Theme.line), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(Plans.name(plan), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Theme.ink, modifier = Modifier.weight(1f))
                                    Text(if (plan == Plan.FREE) "No charge" else store?.price(plan) ?: "", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.brandDark)
                                }
                                for (p in points) Text("✓  $p", fontSize = 16.sp, color = Theme.ink)
                                if (owned) Text("This is your plan", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Theme.brandDark)
                                else if (plan != Plan.FREE) Button(onClick = { if (activity != null) store?.buy(activity, plan) },
                                    enabled = canBuy && store?.busy == false) { Text("Start ${Plans.TRIAL_DAYS} days free") }
                            }
                        }
                    }
                    card(Plan.FAMILY, ent.selling && ent.plan == Plan.FAMILY, ent.selling && ent.plan == Plan.FREE, listOf(
                        "Every sound and all six games",
                        "Up to ${Plans.FAMILY_MAX_PROFILES} children, each with their own progress",
                        "Playing together, sticker book and rewards",
                        "Progress charts and a note to share with your therapist",
                    ))
                    card(Plan.THERAPIST, ent.selling && ent.plan == Plan.THERAPIST, ent.selling && ent.plan != Plan.THERAPIST, listOf(
                        "Everything in Family",
                        "As many children as you need, in groups",
                        "Add several children at once",
                        "Scored sessions, reports and exports for your records",
                    ))
                    card(Plan.FREE, ent.selling && ent.plan == Plan.FREE, false, listOf("One child", "Two games: Ladder Climb and Balloon Pop", "Two sounds: k and s"))

                    OutlinedButton(onClick = { store?.restore() }, enabled = store?.busy == false) { Text("Restore purchases") }
                    Help("Plans renew each year until cancelled. After the free week the yearly price is charged to your Google account. Cancel at least a day before it renews, in Google Play under Payments and subscriptions. Buying is for grown-ups only and nothing is ever sold inside the children's games.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { runCatching { uri.openUri(S.privacyUrl) } }) { Text("Privacy policy") }
                        TextButton(onClick = { runCatching { uri.openUri(S.termsUrl) } }) { Text("Terms of use") }
                    }
                }
            }
        }
    }
    store?.message?.let { m ->
        AlertDialog(onDismissRequest = { store?.message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { store?.message = null }) { Text("OK") } })
    }
}

// ---- Home programme: send (therapist) and add (family)

private fun programmeLine(t: ProgrammeTarget): String {
    val where = when (t.position) { Position.INITIAL -> "Start"; Position.MEDIAL -> "Middle"; Position.FINAL -> "End" }
    return "\u201C${t.soundId}\u201D · $where · ${ReportHtml.levelName(t.level)}"
}

@Composable
private fun ProgrammeSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Theme.paper) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Theme.ink, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onClose) { Text("Close") }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
fun SendProgrammeDialog(app: AppState, profile: Profile, onClose: () -> Unit) {
    var days by remember { mutableIntStateOf(5) }
    var note by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val plan = app.programmeFor(profile, days, note)
    val code = plan.encode()
    val text = "Speech practice programme. In Speech Practice for Kids open the grown-ups' area, choose your child, then Home programme, Add a code, and paste this whole message:\n\n$code"
    ProgrammeSheet("Send a home programme", onClose) {
        Help("This sends ${profile.nickname}'s active sounds, words per game and how many times to say each word. It does not send a name or any practice history.")
        for (t in plan.targets) Text(programmeLine(t), fontSize = 17.sp)
        SectionTitle("Practice days each week")
        Row { for (d in 3..7) Chip("$d", days == d) { days = d } }
        SectionTitle("A note for the family (optional)")
        OutlinedTextField(note, { note = it.take(HomeProgramme.MAX_NOTE) }, placeholder = { Text("For example: five minutes after tea") }, modifier = Modifier.fillMaxWidth())
        SectionTitle("The code")
        Surface(color = androidx.compose.ui.graphics.Color.White, shape = RoundedCornerShape(10.dp)) {
            Text(code, fontSize = 14.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, modifier = Modifier.padding(10.dp).fillMaxWidth())
        }
        Row {
            Button(onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
                runCatching { context.startActivity(android.content.Intent.createChooser(send, "Send programme")) }
            }) { Text("Send") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("Speech practice programme", text))
                copied = true
            }) { Text(if (copied) "Copied" else "Copy") }
        }
    }
}

@Composable
fun AddProgrammeDialog(app: AppState, profile: Profile, onClose: () -> Unit, onDone: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val context = LocalContext.current
    val plan = remember(text) { HomeProgramme.decode(text) }
    val usable = plan?.targets?.filter { app.pack.soundById[it.soundId]?.targetable == true }.orEmpty()
    ProgrammeSheet("Add a home programme", onClose) {
        Help("Paste the message or code your therapist sent. It starts with SP1.")
        OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
        OutlinedButton(onClick = {
            val clip = context.getSystemService(android.content.ClipboardManager::class.java)
            clip?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.let { text = it }
        }) { Text("Paste") }
        if (plan != null) {
            SectionTitle("This programme")
            for (t in usable) Text(programmeLine(t), fontSize = 17.sp)
            Text("${plan.trialsPerGame} words per game, each said ${if (plan.repetitions == 1) "once" else "${plan.repetitions} times"}. Aim: ${plan.daysPerWeek} days a week.",
                fontSize = 16.sp, color = Theme.inkSoft)
            if (plan.note.isNotEmpty()) Text("Note: ${plan.note}", fontSize = 16.sp)
            Help("Using it replaces ${profile.nickname}'s current sounds with these. Sounds no longer in the programme are switched off, not deleted, and all history is kept.")
            Button(onClick = { onDone(app.applyProgramme(plan, profile)) }, enabled = usable.isNotEmpty()) { Text("Use this programme") }
            if (usable.isEmpty()) Help("None of the sounds in this code are in this version of the app. Check both devices are up to date.")
        } else if (text.isNotBlank()) {
            Help("That does not look like a programme code yet. Paste the whole message, including the part that starts with SP1.")
        }
    }
}

/**
 * "Sounds – Listening": the sounds a child tells apart in the listening games, where to listen for them, how many
 * sounds they choose between, and whether right answers go into their progress.
 */
@Composable
fun ListeningSettings(app: AppState, profile: Profile) {
    var plan by remember { mutableStateOf(ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(profile.id)))) }
    var onlyOne by remember { mutableStateOf(false) }
    var warned by remember { mutableStateOf(false) }
    fun save(next: ListeningPlan) {
        plan = next
        app.repo.setSetting(ListeningRules.planKey(profile.id), next.encode())
        app.changed()
    }
    val placeNames = mapOf("alone" to "On its own", "initial" to "Start of words", "medial" to "Middle of words", "final" to "End of words")
    val chosen = plan.sounds.toSet()
    val full = plan.sounds.size >= ListeningRules.MAX_SOUNDS
    // A sixth sound cannot be added.
    val off = app.pack.targetableSounds.map { it.id }.filter { full && it !in chosen }.toSet()

    SectionTitle("Sounds – Listening (${plan.sounds.size} of ${ListeningRules.MAX_SOUNDS})")
    Help("For the listening games. Choose two to five sounds to compare. The app says a word or a sound, and ${profile.nickname} taps the sound they hear.")
    SoundGrid(app, chosen, { id ->
        val next = plan.copy(sounds = if (id in plan.sounds) plan.sounds - id else plan.sounds + id)
        save(next)
        if (next.sounds.size == 1 && !warned) { warned = true; onlyOne = true }
    }, targetableOnly = true, disabled = off)
    if (plan.sounds.size == 1) Text("Choose at least one more sound, so there are two to compare.", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.notYet)
    Text("Where to listen for the sound", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
    FlowRow {
        for (place in ListeningRules.places) Chip(placeNames[place] ?: place, place in plan.places) {
            if (place !in plan.places) save(plan.copy(places = plan.places + place))
            else if (plan.places.size > 1) save(plan.copy(places = plan.places - place))
        }
    }
    val notAlone = plan.sounds.mapNotNull { app.pack.soundById[it] }.filter { !it.alone }
    if (ListeningRules.ALONE in plan.places && notAlone.isNotEmpty()) {
        Help(notAlone.joinToString(", ") { shortSoundLabel(it) } + if (notAlone.size == 1) " can't be said on its own, so it is only heard in words." else " can't be said on their own, so they are only heard in words.")
    }
    StepperRow("Sounds to choose between", plan.choices, 2..5, 1, { save(plan.copy(choices = it)) }, help = "How many sounds are shown each time. The right one is always there.")
    SwitchRow("Save right and wrong answers to progress", plan.save, { save(plan.copy(save = it)) }, help = "A grown-up's own turns are never saved.")
    if (onlyOne) AlertDialog(
        onDismissRequest = { onlyOne = false },
        title = { Text("Choose at least two sounds") },
        text = { Text("A listening game compares sounds, so it needs two or more. Add another sound and the listening games will be ready.") },
        confirmButton = { TextButton(onClick = { onlyOne = false }) { Text("OK") } },
    )
}
