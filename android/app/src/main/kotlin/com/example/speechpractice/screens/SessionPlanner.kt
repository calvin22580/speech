package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.data.Settings
import com.example.speechpractice.ui.*

/*
 * The session planner for schools (Update Brief 4, 1.5). From the grown-ups' home screen: pick up to four children (from
 * a group if there are groups) and a game or "Surprise me", and the game starts straight away with each child's own
 * sounds, with no walk along the map. Sessions can be saved by name and started again in one tap. Adults only.
 */

/** True when planned sessions start with the grown-up scoring each turn (the default). */
fun AppState.sessionScored() = repo.setting(Settings.SESSION_SCORED) != "off"

/** Whether a child can join a session: still on the device, not archived, with at least one sound chosen. */
fun AppState.canJoinSession(profileId: String) =
    repo.profile(profileId)?.let { it.archivedAt == null } == true && repo.targets(profileId).any { it.active }

/**
 * Starts a planned session: the first child who can play leads, the others take turns, and the game opens straight
 * away. False if none of the children can play.
 */
fun AppState.startSession(childIds: List<String>, gameId: String, scored: Boolean = sessionScored()): Boolean {
    val players = SessionPlanner.players(childIds) { canJoinSession(it) }
    val lead = players.firstOrNull() ?: return false
    val game = SessionPlanner.pickGame(gameId)
    setParty(players.drop(1), lead)
    // A planned session practises each child's own sounds, so the game opens as a talking game even if the first child
    // last played it in Listening.
    if (game in ListeningRules.games) repo.setSetting(ListeningRules.modeKey(lead, game), "talk")
    go(Screen.Play(lead, game, scored))
    return true
}

