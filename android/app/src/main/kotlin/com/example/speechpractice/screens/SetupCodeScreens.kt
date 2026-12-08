package com.example.speechpractice.screens

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.speechpractice.AppState
import com.example.speechpractice.DRAFT_NAME
import com.example.speechpractice.DRAFT_NOTE
import com.example.speechpractice.DRAFT_REVIEW
import com.example.speechpractice.R
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Target
import com.example.speechpractice.data.SETUP_DRAFT_ID
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.concurrent.Executors
import kotlin.math.floor

// Update Brief 4, 1.1: therapist setup codes. A therapist (or teacher) builds a child's sounds and settings with the
// same screens as for a child, and the app turns them into a QR code and a code to type. A family scans or types it on
// their own device. Everything travels inside the code, so nothing needs the internet, and the code holds no name.

/** QR patterns, made on the device with ZXing. */
object QrCodes {
    fun modules(text: String): List<BooleanArray> {
        val m = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0),
        )
        return List(m.height) { y -> BooleanArray(m.width) { x -> m[x, y] } }
    }
}

private fun Target.toSetup() = SetupTarget(soundId, position, level, promptMode, syllables, excludedSounds, carrierStemId, weight, listenFirst)

// ---------------------------------------------------------------- "For therapists and teachers": make a code

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupCodeCreateScreen(app: AppState) {
    val v = app.version
    val draft = remember(v) { app.setupDraft() }
    val targets = remember(v) { app.repo.targets(draft.id).filter { it.active } }
    val listening = remember(v) { ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(draft.id))) }
    val s = draft.settings
    fun saveSettings(n: ProfileSettings) { app.repo.saveProfile(draft.copy(settings = n)); app.changed() }
    var note by remember(v) { mutableStateOf(app.repo.setting(DRAFT_NOTE).orEmpty()) }
    var name by remember(v) { mutableStateOf(app.repo.setting(DRAFT_NAME).orEmpty()) }
    val review = remember(v) { app.repo.setting(DRAFT_REVIEW) }
    var picking by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }

    AdultScaffold("For therapists and teachers", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            SectionTitle("Create setup code")
            Help("Choose a child's sounds and settings here, then give the family a QR code to scan or a code to type. Everything travels inside the code, so it works without the internet. No name or personal details go in the code.")

            SectionTitle(trf("Sounds – Production ({size} of {MAX_ACTIVE})", "size" to targets.size, "MAX_ACTIVE" to Target.MAX_ACTIVE))
            if (targets.isEmpty()) Help("No sounds yet.")
            for (t in targets) CardBox(onClick = { app.go(Screen.TargetEditor(draft.id, t.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ReportHtml.targetLabel(app.pack, t), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                        MetaText(SetupText.target(app.pack, t.toSetup()))
                    }
                    Text("›", fontSize = 28.sp, color = Palette.muted)
                }
            }
            Button(onClick = { app.go(Screen.TargetEditor(draft.id, null)) }, enabled = targets.size < Target.MAX_ACTIVE) { Text(tr("Add a sound")) }

            ListeningSettings(app, draft, forCode = true)

            SectionTitle("Practice settings")
            StepperRow("Words per game", s.trialsPerGame, 10..50, 5, { saveSettings(s.copy(trialsPerGame = it)) })
            Text(tr("Say each word"), fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Row { for (n in listOf(1, 3, 5)) Chip(if (n == 1) "Once" else "$n times", s.repetitions == n) { saveSettings(s.copy(repetitions = n)) } }
            StepperRow("Daily goal", s.dailyGoal, 20..200, 10, { saveSettings(s.copy(dailyGoal = it)) }, help = "Words per day.")
            Text(tr("Scoring buttons"), fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Row {
                Chip("Correct / With help / Not yet", s.scoringButtons == ScoringMode.THREE) { saveSettings(s.copy(scoringButtons = ScoringMode.THREE)) }
                Chip("Correct / Not yet", s.scoringButtons == ScoringMode.TWO) { saveSettings(s.copy(scoringButtons = ScoringMode.TWO)) }
            }

            SectionTitle("For the family (optional)")
            OutlinedTextField(
                note, { note = it.take(SetupCode.MAX_NOTE); app.repo.setSetting(DRAFT_NOTE, note.ifBlank { null }) },
                label = { Text(tr("A note to the family")) }, placeholder = { Text(tr("For example: practise 5 minutes after school")) },
                supportingText = { Text("${note.length}/${SetupCode.MAX_NOTE}") }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
            )
            OutlinedTextField(
                name, { name = it.take(SetupCode.MAX_NAME); app.repo.setSetting(DRAFT_NAME, name.ifBlank { null }) },
                label = { Text(tr("Your first name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            Text(tr("Review date"), fontSize = 16.sp, modifier = Modifier.padding(top = 10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(review?.let { SetupText.date(it) } ?: "None", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 12.dp))
                OutlinedButton(onClick = { picking = true }) { Text(tr("Choose a date")) }
                if (review != null) TextButton(onClick = { app.repo.setSetting(DRAFT_REVIEW, null); app.changed() }) { Text(tr("Remove")) }
            }

            val ready = targets.isNotEmpty() || listening.ready
            Button(onClick = { app.go(Screen.SetupCodeShow) }, enabled = ready, modifier = Modifier.padding(top = 18.dp).heightIn(min = 52.dp)) { Text(tr("Make the code"), fontSize = 18.sp) }
            if (!ready) Help("Add a sound, or two or more listening sounds, to make a code.")
            OutlinedButton(onClick = { clearing = true }, modifier = Modifier.padding(top = 8.dp)) { Text(tr("Clear and start again")) }

            SectionTitle("Progress summaries from families")
            Help("A family can send you a summary of their child's practice: a QR code on their progress report, or a code in a message. Scan or type it here to see the figures. It holds no name.")
            OutlinedButton(onClick = { app.go(Screen.SetupCodeScan(null)) }) { Text(tr("Scan or type a summary")) }
        }
    }

    if (picking) {
        val today = remember { Dates.dayNumber(app.today()) * 86_400_000L }
        val short = LocalConfiguration.current.screenHeightDp < 640
        val state = rememberDatePickerState(
            initialSelectedDateMillis = review?.let { Dates.dayNumber(it) * 86_400_000L } ?: (today + 42L * 86_400_000L),
            initialDisplayMode = if (short) DisplayMode.Input else DisplayMode.Picker,
            selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { app.repo.setSetting(DRAFT_REVIEW, Dates.localDay(it, 0)); app.changed() }
                    picking = false
                }) { Text(tr("OK")) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(tr("Cancel")) } },
        ) { DatePicker(state) }
    }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false },
        title = { Text(tr("Start again?")) },
        text = { Text(tr("This clears the sounds, settings and note on this screen. No child is changed.")) },
        confirmButton = { Button(onClick = { app.resetSetupDraft(); clearing = false }) { Text(tr("Clear")) } },
        dismissButton = { TextButton(onClick = { clearing = false }) { Text(tr("Cancel")) } },
    )
}

