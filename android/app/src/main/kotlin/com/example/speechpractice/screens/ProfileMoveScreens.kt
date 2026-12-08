package com.example.speechpractice.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.*
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Update Brief 4, 3.3: the words shared by both screens. */
private object MoveText {
    const val RECORDINGS = "Recordings: this app doesn't keep children's recordings (each one is dropped as soon as it has played), so a file never contains any."
    const val LARGEST = 50L * 1024 * 1024
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, { onChange(it.take(64)) }, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth().padding(top = 4.dp),
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

/**
 * "Export profile": one child or a whole group into a single file locked with a password, shared through the system
 * share sheet (Nearby Share, email, Files and so on). Nothing changes on this device.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileExportScreen(app: AppState, profileId: String?) {
    val v = app.version
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles = remember(v) { app.repo.profiles(includeArchived = true).sortedBy { it.nickname.lowercase() } }
    val groups = remember(profiles) { profiles.mapNotNull { it.group }.distinct().sorted() }
    // A child's id, or "group:<name>".
    var who by remember { mutableStateOf(profileId ?: profiles.firstOrNull { it.archivedAt == null }?.id ?: profiles.firstOrNull()?.id) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val group = who?.removePrefix("group:")?.takeIf { who?.startsWith("group:") == true }
    val chosen = if (group != null) profiles.filter { it.group == group } else profiles.filter { it.id == who }
    val problem = ProfileMove.passwordProblem(password, confirm)

    fun make() {
        tried = true
        if (problem != null || chosen.isEmpty()) return
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val bundle = ProfileMove.Bundle(System.currentTimeMillis(), app.appVersion, app.repo.exportRows(chosen.map { it.id }))
                    ProfileMove.seal(ProfileMove.toJson(bundle), password)
                }
            }
            busy = false
            result.onSuccess { bytes ->
                Exporter.shareFile(context, ProfileMove.fileName(chosen.map { it.nickname }, group, app.today()), bytes, "Send the profile file")
            }.onFailure { error = "The file couldn't be made. Please try again." }
        }
    }

    AdultScaffold("Export profile", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 48.dp)) {
            Help("Makes one file with a child's targets, progress, notes and rewards (or a whole group's), locked with a password you choose. Send it by Nearby Share, email or Files, then use Import profile on the other device. Nothing is removed from this device.")
            SectionTitle("Who to move")
            if (profiles.isEmpty()) Help("There are no children on this device yet.")
            FlowRow {
                for (p in profiles) Chip(p.nickname + if (p.archivedAt != null) " (archived)" else "", who == p.id) { who = p.id }
            }
            if (groups.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp)) {
                for (g in groups) Chip(trf("Group: {g}", "g" to g), who == "group:$g") { who = "group:$g" }
            }
            if (group != null) MetaText("${chosen.size} children: " + chosen.joinToString(", ") { it.nickname })

            SectionTitle("Password")
            Help("You'll need this password to open the file on the other device. Choose one you'll remember: it can't be recovered.")
            PasswordField(password, "Password (at least ${ProfileMove.MIN_PASSWORD} characters)", { password = it })
            PasswordField(confirm, "Type it again", { confirm = it })
            if (tried && problem != null) Text(problem, color = Palette.help, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
            Help(MoveText.RECORDINGS)

            Text(S.exportReminder, color = Palette.help, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            Button(onClick = { make() }, enabled = !busy && chosen.isNotEmpty(), modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                Text(tr("Make the file and send it"))
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                MetaText("Locking the file. This takes a few seconds.")
            }
        }
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}

/** How to bring in a child who is already on this device. */
private enum class MoveChoice { MERGE, COPY }

/**
 * "Import profile": open a profile file with its password, then add each child. A child already here can have the
 * progress merged or be kept as a copy. Nothing on this device is deleted or overwritten.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileImportScreen(app: AppState) {
    val v = app.version
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var fileName by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var bundle by remember { mutableStateOf<ProfileMove.Bundle?>(null) }
    val choices = remember { mutableStateMapOf<String, MoveChoice>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<List<String>?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        bundle = null; done = null; choices.clear()
        val read = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MoveText.LARGEST) throw IllegalStateException("too big")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
        if (read == null) error = "That file couldn't be read." else {
            bytes = read
            fileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
        }
    }

    fun open() {
        val data = bytes ?: return
        busy = true
        scope.launch {
            val result = runCatching { withContext(Dispatchers.Default) { ProfileMove.fromJson(ProfileMove.open(data, password)) } }
            busy = false
            result.onSuccess { bundle = it }.onFailure { e -> error = e.message?.takeIf { e is ProfileMove.NotAFile || e is ProfileMove.WrongPassword || e is ProfileMove.TooNew } ?: "That file couldn't be opened." }
        }
    }

    val here = remember(v) { app.repo.profiles(includeArchived = true) }
    val b = bundle
    val children = b?.children.orEmpty()
    val matches = children.associate { c -> (c["id"] as? String ?: "") to ProfileMove.match(c, here) }
    val adding = children.count { c -> val m = matches[c["id"] as? String ?: ""]; m == null || choices[c["id"] as? String ?: ""] == MoveChoice.COPY }
    val ent = remember(v) { app.entitlements() }
    val existing = remember(v) { app.repo.profiles().size }
    val allowed = (0 until adding).all { ent.canAddProfile(existing + it) }

    fun import() {
        val bb = bundle ?: return
        val picks = choices.toMap()
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val tz = app.tzOffsetMin(System.currentTimeMillis())
                    bb.children.map { c ->
                        val id = c["id"] as? String ?: throw ProfileMove.NotAFile()
                        val name = c["nickname"] as? String ?: ""
                        val rows = ProfileMove.childRows(bb, id)
                        val match = matches[id]
                        when {
                            match == null -> { app.repo.importChild(rows, null, ProfileMove.historyLine(merged = false, copy = false), tz); "$name was added." }
                            picks[id] == MoveChoice.COPY -> {
                                app.repo.importChild(ProfileMove.asCopy(rows, name) { app.repo.newId() }, null, ProfileMove.historyLine(merged = false, copy = true), tz)
                                "$name was added as ${ProfileMove.copyName(name)}."
                            }
                            else -> {
                                app.repo.importChild(ProfileMove.retarget(rows, match.id), match, ProfileMove.historyLine(merged = true, copy = false), tz)
                                "$name's progress was merged with ${match.nickname} on this device."
                            }
                        }
                    }
                }
            }
            busy = false
            app.changed()
            result.onSuccess { done = it; bundle = null; bytes = null; password = "" }.onFailure { error = "The children couldn't all be added. Nothing was removed from this device." }
        }
    }

    AdultScaffold("Import profile", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 48.dp)) {
            done?.let { lines ->
                CardBox {
                    Text(tr("Done"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    for (l in lines) Text(l, fontSize = 16.sp)
                }
                Button(onClick = { app.back() }, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text(tr("Back")) }
                return@Column
            }
            Help("Brings in children from a profile file made with Export profile on another device. Nothing on this device is deleted or overwritten.")
            SectionTitle("1. Choose the file")
            OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (bytes == null) "Choose the file" else "Choose a different file")
            }
            fileName?.let { MetaText(it) }

            if (bytes != null && b == null) {
                SectionTitle("2. Type its password")
                PasswordField(password, "Password", { password = it })
                Button(onClick = { open() }, enabled = !busy && password.isNotEmpty(), modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text(tr("Open the file")) }
            }

            if (b != null) {
                SectionTitle("2. Check what's in it")
                Text(ProfileMove.describe(b, app.tzOffsetMin(System.currentTimeMillis())), fontSize = 16.sp)
                for (c in children) {
                    val id = c["id"] as? String ?: continue
                    val name = c["nickname"] as? String ?: ""
                    val m = matches[id]
                    CardBox {
                        Text(name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        if (m == null) MetaText("New on this device")
                        else {
                            MetaText(if (m.id == id) "$name is already on this device." else "There is already a child called ${m.nickname} on this device.")
                            FlowRow {
                                Chip("Merge progress", choices[id] != MoveChoice.COPY) { choices[id] = MoveChoice.MERGE }
                                Chip("Keep as a copy", choices[id] == MoveChoice.COPY) { choices[id] = MoveChoice.COPY }
                            }
                            MetaText(
                                if (choices[id] == MoveChoice.COPY) "Adds ${ProfileMove.copyName(name)} as a separate child."
                                else "Adds the practice from the file to ${m.nickname}'s and keeps the newest targets. Rewards never go down.",
                            )
                        }
                    }
                }
                if (!allowed) Help(
                    if (ent.plan == Plan.FAMILY) "The Family plan has up to ${Plans.FAMILY_MAX_PROFILES} children, so these can't all be added. The Therapist plan has no limit. See Settings, Purchases."
                    else "The free version has one child, so these can't be added. See Settings, Purchases for the full version.",
                )
                Button(onClick = { import() }, enabled = !busy && allowed && children.isNotEmpty(), modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                    Text(if (children.size == 1) "Import" else "Import ${children.size} children")
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            Help(MoveText.RECORDINGS)
        }
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}
