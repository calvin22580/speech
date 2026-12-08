package com.example.speechpractice.screens

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.GROWN_UP
import com.example.speechpractice.GameFinish
import com.example.speechpractice.MAX_PLAYERS
import com.example.speechpractice.Screen
import com.example.speechpractice.audio.Effect
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.data.Settings
import com.example.speechpractice.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val WORLD_NAMES = listOf("Sunny Meadow", "Ocean Bay", "Starry Space")

// ---------------------------------------------------------------- First run (J1)

@Composable
fun WelcomeScreen(app: AppState) {
    var step by remember { mutableIntStateOf(0) }
    var gate by remember { mutableStateOf(false) }
    var nickname by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf(app.pack.avatars.first().id) }
    var group by remember { mutableStateOf("") }
    var age by remember { mutableStateOf<AgeBand?>(null) }
    var sound by remember { mutableStateOf<String?>(null) }
    var positions by remember { mutableStateOf(setOf(Position.INITIAL)) }
    var level by remember { mutableStateOf(Level.WORDS) }
    var mode by remember { mutableStateOf(PromptMode.LISTEN_AND_COPY) }
    var pin by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf<String?>(null) }
    // Update Brief 4, 3.5, switched off unless content/no_therapist.json turns it on: "Has a therapist given you targets?"
    val guideOn = remember { app.noTherapistOn }
    val nt = app.pack.noTherapist
    var answer by remember { mutableStateOf<Boolean?>(null) }
    var withCode by remember { mutableStateOf(false) }
    val onGuide = guideOn && answer == false && !withCode

    fun finish(startGame: Boolean = false) {
        val p = app.repo.createProfile(nickname, avatar, group.ifBlank { null }, age)
        val sid = sound
        if (onGuide && sid != null) {
            app.startGentle(p.id, sid)
        } else if (!withCode && sid != null) {
            val s = app.pack.soundById.getValue(sid)
            val places = if (s.positionList.size == 1) s.positionList else positions.filter { it in s.positionList }
            for (pos in places) app.repo.newTarget(p.id, s.id, pos, if (s.card == null && level == Level.ISOLATION) Level.WORDS else level, mode)
        }
        app.repo.setSetting(Settings.SETUP_DONE, "1")
        app.lockAdult()
        app.changed()
        // The first game is one of the two in the free version, so it works on every plan.
        if (startGame) app.resetTo(Screen.WhoIsPlaying, Screen.Hub(p.id), Screen.Play(p.id, "ladder", scored = false)) else app.resetTo(Screen.WhoIsPlaying)
    }

    /** "Yes" with a setup code: the child is added without sounds and the grown-up goes straight to scanning the code. */
    fun finishWithCode() {
        val p = app.repo.createProfile(nickname, avatar, group.ifBlank { null }, age)
        app.repo.setSetting(Settings.SETUP_DONE, "1")
        app.changed()
        // Still past the adult gate from setting up.
        app.resetTo(Screen.WhoIsPlaying, Screen.AdultHome, Screen.ProfileDetail(p.id), Screen.SetupCodeScan(p.id))
    }

    // Step 6 is the therapist question (and the guide), between adding the child and the PIN or the sound choice.
    fun previous(s: Int) = when (s) {
        3 -> if (guideOn) 6 else 2
        6 -> 2
        4 -> if (guideOn && (withCode || answer == false)) 6 else 3
        else -> s - 1
    }

    AdultScaffold(title = "Set up", onBack = if (step > 1) ({ step = previous(step) }) else null) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            when (step) {
                0 -> {
                    Spacer(Modifier.height(24.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pip("wave", 120.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(tr("Speech Practice"), fontSize = 34.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                            Text(tr("Short, joyful games that help children practise their speech sounds."), fontSize = 18.sp, color = Theme.inkSoft)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    for (line in listOf("Stays on this device. No accounts, adverts or tracking.", "You choose the sounds, guided by your speech and language therapist.", "Five minutes a day, with a clear record of every word practised.")) {
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(iconFor("check"), contentDescription = null, tint = Theme.brand, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(line, fontSize = 16.sp, color = Theme.ink)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    BigButton("Set up", "ic:next", { gate = true }, color = Theme.brand, height = 60.dp)
                    Help("A grown-up sets up the app. It takes about a minute.")
                }
                1 -> {
                    SectionTitle("Your privacy")
                    Text(S.privacy, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(S.intendedPurpose, fontSize = 14.sp, color = Palette.muted)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { step = 2 }) { Text(tr("Continue")) }
                }
                2 -> {
                    SectionTitle("Add a child")
                    ProfileFields(app, nickname, { nickname = it }, avatar, { avatar = it }, group, { group = it }, age, { age = it })
                    Button(onClick = { step = if (guideOn) 6 else 3 }, enabled = nickname.isNotBlank()) { Text(tr(if (guideOn) "Next" else "Next: choose a sound")) }
                }
                6 -> if (nt != null) {
                    NoTherapistNotice(nt)
                    TherapistQuestion(nt, answer) { answer = it }
                    when (answer) {
                        true -> {
                            Help(NoTherapist.text(nt.yesHelp, nickname))
                            Row {
                                Button(onClick = { withCode = true; step = 4 }) { Text(tr("Scan or type a setup code")) }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = { withCode = false; step = 3 }) { Text(tr("Choose the sounds myself")) }
                            }
                        }
                        false -> {
                            NoTherapistGuide(app, nt, nickname, sound) { sound = it }
                            Button(onClick = { withCode = false; step = 4 }, enabled = sound != null, modifier = Modifier.padding(top = 12.dp)) { Text(tr("Next")) }
                        }
                        null -> {}
                    }
                } else {
                    // Not reached: the question is only shown when the content pack has the path.
                }
                3 -> {
                    SectionTitle("First sound to practise")
                    Help("You can add more sounds and change these at any time.")
                    SoundGrid(app, selected = setOfNotNull(sound), onToggle = { id ->
                        sound = if (sound == id) null else id
                        val d = app.pack.soundById.getValue(id)
                        if (d.card == null && level == Level.ISOLATION) level = Level.WORDS
                        positions = positions.filter { it in d.positionList }.toSet().ifEmpty { setOf(d.positionList.first()) }
                    }, targetableOnly = true)
                    sound?.let { sid ->
                        val s = app.pack.soundById.getValue(sid)
                        if (s.positionList.size > 1) {
                            SectionTitle("Word position")
                            Help(S.positionHelp)
                            Row { for (p in s.positionList) Chip(kPositionShort(p), p in positions) { positions = if (p in positions) positions - p else positions + p } }
                        }
                        LevelPicker(level, noIsolation = s.card == null) { level = it }
                        PromptModePicker(mode) { mode = it }
                    }
                    Button(onClick = { step = 4 }, enabled = sound != null && (app.pack.soundById[sound]?.positionList?.size == 1 || positions.isNotEmpty())) { Text(tr("Next")) }
                }
                5 -> {
                    SectionTitle("Your first game together")
                    Help("About five minutes is plenty. Here is all you need to know.")
                    Spacer(Modifier.height(6.dp))
                    val tips = listOf(
                        "Sit together" to "Hold the device so you can both see it, with the sound turned up.",
                        "Listen, then copy" to "Pip says each word. ${nickname.trim()} says it back. Say it yourself too if that helps.",
                        "Tap the big button" to "After each go, tap it to carry on. Every try counts, so there is nothing to get wrong.",
                        "Stop while it is fun" to "A few minutes most days works better than one long session.",
                    )
                    tips.forEachIndexed { i, (title, text) ->
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Box(Modifier.size(34.dp).background(Theme.brandButton, CircleShape), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Theme.ink)
                                Text(text, fontSize = 16.sp, color = Theme.inkSoft)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (withCode) BigButton("Scan or type the setup code", "ic:next", { finishWithCode() })
                    else BigButton("Start the first game", "ic:play", { finish(startGame = true) })
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { finish() }) { Text(tr("Not now")) }
                    if (onGuide && nt != null) NoTherapistNotice(nt)
                }
                else -> {
                    SectionTitle("Adult PIN (optional)")
                    Help("A 4-digit PIN keeps curious children out of the adult area. Useful in schools.")
                    if (recovery == null) {
                        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(4) }, label = { Text(tr("PIN")) }, singleLine = true)
                        Row {
                            Button(onClick = { recovery = app.setPin(pin) }, enabled = pin.length == 4) { Text(tr("Set PIN")) }
                            Spacer(Modifier.width(12.dp))
                            OutlinedButton(onClick = { step = 5 }) { Text(tr("Skip")) }
                        }
                    } else {
                        Text(tr("Write down this recovery code. It is shown only once:"), fontSize = 16.sp)
                        Text(recovery!!, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Help("If you forget the PIN, you'll need this code. Resetting the PIN never deletes data.")
                    }
                    Spacer(Modifier.height(20.dp))
                    if (recovery != null) Button(onClick = { step = 5 }) { Text(tr("Next")) }
                }
            }
        }
    }
    if (gate) AdultGateDialog(app, onDismiss = { gate = false }, onPass = { gate = false; step = 1 })
}

fun kPositionShort(p: Position) = when (p) { Position.INITIAL -> "Start"; Position.MEDIAL -> "Middle"; Position.FINAL -> "End" }

// ---------------------------------------------------------------- Who's playing?

@Composable
fun WhoIsPlayingScreen(app: AppState) {
    val v = app.version
    val profiles = remember(v) { app.repo.profiles() }
    val locked = remember(v) { app.lockedProfileId }
    val groups = profiles.mapNotNull { it.group }.distinct().sorted()
    var groupFilter by remember { mutableStateOf<String?>(null) }
    val gated = rememberGated(app)
    LaunchedEffect(Unit) { app.voice.speak(S.whoIsPlaying) }

    val shown = profiles.filter { (locked == null || it.id == locked) && (groupFilter == null || it.group == groupFilter) }
    Box(Modifier.fillMaxSize()) {
        WorldBackground(0, dim = 0.1f)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pip("wave", if (isUpright()) 56.dp else 84.dp, modifier = Modifier.clickable { app.voice.speak(S.whoIsPlaying) }.semantics { contentDescription = "Hear it again" })
                Spacer(Modifier.width(8.dp))
                val upright = isUpright()
                Box(Modifier.weight(1f)) {
                    Text("Who's playing?", fontSize = if (upright) 19.sp else 36.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1,
                        modifier = Modifier.panel(24.dp).clickable { app.voice.speak(S.whoIsPlaying) }.padding(horizontal = if (upright) 12.dp else 20.dp, vertical = 8.dp))
                }
                AdultsButton({ gated.run { app.go(Screen.AdultHome) } })
            }
            if (groups.isNotEmpty() && locked == null) {
                LazyRow(Modifier.padding(vertical = 6.dp)) {
                    item { Chip("Everyone", groupFilter == null) { groupFilter = null } }
                    items(groups) { g -> Chip(g, groupFilter == g) { groupFilter = g } }
                }
            }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Ask a grown-up to add you.", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                        modifier = Modifier.panel().padding(24.dp))
                }
            } else {
                LazyRow(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(shown, key = { it.id }) { p ->
                        val reward = remember(v, p.id) { app.repo.rewards(p.id) }
                        val open = {
                            app.voice.effect(Effect.TAP)
                            app.repo.setSetting(Settings.LAST_PROFILE, p.id)
                            app.repo.touchProfile(p.id)
                            app.changed()
                            app.go(Screen.Hub(p.id))
                        }
                        Column(
                            Modifier.squish {
                                val last = app.repo.setting(Settings.LAST_PROFILE)
                                // ADL-06: in "Adults switch children" mode, choosing a different child needs the gate.
                                if (app.adultsSwitch && last != null && last != p.id) gated.run(open) else open()
                            }.card(32.dp).padding(horizontal = 20.dp, vertical = 12.dp).semantics { contentDescription = "Play as ${p.nickname}" },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AvatarBubble(app.avatar(p.avatarId), 104.dp, item = reward.equippedItem)
                            Spacer(Modifier.height(4.dp))
                            Text(p.nickname, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    gated.Host()
}

// ---------------------------------------------------------------- Game hub

@Composable
fun HubScreen(app: AppState, profileId: String) {
    val v = app.version
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { app.home(); return }
    val targets = remember(v) { app.repo.targets(profileId).filter { it.active } }
    val reward = remember(v) { app.repo.rewards(profileId) }
    val today = remember(v) { app.repo.trialsSince(profileId, app.startOfTodayMs()) }
    val goal = profile.settings.dailyGoal
    val worlds = app.rewards.worldsUnlocked(reward)
    val calm = app.calm(profile)
    val gated = rememberGated(app)
    var setupGame by remember { mutableStateOf<String?>(null) }
    val ent = remember(v) { app.entitlements() }
    val world = app.mapWorld ?: (reward.currentWorld % 3)
    val ride = remember(v) { app.vehicle(profileId) }
    // Calm mode has no surprise pop-ups: a new vehicle is shown on the reward screen instead (Update Brief 4, 2.9).
    val fresh = remember(v) { if (profile.settings.calmMode) null else app.newVehicle(profileId) }
    // A new map look (500, 900 and 1300 words) is shown after any new vehicle; in calm mode it waits until calm mode is off.
    val freshLook = remember(v) { if (fresh == null && !profile.settings.calmMode) app.newMapLook(profileId) else null }
    val words = remember(v) { app.totalWords(profileId) }
    var garage by remember { mutableStateOf(app.showGarageOnOpen.also { app.showGarageOnOpen = false }) }
    // Back after a week or more away: a warm welcome by name, with no mention of the days missed (Update Brief 4, 2.5).
    var welcome by remember { mutableStateOf(false) }
    val gardenLevel = remember(v) { app.gardenLevel(profileId) }
    // The map follows the seasons, unless the grown-up switched that off, and has a visitor each week (Update Brief 4, 2.4).
    val season = remember(v) { World.look(app.pack, app.seasonDay ?: app.today(), app.repo.adultSettings().seasonalDecorations) }
    val visitor = remember(v) { World.visitor(app.pack, app.seasonDay ?: app.today(), profile.avatarId) }
    LaunchedEffect(profileId) {
        welcome = app.arrive(profileId)
        app.applyVolumes(profile)
        // Every fifty words in a day earns a "well done", said once.
        val fifty = today / 50 * 50
        val mark = "${app.startOfTodayMs()}:$fifty"
        if (fresh != null) app.voice.speak("You got a new vehicle!")
        else if (freshLook != null) app.voice.speak("You got a new map!")
        else if (targets.isEmpty()) app.voice.speak(S.noTargets)
        else if (welcome) app.voice.speak(Garden.WELCOME_SPOKEN)
        else if (fifty >= 50 && app.repo.setting("fifty_$profileId") != mark) {
            app.repo.setSetting("fifty_$profileId", mark)
            app.voice.speak(S.wordsTodaySpoken(fifty))
        } else app.voice.speak(if (app.voice.hasRecording(S.hubHello.format(profile.nickname))) S.hubHello.format(profile.nickname) else "Hello! Let's play.")
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(world)
        // Held upright, the child's panel becomes a strip across the top and the map runs down the screen.
        val upright = isUpright()
        val friend: @Composable () -> Unit = {
            AvatarBubble(app.avatar(profile.avatarId), if (upright) 58.dp else 70.dp, item = reward.equippedItem)
            Text(profile.nickname, fontSize = if (upright) 15.sp else 22.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1)
        }
        val rainbow: @Composable () -> Unit = {
            val w = if (upright) 84.dp else 150.dp
            Box(Modifier.size(w, w * 0.54f).clickable { app.voice.speak(if (today >= goal) "Your rainbow is full!" else "Keep going to fill your rainbow!") }) {
                RainbowGoal(today / goal.toFloat(), Modifier.size(w))
            }
        }
        val stars: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { contentDescription = "${reward.stars} stars" }) {
                Star(26.dp); Spacer(Modifier.width(6.dp))
                Text("${reward.stars}", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Theme.ink)
            }
        }
        val buttons: @Composable () -> Unit = {
            BigButton("Stickers", "ic:book", { app.go(Screen.Stickers(profileId)) }, Modifier.fillMaxWidth(), color = Theme.sky, height = if (upright) 52.dp else 58.dp)
            Spacer(Modifier.height(if (upright) 2.dp else 6.dp))
            Row(
                Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable {
                    val go = { app.resetTo(Screen.WhoIsPlaying) }
                    if (app.adultsSwitch || app.lockedProfileId != null) gated.run(go) else go()
                }.padding(horizontal = 12.dp).semantics { contentDescription = "Change player" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(iconFor("people"), contentDescription = null, tint = Theme.inkSoft)
                Spacer(Modifier.width(6.dp))
                Text("Change player", fontSize = if (upright) 13.sp else 15.sp, fontWeight = FontWeight.ExtraBold, color = Theme.inkSoft, maxLines = 1)
            }
        }
        // The child's own panel with their friend, rainbow, stars and sticker book.
        val childPanel: @Composable (Modifier) -> Unit = { m ->
            if (upright) Row(m.panel().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.widthIn(max = 68.dp), horizontalAlignment = Alignment.CenterHorizontally) { friend() }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { rainbow(); stars() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { buttons() }
            } else Column(m.panel().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                friend()
                rainbow()
                stars()
                Spacer(Modifier.weight(1f))
                buttons()
            }
        }
        val mapSide: @Composable (Modifier) -> Unit = { m ->
            // Worlds along the top, then the games.
            Column(m) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WORLD_NAMES.forEachIndexed { i, name ->
                        val open = i < worlds
                        Box(
                            Modifier.padding(end = 10.dp).size(if (upright) 54.dp else 64.dp).shadow(4.dp, CircleShape)
                                .background(if (open) Theme.worldTint[i] else Color(0xFFC5CCD5), CircleShape)
                                .border(4.dp, if (i == reward.currentWorld) Color.White else Color.Transparent, CircleShape).clip(CircleShape)
                                .clickable(enabled = open) { app.voice.effect(Effect.TAP); app.repo.saveRewards(reward.copy(currentWorld = i)); app.changed() }
                                .semantics { contentDescription = if (open) name else "$name, locked" },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (open) Art(Theme.worldArt[i], Modifier.fillMaxSize().clip(CircleShape), androidx.compose.ui.layout.ContentScale.Crop)
                            else Icon(iconFor("lock"), contentDescription = null, tint = Color.White)
                        }
                    }
                    // The garage: every vehicle the child has earned.
                    Box(
                        Modifier.size(if (upright) 54.dp else 64.dp).shadow(4.dp, CircleShape).background(Color.White, CircleShape)
                            .border(3.dp, Theme.sun, CircleShape).clip(CircleShape)
                            .clickable { app.voice.effect(Effect.TAP); garage = true }.semantics { contentDescription = "My garage" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ride != null) VehicleArt(ride, app.paint(profileId), Modifier.fillMaxSize().padding(6.dp))
                        else Icon(iconFor("garage"), contentDescription = null, tint = Theme.sky)
                    }
                    Spacer(Modifier.weight(1f))
                    if (!upright) { Pip(if (today >= goal) "cheer" else "wave", 72.dp, calm); Spacer(Modifier.width(8.dp)) }
                    AdultsButton({ gated.run { app.go(Screen.ProfileDetail(profileId)) } })
                }
                if (welcome) Text(Garden.welcome(profile.nickname), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink,
                    modifier = Modifier.padding(top = 6.dp).panel(18.dp).padding(horizontal = 14.dp, vertical = 6.dp))
                if (today >= 50) Text(S.wordsToday(profile.nickname, today / 50 * 50), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink,
                    modifier = Modifier.padding(top = 6.dp).panel(18.dp).padding(horizontal = 14.dp, vertical = 6.dp))
                if (targets.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(S.noTargets, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.panel().padding(24.dp))
                    }
                } else {
                    // Sound Tower opens at 500 words; until then its place shows how many words it needs.
                    GameMap(app, profileId, { ent.canPlay(it) && (it != "tower" || TowerRules.unlocked(words)) }, app.avatar(profile.avatarId), reward.equippedItem, calm, Modifier.fillMaxSize().padding(top = 8.dp),
                        vehicle = ride, paint = app.paint(profileId), style = app.mapStyle(profileId), world = world, theme = profile.theme,
                        garden = GardenLook(Garden.friend(profile.avatarId), gardenLevel), season = season, visitor = visitor,
                        lockNote = { if (it == "tower" && !TowerRules.unlocked(words)) "${TowerRules.UNLOCK_WORDS} words" else null }) { g -> if (g == Garden.PLACE) app.go(Screen.Garden(profileId)) else setupGame = g }
                }
            }
        }
        val frame = Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)
        if (upright) Column(frame, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            childPanel(Modifier.fillMaxWidth())
            mapSide(Modifier.weight(1f).fillMaxWidth())
        } else Row(frame, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            childPanel(Modifier.width(196.dp).fillMaxHeight())
            mapSide(Modifier.weight(1f).fillMaxHeight())
        }
        if (fresh != null) NewVehicleCard(fresh, calm) { app.voice.effect(Effect.POP); app.sawVehicle(profileId, fresh) }
        else if (freshLook != null) NewMapLookCard(freshLook, calm) { app.voice.effect(Effect.POP); app.sawMapLook(profileId, freshLook) }
    }
    if (garage) GarageDialog(app, profile) { garage = false }
    setupGame?.let { g -> GameSetupDialog(app, profile, targets, g, gated, onDismiss = { setupGame = null }) }
    gated.Host()
}

