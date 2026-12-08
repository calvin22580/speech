package com.example.speechpractice.screens

import androidx.compose.foundation.layout.*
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

/**
 * Cards at the top of the grown-ups' home screen with things the app suggests doing next (Update Brief 4). This area sits
 * behind the adult gate and is never shown to a child: "Ready for the next step?" when a sound may be ready to move up a
 * level, and the new words check, offered after every 5 practice sessions on a target.
 */
@Composable
fun SuggestionCards(app: AppState, profiles: List<Profile>) {
    val v = app.version
    val live = profiles.filter { it.archivedAt == null }
    val hints = remember(v, profiles) { nextStepHints(app, live) }
    val due = remember(v, profiles) { dueChecks(app, live) }
    if (hints.isEmpty() && due.isEmpty()) return
    SectionTitle("Suggestions")
    for ((p, h) in hints) NextStepCard(app, p, h)
    for ((p, t) in due) CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(app.avatar(p.avatarId), 44.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(trf("New words check for {name}", "name" to p.nickname), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                MetaText(ReportHtml.targetLabel(app.pack, t))
            }
        }
        Help(
            "${p.nickname} has had ${NewWordsCheck.SESSIONS_BETWEEN} practice sessions on this sound since the last check. " +
                "A short check with words ${p.nickname} hasn't practised in the app shows how the sound is carrying over into new words. " +
                "It takes about two minutes and is kept separate from practice scores.",
        )
        Row {
            Button(onClick = { app.go(Screen.CheckWords(p.id, t.id)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Start the check")) }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                app.repo.setSetting(NewWordsCheck.skipKey(t.id), System.currentTimeMillis().toString())
                app.changed()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Skip for now")) }
        }
    }
}

/** "Ready for the next step?": the grown-up decides. The level only changes if they press the move button and confirm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextStepCard(app: AppState, p: Profile, h: NextStep.Hint) {
    var confirm by remember(h.target.id) { mutableStateOf(false) }
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(app.avatar(p.avatarId), 44.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tr("Ready for the next step?"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                MetaText(ReportHtml.targetLabel(app.pack, h.target))
            }
        }
        Text(h.text, fontSize = 16.sp, modifier = Modifier.padding(vertical = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { confirm = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(h.move) }
            OutlinedButton(onClick = {
                app.repo.setSetting(NextStep.notYetKey(h.target.id), System.currentTimeMillis().toString())
                app.changed()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(h.notYet) }
            TextButton(onClick = {
                app.repo.setSetting(NextStep.laterKey(h.target.id), app.today())
                app.changed()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(h.later) }
        }
    }
    if (confirm) {
        val next = NextStep.levelName(app.pack, h.next)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("${h.move}?") },
            text = {
                Text(
                    "${WeeklySummary.targetName(app.pack, h.target)} will be practised as $next from the next game. " +
                        "Everything practised so far stays in Progress. You can change the level again at any time under Sounds – Production in ${p.nickname}'s profile.",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; app.moveToNextLevel(p, h) }) { Text(tr("Move")) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Cancel")) } },
        )
    }
}

private fun nextStepHints(app: AppState, profiles: List<Profile>): List<Pair<Profile, NextStep.Hint>> {
    val rule = NextStep.rule(app.pack, app.repo.setting(AdultSettings.NEXT_STEP))
    val today = app.today()
    return profiles.flatMap { p ->
        val targets = app.repo.targets(p.id).filter { it.active && it.status == TargetStatus.ACTIVE }
        if (targets.isEmpty()) return@flatMap emptyList()
        val trials = app.repo.trials(p.id)
        targets.mapNotNull { t ->
            NextStep.hint(
                app.pack, p.nickname, t, trials, rule,
                notYetAt = app.repo.setting(NextStep.notYetKey(t.id))?.toLongOrNull(),
                laterDay = app.repo.setting(NextStep.laterKey(t.id)), today = today,
            )?.let { p to it }
        }
    }
}

private fun dueChecks(app: AppState, profiles: List<Profile>): List<Pair<Profile, Target>> = profiles.flatMap { p ->
    val targets = app.repo.targets(p.id).filter { it.active && it.status == TargetStatus.ACTIVE && NewWordsCheck.available(app.pack, it) }
    if (targets.isEmpty()) return@flatMap emptyList()
    val trials = app.repo.trials(p.id)
    val checks = app.repo.checkResults(p.id)
    targets.filter { t -> NewWordsCheck.due(app.pack, t, trials, checks, app.repo.setting(NewWordsCheck.skipKey(t.id))?.toLongOrNull()) }.map { p to it }
}
