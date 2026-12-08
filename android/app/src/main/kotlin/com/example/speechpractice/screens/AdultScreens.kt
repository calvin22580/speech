package com.example.speechpractice.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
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
import android.app.TimePickerDialog
import android.text.format.DateFormat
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
        Button(onClick = { app.lockAdult(); app.home() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Back to games")) }
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            if (!app.pack.release) Text(S.draftContent, fontSize = 14.sp, color = Palette.help, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { adding = true }, enabled = ent.canAddProfile(profiles.size)) { Text(tr("Add a child")) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { app.go(Screen.BulkAdd) }, enabled = ent.isTherapist) { Text(tr("Add several")) }
            }
            if (!ent.canAddProfile(profiles.size)) Help(if (ent.plan == Plan.FAMILY) "The Family plan has up to ${Plans.FAMILY_MAX_PROFILES} children. The Therapist plan has no limit. See Settings, Purchases."
                else "The free version has one child. See Settings, Purchases for the full version.")
            SessionStarter(app, profiles)
            if (profiles.size > 4) OutlinedTextField(search, { search = it }, label = { Text(tr("Search")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            if (groups.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp)) {
                Chip("Everyone", groupFilter == null) { groupFilter = null }
                for (g in groups) Chip(g, groupFilter == g) { groupFilter = g }
            }
            TherapistNoteCards(app, profiles)
            WeeklySummaryCards(app, profiles)
            SuggestionCards(app, profiles)
            UsageCard(app)
            AwaySection(app, profiles)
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
            FlowRow(Modifier.padding(top = 8.dp)) {
                if (groups.isNotEmpty()) OutlinedButton(onClick = { app.go(Screen.GroupOverview) }, modifier = Modifier.padding(end = 8.dp)) { Text(tr("Group overview")) }
                // Update Brief 4, 3.1
                if (profiles.isNotEmpty()) OutlinedButton(onClick = { app.go(Screen.ImpactReport) }) { Text(tr("Group impact report")) }
            }
            SectionTitle("This device")
            FlowRow {
                OutlinedButton(onClick = { app.go(Screen.DeviceSettings) }, modifier = Modifier.padding(end = 8.dp)) { Text(tr("Settings")) }
                OutlinedButton(onClick = { app.go(Screen.About) }, modifier = Modifier.padding(end = 8.dp)) { Text(tr("About and privacy")) }
                OutlinedButton(onClick = { app.go(Screen.Feedback) }) { Text(tr("Send feedback")) }
            }
        }
    }
    if (adding) AddChildDialog(app, onDismiss = { adding = false }) { p, scan ->
        adding = false
        app.go(Screen.ProfileDetail(p.id))
        // Update Brief 4, 3.5 (switched off unless the content file turns it on): ask about a therapist's targets next.
        if (app.noTherapistOn) app.go(Screen.GettingStarted(p.id)) else if (scan) app.go(Screen.SetupCodeScan(p.id))
    }
}

