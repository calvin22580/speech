package com.example.speechpractice.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.example.speechpractice.core.CalmMode

/**
 * Calm mode's softer colours (Update Brief 4, 2.9): the child's screens with the colours turned down. Android 12 and
 * later take the colour out evenly; Android 10 and 11 lay a light cream wash over the screen instead. Taps go through.
 */
fun Modifier.calmColours(on: Boolean): Modifier = when {
    !on -> this
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> graphicsLayer {
        renderEffect = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(CalmMode.SATURATION) })).asComposeRenderEffect()
    }
    else -> drawWithContent { drawContent(); drawRect(Color(0xFFFFFBF2).copy(alpha = 0.28f)) }
}
