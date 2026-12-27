package com.music.bitchord.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Audiomix: things fade, rise and settle into place as they come into view. Drawn only; nothing is laid out again. */
@Composable
fun Modifier.appear(rise: Boolean = true): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(360, easing = FastOutSlowInEasing)) }
    return graphicsLayer {
        val v = p.value
        alpha = v
        if (rise) translationY = (1f - v) * 26.dp.toPx()
        val s = 0.95f + 0.05f * v
        scaleX = s
        scaleY = s
    }
}
