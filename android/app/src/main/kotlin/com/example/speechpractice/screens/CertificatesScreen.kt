package com.example.speechpractice.screens

import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.R
import com.example.speechpractice.Screen
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Target
import com.example.speechpractice.export.Exporter
import com.example.speechpractice.ui.*

/*
 * Milestone certificates and "Mark this sound as achieved" (Update Brief 4, 2.10). Adults only: the list is reached
 * from the child's profile, and a sound is marked as achieved from its own settings page. A certificate is an A4 page,
 * sideways, with the child's first name, their character and the achievement, to print or share as a PDF.
 */

/** Everything the child has earned a certificate for, newest first. */
fun AppState.certificates(profileId: String): List<Certificates.Certificate> {
    val now = System.currentTimeMillis()
    return Certificates.all(pack, repo.targets(profileId), repo.sessionsFor(profileId), repo.trials(profileId), repo.awayTrials(profileId), tzOffsetMin(now))
}

/** Moves a sound to the Achieved list and notes it in the history. All of its practice stays. Returns its certificate's id. */
fun AppState.markAchieved(profileId: String, t: Target): String {
    val now = System.currentTimeMillis()
    repo.saveTarget(Certificates.markAchieved(t, now))
    repo.addHistory(TargetHistoryEntry(repo.newId(), profileId, t.id, Certificates.achievedHistory(pack, t), HistoryOrigin.MANUAL, now, tzOffsetMin(now)))
    changed()
    return "ach:${t.id}"
}

/** Why an achieved sound can't go back to practice just now, or null when it can. */
fun AppState.practiseAgainBlocked(profileId: String, t: Target): String? {
    val active = repo.targets(profileId).filter { it.active }
    return when {
        active.size >= Target.MAX_ACTIVE -> "A child can have up to ${Target.MAX_ACTIVE} active sounds. Turn one off first."
        active.any { it.soundId == t.soundId && it.position == t.position } -> "This sound is already being practised in that position."
        else -> null
    }
}

/** Back from the Achieved list to practise again, noted in the history. */
fun AppState.practiseAgain(profileId: String, t: Target) {
    val now = System.currentTimeMillis()
    repo.saveTarget(Certificates.practiseAgain(t))
    repo.addHistory(TargetHistoryEntry(repo.newId(), profileId, t.id, Certificates.practiseAgainHistory(pack, t), HistoryOrigin.MANUAL, now, tzOffsetMin(now)))
    changed()
}

/** The caterpillar game's own picture, used for caterpillar certificates. */
private const val CATERPILLAR_ART = "game_caterpillar"

private fun dataUrl(name: String?): String? =
    name?.let { Media.imageBytes(it) }?.let { "data:image/webp;base64," + Base64.encodeToString(it, Base64.NO_WRAP) }

/** The prize's picture file: the vehicle's drawing, the caterpillar game's picture, or the trophy sticker. */
private fun prizeArt(c: Certificates.Certificate): String? = when (c.kind) {
    Certificates.Kind.VEHICLE -> c.picture
    Certificates.Kind.CATERPILLAR -> if (Media.has(CATERPILLAR_ART)) CATERPILLAR_ART else Media.assetName(c.picture)
    Certificates.Kind.ACHIEVED -> Media.assetName(c.picture)
}

/** The printable page, with the child's character and the prize drawn in. */
fun AppState.certificateHtml(appName: String, profile: Profile, c: Certificates.Certificate): String {
    val a = avatar(profile.avatarId)
    return Certificates.html(appName, profile.nickname, c, dataUrl(Media.assetName(a.emoji)), a.emoji, dataUrl(prizeArt(c)))
}

@Composable
private fun PrizePicture(c: Certificates.Certificate, size: Dp) {
    when (c.kind) {
        Certificates.Kind.VEHICLE -> if (Media.has(c.picture)) VehicleArt(c.picture, 0, Modifier.size(size)) else Picture(c.emoji, size)
        Certificates.Kind.CATERPILLAR -> if (Media.has(CATERPILLAR_ART)) Art(CATERPILLAR_ART, Modifier.size(size)) else Picture(c.picture, size)
        Certificates.Kind.ACHIEVED -> Picture(c.picture, size)
    }
}