/**
 * The map: a land bigger than the screen to drag around. Each game is a place on a winding road, and the child's friend
 * rides along the road to the one they tap. Finished rockets are parked by the rocket place.
 */
@Composable
fun GameMap(
    app: AppState, profileId: String, allowed: (String) -> Boolean, avatar: Avatar, item: String?, calm: Boolean,
    modifier: Modifier = Modifier, vehicle: String? = null, paint: Int = 0, style: Int = 0, world: Int = 0, theme: String? = null,
    garden: GardenLook? = null, season: World.Look? = null, visitor: VisitorDef? = null,
    lockNote: (String) -> String? = { null }, onArrive: (String) -> Unit,
) {
    // Which world the map is in: 0 garden (hills and a winding path), 1 water (islands and bridges), 2 space (planets).
    val kind = world % 3
    // The games, then the child's garden as the last stop on the road (Update Brief 4, 2.5).
    val games = remember(garden != null) { Games.names.keys.toList() + listOfNotNull(Garden.PLACE.takeIf { garden != null }) }
    fun placeName(g: String) = if (g == Garden.PLACE) Garden.NAME else Games.name(g)
    var at by remember { mutableStateOf(app.mapPlace(profileId)?.takeIf { it in games } ?: games.firstOrNull(allowed) ?: games.first()) }
    var walking by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    val rockets = remember(app.version) { app.parkedRockets(profileId).takeLast(3) }
    val scope = rememberCoroutineScope()
    // Unhurried: about three quarters of a second from one place to the next.
    val each = if (vehicle == null) 800 else 700

    fun walk(g: String) {
        if (walking) return
        app.voice.effect(Effect.TAP)
        app.setMapPlace(profileId, g)
        val from = games.indexOf(at)
        val to = games.indexOf(g)
        if (from == to || from < 0 || calm) { at = g; onArrive(g); return }
        walking = true
        left = to < from
        scope.launch {
            var k = from
            while (k != to) { k += if (to > from) 1 else -1; at = games[k]; delay(each.toLong()) }
            delay(120)
            walking = false
            left = false
            onArrive(g)
        }
    }

    BoxWithConstraints(modifier.clip(RoundedCornerShape(30.dp))) {
        val n = games.size
        // The land is always wider and taller than the space it is shown in, so there is somewhere to explore.
        val w = maxOf(maxWidth * 1.5f, 132.dp * (n + 1))
        val h = maxOf(maxHeight * 1.2f, 500.dp)
        // How far down the land each place sits, so the way between them wanders instead of going up and down evenly.
        val heights = listOf(0.3f, 0.68f, 0.4f, 0.72f, 0.27f, 0.6f, 0.36f, 0.7f, 0.31f, 0.64f)
        val pts: List<Pair<Dp, Dp>> = List(n) { i -> Pair(w * ((i + 1f) / (n + 1)), h * heights[i % heights.size]) }
        // Sized so a place name never touches the circle in the row below, and the last place stays clear of the edge.
        // Several places should be in view at once, however small the screen.
        val d = minOf(minOf((h * 0.42f - 30.dp) / 0.78f, w / (n + 1) * 1.5f, 200.dp), maxWidth * 0.36f, maxHeight * 0.5f).coerceAtLeast(64.dp)
        val look = style.coerceIn(0, MapStyle.ground.size - 1)
        val idx = games.indexOf(at).coerceAtLeast(0)

        // The view follows the child's friend, and can be dragged anywhere.
        val hs = rememberScrollState()
        val vs = rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        var placed by remember { mutableStateOf(false) }
        val viewW = maxWidth
        val viewH = maxHeight
        LaunchedEffect(idx, w, h) {
            val x = with(density) { (pts[idx].first - viewW / 2).roundToPx() }.coerceAtLeast(0)
            val y = with(density) { (pts[idx].second - viewH / 2).roundToPx() }.coerceAtLeast(0)
            if (!placed || calm) { hs.scrollTo(x); vs.scrollTo(y); placed = true }
            else { launch { hs.animateScrollTo(x, tween(700)) }; launch { vs.animateScrollTo(y, tween(700)) } }
        }

        Box(Modifier.fillMaxSize().horizontalScroll(hs).verticalScroll(vs)) {
            Box(Modifier.size(w, h)) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    // No painted board: the world itself is the map, with its own kind of ground under each place.
                    val dp = d.toPx()
                    val ps = pts.map { Offset(it.first.toPx(), it.second.toPx()) }
                    // The everyday colours belong to the world. A map look earned in the garage recolours the land.
                    val land = if (look > 0) MapStyle.ground[look] else if (kind == 1) Color(0xFFF4DC96) else Color(0xFF86D072)
                    val dark = if (look > 0) MapStyle.tree[look] else Color(0xFF3F9A4B)
                    // The newer looks (Autumn, Candy, Lavender) wash the sky and scatter leaves, sprinkles or flowers about.
                    MapStyle.sky[look]?.let { drawRect(it.copy(alpha = 0.6f)) }
                    MapStyle.sprinkle[look]?.let { c ->
                        for (k in 0 until 60) {
                            val x = ((k * 0.754877f + 0.13f) % 1f) * size.width
                            val y = ((k * 0.569840f + 0.31f) % 1f) * size.height
                            val r = dp * (if (k % 4 == 0) 0.05f else 0.035f)
                            if (look == 5) drawOval(c.copy(alpha = 0.8f), Offset(x - r, y - r * 0.6f), Size(r * 2f, r * 1.2f))
                            else if (look == 6) drawLine(c.copy(alpha = 0.85f), Offset(x - r, y - r * 0.4f), Offset(x + r, y + r * 0.4f), strokeWidth = r * 0.7f, cap = StrokeCap.Round)
                            else { for (a in 0 until 4) drawCircle(c.copy(alpha = 0.75f), r * 0.55f, Offset(x + r * 0.6f * kotlin.math.cos(a * 1.5708f), y + r * 0.6f * kotlin.math.sin(a * 1.5708f))); drawCircle(Color(0xFFFFE27A), r * 0.4f, Offset(x, y)) }
                        }
                    }
                    when (kind) {
                        0 -> {
                            // Rolling hills, one under every place, with trees dotted about.
                            ps.forEachIndexed { i, c ->
                                val hw = dp * 2.5f
                                val hh = dp * 1.5f
                                drawOval(dark.copy(alpha = 0.55f), Offset(c.x - hw / 2, c.y - hh * 0.42f + dp * 0.07f), Size(hw, hh))
                                drawOval(land.copy(alpha = if (i % 2 == 0) 1f else 0.9f), Offset(c.x - hw / 2, c.y - hh * 0.42f), Size(hw, hh))
                                drawOval(Color.White.copy(alpha = 0.14f), Offset(c.x - hw * 0.36f, c.y - hh * 0.38f), Size(hw * 0.5f, hh * 0.3f))
                                seasonHill(season, androidx.compose.ui.geometry.Rect(Offset(c.x - hw / 2, c.y - hh * 0.42f), Size(hw, hh)), dp)
                            }
                            for (k in 0 until 30) {
                                val x = ((k * 0.618034f + 0.07f) % 1f) * size.width
                                val y = ((k * 0.381966f + 0.19f) % 1f) * size.height
                                val onHill = ps.any { kotlin.math.abs(it.x - x) < dp * 1.1f && kotlin.math.abs(it.y + dp * 0.3f - y) < dp * 0.6f }
                                val near = ps.any { kotlin.math.hypot(it.x - x, it.y - y) < dp * 0.75f }
                                if (!onHill || near) continue
                                val r = dp * (if (k % 3 == 0) 0.12f else 0.09f)
                                drawRect(Color(0xFF8A5A3C), Offset(x - r * 0.16f, y), Size(r * 0.32f, r * 1.1f))
                                seasonTree(season, k, x, y, r, dark)
                            }
                            // The winding path: it bends one way and then the other between each pair of places.
                            val path = androidx.compose.ui.graphics.Path()
                            ps.forEachIndexed { i, b ->
                                if (i == 0) {
                                    path.moveTo(0f, b.y + dp * 0.3f)
                                    path.quadraticBezierTo(b.x * 0.5f, b.y - dp * 0.3f, b.x, b.y)
                                } else {
                                    val a = ps[i - 1]
                                    val dx = b.x - a.x
                                    val bend = dp * 0.5f * (if (i % 2 == 0) 1 else -1)
                                    path.cubicTo(a.x + dx * 0.4f, a.y + bend, b.x - dx * 0.4f, b.y - bend, b.x, b.y)
                                }
                            }
                            ps.lastOrNull()?.let { path.quadraticBezierTo((it.x + size.width) / 2, it.y + dp * 0.3f, size.width, it.y - dp * 0.3f) }
                            drawPath(path, Color(0xFFB98F5E), style = Stroke(width = (dp * 0.2f).coerceAtLeast(20.dp.toPx()), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawPath(path, if (look > 0) MapStyle.road[look] else Color(0xFFE9D9B0),
                                style = Stroke(width = (dp * 0.15f).coerceAtLeast(15.dp.toPx()), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        1 -> {
                            seasonWater(season, ps, dp)
                            // Wooden bridges from island to island, then the islands on top of their ends.
                            for (i in 1 until ps.size) {
                                drawLine(Color(0xFF7A4E2E), ps[i - 1], ps[i], strokeWidth = dp * 0.24f)
                                drawLine(Color(0xFFC99A62), ps[i - 1], ps[i], strokeWidth = dp * 0.17f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dp * 0.07f, dp * 0.025f)))
                            }
                            for (c in ps) {
                                val iw = dp * 1.75f
                                val ih = dp * 1.4f
                                val top = Offset(c.x - iw / 2, c.y - ih * 0.47f)
                                val isle = androidx.compose.ui.geometry.Rect(top, Size(iw, ih))
                                seasonShore(season, isle, dp)
                                drawOval(land, top, Size(iw, ih))
                                drawOval(Color.White.copy(alpha = 0.16f), Offset(top.x + dp * 0.2f, top.y + dp * 0.18f), Size(iw - dp * 0.4f, ih - dp * 0.36f))
                                seasonIsland(season, isle, dp)
                            }
                        }
                        else -> {
                            // A dotted flight path, then a planet for every place.
                            val planets = listOf(Color(0xFFF29E4C), Color(0xFF7BC6F2), Color(0xFFE87CA8), Color(0xFF9C8CF0), Color(0xFF6FD3B0), Color(0xFFF2D15C))
                            seasonSky(season, ps, dp)
                            for (i in 1 until ps.size) {
                                val way = androidx.compose.ui.graphics.Path()
                                way.moveTo(ps[i - 1].x, ps[i - 1].y)
                                way.quadraticBezierTo((ps[i - 1].x + ps[i].x) / 2, minOf(ps[i - 1].y, ps[i].y) - dp * 0.3f, ps[i].x, ps[i].y)
                                drawPath(way, Color.White.copy(alpha = 0.75f), style = Stroke(width = (dp * 0.03f).coerceAtLeast(3.dp.toPx()), cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, (dp * 0.1f).coerceAtLeast(10.dp.toPx())))))
                            }
                            ps.forEachIndexed { i, c ->
                                val r = dp * 0.62f
                                if (i % 2 == 1) rotate(-17f, c) {
                                    drawOval(Color.White.copy(alpha = 0.7f), Offset(c.x - r * 1.5f, c.y - r * 0.36f), Size(r * 3f, r * 0.72f), style = Stroke(width = (dp * 0.05f).coerceAtLeast(4.dp.toPx())))
                                }
                                drawCircle(if (look > 0) MapStyle.ground[look] else planets[i % planets.size], r, c)
                                drawOval(Color.White.copy(alpha = 0.22f), Offset(c.x - r * 0.8f, c.y - r * 0.85f), Size(r * 0.7f, r * 0.5f))
                                drawOval(Color.Black.copy(alpha = 0.12f), Offset(c.x + r * 0.45f, c.y + r * 0.5f), Size(r * 0.3f, r * 0.22f))
                                drawOval(Color.Black.copy(alpha = 0.12f), Offset(c.x - r * 0.75f, c.y + r * 0.35f), Size(r * 0.22f, r * 0.16f))
                            }
                        }
                    }
                }

                // The favourite theme's pictures (Update Brief 4, 2.6) and the season's (2.4) dotted about the land, clear of
                // the places and the road, and this week's visitor somewhere among them.
                val decor = remember(theme) { Themes.decorations(app.pack, theme) }
                val seasonal = season?.pictures(kind).orEmpty()
                val pic = d * 0.42f
                val scenery = remember(w, h, d, n, decor, seasonal, visitor != null) {
                    World.scenery(w.value, h.value, pts.map { it.first.value to it.second.value }, d.value, pic.value, visitor != null, decor, seasonal)
                }
                for (p in scenery.pictures) Art(p.name, Modifier.offset(p.x.dp - pic / 2, p.y.dp - pic / 2).size(pic).clearAndSetSemantics {})
                if (visitor != null) scenery.visitor?.let { (x, y) ->
                    val vs = d * 0.5f
                    key(visitor.id) { MapVisitor(app, visitor, kind, vs, calm, Modifier.offset(x.dp - vs / 2, y.dp - vs / 2)) }
                }

                for (i in games.indices) {
                    val g = games[i]
                    val ok = g == Garden.PLACE || allowed(g)
                    Column(
                        Modifier.offset(pts[i].first - d * 0.8f, pts[i].second - d * 0.5f).width(d * 1.6f)
                            .squish(enabled = ok && !walking) { walk(g) }
                            .semantics { contentDescription = if (ok) placeName(g) else "${placeName(g)}, locked" + (lockNote(g)?.let { " until $it" } ?: "") },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (g == Garden.PLACE && garden != null) Box(
                                Modifier.size(d * 0.78f).shadow(6.dp, CircleShape).clip(CircleShape).background(Color(0xFFDFF3CF))
                                    .border((d * 0.05f).coerceAtLeast(4.dp), Color.White, CircleShape),
                                contentAlignment = Alignment.BottomCenter,
                            ) { GardenFriend(garden.friend, garden.level, d * 0.62f, calm = true) }
                            else Art("game_$g", Modifier.size(d * 0.78f).shadow(6.dp, CircleShape).clip(CircleShape).background(Color.White)
                                .border((d * 0.05f).coerceAtLeast(4.dp), Color.White, CircleShape), androidx.compose.ui.layout.ContentScale.Crop)
                            if (!ok) Column(Modifier.size(d * 0.78f).clip(CircleShape).background(Color.White.copy(alpha = 0.7f)),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(iconFor("lock"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(d * 0.24f))
                                lockNote(g)?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1) }
                            }
                        }
                        Text(placeName(g), fontSize = if (placeName(g).length > 12) 12.sp else 14.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1, softWrap = false,
                            modifier = Modifier.padding(top = 4.dp).background(Color.White.copy(alpha = 0.92f), CircleShape).padding(horizontal = 10.dp, vertical = 2.dp))
                    }
                }

                val rocketAt = games.indexOf("rocket")
                if (rocketAt >= 0) rockets.forEachIndexed { k, colours ->
                    val map = colours.take(com.example.speechpractice.core.RocketRules.PARTS_PER_ROCKET)
                        .mapIndexed { i, c -> i to com.example.speechpractice.games.ROCKET_PALETTE[kotlin.math.abs(c) % com.example.speechpractice.games.ROCKET_PALETTE.size] }.toMap()
                    com.example.speechpractice.games.RocketView(map, Modifier.offset(pts[rocketAt].first + d * (0.4f + 0.24f * k), pts[rocketAt].second - d * 0.13f).size(d * 0.26f, d * 0.46f))
                }

                // The child's friend waits at the place they last chose and rides along the road to the next one.
                val ms = if (calm) 0 else each
                val riderW = d * (if (vehicle == null) 0.42f else 0.6f)
                val fx by animateDpAsState(pts[idx].first - d * 0.4f - riderW / 2, tween(ms, easing = LinearEasing), label = "friendX")
                val fy by animateDpAsState(pts[idx].second - d * (if (vehicle == null) 0.51f else 0.6f), tween(ms, easing = LinearEasing), label = "friendY")
                // In space they fly from planet to planet: tipped forward, and higher off the ground on the way.
                val flying = kind == 2 && walking
                val lift by animateDpAsState(if (flying) d * 0.25f else 0.dp, tween(300), label = "lift")
                val tip by animateFloatAsState(if (flying) (if (left) 14f else -14f) else 0f, tween(300), label = "tip")
                VehicleRider(avatar, item, vehicle, paint, if (vehicle == null) d * 0.68f else d * 0.6f, left, Modifier.offset(fx, fy - lift).rotate(tip))
            }
        }
    }
}

