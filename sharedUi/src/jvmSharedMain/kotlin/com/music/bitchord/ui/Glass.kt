package com.music.bitchord.ui

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.accentNow

/** Audiomix: the chosen glass for the whole app. 0 off, 1 clear, 2 frosted, 3 liquid. */
object GlassLook {
    var level by mutableStateOf(0)
    /** The Black theme: pages are plain black, with no glows or pictures on them. */
    var black by mutableStateOf(false)
    /** The System theme: the same, plain white. */
    var white by mutableStateOf(false)
    val plain: Boolean get() = black || white
}

/** How solid a card's own colour stays on glass. */
fun glassFill(base: Color): Color = when (GlassLook.level) {
    1 -> base.copy(alpha = base.alpha * 0.38f)
    2 -> base.copy(alpha = base.alpha * 0.66f)
    3 -> base.copy(alpha = base.alpha * 0.50f)
    else -> base
}

/**
 * The light on a pane: a sheen under what the card holds and a bright rim round it. Put after the
 * card's background. Does nothing with glass off.
 */
fun Modifier.glassPane(shape: Shape, strength: Float = 1f): Modifier = drawWithCache {
    val level = GlassLook.level
    if (level == 0) return@drawWithCache onDrawWithContent { drawContent() }
    val outline = shape.createOutline(size, layoutDirection, this)
    val sheen = when (level) {
        1 -> listOf(0.16f, 0.02f, 0.06f)
        2 -> listOf(0.22f, 0.14f, 0.16f)
        else -> listOf(0.40f, 0.03f, 0.18f)
    }
    val fill = Brush.linearGradient(
        0f to Color.White.copy(alpha = sheen[0] * strength),
        0.5f to Color.White.copy(alpha = sheen[1] * strength),
        1f to Color.White.copy(alpha = sheen[2] * strength),
        start = Offset.Zero, end = Offset(size.width, size.height),
    )
    val edge = when (level) { 1 -> 0.55f; 2 -> 0.40f; else -> 0.85f }
    val rimLight = Brush.linearGradient(
        0f to Color.White.copy(alpha = edge),
        0.45f to Color.White.copy(alpha = 0.06f),
        1f to accentNow.copy(alpha = edge * 0.45f),
        start = Offset.Zero, end = Offset(size.width, size.height),
    )
    val line = Stroke(if (level == 3) 1.6.dp.toPx() else 1.dp.toPx())
    onDrawWithContent {
        drawOutline(outline, fill)
        drawContent()
        drawOutline(outline, rimLight, style = line)
    }
}

/** The same light laid over a picture, so cards filled with art are glass too. Does nothing with glass off. */
fun Modifier.glassOver(shape: Shape, rim: Boolean = true): Modifier = drawWithCache {
    val level = GlassLook.level
    if (level == 0) return@drawWithCache onDrawWithContent { drawContent() }
    val outline = shape.createOutline(size, layoutDirection, this)
    val shine = when (level) { 1 -> 0.20f; 2 -> 0.26f; else -> 0.34f }
    val fill = Brush.linearGradient(
        0f to Color.White.copy(alpha = shine),
        0.45f to Color.White.copy(alpha = if (level == 2) 0.10f else 0.02f),
        1f to Color.White.copy(alpha = shine * 0.4f),
        start = Offset.Zero, end = Offset(size.width, size.height),
    )
    val rimLight = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.7f),
        0.45f to Color.White.copy(alpha = 0.08f),
        1f to Color.White.copy(alpha = 0.35f),
        start = Offset.Zero, end = Offset(size.width, size.height),
    )
    val line = Stroke(1.dp.toPx())
    onDrawWithContent {
        drawContent()
        drawOutline(outline, fill)
        if (rim) drawOutline(outline, rimLight, style = line)
    }
}

/**
 * A barely-there shadow that lifts a card off the page. Drawn only outside the card, so a see-through
 * (glass) card is not dirtied by it. Put before the clip.
 */
fun Modifier.softRaise(shape: Shape): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val card = Path().apply { addOutline(outline) }
    val corner = when (outline) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
        else -> 0f
    }
    clipPath(card, ClipOp.Difference) {
        // Two hair-thin rings, 2 dp at the widest, so shadows never meet between two tiles.
        for (i in 1..2) {
            val spread = i.dp.toPx()
            drawRoundRect(
                Color.Black.copy(alpha = 0.007f),
                topLeft = Offset(-spread, -spread + 0.5.dp.toPx()),
                size = Size(size.width + spread * 2, size.height + spread * 2),
                cornerRadius = CornerRadius(corner + spread),
            )
        }
    }
}

/** Soft pools of the Material colour on the page, so there is something for the glass to show. */
fun DrawScope.glassGlows() {
    val level = GlassLook.level
    if (level == 0 || GlassLook.plain) return
    val strength = if (level == 2) 0.20f else 0.28f
    fun pool(x: Float, y: Float, r: Float, a: Float) {
        val at = Offset(size.width * x, size.height * y)
        val radius = size.width * r
        drawCircle(
            Brush.radialGradient(listOf(accentNow.copy(alpha = a), accentNow.copy(alpha = 0f)), center = at, radius = radius),
            radius, at,
        )
    }
    pool(0.05f, 0.10f, 0.85f, strength)
    pool(1.0f, 0.42f, 0.80f, strength * 0.75f)
    pool(0.15f, 0.82f, 0.95f, strength * 0.9f)
}
