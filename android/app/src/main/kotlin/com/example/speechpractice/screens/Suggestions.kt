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
 * behind the adult gate and is never shown to a child. Today: the new words check, offered after every 5 practice
 * sessions on a target.
 */
@Composable
fun SuggestionCards(app: AppState, profiles: List<Profile>) {
    val v = app.version
    val due = remember(v, profiles) { dueChecks(app, profiles.filter { it.archivedAt == null }) }
    if (due.isEmpty()) return
    SectionTitle("Suggestions")
    for ((p, t) in due) CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(app.avatar(p.avatarId), 44.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("New words check for ${p.nickname}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                MetaText(ReportHtml.targetLabel(app.pack, t))
            }
        }
        Help(
            "${p.nickname} has had ${NewWordsCheck.SESSIONS_BETWEEN} practice sessions on this sound since the last check. " +
                "A short check with words ${p.nickname} hasn't practised in the app shows how the sound is carrying over into new words. " +
                "It takes about two minutes and is kept separate from practice scores.",
        )
        Row {
            Button(onClick = { app.go(Screen.CheckWords(p.id, t.id)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Start the check") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                app.repo.setSetting(NewWordsCheck.skipKey(t.id), System.currentTimeMillis().toString())
                app.changed()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip for now") }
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