/** The game setup pop-up: big "Let's play", today's targets as pictures, and the gated scoring switch. */
@Composable
fun GameSetupDialog(app: AppState, profile: Profile, targets: List<Target>, gameId: String, gated: Gated, onDismiss: () -> Unit) {
    var scored by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(app.barOnLeft) }
    // Who else is taking turns: other children's ids, or a grown-up joining in.
    var others by remember { mutableStateOf(app.party(profile.id)) }
    val friends = remember { if (app.lockedProfileId == null) app.repo.profiles().filter { it.id != profile.id }.take(12) else emptyList() }
    LaunchedEffect(gameId) { app.voice.speak(S.rules.getValue(gameId)) }
    androidx.compose.ui.window.Dialog(onDismissRequest = { app.voice.stop(); onDismiss() }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val upright = isUpright()
        val details: @Composable (Modifier) -> Unit = { m ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = m) {
                Text(Games.name(gameId), fontSize = 28.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in targets.take(5)) {
                        val s = app.pack.soundById[t.soundId]
                        PictureCard(s?.emoji ?: "", 46.dp, Modifier.semantics { contentDescription = s?.label ?: "" })
                    }
                }
                // "Who's playing?": this child, then a grown-up and other children to tap in. Up to four take turns.
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(iconFor("people"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Each player's name sits in small letters under their picture, so it is clear who is being added.
                        item {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(48.dp).border(4.dp, Theme.sun, CircleShape).semantics { contentDescription = profile.nickname + ", playing" }, contentAlignment = Alignment.Center) {
                                    AvatarBubble(app.avatar(profile.avatarId), 40.dp)
                                }
                                PlayerName(profile.nickname, on = true)
                            }
                        }
                        items(listOf(GROWN_UP) + friends.map { it.id }) { id ->
                            val friend = friends.firstOrNull { it.id == id }
                            val on = id in others
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(48.dp).squish {
                                    others = if (on) others - id else if (others.size < MAX_PLAYERS - 1) others + id else others
                                    app.voice.effect(Effect.TAP)
                                }.border(4.dp, if (on) Theme.sun else Color.Transparent, CircleShape)
                                    .semantics { contentDescription = (friend?.nickname ?: "A grown-up") + if (on) ", playing" else ", not playing" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(Modifier.alpha(if (on) 1f else 0.45f)) {
                                    if (friend != null) AvatarBubble(app.avatar(friend.avatarId), 40.dp)
                                    else Box(Modifier.size(40.dp).background(Theme.inkSoft, CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(iconFor("person"), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                }
                                if (on) Icon(iconFor("check"), contentDescription = null, tint = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).size(18.dp).background(Theme.brand, CircleShape).padding(2.dp))
                            }
                            PlayerName(friend?.nickname ?: "Grown-up", on)
                            }
                        }
                    }
                }
                // Under every game that has both: listening (an ear) or talking (a speech bubble).
                if (gameId in ListeningRules.games) {
                    val ready = remember { ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(profile.id))).ready }
                    var listening by remember { mutableStateOf(ready && app.repo.setting(ListeningRules.modeKey(profile.id, gameId)) == "listen") }
                    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((name, icon, mode) in listOf(Triple("Talking", "talk", false), Triple("Listening", "ear", true))) {
                            val on = listening == mode
                            Row(
                                Modifier.heightIn(min = 40.dp).alpha(if (mode && !ready) 0.4f else 1f)
                                    .squish(enabled = !mode || ready) {
                                        app.voice.effect(Effect.TAP)
                                        listening = mode
                                        app.repo.setSetting(ListeningRules.modeKey(profile.id, gameId), if (mode) "listen" else "talk")
                                    }
                                    .background(if (on) Theme.skyButton else Color.White, CircleShape).border(2.dp, if (on) Color.Transparent else Theme.line, CircleShape)
                                    .padding(horizontal = 12.dp).semantics(mergeDescendants = true) { selected = on },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(iconFor(icon), contentDescription = null, tint = if (on) Color.White else Theme.ink, modifier = Modifier.size(18.dp))
                                Text(name, fontSize = 14.sp, fontWeight = FontWeight.Black, color = if (on) Color.White else Theme.ink)
                            }
                        }
                    }
                    if (!ready) Text(tr("Listening: a grown-up chooses the sounds first."), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft, modifier = Modifier.padding(bottom = 6.dp))
                }
                BigButton(S.letsPlay, "ic:play", {
                    app.barOnLeft = left
                    app.setParty(others, profile.id)
                    onDismiss()
                    app.go(Screen.Play(profile.id, gameId, scored))
                }, Modifier.fillMaxWidth(), color = Theme.brand, height = 72.dp)
                val setScored: (Boolean) -> Unit = { on ->
                    if (app.adultUnlocked) { app.adultInput(); scored = on } else {
                        // Once the grown-up's check is passed the game starts straight away with scoring on, with no second tap.
                        gated.run {
                            app.barOnLeft = left
                            app.setParty(others, profile.id)
                            onDismiss()
                            app.go(Screen.Play(profile.id, gameId, on))
                        }
                    }
                }
                // The whole row is the switch, so TalkBack reads "Grown-up scoring" with it.
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp).toggleable(scored, role = Role.Switch, onValueChange = setScored)) {
                    Icon(iconFor("lock"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(16.dp))
                    Text(tr(" Grown-up scoring"), Modifier.weight(1f), fontSize = 15.sp, color = Theme.inkSoft)
                    Switch(scored, onCheckedChange = null)
                }
                if (scored) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Scoring bar: "), fontSize = 14.sp)
                    // Held upright the bar runs along the top or bottom; sideways it sits at the left or right.
                    Chip(if (upright) "Top" else "Left", left) { left = true }
                    Chip(if (upright) "Bottom" else "Right", !left) { left = false }
                }
            }
        }
        val card = Modifier.padding(16.dp).widthIn(max = 620.dp).card(34.dp, Theme.cream).padding(18.dp)
        if (upright) Column(card, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Art("game_$gameId", Modifier.size(130.dp).clip(RoundedCornerShape(26.dp)))
            details(Modifier.fillMaxWidth())
        } else Row(card, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Art("game_$gameId", Modifier.size(170.dp).clip(RoundedCornerShape(26.dp)))
            details(Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------- Reward screen

@Composable
fun RewardScreen(app: AppState, profileId: String, r: GameFinish) {
    val profile = remember { app.repo.profile(profileId) } ?: run { app.home(); return }
    val v = app.version
    val reward = remember(v) { app.repo.rewards(profileId) }
    val today = remember(v) { app.repo.trialsSince(profileId, app.startOfTodayMs()) }
    val calm = app.calm(profile)
    var shown by remember { mutableStateOf(calm) }
    var summary by remember { mutableStateOf(false) }
    // Calm mode: a vehicle earned in this game is shown here, where rewards are expected, rather than popping up on the map.
    val calmVehicle = remember { if (profile.settings.calmMode) app.newVehicle(profileId) else null }
    var thenTicked by remember { mutableStateOf(false) }
    var burst by remember { mutableIntStateOf(0) }
    val gated = rememberGated(app)
    val scale by animateFloatAsState(if (shown) 1f else 0.3f, if (calm) snap<Float>() else spring<Float>(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow), label = "reward")
    LaunchedEffect(Unit) {
        app.voice.effect(Effect.CHEER)
        app.voice.speak(listOfNotNull(S.praise.random(), if (r.words.isEmpty()) null else S.allTheWords, r.sticker?.let { S.sticker }, if (r.newWorld) S.newWorld else null,
            if (r.goalReachedToday) "Your rainbow is full!" else null, calmVehicle?.let { "You got a new vehicle!" }, S.grownUpCanSee))
        shown = true
        burst = 1
        calmVehicle?.let { app.sawVehicle(profileId, it) }
        if (r.sticker != null) { delay(700); app.voice.effect(Effect.STICKER) }
        thenTicked = true
    }
    // RWD-09: animations are short and a tap skips them.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { shown = true } }) {
        WorldBackground(reward.currentWorld, dim = 0.25f)
        ConfettiBurst(burst, calm, 60)
        Column(Modifier.align(Alignment.Center).systemBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.scale(scale).panel(24.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val starCount = r.trials.coerceAtMost(10)
                repeat(starCount) { Star(if (isUpright()) 24.dp else 34.dp, modifier = Modifier.padding(horizontal = 2.dp)) }
                if (r.trials > 10) Text("+", fontSize = 34.sp, fontWeight = FontWeight.Black, color = Theme.sunDark)
            }
            if (r.words.isNotEmpty()) {
                // The words come back as big pictures here, where there is room to look at them properly.
                Text(S.allTheWords, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Theme.ink,
                    modifier = Modifier.padding(top = 6.dp).panel(16.dp).padding(horizontal = 14.dp, vertical = 2.dp))
                LazyRow(Modifier.widthIn(max = 520.dp).padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(r.words) { w -> PictureCard(w, 66.dp) }
                }
            } else Spacer(Modifier.height(10.dp))
            // Upright there is less room across, so Pip stands on a line of its own and the stickers are a little smaller.
            val upright = isUpright()
            val stickerSize = if (upright) 72.dp else if (r.words.isEmpty()) 120.dp else 84.dp
            if (upright) Pip("cheer", 92.dp, calm)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (upright) 10.dp else 14.dp)) {
                if (!upright) Pip("cheer", if (r.words.isEmpty()) 130.dp else 92.dp, calm)
                r.sticker?.let { StickerView(it, stickerSize, Modifier.scale(scale)) }
                r.goalSticker?.let { StickerView(it, stickerSize, Modifier.scale(scale)) }
                calmVehicle?.let { VehicleArt(VehicleRules.ids[it], 0, Modifier.size(stickerSize)) }
                val rw = if (upright) 120.dp else 150.dp
                Box(Modifier.size(rw, rw * 0.56f).panel(20.dp).padding(6.dp)) { RainbowGoal(today / profile.settings.dailyGoal.toFloat(), Modifier.size(rw - 12.dp)) }
            }
            if (r.newWorld) Text("New world!", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Theme.ink, modifier = Modifier.padding(top = 6.dp).panel(18.dp).padding(horizontal = 16.dp, vertical = 4.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                BigButton("Again", "ic:again", { app.replace(Screen.Play(profileId, r.gameId, r.scored)) }, color = Theme.sky, height = 60.dp)
                BigButton("Home", "ic:home", { app.back() }, height = 60.dp)
            }
        }
        if (r.scored) AdultsButton({ gated.run { summary = true } }, Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(12.dp))
        // The "First, then" board, both parts ticked (Update Brief 4, 2.9).
        if (profile.settings.firstThen) FirstThenDone(r.gameId, r.sticker, thenTicked, Modifier.align(Alignment.TopStart).systemBarsPadding().padding(10.dp))
    }
    if (summary) AdultSummaryDialog(app, profileId, r) { summary = false }
    gated.Host()
}

