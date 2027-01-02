package com.music.bitchord.ui

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.composed
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize

/** Audiomix: the screen-sized picture of Prism's background, made by the app. */
object PrismPage {
    var picture by mutableStateOf<ImageBitmap?>(null)
}

/** Settings → Appearance → Background: 1 plain, 2 soft glow, 3 grainy. 0 is an install that never chose. */
fun pageChoice(stored: Int): Int =
    if (stored > 0) stored.coerceAtMost(3) else if (GlassLook.plain || GlassLook.level == 0) 1 else 2

/**
 * The chosen background, laid out over the whole screen. [at] is where the caller sits on it, so
 * every page, bar and layer paints the same picture and no edge shows between them.
 */
fun DrawScope.pageFloor(fallback: Color, stored: Int, accent: Color, at: Offset, screen: IntSize) {
    drawRect(fallback)
    val choice = pageChoice(stored)
    if (choice < 2) return
    val wide = if (screen.width > 0) screen.width.toFloat() else size.width
    val tall = if (screen.height > 0) screen.height.toFloat() else size.height
    // Drawn once and then only copied: several layers wear it, on every frame of a scroll.
    clipRect { drawImage(floorPicture(choice, accent, wide.toInt(), tall.toInt()), topLeft = Offset(-at.x, -at.y)) }
}

private var floorKey: List<Any>? = null
private var floorImage: ImageBitmap? = null

private fun DrawScope.floorPicture(choice: Int, accent: Color, wide: Int, tall: Int): ImageBitmap {
    val key = listOf(choice, accent, wide, tall)
    floorImage?.let { if (key == floorKey) return it }
    val picture = ImageBitmap(wide.coerceAtLeast(1), tall.coerceAtLeast(1))
    CanvasDrawScope().draw(this, layoutDirection, Canvas(picture), Size(wide.toFloat(), tall.toFloat())) {
        softPools(accent)
        if (choice == 3) drawRect(grainBrush(0.04f, speck = 1, seed = 7))
    }
    floorKey = key
    floorImage = picture
    return picture
}

/** A page's floor: the chosen background over [fallback]. */
fun Modifier.prismPage(fallback: Color): Modifier = composed {
    val choice by Customize.pageBackground.collectAsState()
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val screen = LocalWindowInfo.current.containerSize
    var at by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { at = it.positionInWindow() }.clipToBounds().drawBehind {
        pageFloor(fallback, choice, accent, at, screen)
    }
}

/** Soft, blurred pools of the chosen colour. */
private fun DrawScope.softPools(colour: Color) {
    fun pool(x: Float, y: Float, r: Float, a: Float) {
        val at = Offset(size.width * x, size.height * y)
        val radius = size.width * r
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = a), colour.copy(alpha = 0f)), center = at, radius = radius), radius, at)
    }
    pool(0.05f, 0.08f, 0.95f, 0.12f)
    pool(1.0f, 0.44f, 0.85f, 0.08f)
    pool(0.15f, 0.88f, 1.0f, 0.10f)
}