@Composable
fun AddChildDialog(app: AppState, onDismiss: () -> Unit, onAdded: (Profile, Boolean) -> Unit) {
    var nickname by remember { mutableStateOf("") }
    val used = remember { app.repo.profiles(includeArchived = true).map { it.avatarId }.toSet() }
    var avatar by remember { mutableStateOf(app.pack.avatars.firstOrNull { it.id !in used }?.id ?: app.pack.avatars.first().id) }
    var group by remember { mutableStateOf("") }
    var age by remember { mutableStateOf<AgeBand?>(null) }
    var withCode by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Add a child")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ProfileFields(app, nickname, { nickname = it }, avatar, { avatar = it }, group, { group = it }, age, { age = it })
                // Setup codes (Update Brief 4, 1.1): a therapist's code can set the new child up straight away.
                // With the "No therapist yet" path on, the next screen asks instead.
                if (!app.noTherapistOn) SwitchRow("Then scan or type a setup code", withCode, { withCode = it }, help = "If a therapist gave you a QR code or a code for this child.")
            }
        },
        confirmButton = {
            Button(onClick = {
                val p = app.repo.createProfile(nickname, avatar, group.ifBlank { null }, age)
                app.changed(); onAdded(p, withCode)
            }, enabled = nickname.isNotBlank()) { Text(tr("Add")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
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

    fun saveSettings(s: ProfileSettings) { app.repo.saveProfile(profile.copy(settings = s)); app.changed() }
    val s = profile.settings

    val practice = remember(v) {
        val now = System.currentTimeMillis()
        val days = (app.repo.trials(profileId) + app.repo.awayTrials(profileId)).map { it.localDay }.toSet()
        PracticeDays.summary(days, now, app.tzOffsetMin(now), app.weeklyAim(profileId))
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
                    notes, { notes = it.take(Profile.MAX_NOTES) }, label = { Text(tr("Notes for adults (optional)")) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp), supportingText = { Text(trf("{length}/{MAX_NOTES}. Never shown to the child.", "length" to notes.length, "MAX_NOTES" to Profile.MAX_NOTES)) },
                )
                Button(onClick = {
                    app.repo.saveProfile(profile.copy(nickname = nickname, avatarId = avatar, group = group.ifBlank { null }, ageBand = age, notes = notes))
                    editing = false; app.changed()
                }, enabled = nickname.isNotBlank()) { Text(tr("Save")) }
            }

            Text(practice, fontSize = 16.sp, color = Theme.inkSoft, modifier = Modifier.padding(top = 10.dp))
            app.therapistNote(profileId)?.let { n ->
                Text("From ${n.by ?: "your therapist"}: ${n.text}", fontSize = 16.sp, color = Theme.ink, modifier = Modifier.padding(top = 4.dp))
                n.reviewDate?.let { MetaText(trf("Review date: {date}", "date" to SetupText.date(it))) }
            }
            Row(Modifier.padding(top = 12.dp)) {
                Button(onClick = { app.go(Screen.Progress(profileId)) }) { Text(tr("Progress")) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { scoredPicker = true }, enabled = active.isNotEmpty()) { Text(tr("Scored session")) }
            }
            Help("In a scored session you mark each word as Correct, With help or Not yet. Children never see a score.")

            HandoverSection(app, profile)

            SectionTitle(trf("Sounds – Production ({size} of {MAX_ACTIVE} active)", "size" to active.size, "MAX_ACTIVE" to Target.MAX_ACTIVE))
            if (targets.isEmpty()) Help(trf("No sounds yet. Add one so {name} can play.", "name" to profile.nickname))
            // Sounds marked as achieved are listed in their own section below (Update Brief 4, 2.10).
            for (t in targets.filter { it.status != TargetStatus.ACHIEVED }) {
                CardBox(onClick = { app.go(Screen.TargetEditor(profileId, t.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ReportHtml.targetLabel(app.pack, t), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = if (t.active) Palette.ink else Palette.muted)
                            MetaText(ReportHtml.levelName(t.level) + " · " + modeName(t.promptMode) + if (t.weight > 1) " · extra practice" else "")
                        }
                        Switch(t.active, { on ->
                            if (on && active.size >= Target.MAX_ACTIVE) message = "A child can have up to ${Target.MAX_ACTIVE} active sounds. Turn one off first."
                            else { app.repo.setTargetActive(t, on); app.changed() }
                        }, Modifier.semantics { contentDescription = ReportHtml.targetLabel(app.pack, t) })
                    }
                }
            }
            Row {
                Button(onClick = { app.go(Screen.TargetEditor(profileId, null)) }, enabled = active.size < Target.MAX_ACTIVE) { Text(tr("Add a sound")) }
                Spacer(Modifier.width(8.dp))
                if (active.isNotEmpty() && others.isNotEmpty()) OutlinedButton(onClick = { copying = true }) { Text(tr("Copy sounds to…")) }
            }
            OutlinedButton(onClick = { app.go(Screen.CustomWords(profileId)) }, modifier = Modifier.padding(top = 8.dp)) { Text(tr("Own words and pictures")) }

            AchievedSection(app, profile, targets) { message = it }

            ListeningSettings(app, profile)

            SectionTitle("Setup code")
            Help(trf("A therapist can set up {name}'s sounds and settings with a setup code: a QR code to scan or a code to type. Using a code replaces the current sounds. Past progress is always kept.", "name" to profile.nickname))
            FlowRow {
                Button(onClick = { app.go(Screen.SetupCodeScan(profileId)) }, modifier = Modifier.padding(end = 8.dp)) { Text(tr("Scan or type a setup code")) }
                OutlinedButton(onClick = { app.resetSetupDraft(from = profile); app.go(Screen.SetupCodeCreate) }, enabled = active.isNotEmpty()) { Text(tr("Make a code from these sounds")) }
            }

            ThemePicker(app, profile)

            SectionTitle("Practice settings")
            StepperRow("Words per game", s.trialsPerGame, 10..50, 5, { saveSettings(s.copy(trialsPerGame = it)) })
            Text(tr("Say each word"), fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Row {
                for (n in listOf(1, 3, 5)) Chip(if (n == 1) "Once" else "$n times", s.repetitions == n || (n == 3 && (s.repetitions == 2 || s.repetitions == 4))) { saveSettings(s.copy(repetitions = n)) }
            }
            Help("How many times the child says a word before their turn in the game.")
            StepperRow("Daily goal", s.dailyGoal, 20..200, 10, { saveSettings(s.copy(dailyGoal = it)) }, help = "Words per day. It fills the rainbow on the child's home screen.")
            Text(tr("Scoring buttons"), fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Row {
                Chip("Correct / With help / Not yet", s.scoringButtons == ScoringMode.THREE) { saveSettings(s.copy(scoringButtons = ScoringMode.THREE)) }
                Chip("Correct / Not yet", s.scoringButtons == ScoringMode.TWO) { saveSettings(s.copy(scoringButtons = ScoringMode.TWO)) }
            }
            SwitchRow("Show the written word", s.writtenWord, { saveSettings(s.copy(writtenWord = it)) }, help = "For children who are reading.")
            SwitchRow("Calm mode", s.calmMode, { saveSettings(s.copy(calmMode = it)) },
                help = "Less movement, no confetti, quieter sound effects and softer colours. Pip's voice stays the same, buttons stay where they are, and nothing pops up by surprise: a new vehicle is shown at the end of a game.")
            SwitchRow("\"First, then\" board", s.firstThen, { saveSettings(s.copy(firstThen = it)) },
                help = "Before each game, a board shows what comes first (the game) and then (the sticker or stars). Each part gets a tick when it is done.")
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
            // Child self-check (Update Brief 4, 2.3) works on the recording, so it is offered once Record and listen back is on.
            if ((s.recordPlayback && micOk) || s.childSelfCheck) {
                SwitchRow("Child checks their own word", s.childSelfCheck, { saveSettings(s.copy(childSelfCheck = it)) },
                    help = if (s.recordPlayback && micOk) "After hearing their recording, Pip asks \"Did that sound right?\" and the child taps thumbs up or try again. " +
                        "They get a star either way. Then you score as usual. Progress shows how often the child agreed with you."
                    else "Needs Record and listen back, above.")
            }
            if (micRefused) Text(tr("The microphone is switched off for this app. Turn it on in the device's Settings, under Apps."), color = Palette.help, fontSize = 15.sp)
            SliderRow("Voice", s.voiceVolume) { saveSettings(s.copy(voiceVolume = it)) }
            SliderRow("Effects", s.effectsVolume) { saveSettings(s.copy(effectsVolume = it)) }
            SliderRow("Music", s.musicVolume) { saveSettings(s.copy(musicVolume = it)) }
            StepperRow("Review flag at", s.reviewThreshold, 50..100, 5, { saveSettings(s.copy(reviewThreshold = it)) },
                help = "Progress shows a \"ready for review\" note after 3 scored sessions in a row at or above this % Correct. It's only a prompt to check with the therapist.")

            SectionTitle("This device")
            SwitchRow(trf("Only {name} can play on this device", "name" to profile.nickname), lockedHere, {
                app.repo.setSetting(Settings.LOCKED_PROFILE, if (it) profileId else null); app.changed()
            }, help = "Skips \"Who's playing?\". Useful on a child's own tablet.")

            SectionTitle("History and profile")
            Row {
                OutlinedButton(onClick = { clearing = true }) { Text(tr("Clear old history")) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    app.repo.saveProfile(profile.copy(archivedAt = if (profile.archivedAt == null) System.currentTimeMillis() else null)); app.changed()
                    if (profile.archivedAt == null) app.back()
                }) { Text(if (profile.archivedAt == null) "Archive" else "Unarchive") }
            }
            Help("Archived children are hidden from \"Who's playing?\" but keep their history.")
            OutlinedButton(onClick = { deleting = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.notYet), modifier = Modifier.padding(top = 8.dp)) {
                Text(trf("Delete {name} and all their data", "name" to profile.nickname))
            }
        }
    }

    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text(tr("OK")) } }) }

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
            title = { Text(tr("Clear old history")) },
            text = {
                Column {
                    Text(tr("Delete practice records older than:"))
                    Row { for (d in listOf(30, 90, 365)) Chip(if (d == 365) "1 year" else "$d days", days == d) { days = d } }
                    Help("Rewards and sounds are kept.")
                }
            },
            confirmButton = {
                Button(onClick = { app.repo.clearHistoryBefore(profileId, Dates.addDays(app.today(), -days)); clearing = false; app.changed() }) { Text(tr("Delete records")) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text(tr("Cancel")) } },
        )
    }

    if (copying) {
        var chosen by remember { mutableStateOf(setOf<String>()) }
        AlertDialog(
            onDismissRequest = { copying = false },
            title = { Text(tr("Copy sounds")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(trf("Copy {name}'s active sounds (with their settings) to:", "name" to profile.nickname))
                    for (o in others) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(o.id in chosen, role = Role.Checkbox) { chosen = if (it) chosen + o.id else chosen - o.id }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(o.id in chosen, onCheckedChange = null)
                        Text(o.nickname + (o.group?.let { " · $it" } ?: ""))
                    }
                    Help(trf("Sounds a child already has are skipped. A child can have up to {MAX_ACTIVE} active sounds.", "MAX_ACTIVE" to Target.MAX_ACTIVE))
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
                }, enabled = chosen.isNotEmpty()) { Text(tr("Copy")) }
            },
            dismissButton = { TextButton(onClick = { copying = false }) { Text(tr("Cancel")) } },
        )
    }

    if (scoredPicker) {
        val ent = remember(v) { app.entitlements() }
        AlertDialog(
            onDismissRequest = { scoredPicker = false },
            title = { Text(tr("Scored session: pick a game")) },
            text = {
                FlowRow {
                    for ((id, name) in Games.names) {
                        OutlinedButton(onClick = { scoredPicker = false; app.go(Screen.Play(profileId, id, scored = true)) }, enabled = ent.canPlay(id), modifier = Modifier.padding(4.dp)) {
                            Text(name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { scoredPicker = false }) { Text(tr("Cancel")) } },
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
    var listenFirst by remember { mutableStateOf(existing?.listenFirst ?: false) }
    var hidden by remember { mutableStateOf(existing?.hiddenItemIds ?: emptySet()) }
    // Start from what was saved, or from the ticks for the child's age (4–5: one and two syllables).
    var lengths by remember { mutableStateOf(existing?.syllables?.ifEmpty { null } ?: if (profile.ageBand == AgeBand.YOUNG) setOf(1, 2) else setOf(1, 2, 3, 4)) }
    var confirmReplace by remember { mutableStateOf(false) }
    var confirmAchieved by remember { mutableStateOf(false) }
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
            for (t in previews) app.repo.saveTarget(t.copy(id = app.repo.newId(), weight = weight, listenFirst = listenFirst, startedAt = System.currentTimeMillis()))
        } else {
            val p = validPositions.first()
            val base = if (identityChanged) app.repo.replaceTarget(existing, sound!!, p, level) else existing
            app.repo.saveTarget(base.copy(promptMode = mode, carrierStemId = stem, excludedSounds = excluded, weight = weight, hiddenItemIds = hidden, syllables = lengths, listenFirst = listenFirst))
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
                // Update Brief 4, 2.8: off by default.
                SwitchRow("Listen first", listenFirst, { listenFirst = it }, help = "Before each game, the bird says 10 to 15 words with this sound while their pictures float past. The child just listens: about 30 seconds, with a Skip button for you.")
                SwitchRow("Leave out words with other sounds", showExcluded, { showExcluded = it; if (!it) excluded = emptySet() },
                    help = "For example, leave out words with \"r\" if the child can't say it yet.")
                if (showExcluded) SoundGrid(app, excluded, { id -> excluded = if (id in excluded) excluded - id else excluded + id }, targetableOnly = false, disabled = setOfNotNull(sound))

                for (t in previews) {
                    val items = remember(t, profile.ageBand) { app.engine.itemsFor(t, profile.ageBand, includeHidden = true) }
                    val usable = app.engine.poolSize(t, profile.ageBand, custom)
                    SectionTitle("Words: ${ReportHtml.targetLabel(app.pack, t)} ($usable)")
                    if (level == Level.ISOLATION) Help("Uses the sound card: ${def.card?.name ?: def.label}.")
                    else {
                        if (usable < 5) Text(trf("Only {usable} words fit these choices. Try a different level, fewer left-out sounds, or add your own words.", "usable" to usable), color = Palette.help, fontSize = 15.sp)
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
            if (duplicates.isNotEmpty()) Text(trf("{name} already has this sound in that position.", "name" to profile.nickname), color = Palette.help)
            if (tooMany) Text(trf("A child can have up to {MAX_ACTIVE} active sounds. Turn one off first.", "MAX_ACTIVE" to Target.MAX_ACTIVE), color = Palette.help)
            if (identityChanged) Help("Changing the sound, position or level starts a new target so progress stays accurate. The old one is kept in history.")
            Button(
                onClick = { if (identityChanged) confirmReplace = true else save() },
                enabled = def != null && validPositions.isNotEmpty() && duplicates.isEmpty() && !tooMany,
                modifier = Modifier.heightIn(min = 52.dp),
            ) { Text(if (existing == null) "Add" else "Save", fontSize = 18.sp) }
            if (existing != null) OutlinedButton(onClick = {
                if (existing.active) { app.repo.setTargetActive(existing, false); app.changed() }; app.back()
            }, modifier = Modifier.padding(top = 8.dp)) { Text(tr("Stop practising this sound")) }
            // Update Brief 4, 2.10: the sound moves to the Achieved list, keeps all its practice, and gets a certificate.
            if (existing != null && existing.status == TargetStatus.ACTIVE) OutlinedButton(onClick = { confirmAchieved = true }, modifier = Modifier.padding(top = 8.dp)) {
                Text(tr("Mark this sound as achieved"))
            }
        }
    }
    if (confirmAchieved && existing != null) AlertDialog(
        onDismissRequest = { confirmAchieved = false },
        title = { Text(tr("Mark as achieved?")) },
        text = { Text("${ReportHtml.targetLabel(app.pack, existing)} moves to the Achieved list on ${profile.nickname}'s page and stops coming up in games. All its practice stays in Progress, and you can practise it again at any time. Next, you can print or share a certificate.") },
        confirmButton = { Button(onClick = { confirmAchieved = false; app.replace(Screen.Certificate(profileId, app.markAchieved(profileId, existing))) }) { Text(tr("Mark as achieved")) } },
        dismissButton = { TextButton(onClick = { confirmAchieved = false }) { Text(tr("Cancel")) } },
    )
    if (confirmReplace) AlertDialog(
        onDismissRequest = { confirmReplace = false },
        title = { Text(tr("Start a new target?")) },
        text = { Text(tr("The old target ends today and keeps its history. Progress for the new one starts from zero.")) },
        confirmButton = { Button(onClick = { confirmReplace = false; save() }) { Text(tr("Start new target")) } },
        dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(tr("Cancel")) } },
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
            OutlinedTextField(text, { text = it }, label = { Text(tr("Names")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp))
            OutlinedTextField(group, { group = it.take(30) }, label = { Text(tr("Group (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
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
            }, enabled = names.isNotEmpty()) { Text(trf("Add {size} children", "size" to names.size)) }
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
            Help(trf("This week is from Monday {weekStart}. Accuracy uses scored trials in the last 30 days.", "weekStart" to weekStart))
            Row(Modifier.fillMaxWidth().background(Color0).padding(8.dp)) {
                Text(tr("Child"), Modifier.weight(2f), fontWeight = FontWeight.Bold)
                Text(tr("Words this week"), Modifier.weight(1.2f), fontWeight = FontWeight.Bold)
                Text(tr("Days this week"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text(tr("% Correct"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
            }
            for (p in profiles.filter { it.group == group }) {
                val trials = remember(v, p.id) { app.repo.trials(p.id) }
                val away = remember(v, p.id) { app.repo.awayTrials(p.id) }
                val week = (trials + away).filter { it.localDay >= weekStart }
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

@OptIn(ExperimentalLayoutApi::class)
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
            // Update Brief 4, 3.4: the grown-ups' screens in another language. Languages still waiting for a native
            // speaker's check are offered only when the switch below is on.
            if (app.pack.adultLanguages.isNotEmpty()) {
                SectionTitle("Language for grown-ups' screens")
                Help("Settings, coaching cards, the weekly summary, progress and away-from-the-screen ideas. Children's words, phrases and the bird's voice stay in English, and so do the reports you share.")
                val drafts = remember(v) { app.repo.setting(AdultText.DRAFTS_SETTING) == "on" }
                fun saveLanguage(key: String, value: String?) { app.repo.setSetting(key, value); AdultLanguage.apply(app.pack, app.repo); app.changed() }
                FlowRow { for (l in AdultText.offered(app.pack.adultLanguages, drafts)) Chip(AdultText.label(l), AdultLanguage.code == l.code) { saveLanguage(AdultText.SETTING, l.code) } }
                SwitchRow("Show languages that still need checking", drafts, { on -> saveLanguage(AdultText.DRAFTS_SETTING, if (on) "on" else null) },
                    help = "These are first drafts made by computer. A native speaker has not checked them yet, so some wording may be wrong. Anything not yet translated shows in English.")
            }

            SectionTitle("Scoring buttons")
            Help("Which side of the screen the adult's scoring buttons sit, so they're easy to reach.")
            Row {
                Chip("Left or top", app.barOnLeft) { app.barOnLeft = true }
                Chip("Right or bottom", !app.barOnLeft) { app.barOnLeft = false }
            }

            // Update Brief 4, 2.11: off by default; notification permission is asked for only when it is switched on.
            SectionTitle("Daily practice reminder")
            val context = LocalContext.current
            val rs = remember(v) { app.repo.adultSettings() }
            var reminderRefused by remember { mutableStateOf(false) }
            fun saveReminder(minutes: Int?, days: Set<Int>) { Reminder.save(app.repo, minutes, days); Reminder.schedule(context, app.repo); app.changed() }
            val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                reminderRefused = !ok
                if (ok) saveReminder(Reminders.DEFAULT_MINUTES, rs.reminderDays)
            }
            SwitchRow("Remind me to practise", rs.reminderMinutes != null, { on ->
                reminderRefused = false
                if (!on) saveReminder(null, rs.reminderDays)
                else if (Reminder.allowed(context)) saveReminder(rs.reminderMinutes ?: Reminders.DEFAULT_MINUTES, rs.reminderDays)
                else askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
            }, help = "A friendly reminder for you, never for the child, at the time and on the days you choose. It is made on this device and is skipped on days when the practice has already happened.")
            rs.reminderMinutes?.let { minutes ->
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Time"), fontSize = 16.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        TimePickerDialog(context, { _, h, m -> saveReminder(h * 60 + m, rs.reminderDays) }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(context)).show()
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text(Reminders.timeLabel(minutes)) }
                }
                Text(tr("Days"), fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    for (d in 0..6) Chip(Reminders.DAY_SHORT[d], d in rs.reminderDays) {
                        val next = if (d in rs.reminderDays) rs.reminderDays - d else rs.reminderDays + d
                        if (next.isNotEmpty()) saveReminder(minutes, next)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Chip("Every day", rs.reminderDays == AdultSettings.ALL_DAYS) { saveReminder(minutes, AdultSettings.ALL_DAYS) }
                    Chip("Weekdays", rs.reminderDays == Reminders.WEEKDAYS) { saveReminder(minutes, Reminders.WEEKDAYS) }
                }
                val named = remember(v) { Reminders.named(app.repo.profiles(), app.lockedProfileId) }
                MetaText("${Reminders.summary(rs)}: \"${Reminders.message(named.map { it.nickname })}\"")
            }
            // Also shown when notifications were later switched off in the device's settings.
            if (reminderRefused || (rs.reminderMinutes != null && !Reminder.allowed(context))) Help("Notifications are switched off for this app. Allow them in the device's Settings, then switch the reminder on again.")

            SectionTitle("Weekly summary")
            Help("A short, friendly summary of each child's week appears on the grown-ups' home screen on this day. It is also on each child's Progress page at any time.")
            val summaryDay = remember(v) { app.repo.adultSettings().weeklySummaryDay }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (d in 0..6) Chip(WeeklySummary.DAY_NAMES[d].take(3), summaryDay == d) { app.repo.setSetting(AdultSettings.SUMMARY_DAY, d.toString()); app.changed() }
            }

            // Update Brief 4, 2.4: on by default. Only the season's touches go; the weekly visitor stays.
            SectionTitle("The children's map")
            val seasonal = remember(v) { app.repo.adultSettings().seasonalDecorations }
            SwitchRow("Seasonal decorations", seasonal, { on -> app.repo.setSetting(AdultSettings.SEASONAL, if (on) null else "off"); app.changed() },
                help = "Snow in winter, flowers in spring, sunshine in summer, autumn leaves and Christmas in December, by this device's date.")

            SectionTitle("Ready for the next step?")
            val storedRule = remember(v) { app.repo.setting(AdultSettings.NEXT_STEP) }
            val nextRule = NextStep.rule(app.pack, storedRule)
            fun setRule(r: NextStepRule) { app.repo.setSetting(AdultSettings.NEXT_STEP, r.encode()); app.changed() }
            Help(NextStep.ruleText(nextRule))
            StepperRow("% Correct", nextRule.threshold, 50..100, 5, { setRule(nextRule.copy(threshold = it)) })
            StepperRow("Sessions in a row", nextRule.sessions, 1..10, 1, { setRule(nextRule.copy(sessions = it)) })
            StepperRow("Scored turns in each session", nextRule.minTrials, 5..100, 5, { setRule(nextRule.copy(minTrials = it)) })
            val suggestedRule = app.pack.nextStep?.rule ?: NextStepRule()
            if (storedRule != null && nextRule != suggestedRule) {
                TextButton(onClick = { app.repo.setSetting(AdultSettings.NEXT_STEP, null); app.changed() }) {
                    Text(trf("Use the suggested values ({threshold}%, {sessions} sessions, {minTrials} turns)", "threshold" to suggestedRule.threshold, "sessions" to suggestedRule.sessions, "minTrials" to suggestedRule.minTrials))
                }
            }

            SectionTitle("Switching player")
            Row {
                Chip("Children can switch", !app.adultsSwitch) { app.repo.setSetting(Settings.SWITCHING, null); app.changed() }
                Chip("Only adults can switch", app.adultsSwitch) { app.repo.setSetting(Settings.SWITCHING, "adults"); app.changed() }
            }
            Help("In a classroom, \"only adults\" stops children playing as each other.")

            SectionTitle("Adult PIN")
            if (app.hasPin) {
                Text(tr("A PIN is set."), fontSize = 16.sp)
                Row {
                    OutlinedButton(onClick = { pinDialog = true }) { Text(tr("Change PIN")) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { app.clearPin() }) { Text(tr("Remove PIN")) }
                }
            } else {
                Help("Optional. Adds a 4-digit PIN after the grown-up question.")
                Button(onClick = { pinDialog = true }) { Text(tr("Set a PIN")) }
            }

            SectionTitle("Help for adults")
            Help("Short cards for each sound: how it's made, cues to try, and when to press With help. In a game, tap Help on the grown-up's buttons.")
            OutlinedButton(onClick = { app.go(Screen.CoachingCards) }) { Text(tr("Coaching cards")) }

            SectionTitle("For therapists and teachers")
            Help("Make a setup code that sets up a child's sounds on a family's device, or look at a progress summary a family sent you.")
            Row {
                Button(onClick = { app.go(Screen.SetupCodeCreate) }) { Text(tr("Create setup code")) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { app.go(Screen.SetupCodeScan(null)) }) { Text(tr("Scan or type a summary")) }
            }

            // Update Brief 4, 3.3
            SectionTitle("Move children to another device")
            Help("Export a child (or a whole group) to a file locked with a password, then import it on the other phone or tablet, Android or iPhone.")
            FlowRow {
                OutlinedButton(onClick = { app.go(Screen.ProfileExport(null)) }, modifier = Modifier.padding(end = 8.dp)) { Text(tr("Export profile")) }
                OutlinedButton(onClick = { app.go(Screen.ProfileImport) }) { Text(tr("Import profile")) }
            }

            SectionTitle("Backups")
            SwitchRow("Include in device backups", backupsOn, { app.repo.setSetting(Settings.BACKUPS, if (it) null else "off"); app.changed() },
                help = "When on, the app's data is included in your own Android backup (to your Google account) if you use it. Nothing is sent to us.")

            UsageSection(app)

            SectionTitle("Purchases")
            if (ent.selling) {
                Text(trf("{name} plan", "name" to Plans.name(ent.plan)), fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { plans = true }) { Text(if (ent.isFull) "See plans" else "See plans and start a free week") }
                    if (ent.isFull) {
                        val uri = LocalUriHandler.current
                        OutlinedButton(onClick = { runCatching { uri.openUri("https://play.google.com/store/account/subscriptions") } }) { Text(tr("Manage or cancel")) }
                    }
                }
            } else {
                Text(tr("Everything is unlocked in this test version."), fontSize = 16.sp)
                OutlinedButton(onClick = { plans = true }) { Text(tr("See the plans that will be on sale")) }
            }

            if (!app.pack.release) {
                SectionTitle("Testing")
                Help("Development builds only. Adds a child called Demo with about four weeks of made-up practice, so you can try progress, the review note and exports straight away. Delete it like any other child.")
                OutlinedButton(onClick = { val p = app.addDemoChild(); app.go(Screen.Progress(p.id)) }) { Text(tr("Add a demo child")) }
            }

            SectionTitle("Delete all data")
            Help("Removes every child, all history and all settings from this device.")
            OutlinedButton(onClick = { deleting = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.notYet)) { Text(tr("Delete all data")) }
        }
    }

    if (plans) PlansDialog(app, ent, onClose = { plans = false })
    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text(tr("New PIN")) },
            text = {
                Column {
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(4) }, label = { Text(tr("4 digits")) }, singleLine = true)
                    OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(4) }, label = { Text(tr("Type it again")) }, singleLine = true)
                }
            },
            confirmButton = { Button(onClick = { recovery = app.setPin(pin); pinDialog = false }, enabled = pin.length == 4 && pin == pin2) { Text(tr("Set PIN")) } },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text(tr("Cancel")) } },
        )
    }
    recovery?.let { code ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(tr("Recovery code")) },
            text = {
                Column {
                    Text(tr("Write this down. It's shown only once and lets you reset the PIN if you forget it."))
                    Text(code, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { Button(onClick = { recovery = null }) { Text(tr("I've written it down")) } },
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
            Text(tr("Built with Android Jetpack libraries (Apache License 2.0). Fonts: Nunito and Andika (SIL Open Font License). Pictures and recorded voice were made for this app; words without a recording use your device's voice."), fontSize = 14.sp)
            SectionTitle("Help and contact")
            Text(tr("Support contact: to be added before release."), fontSize = 14.sp, color = Palette.muted)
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
            Help(trf("Add words that matter to {name}, like a pet's name. Own words stay on this device and are never included in reports or exports.", "name" to profile.nickname))
            for (c in items) CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.image, fontSize = 30.sp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(c.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        MetaText((app.pack.soundById[c.soundId]?.label ?: c.soundId) + ", " + kPositionShort(c.position).lowercase() + if (c.profileId == null) " · all children" else "")
                    }
                    TextButton(onClick = { app.repo.deleteCustomItem(c.id); app.changed() }) { Text(tr("Remove")) }
                }
            }
            SectionTitle("Add a word")
            OutlinedTextField(text, { text = it.take(30) }, label = { Text(tr("Word")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(emoji, { emoji = it.take(8) }, label = { Text(tr("Picture (an emoji, optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            SectionTitle("Which sound does it practise?")
            SoundGrid(app, setOfNotNull(sound), { sound = it; position = app.pack.soundById.getValue(it).positionList.first() }, targetableOnly = true)
            if (def != null && def.positionList.size > 1) Row(Modifier.padding(top = 6.dp)) { for (p in def.positionList) Chip(kPositionShort(p), p == position) { position = p } }
            SwitchRow("Use for all children on this device", everyone, { everyone = it })
            Button(onClick = {
                app.repo.saveCustomItem(CustomItem(app.repo.newId(), if (everyone) null else profileId, text.trim(), sound!!, if (def!!.positionList.size == 1) def.positionList.first() else position, emoji.ifBlank { "⭐" }))
                text = ""; emoji = ""; app.changed()
            }, enabled = text.isNotBlank() && def != null) { Text(tr("Add word")) }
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
                        Text(tr("Choose a plan"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Theme.ink, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onClose) { Text(tr("Close")) }
                    }
                    Text(trf("Try everything free for {TRIAL_DAYS} days. Cancel any time in that week and you pay nothing.", "TRIAL_DAYS" to Plans.TRIAL_DAYS), fontSize = 16.sp, color = Theme.inkSoft)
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
                                if (owned) Text(tr("This is your plan"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Theme.brandDark)
                                else if (plan != Plan.FREE) Button(onClick = { if (activity != null) store?.buy(activity, plan) },
                                    enabled = canBuy && store?.busy == false) { Text(trf("Start {TRIAL_DAYS} days free", "TRIAL_DAYS" to Plans.TRIAL_DAYS)) }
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

                    OutlinedButton(onClick = { store?.restore() }, enabled = store?.busy == false) { Text(tr("Restore purchases")) }
                    Help("Plans renew each year until cancelled. After the free week the yearly price is charged to your Google account. Cancel at least a day before it renews, in Google Play under Payments and subscriptions. Buying is for grown-ups only and nothing is ever sold inside the children's games.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { runCatching { uri.openUri(S.privacyUrl) } }) { Text(tr("Privacy policy")) }
                        TextButton(onClick = { runCatching { uri.openUri(S.termsUrl) } }) { Text(tr("Terms of use")) }
                    }
                }
            }
        }
    }
    store?.message?.let { m ->
        AlertDialog(onDismissRequest = { store?.message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { store?.message = null }) { Text(tr("OK")) } })
    }
}

/**
 * "Sounds – Listening": the sounds a child tells apart in the listening games, where to listen for them, how many
 * sounds they choose between, and whether right answers go into their progress.
 */
@Composable
fun ListeningSettings(app: AppState, profile: Profile, forCode: Boolean = false) {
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

    SectionTitle(trf("Sounds – Listening ({size} of {MAX_SOUNDS})", "size" to plan.sounds.size, "MAX_SOUNDS" to ListeningRules.MAX_SOUNDS))
    Help(trf("For the listening games. Choose two to five sounds to compare. The app says a word or a sound, and {name} taps the sound they hear.", "name" to profile.nickname))
    SoundGrid(app, chosen, { id ->
        val next = plan.copy(sounds = if (id in plan.sounds) plan.sounds - id else plan.sounds + id)
        save(next)
        if (next.sounds.size == 1 && !warned) { warned = true; onlyOne = true }
    }, targetableOnly = true, disabled = off)
    if (plan.sounds.size == 1) Text(tr("Choose at least one more sound, so there are two to compare."), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.notYet)
    Text(tr("Where to listen for the sound"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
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
    // In a setup code the family's own choice stays: whether answers are saved is not part of the code.
    if (!forCode) SwitchRow("Save right and wrong answers to progress", plan.save, { save(plan.copy(save = it)) }, help = "A grown-up's own turns are never saved.")
    if (onlyOne) AlertDialog(
        onDismissRequest = { onlyOne = false },
        title = { Text(tr("Choose at least two sounds")) },
        text = { Text(tr("A listening game compares sounds, so it needs two or more. Add another sound and the listening games will be ready.")) },
        confirmButton = { TextButton(onClick = { onlyOne = false }) { Text(tr("OK")) } },
    )
}