/** SCR-08/09: neutral counts per target, plus a session note. */
@Composable
fun AdultSummaryDialog(app: AppState, profileId: String, r: GameFinish, onDismiss: () -> Unit) {
    val targets = remember { app.repo.targets(profileId).associateBy { it.id } }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Adult summary")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((tid, c) in r.summary) {
                    // Listening answers and Sound Tower's other levels have their own ids ("listen:k:initial", "<target>@sentence").
                    val heard = ListeningRules.parts(tid)
                    val level = TowerRules.levelOf(tid)
                    val label = when {
                        heard != null -> "Listening: " + ReportHtml.soundPlace(app.pack, heard.first, if (heard.second == ListeningRules.ALONE) Position.INITIAL else Position.parse(heard.second)) +
                            if (heard.second == ListeningRules.ALONE) " (on its own)" else ""
                        level != null -> targets[TowerRules.baseTargetId(tid)]?.let { ReportHtml.targetLabel(app.pack, it.copy(level = level)) } ?: "Target"
                        else -> targets[tid]?.let { ReportHtml.targetLabel(app.pack, it) } ?: "Target"
                    }
                    Text(label, fontWeight = FontWeight.Bold)
                    Text(trf("Trials {total} · Correct {correct} · With help {withHelp} · Not yet {notYet} · Skipped {skipped}", "total" to c.total, "correct" to c.correct, "withHelp" to c.withHelp, "notYet" to c.notYet, "skipped" to c.skipped))
                    Text(trf("% Correct {correct} · % With help {withHelp} · % Not yet {notYet}", "correct" to Stats.whole(c.pctCorrect()), "withHelp" to Stats.whole(c.pctWithHelp()), "notYet" to Stats.whole(c.pctNotYet())), color = Palette.muted)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(note, { note = it.take(500) }, label = { Text(tr("Session note (optional)")) }, placeholder = { Text(tr("e.g. tired today, used a mirror")) })
            }
        },
        confirmButton = { Button(onClick = { if (note.isNotBlank()) app.repo.setSessionNote(r.sessionId, note.trim()); onDismiss() }) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

// ---------------------------------------------------------------- Sticker book and dress-up

@Composable
fun StickerBookScreen(app: AppState, profileId: String) {
    val v = app.version
    val reward = remember(v) { app.repo.rewards(profileId) }
    var page by remember { mutableIntStateOf(0) }
    var holding by remember { mutableStateOf<String?>(null) }
    // Earlier layouts of the book, so "Undo" can step back.
    val history = remember { mutableStateListOf<List<StickerPlacement>>() }
    var size by remember { mutableStateOf(IntSize(1, 1)) }
    // The favourite theme's dress-up items come first (Update Brief 4, 2.6).
    val theme = remember(v) { app.repo.profile(profileId)?.theme }
    val items = Themes.dressUp(app.pack, reward.stars, theme, reward.equippedItem)
    val open = StickerBook.pagesOpen(reward)
    val tray = StickerBook.tray(reward)
    val full = StickerBook.isFull(reward, page)
    val calm = app.calm(app.repo.profile(profileId))
    val density = androidx.compose.ui.platform.LocalDensity.current
    val t = rememberInfiniteTransition(label = "alive")
    val bob by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob")

    fun save(placements: List<StickerPlacement>) {
        history.add(reward.placements)
        if (history.size > 30) history.removeAt(0)
        app.repo.saveRewards(reward.copy(placements = placements))
        app.changed()
    }

    // Held upright, the sticker tray sits under the page.
    val upright = isUpright()
    val pagePart: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundButton("home", "Home", { app.back() })
                Text(if (upright) "" else "My sticker book", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Theme.ink, maxLines = 1, modifier = Modifier.weight(1f))
                if (history.isNotEmpty()) RoundButton("undo", "Undo", {
                    val last = history.removeAt(history.lastIndex)
                    app.repo.saveRewards(reward.copy(placements = last))
                    holding = null
                    app.voice.effect(Effect.FLIP)
                    app.changed()
                }, size = 48.dp)
                for (i in 0 until StickerBook.PAGES) {
                    val unlocked = i < open
                    Box(
                        Modifier.size(46.dp).squish {
                            if (unlocked) { page = i; holding = null; app.voice.effect(Effect.FLIP) } else app.voice.speak("Fill this page to open the next one.")
                        }.background(if (unlocked) Theme.worldDeep[i % 3] else Color(0xFF9AA5B1), CircleShape)
                            .border(3.dp, if (page == i) Theme.ink else Color.Transparent, CircleShape)
                            .semantics { contentDescription = if (unlocked) "Page ${i + 1}" else "Page ${i + 1}, locked" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (unlocked) Text("${i + 1}", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White)
                        else Icon(iconFor("lock"), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            // RWD-02: tap a sticker in the tray, then tap the page to stick it. Tap a sticker on the page to pick it up again.
            Box(
                Modifier.fillMaxSize().padding(top = 8.dp).clip(RoundedCornerShape(28.dp))
                    .onSizeChanged { size = it }
                    .pointerInput(holding, page, full, reward) {
                        detectTapGestures { o ->
                            val s = holding ?: return@detectTapGestures
                            if (full) return@detectTapGestures
                            val x = (o.x / size.width).coerceIn(0.06f, 0.94f)
                            val y = (o.y / size.height).coerceIn(0.1f, 0.9f)
                            save(reward.placements + StickerPlacement(s, x, y, page))
                            holding = null
                            app.voice.effect(Effect.STICKER)
                        }
                    },
            ) {
                WorldBackground(page % 3, dim = if (page >= 3) 0.35f else 0.1f)
                reward.placements.forEachIndexed { idx, pl ->
                    if (pl.page == page) {
                        // A full page "comes alive": its stickers gently bob.
                        val move = if (full && !calm) bob * (if (idx % 2 == 0) 1f else -1f) else 0f
                        StickerView(pl.sticker, 62.dp, Modifier.offset(
                            x = with(density) { (pl.x * size.width).toDp() } - 31.dp,
                            y = with(density) { (pl.y * size.height).toDp() } - 31.dp + (move * 5).dp,
                        ).rotate(move * 4).squish {
                            // Picking a sticker up takes it off the page and puts it back in the child's hand.
                            save(reward.placements.filterIndexed { i, _ -> i != idx })
                            holding = pl.sticker
                            app.voice.effect(Effect.POP)
                        }.semantics { contentDescription = "Sticker on the page. Tap to pick it up" })
                    }
                }
                if (holding != null || full) Text(
                    if (full) (if (page + 1 < StickerBook.PAGES) "Page full! A new page is open." else "Page full!") else "Tap the page to stick it",
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink,
                    modifier = Modifier.padding(10.dp).background(Color.White.copy(alpha = 0.9f), CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
    val trayPart: @Composable (Modifier) -> Unit = { m ->
        Column(m.card(28.dp).padding(10.dp)) {
            Text("My stickers", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
            if (reward.stickers.isEmpty()) Text("Play a game to win your first sticker!", fontSize = 15.sp, color = Theme.inkSoft)
            else if (tray.isEmpty() && holding == null) Text("All stuck in! Play again tomorrow to win more.", fontSize = 15.sp, color = Theme.inkSoft)
            // A sticker just picked up from the page waits at the front until it is stuck down again.
            val picked = holding?.takeIf { it !in tray }
            val cells = listOfNotNull(picked) + tray
            LazyVerticalGrid(if (upright) GridCells.Adaptive(68.dp) else GridCells.Fixed(3), Modifier.weight(1f)) {
                items(cells.withIndex().toList()) { (i, s) ->
                    val fromPage = picked != null && i == 0
                    val held = fromPage || (holding == s && cells.indexOf(s) == i)
                    Box(Modifier.padding(3.dp).border(4.dp, if (held) Theme.sun else Color.Transparent, CircleShape)
                        .tapTarget { if (!fromPage) { holding = if (held) null else s; app.voice.effect(Effect.TAP) } }
                        .semantics { contentDescription = "Sticker" }, contentAlignment = Alignment.Center) {
                        StickerView(s, 58.dp)
                    }
                }
            }
            if (items.isNotEmpty()) {
                // The child's character, wearing what they picked, so they can see how it looks.
                val avatar = remember(profileId) { app.repo.profile(profileId)?.let { app.avatar(it.avatarId) } }
                val pop = remember { Animatable(1f) }
                LaunchedEffect(reward.equippedItem) { if (!calm) { pop.snapTo(1.15f); pop.animateTo(1f, spring(dampingRatio = 0.4f)) } }
                Text("Dress up", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (avatar != null) AvatarBubble(avatar, 62.dp, item = reward.equippedItem, modifier = Modifier.padding(end = 6.dp).scale(pop.value))
                    LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        item {
                            Box(Modifier.tapTarget { app.repo.saveRewards(reward.copy(equippedItem = null)); app.changed() }.semantics { contentDescription = "Nothing" }, contentAlignment = Alignment.Center) {
                                Icon(iconFor("close"), contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(32.dp))
                            }
                        }
                        items(items) { it2 ->
                            Box(Modifier.border(3.dp, if (reward.equippedItem == it2.emoji) Theme.sun else Color.Transparent, CircleShape)
                                .tapTarget { app.repo.saveRewards(reward.copy(equippedItem = it2.emoji)); app.voice.effect(Effect.POP); app.changed() }
                                .semantics { contentDescription = dressName(it2.id); selected = reward.equippedItem == it2.emoji }, contentAlignment = Alignment.Center) {
                                WearableItem(it2.emoji, 50.dp)
                            }
                        }
                    }
                }
            }
        }
    }
    val frame = Modifier.fillMaxSize().background(Theme.cream).systemBarsPadding().padding(12.dp)
    if (upright) Column(frame, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        pagePart(Modifier.weight(1f).fillMaxWidth())
        // A tablet held upright has room for a taller tray, so two full rows of stickers show above the dress-up row.
        trayPart(Modifier.fillMaxWidth().height(if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 900) 350.dp else 250.dp))
    } else Row(frame, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        pagePart(Modifier.weight(1f).fillMaxHeight())
        trayPart(Modifier.width(220.dp).fillMaxHeight())
    }
    LaunchedEffect(open) { if (page > open - 1) page = open - 1 }
}

@Composable
private fun PlayerName(name: String, on: Boolean) {
    Text(name, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = if (on) Theme.ink else Theme.inkSoft, maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.width(58.dp))
}

/** A name TalkBack can read for a dress-up item ("cap", "top hat", "dino"), from its id in the content pack. */
private fun dressName(id: String) = when (val n = id.removePrefix("t_")) {
    "tophat" -> "top hat"
    "party" -> "party hat"
    else -> n.replace('_', ' ')
}