@Composable
fun CertificatesScreen(app: AppState, profileId: String) {
    if (!app.adultUnlocked) { LaunchedEffect(Unit) { app.home() }; return }
    val v = app.version
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val list = remember(v) { app.certificates(profileId) }
    val first = WeeklySummary.firstName(profile.nickname)

    AdultScaffold("Certificates", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 40.dp)) {
            Help(trf("A certificate to print or share for each vehicle {first} unlocks, each caterpillar they finish and each sound you mark as achieved. It shows {first}'s first name, their character and the achievement.", "first" to first))
            if (list.isEmpty()) Text(
                "No certificates yet. The first one comes with $first's first vehicle, at ${VehicleRules.WORDS_EACH} words.",
                fontSize = 17.sp, color = Palette.ink, modifier = Modifier.padding(top = 12.dp),
            )
            for (c in list) CardBox(onClick = { app.go(Screen.Certificate(profileId, c.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrizePicture(c, 52.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(c.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                        MetaText(Certificates.longDate(c.day))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CertificateScreen(app: AppState, profileId: String, certId: String) {
    if (!app.adultUnlocked) { LaunchedEffect(Unit) { app.home() }; return }
    val v = app.version
    val context = LocalContext.current
    val profile = remember(v) { app.repo.profile(profileId) } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val c = remember(v) { app.certificates(profileId).firstOrNull { it.id == certId } } ?: run { LaunchedEffect(Unit) { app.back() }; return }
    val first = WeeklySummary.firstName(profile.nickname)
    val appName = context.getString(R.string.app_name)
    val file = Exporter.safeName(first) + "-certificate-" + c.day
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AdultScaffold("Certificate", onBack = { app.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 40.dp)) {
            CardBox {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Certificates.HEADING.uppercase(), fontSize = 16.sp, fontWeight = FontWeight.Black, color = Theme.brandDark, letterSpacing = 4.sp)
                    // The certificate itself is the child's, so it stays in English (Update Brief 4, 3.4).
                    Text("Well done, $first!", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Palette.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AvatarBubble(app.avatar(profile.avatarId), 96.dp)
                        Spacer(Modifier.width(24.dp))
                        PrizePicture(c, 96.dp)
                    }
                    Text(c.sentence(first), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink, textAlign = TextAlign.Center)
                    Text(Certificates.longDate(c.day), fontSize = 16.sp, color = Palette.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
            FlowRow(Modifier.padding(top = 8.dp)) {
                Button(onClick = { Exporter.print(context, app.certificateHtml(appName, profile, c), "Certificate", landscape = true) },
                    enabled = !busy, modifier = Modifier.padding(end = 8.dp, bottom = 8.dp).heightIn(min = 48.dp)) { Text(tr("Print")) }
                OutlinedButton(onClick = {
                    busy = true
                    Exporter.sharePdf(context, app.certificateHtml(appName, profile, c), "$file.pdf", title = "Share the certificate", landscape = true) { ok ->
                        busy = false
                        if (!ok) error = "The certificate couldn't be made. Try Print and choose \"Save as PDF\"."
                    }
                }, enabled = !busy, modifier = Modifier.padding(bottom = 8.dp).heightIn(min = 48.dp)) { Text(tr("Share as a PDF")) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            Help(trf("An A4 page, sideways. It shows {first}'s first name only.", "first" to first))
        }
    }
    error?.let { e -> AlertDialog(onDismissRequest = { error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { error = null }) { Text(tr("OK")) } }) }
}

/** On the child's profile: sounds marked as achieved, each with its certificate and "Practise again", and all certificates. */
@Composable
fun AchievedSection(app: AppState, profile: Profile, targets: List<Target>, onMessage: (String) -> Unit) {
    val achieved = targets.filter { it.status == TargetStatus.ACHIEVED }
    val v = app.version
    val count = remember(v) { app.certificates(profile.id).size }
    SectionTitle(trf("Achieved ({size})", "size" to achieved.size))
    if (achieved.isEmpty()) Help(trf("When {name} can say a sound well, open it and choose \"Mark this sound as achieved\". It moves here with all its practice kept, and you can make a certificate.", "name" to profile.nickname))
    for (t in achieved) CardBox {
        Text(ReportHtml.targetLabel(app.pack, t), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
        t.achievedAt?.let { MetaText("Achieved " + Certificates.longDate(Dates.localDay(it, app.tzOffsetMin(it)))) }
        Row(Modifier.padding(top = 4.dp)) {
            OutlinedButton(onClick = { app.go(Screen.Certificate(profile.id, "ach:${t.id}")) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Certificate")) }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                val blocked = app.practiseAgainBlocked(profile.id, t)
                if (blocked != null) onMessage(blocked) else app.practiseAgain(profile.id, t)
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Practise again")) }
        }
    }
    OutlinedButton(onClick = { app.go(Screen.Certificates(profile.id)) }, modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp)) {
        Text(if (count == 0) "Certificates" else "Certificates ($count)")
    }
}
