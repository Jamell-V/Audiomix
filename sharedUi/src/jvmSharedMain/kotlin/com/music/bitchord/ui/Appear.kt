package com.music.bitchord.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp

/** Audiomix: things fade, rise and settle into place when they reach the screen, not before. */
@Composable
fun Modifier.appear(rise: Boolean = true): Modifier {
    val p = remember { Animatable(0f) }
    var seen by remember { mutableStateOf(false) }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(seen) { if (seen) p.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
    // Something never laid on a screen (a picture being made) is shown all the same.
    LaunchedEffect(Unit) { delay(1200); if (!placed) seen = true }
    // Once it has arrived it costs nothing while scrolling.
    val done by remember { derivedStateOf { p.value >= 1f } }
    if (done) return this
    return onGloballyPositioned {
        placed = true
        if (!seen && it.positionInRoot().y < it.findRootCoordinates().size.height - 8) seen = true
    }.graphicsLayer {
        val v = p.value
        alpha = v
        if (rise) translationY = (1f - v) * 44.dp.toPx()
        val s = 0.93f + 0.07f * v
        scaleX = s
        scaleY = s
    }
}

/** Content melts away under the top edge once it has been scrolled, as it does in Your Library. */
fun Modifier.softTop(state: ScrollableState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (state.canScrollBackward) {
            val to = 44.dp.toPx()
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = to),
                size = Size(size.width, to), blendMode = BlendMode.DstIn,
            )
        }
    }
