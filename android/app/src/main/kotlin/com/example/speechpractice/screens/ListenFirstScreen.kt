package com.example.speechpractice.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.ListenFirst
import com.example.speechpractice.core.PackItem
import com.example.speechpractice.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Listen first (Update Brief 4, 2.8): before a talking game, for a target with "Listen first" on, the bird says 10 to 15
 * words with the sound while their pictures float slowly past. The child just listens: nothing is scored, recorded or
 * rewarded, and there is nothing to tap. A grown-up can skip it. Mirrors ListenFirstScreen.swift.
 */

private const val INTRO_MS = 2200L
private const val OUTRO_MS = 1800L

/** Full screen, before the game starts. The game waits underneath until the words are done or skipped. */
@Composable
fun ListenFirstOverlay(app: AppState, words: List<PackItem>, calm: Boolean, onDone: () -> Unit) {
    // Which word is being said: -1 before the first, words.size once they are all said.
    var index by remember { mutableIntStateOf(-1) }
    // Time since the start, in words: the pictures ride along on it, each reaching the middle as it is said.
    val clock = remember { Animatable(-INTRO_MS.toFloat() / ListenFirst.WORD_MS) }
    LaunchedEffect(Unit) {
        if (!calm) launch {
            val total = INTRO_MS + words.size * ListenFirst.WORD_MS + OUTRO_MS
            clock.animateTo(clock.value + total.toFloat() / ListenFirst.WORD_MS, tween(total.toInt(), easing = LinearEasing))
        }
        app.voice.speak(ListenFirst.INTRO)
        delay(INTRO_MS)
        for (i in words.indices) {
            index = i
            app.voice.speak(words[i].text)
            delay(ListenFirst.WORD_MS)
        }
        index = words.size
        app.voice.speak(ListenFirst.OUTRO)
        delay(OUTRO_MS)
        onDone()
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Theme.cream).pointerInput(Unit) { detectTapGestures { } }) {
        val upright = maxHeight > maxWidth
        val pic = if (upright) minOf(maxWidth * 0.5f, maxHeight * 0.3f, 240.dp) else minOf(maxHeight * 0.42f, maxWidth * 0.26f, 240.dp)
        val gap = pic * 1.35f
        val reach = maxWidth / 2 + pic
        // The pictures: in Calm mode only the word being said, still; otherwise a slow parade from right to left.
        Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            words.forEachIndexed { i, item -> key(i) {
                val ahead = i - clock.value
                val seen = if (calm) i == index else gap * kotlin.math.abs(ahead) < reach
                if (seen) {
                    val focus by animateFloatAsState(if (i == index) 1f else 0.78f, tween(if (calm) 600 else 400), label = "focus")
                    val x = if (calm) 0.dp else gap * ahead
                    val bob = if (calm) 0.dp else 8.dp * kotlin.math.sin((clock.value + i) * 1.6f)
                    Column(
                        Modifier.align(Alignment.Center).offset(x = x, y = bob - pic * 0.08f).scale(focus).alpha(if (i == index) 1f else 0.7f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PictureCard(item.image, pic)
                        Text(item.text, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Theme.ink, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            } }
        }
        Column(Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Listen first", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Theme.ink)
            Text("Just listen", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Theme.inkSoft)
        }
        Pip("listen", if (upright) 96.dp else 110.dp, calm, Modifier.align(Alignment.BottomStart).systemBarsPadding().padding(16.dp))
        OutlinedButton(
            onClick = { app.voice.stop(); onDone() },
            modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(12.dp).heightIn(min = 48.dp),
        ) { Text("Skip (grown-ups)", fontSize = 16.sp) }
    }
}