/** On the grown-ups' home screen: "Start a session", and each saved session as a one-tap button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionStarter(app: AppState, profiles: List<Profile>) {
    if (profiles.none { it.archivedAt == null }) return
    val v = app.version
    val saved = remember(v) { app.repo.savedSessions() }
    var problem by remember { mutableStateOf<String?>(null) }
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = { app.go(Screen.SessionPlanner) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(iconFor("people"), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(tr("Start a session"))
        }
        for (s in saved) OutlinedButton(onClick = {
            if (!app.startSession(s.childIds, s.gameId)) problem = "None of the children in “${s.name}” can play right now. Each child needs at least one sound chosen."
        }, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Start ${s.name}" }) {
            Icon(iconFor("play"), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(s.name)
        }
    }
    problem?.let { m -> AlertDialog(onDismissRequest = { problem = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { problem = null }) { Text(tr("OK")) } }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionPlannerScreen(app: AppState) {
    // Back from a game lands here. If the grown-ups' area locked itself meanwhile, go back to the start rather than show it.
    if (!app.adultUnlocked) { LaunchedEffect(Unit) { app.home() }; return }
    val v = app.version
    val profiles = remember(v) { app.repo.profiles().filter { it.archivedAt == null } }
    val groups = profiles.mapNotNull { it.group }.distinct().sorted()
    val saved = remember(v) { app.repo.savedSessions() }
    val today = remember { app.today() }
    val last = remember(v) { profiles.associate { it.id to app.repo.lastSession(it.id) } }
    val sounds = remember(v) { profiles.associate { p -> p.id to app.repo.targets(p.id).filter { it.active } } }
    var group by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(emptyList<String>()) }
    var game by remember { mutableStateOf(SavedSession.SURPRISE) }
    var editing by remember { mutableStateOf<SavedSession?>(null) }
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SavedSession?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scored = remember(v) { app.sessionScored() }
    val shown = profiles.filter { group == null || it.group == group }
    fun names(ids: List<String>) = ids.mapNotNull { id -> profiles.firstOrNull { it.id == id }?.nickname }.joinToString(", ")
    fun gameName(id: String) = if (id == SavedSession.SURPRISE) "Surprise me" else Games.name(id)

    AdultScaffold("Start a session", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            if (saved.isNotEmpty()) {
                SectionTitle("Saved sessions")
                for (s in saved) CardBox {
                    Text(s.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                    MetaText(listOf(names(s.childIds).ifBlank { "No children" }, gameName(s.gameId)).joinToString(" · "))
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (!app.startSession(s.childIds, s.gameId, scored)) problem = "None of these children can play right now. Each child needs at least one sound chosen."
                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Start")) }
                        OutlinedButton(onClick = {
                            editing = s; selected = s.childIds.filter { id -> profiles.any { it.id == id } }; game = s.gameId; group = null
                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Change")) }
                        TextButton(onClick = { deleting = s }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Delete")) }
                    }
                }
            }

            SectionTitle(if (editing != null) "Children in “${editing?.name}” (${selected.size} of ${SessionPlanner.MAX_CHILDREN})" else "Children (${selected.size} of ${SessionPlanner.MAX_CHILDREN})")
            Help(trf("Pick up to {MAX_CHILDREN} children. They take turns, each practising their own sounds. The number shows the order they play in.", "MAX_CHILDREN" to SessionPlanner.MAX_CHILDREN))
            if (groups.isNotEmpty()) FlowRow(Modifier.padding(bottom = 4.dp)) {
                Chip("Everyone", group == null) { group = null }
                for (g in groups) Chip(g, group == g) { group = g }
            }
            if (shown.isEmpty()) Help("No children here yet.")
            for (p in shown) {
                val targets = sounds[p.id].orEmpty()
                val order = selected.indexOf(p.id)
                val can = targets.isNotEmpty() && (order >= 0 || selected.size < SessionPlanner.MAX_CHILDREN)
                CardBox(Modifier.alpha(if (targets.isEmpty()) 0.55f else 1f), onClick = if (can) ({ selected = SessionPlanner.toggle(selected, p.id) }) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(32.dp).background(if (order >= 0) Theme.brand else Color.Transparent, CircleShape)
                                .semantics { contentDescription = if (order >= 0) "Picked, plays ${order + 1}" else "Not picked" },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (order >= 0) Text("${order + 1}", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color.White)
                            else Box(Modifier.size(26.dp).border(2.dp, Theme.line, CircleShape))
                        }
                        Spacer(Modifier.width(10.dp))
                        AvatarBubble(app.avatar(p.avatarId), 44.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(p.nickname, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                            MetaText(if (targets.isEmpty()) "No sounds chosen" else targets.joinToString(", ") { ReportHtml.targetLabel(app.pack, it) })
                            MetaText(SessionPlanner.describe(last[p.id], today))
                        }
                    }
                }
            }

            SectionTitle("Game")
            FlowRow {
                Chip("Surprise me", game == SavedSession.SURPRISE) { game = SavedSession.SURPRISE }
                for ((id, name) in Games.names) Chip(name, game == id) { game = id }
            }
            SwitchRow("Grown-up scores each turn", scored, { app.repo.setSetting(Settings.SESSION_SCORED, if (it) null else "off"); app.changed() },
                help = "Correct, With help and Not yet buttons for each child's turn, as in a scored game.")
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    if (!app.startSession(selected, game, scored)) problem = "None of these children can play right now. Each child needs at least one sound chosen."
                }, enabled = selected.isNotEmpty(), modifier = Modifier.heightIn(min = 56.dp)) { Text(tr("Start"), fontSize = 18.sp) }
                OutlinedButton(onClick = { naming = true }, enabled = selected.isNotEmpty(), modifier = Modifier.heightIn(min = 56.dp)) {
                    Text(if (editing != null) "Save changes" else "Save this session")
                }
                if (editing != null) TextButton(onClick = { editing = null; selected = emptyList(); game = SavedSession.SURPRISE }, modifier = Modifier.heightIn(min = 56.dp)) { Text(tr("Start a new plan")) }
            }
        }
    }

    if (naming) {
        var name by remember { mutableStateOf(editing?.name ?: "") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(if (editing != null) "Save changes" else "Save this session") },
            text = {
                Column {
                    Text("${names(selected)} · ${gameName(game)}", fontSize = 15.sp, color = Palette.muted)
                    OutlinedTextField(name, { name = it.take(SavedSession.MAX_NAME) }, label = { Text(tr("Name")) }, placeholder = { Text(tr("For example: Tuesday Group A")) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                Button(onClick = {
                    SessionPlanner.cleanName(name)?.let { clean ->
                        val s = SavedSession(editing?.id ?: app.repo.newId(), clean, selected, game)
                        app.repo.saveSavedSession(s)
                        editing = s
                        app.changed()
                    }
                    naming = false
                }, enabled = SessionPlanner.cleanName(name) != null) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(tr("Cancel")) } },
        )
    }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(trf("Delete “{name}”?", "name" to s.name)) },
            text = { Text(tr("Only the saved plan is removed. The children and their practice are not changed.")) },
            confirmButton = {
                Button(onClick = {
                    app.repo.deleteSavedSession(s.id)
                    if (editing?.id == s.id) editing = null
                    deleting = null; app.changed()
                }) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel")) } },
        )
    }
    problem?.let { m -> AlertDialog(onDismissRequest = { problem = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { problem = null }) { Text(tr("OK")) } }) }
}