// ---------------------------------------------------------------- the finished code

@Composable
fun SetupCodeShowScreen(app: AppState) {
    val v = app.version
    val context = LocalContext.current
    val code = remember(v) { app.setupDraftCode() }
    val text = remember(code) { Codes.encodeSetup(code) }
    val modules = remember(text) { QrCodes.modules(text) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val config = LocalConfiguration.current
    // Big enough to scan from across a desk, and small enough to fit on screen whichever way the device is held.
    val side = minOf(config.screenWidthDp - 32, config.screenHeightDp - 140, 440).coerceAtLeast(200).dp

    fun html() = homeworkHtml(app, code, text, context.getString(R.string.app_name))

    AdultScaffold("Setup code", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Help("The family scans this in their own app: the grown-ups' area, their child, then Scan or type a setup code.")
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                QrImage(modules, Modifier.size(side).clip(RoundedCornerShape(12.dp)))
            }
            SectionTitle("Or type this code")
            Surface(color = Color.White, shape = RoundedCornerShape(10.dp)) {
                SelectionContainer {
                    Text(text, fontSize = 19.sp, fontFamily = FontFamily.Monospace, color = Palette.ink, modifier = Modifier.padding(12.dp).fillMaxWidth())
                }
            }
            Help("Capital letters and numbers. Small letters, spaces and dashes don't matter, and a mistyped code is refused rather than misread.")
            SectionTitle("What it sets")
            for (line in SetupText.lines(app.pack, code)) Text("• " + line.replaceFirstChar { it.uppercase() }, fontSize = 16.sp, color = Palette.ink, modifier = Modifier.padding(vertical = 2.dp))
            if (code.note.isNotBlank()) Text(trf("Note: {note}", "note" to code.note), fontSize = 16.sp, color = Palette.ink, modifier = Modifier.padding(top = 6.dp))
            if (code.therapistName.isNotBlank()) MetaText(trf("From {therapistName}", "therapistName" to code.therapistName))
            code.reviewDate?.let { MetaText(trf("Review date: {date}", "date" to SetupText.date(it))) }
            Row(Modifier.padding(top = 14.dp)) {
                Button(onClick = {
                    busy = true
                    Exporter.sharePdf(context, html(), "homework-card.pdf", text = "Speech practice setup code: $text", title = "Share homework card") { ok ->
                        busy = false; if (!ok) error = "The homework card couldn't be made. Try Print and choose \"Save as PDF\"."
                    }
                }, enabled = !busy) { Text(tr("Share")) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { Exporter.print(context, html(), "Homework card") }, enabled = !busy) { Text(tr("Print")) }
            }
            Help("Share and Print make a homework card: the QR code, the code to type, the sounds in plain English with example pictures, and your note.")
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}

/** The homework card's HTML, with up to four example pictures for each sound. */
private fun homeworkHtml(app: AppState, code: SetupCode, text: String, appName: String): String {
    val examples = code.targets.map { st ->
        if (st.level == Level.ISOLATION || !SetupApply.usable(app.pack, st)) emptyList()
        else {
            val t = Target("card", SETUP_DRAFT_ID, st.soundId, st.position, st.level, st.mode, st.carrierStemId, st.weight, st.excludedSounds, syllables = st.syllables, startedAt = 0)
            app.engine.itemsFor(t, null).take(4).map { item ->
                val src = Media.assetName(item.image)?.let { Media.imageBytes(it) }?.let { "data:image/webp;base64," + Base64.encodeToString(it, Base64.NO_WRAP) }
                SetupText.CardWord(item.text, src, if (item.image.startsWith("img:")) "" else item.image)
            }
        }
    }
    return SetupText.homeworkCard(appName, app.pack, code, text, Qr.svg(QrCodes.modules(text), 60), examples)
}

/** A QR code on white, drawn square by square so it stays sharp at any size. */
@Composable
fun QrImage(modules: List<BooleanArray>, modifier: Modifier = Modifier) {
    Canvas(modifier.background(Color.White).semantics { contentDescription = tr("QR code") }) {
        val n = modules.size + 8
        val cell = floor(size.minDimension / n)
        val origin = Offset((size.width - cell * n) / 2f + 4 * cell, (size.height - cell * n) / 2f + 4 * cell)
        for (y in modules.indices) for (x in modules[y].indices) {
            if (modules[y][x]) drawRect(Color.Black, Offset(origin.x + x * cell, origin.y + y * cell), Size(cell, cell))
        }
    }
}

// ---------------------------------------------------------------- scan or type a code

@Composable
fun SetupCodeScanScreen(app: AppState, profileId: String?) {
    val v = app.version
    val context = LocalContext.current
    val profile = remember(v) { profileId?.let { app.repo.profile(it) } }
    var typed by rememberSaveable { mutableStateOf("") }
    var scanned by rememberSaveable { mutableStateOf<String?>(null) }
    var otherQr by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }
    val read = remember(scanned, typed) { scanned?.let { Codes.read(it) } ?: Codes.read(typed) }
    val forChild = profileId != null

    AdultScaffold(if (forChild) "Scan or type a setup code" else "Scan or type a summary", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            when (read) {
                null -> {
                    Help(
                        if (forChild) "Point the camera at the QR code on the homework card or the therapist's screen. The camera is used only to read the code: nothing is photographed or saved."
                        else "Point the camera at the QR code on the family's progress report. The camera is used only to read the code: nothing is photographed or saved.",
                    )
                    val config = LocalConfiguration.current
                    val h = minOf(config.screenHeightDp - 200, 360).coerceAtLeast(180).dp
                    QrScanner(onText = { t -> if (Codes.read(t) != null) scanned = t else otherQr = true }, modifier = Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(16.dp)))
                    if (otherQr) Text(tr("That QR code isn't one from this app."), fontSize = 15.sp, color = Palette.help, modifier = Modifier.padding(top = 4.dp))
                    SectionTitle("Or type the code")
                    OutlinedTextField(
                        typed, { typed = it }, placeholder = { Text(if (forChild) "SP2-…" else "SPR-…") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                        textStyle = TextStyle(fontSize = 17.sp, fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                    )
                    OutlinedButton(onClick = {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.let { typed = it }
                    }, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Paste")) }
                    if (typed.isNotBlank()) Help("That isn't a whole code yet. Check each letter and number; small letters, spaces and dashes don't matter.")
                }
                is Codes.Read.Setup -> {
                    if (profile != null) ApplySetup(app, profile, read.code, onCancel = { app.back() }) { plan ->
                        val skipped = if (plan.skipped.isEmpty()) "" else " ${plan.skipped.size} sound${if (plan.skipped.size == 1) " was" else "s were"} left out because this version of the app doesn't have ${if (plan.skipped.size == 1) "it" else "them"} yet."
                        done = "Done. ${profile.nickname}'s targets are set from the code, and all past progress is kept.$skipped"
                    } else {
                        Text(tr("This is a setup code for a child."), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                        for (line in SetupText.lines(app.pack, read.code)) Text("• " + line.replaceFirstChar { it.uppercase() }, fontSize = 16.sp, color = Palette.ink)
                        Help("To use it, open the child in the grown-ups' area and choose Scan or type a setup code.")
                        OutlinedButton(onClick = { scanned = null; typed = "" }) { Text(tr("Scan another code")) }
                    }
                }
                is Codes.Read.Summary -> {
                    SummaryView(app, read.summary)
                    OutlinedButton(onClick = { scanned = null; typed = ""; otherQr = false }, modifier = Modifier.padding(top = 10.dp)) { Text(tr("Scan another code")) }
                }
            }
        }
    }
    done?.let { m ->
        AlertDialog(onDismissRequest = {}, text = { Text(m) }, confirmButton = { TextButton(onClick = { done = null; app.back() }) { Text(tr("OK")) } })
    }
}

/** "This will set Alfie's targets to: …" with Apply and Cancel. */
@Composable
private fun ApplySetup(app: AppState, profile: Profile, code: SetupCode, onCancel: () -> Unit, onApplied: (SetupApply.Plan) -> Unit) {
    val usable = code.targets.filter { SetupApply.usable(app.pack, it) }
    Text(trf("This will set {name}'s targets to:", "name" to profile.nickname), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.padding(top = 8.dp))
    for (t in code.targets) Text("• " + SetupText.target(app.pack, t), fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(vertical = 3.dp))
    code.listening?.let { Text("• " + SetupText.listening(app.pack, it), fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(vertical = 3.dp)) }
    // Older codes (version 1) carry words per game, repetitions and days a week only.
    val settings = if (code.v >= 2) SetupText.settings(code)
    else listOfNotNull("${code.trialsPerGame} words per game", if (code.repetitions == 1) "say each word once" else "say each word ${code.repetitions} times", code.daysPerWeek?.let { "$it days a week" }).joinToString(", ")
    Text(settings.replaceFirstChar { it.uppercase() } + ".", fontSize = 16.sp, color = Theme.inkSoft, modifier = Modifier.padding(top = 4.dp))
    if (code.note.isNotBlank()) Text("Note from ${code.therapistName.ifBlank { "your therapist" }}: ${code.note}", fontSize = 16.sp, color = Palette.ink, modifier = Modifier.padding(top = 6.dp))
    else if (code.therapistName.isNotBlank()) MetaText(trf("From {therapistName}", "therapistName" to code.therapistName))
    code.reviewDate?.let { MetaText(trf("Review date: {date}", "date" to SetupText.date(it))) }
    Help(trf("Sounds {name} practises now that aren't in the code are switched off, not deleted. All past progress is kept.", "name" to profile.nickname))
    val canApply = usable.isNotEmpty() || code.listening != null
    Row(Modifier.padding(top = 8.dp)) {
        Button(onClick = { onApplied(app.applySetupCode(code, app.repo.profile(profile.id) ?: profile)) }, enabled = canApply, modifier = Modifier.heightIn(min = 52.dp)) { Text(tr("Apply"), fontSize = 18.sp) }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 52.dp)) { Text(tr("Cancel"), fontSize = 18.sp) }
    }
    if (!canApply) Help("None of the sounds in this code are in this version of the app. Update the app on this device, then scan the code again.")
}

