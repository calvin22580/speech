package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.FirstThen
import com.example.speechpractice.core.Games
import com.example.speechpractice.core.Profile
import com.example.speechpractice.ui.*

/*
 * The "First, then" board (Update Brief 4, 2.9), switched on per child: before a game it shows the game first and then
 * the reward ("First: Rocket Builder, Then: sticker"), and the reward screen shows both parts ticked. The reward pictured
 * is the real sticker the game will give, or stars once today's stickers are used up, so it is never a surprise.
 */

/** Full screen, before the game starts. The game waits underneath until "Let's go!". */
@Composable
fun FirstThenBoard(app: AppState, gameId: String, profile: Profile, onGo: () -> Unit) {
    val sticker = remember { FirstThen.nextSticker(app.pack, app.repo.rewards(profile.id), app.today()) }
    val prize = if (sticker != null) FirstThen.Prize.STICKER else FirstThen.Prize.STARS
    val game = Games.names[gameId] ?: "the game"
    LaunchedEffect(Unit) { app.voice.speak(FirstThen.spoken(game, prize)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Theme.cream).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        val upright = maxHeight > maxWidth
        val pic = if (upright) minOf(maxWidth * 0.42f, maxHeight * 0.2f, 190.dp) else minOf(maxHeight * 0.36f, maxWidth * 0.22f, 190.dp)
        Column(Modifier.systemBarsPadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FirstThenParts(gameId, game, sticker, prize, firstDone = false, thenDone = false, pic = pic, stacked = upright)
            Spacer(Modifier.height(if (upright) 20.dp else 12.dp))
            BigButton("Let's go!", "ic:play", onGo, color = Theme.brand, height = 64.dp)
        }
    }
}

/** The two parts side by side (or one above the other when upright), each with a tick once done. */
@Composable
fun FirstThenParts(gameId: String, game: String, sticker: String?, prize: FirstThen.Prize, firstDone: Boolean, thenDone: Boolean, pic: Dp, stacked: Boolean, compact: Boolean = false) {
    val first: @Composable () -> Unit = {
        Part(FirstThen.FIRST, game, firstDone, pic, compact) { Art("game_$gameId", Modifier.size(pic).clip(RoundedCornerShape(pic * 0.18f))) }
    }
    val then: @Composable () -> Unit = {
        Part(FirstThen.THEN, FirstThen.name(prize), thenDone, pic, compact) { if (sticker != null) StickerView(sticker, pic) else Star(pic) }
    }
    if (stacked) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        first()
        Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(36.dp))
        then()
    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        first()
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = Theme.inkSoft, modifier = Modifier.size(if (compact) 24.dp else 44.dp))
        then()
    }
}

@Composable
private fun Part(heading: String, label: String, done: Boolean, pic: Dp, compact: Boolean, picture: @Composable () -> Unit) {
    Column(
        Modifier.card(if (compact) 16.dp else 26.dp).padding(horizontal = if (compact) 8.dp else 16.dp, vertical = if (compact) 4.dp else 10.dp)
            .semantics { contentDescription = "$heading: $label" + if (done) ", done" else "" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(heading, fontSize = if (compact) 14.sp else 24.sp, fontWeight = FontWeight.Black, color = Theme.ink)
        Box(Modifier.padding(vertical = if (compact) 2.dp else 6.dp)) {
            picture()
            if (done) Tick(if (compact) 24.dp else 40.dp, Modifier.align(Alignment.TopEnd).offset(x = if (compact) 6.dp else 10.dp, y = if (compact) (-6).dp else (-10).dp))
        }
        if (!compact) Text(label, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.widthIn(max = pic + 24.dp))
    }
}

@Composable
private fun Tick(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(Theme.brand, CircleShape).border(size * 0.075f, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.7f))
    }
}

/** On the reward screen: a small board in the corner with both parts ticked. */
@Composable
fun FirstThenDone(gameId: String, sticker: String?, thenDone: Boolean, modifier: Modifier = Modifier) {
    val game = Games.names[gameId] ?: "the game"
    Box(modifier.panel(18.dp).padding(6.dp)) {
        FirstThenParts(gameId, game, sticker, FirstThen.got(sticker), firstDone = true, thenDone = thenDone, pic = 44.dp, stacked = false, compact = true)
    }
}
