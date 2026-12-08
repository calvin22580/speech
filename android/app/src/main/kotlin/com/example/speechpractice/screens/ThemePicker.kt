package com.example.speechpractice.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.speechpractice.AppState
import com.example.speechpractice.core.Profile
import com.example.speechpractice.core.Themes
import com.example.speechpractice.ui.*

/**
 * The theme picker on the child's profile page (Update Brief 4, 2.6), behind the grown-up gate. Big picture tiles, so a
 * child can choose with the grown-up. Saved at once; changing it never touches progress, stickers or what is worn.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemePicker(app: AppState, profile: Profile) {
    val themes = remember { Themes.all(app.pack) }
    if (themes.isEmpty()) return
    fun pick(id: String?) {
        if (id == profile.theme) return
        app.repo.saveProfile(profile.copy(theme = id))
        app.changed()
    }
    SectionTitle("Favourite theme")
    Help(trf("{name} can choose with you. The theme adds its own dress-up items and pictures on the map, and words that fit the theme come up first in games. It never adds words outside the sounds you chose.", "name" to profile.nickname))
    FlowRow {
        ThemeTile("None", null, profile.theme == null) { pick(null) }
        for (t in themes) ThemeTile(t.name, Themes.picture(t), profile.theme == t.id) { pick(t.id) }
    }
}

@Composable
private fun ThemeTile(name: String, picture: String?, chosen: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.padding(4.dp).width(96.dp).clip(shape)
            .background(if (chosen) Palette.accent.copy(alpha = 0.25f) else Color.White, shape)
            .border(if (chosen) 4.dp else 1.dp, if (chosen) Palette.primary else Theme.line, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name; selected = chosen }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            if (picture != null) Art(picture, Modifier.fillMaxSize())
            else Icon(iconFor("close"), contentDescription = null, tint = Palette.muted, modifier = Modifier.size(32.dp))
        }
        Text(name, fontSize = 15.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, color = Palette.ink,
            textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}