/** A progress summary a family sent, each figure on its own line. */
@Composable
private fun SummaryView(app: AppState, s: ProgressSummary) {
    val lines = s.lines(app.pack)
    Text(tr("Progress summary"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.ink, modifier = Modifier.padding(top = 8.dp))
    MetaText(lines.first())
    if (s.rows.isEmpty()) Help("No practice in this period.")
    val groups = mutableListOf<MutableList<String>>()
    for (l in lines.drop(1)) if (l.isEmpty()) groups += mutableListOf<String>() else groups.lastOrNull()?.add(l)
    for (g in groups.filter { it.isNotEmpty() }) CardBox {
        Text(g.first(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
        for (l in g.drop(1)) Text(l, fontSize = 16.sp, color = Palette.ink, modifier = Modifier.padding(top = 2.dp))
    }
    Help(ReportHtml.DISCLAIMER)
}

// ---------------------------------------------------------------- the camera

/**
 * Reads QR codes with the camera (CameraX for the picture, ZXing to read it). Frames are looked at in memory and
 * dropped; nothing is photographed or saved. Without a camera, or if the adult says no, it says so and the code can be
 * typed instead.
 */
@Composable
fun QrScanner(onText: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; refused = !ok }
    val latest by rememberUpdatedState(onText)
    when {
        !hasCamera -> Help("This device has no camera the app can use. Type the code below instead.")
        failed -> Help("The camera couldn't be started. Type the code below instead.")
        !allowed -> Column {
            Button(onClick = { ask.launch(Manifest.permission.CAMERA) }, modifier = Modifier.heightIn(min = 52.dp)) { Text(tr("Use the camera"), fontSize = 18.sp) }
            if (refused) Text(tr("The camera is switched off for this app. Turn it on in the device's Settings, under Apps, or type the code below."), fontSize = 15.sp, color = Palette.help)
        }
        else -> CameraPreview({ latest(it) }, { failed = true }, modifier.background(Color.Black))
    }
}

private tailrec fun Context.lifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.lifecycleOwner()
    else -> null
}

@Composable
private fun CameraPreview(onText: (String) -> Unit, onFail: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    // Shared with the camera thread: once the screen has gone, the camera is let go and late frames are ignored.
    val state = remember { object { @Volatile var gone = false; var provider: ProcessCameraProvider? = null } }
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            state.gone = true
            state.provider?.unbindAll()
            executor.shutdown()
        }
    }
    AndroidView(factory = { ctx ->
        val view = PreviewView(ctx)
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            if (state.gone) return@addListener
            try {
                val provider = future.get()
                val owner = ctx.lifecycleOwner() ?: throw IllegalStateException("no lifecycle")
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(ResolutionStrategy(android.util.Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                val reader = QRCodeReader()
                val main = Handler(Looper.getMainLooper())
                analysis.setAnalyzer(executor) { image ->
                    try {
                        if (!state.gone) decodeQr(reader, image)?.let { text -> main.post { if (!state.gone) onText(text) } }
                    } finally {
                        image.close()
                    }
                }
                val back = try { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) } catch (_: Exception) { false }
                provider.unbindAll()
                provider.bindToLifecycle(owner, if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                state.provider = provider
            } catch (_: Exception) {
                onFail()
            }
        }, ContextCompat.getMainExecutor(ctx))
        view
    }, modifier = modifier)
}

