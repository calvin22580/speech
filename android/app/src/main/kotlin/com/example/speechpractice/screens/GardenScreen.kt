package com.example.speechpractice.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.AvatarFit
import com.example.speechpractice.core.Garden
import com.example.speechpractice.ui.*
import kotlinx.coroutines.delay

/*
 * Something that grows (Update Brief 4, 2.5). The garden is the last stop on the map's road. A new plant grows for every
 * 50 words and the garden friend gets bigger and gains things to wear. Nothing here ever shrinks, wilts or looks sad.
 */

/** What the map needs to draw the garden's place: whose friend it is and how far the garden has grown. */
data class GardenLook(val friend: String, val level: Int)

/** The garden friend at [size], wearing what the garden has brought it. It bobs gently unless [calm]. */
@Composable
fun GardenFriend(friend: String, level: Int, size: Dp, calm: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "friend")
    val bob by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val move = if (calm) 0f else bob
    Box(modifier.size(size).offset(y = size * (move * 0.015f)).clearAndSetSemantics {}) {
        Art("garden_$friend", Modifier.fillMaxSize())
        for (item in Garden.wearing(level)) {
            val spot = AvatarFit.spot(friend, item)
            val side = size * spot.width
            Art("item_$item", Modifier.align(Alignment.TopStart).offset(size * spot.x - side / 2, size * spot.y - side / 2).size(side).rotate(spot.tilt))
        }
    }
}

@Composable
fun GardenScreen(app: AppState, profileId: String) {
    val profile = remember { app.repo.profile(profileId) } ?: run { app.home(); return }
    val level = remember { app.gardenLevel(profileId) }
    val fresh = remember { Garden.newSince(app.repo.setting(Garden.seenKey(profileId))?.toIntOrNull(), level) }
    val calm = app.calm(profile)
    val friend = Garden.friend(profile.avatarId)
    // Newest first, so the plants that have just grown are in view.
    val plants = remember(level) { Garden.plants(level).withIndex().reversed() }
    LaunchedEffect(Unit) {
        app.applyVolumes(profile)
        app.repo.setSetting(Garden.seenKey(profileId), level.toString())
        app.voice.speak(when { level == 0 -> Garden.EMPTY; fresh > 0 -> Garden.GROWN; else -> Garden.LOOK })
    }

    Box(Modifier.fillMaxSize()) {
        WorldBackground(0, dim = 0.12f)
        val upright = isUpright()
        val header: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundButton("home", "Back to the map", { app.back() }, size = 56.dp)
                Text(Garden.NAME, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Theme.ink)
            }
        }
        val friendPart: @Composable (Modifier) -> Unit = { m ->
            BoxWithConstraints(m.panel().padding(12.dp), contentAlignment = Alignment.Center) {
                val most = minOf(maxWidth, maxHeight - 40.dp).coerceAtLeast(60.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(most), contentAlignment = Alignment.BottomCenter) {
                        GardenFriend(friend, level, most * Garden.scale(level), calm)
                    }
                    Text(if (level == 1) "1 plant" else "$level plants", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        val bedPart: @Composable (Modifier) -> Unit = { m ->
            Box(m.background(Color(0xFF9BD67E).copy(alpha = 0.92f), RoundedCornerShape(28.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
                if (level == 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Art(Garden.SEED, Modifier.size(96.dp))
                    Text(Garden.EMPTY, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp).background(Color.White.copy(alpha = 0.9f), CircleShape).padding(horizontal = 16.dp, vertical = 6.dp))
                } else LazyVerticalGrid(GridCells.Adaptive(72.dp), Modifier.fillMaxSize().semantics { contentDescription = "Your garden: $level plants" }) {
                    items(plants, key = { it.index }) { (i, name) ->
                        val grows = !calm && i >= level - fresh
                        val s = remember { Animatable(if (grows) 0f else 1f) }
                        LaunchedEffect(Unit) {
                            if (grows) { delay(350L + (level - 1 - i).coerceAtMost(8) * 160L); s.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
                        }
                        Art(name, Modifier.padding(4.dp).size(64.dp).graphicsLayer { scaleX = s.value; scaleY = s.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) })
                    }
                }
            }
        }
        val frame = Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)
        if (upright) Column(frame, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            header()
            friendPart(Modifier.fillMaxWidth().weight(0.42f))
            bedPart(Modifier.fillMaxWidth().weight(0.58f))
        } else Column(frame, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            header()
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                friendPart(Modifier.fillMaxHeight().weight(0.38f))
                bedPart(Modifier.fillMaxHeight().weight(0.62f))
            }
        }
    }
}