/** The text of a QR code in one camera frame, or null. Only the brightness of the frame is used. */
private fun decodeQr(reader: QRCodeReader, image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val data = ByteArray(buffer.remaining()).also { buffer.get(it) }
    val width = image.width
    val height = image.height
    val stride = plane.rowStride
    if (height < 1 || stride < width || stride * (height - 1) + width > data.size) return null
    val source = PlanarYUVLuminanceSource(data, stride, height, 0, 0, width, height, false)
    return try {
        reader.decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
    } catch (_: ReaderException) {
        null
    } finally {
        reader.reset()
    }
}

// ---------------------------------------------------------------- the therapist's note on the grown-ups' home screen

/** The note that came with a child's setup code, shown until the adult dismisses it. */
@Composable
fun TherapistNoteCards(app: AppState, profiles: List<Profile>) {
    val v = app.version
    val notes = remember(v, profiles) { profiles.filter { it.archivedAt == null }.mapNotNull { p -> app.therapistNoteOnHome(p.id)?.let { p to it } } }
    for ((p, n) in notes) CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(app.avatar(p.avatarId), 44.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(trf("A note for {name}", "name" to p.nickname), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                MetaText("From ${n.by ?: "the therapist"}, with the setup code")
            }
        }
        Text(n.text, fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(top = 8.dp))
        n.reviewDate?.let { MetaText(trf("Review date: {date}", "date" to SetupText.date(it))) }
        TextButton(onClick = { app.dismissTherapistNote(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Dismiss")) }
    }
}
