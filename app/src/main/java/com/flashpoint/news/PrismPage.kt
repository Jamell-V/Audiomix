package com.flashpoint.news

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.composed
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Audiomix: the screen-sized picture of Prism's background, made by the app. */
object PrismPage {
    var picture by mutableStateOf<ImageBitmap?>(null)
}

/**
 * A page's floor: Prism's background where there is one, else [fallback]. It is always painted as
 * part of the whole screen, so a strip pinned at the top carries on the page behind it with no edge.
 */
fun Modifier.prismPage(fallback: Color): Modifier = composed {
    val screen = LocalWindowInfo.current.containerSize
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    var at by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { at = it.positionInWindow() }.clipToBounds().drawBehind {
        drawRect(fallback)
        val wide = if (screen.width > 0) screen.width.toFloat() else size.width
        val tall = if (screen.height > 0) screen.height.toFloat() else size.height
        inset(-at.x, -at.y, size.width + at.x - wide, size.height + at.y - tall) {
            PrismPage.picture?.let { drawImage(it) }
            if (fallback == Color.Black) return@inset
            if (Look.background > 0) glows(accent)
            if (Look.background == 2) drawRect(grain, alpha = 0.55f)
        }
    }
}

/** Soft, blurred pools of the chosen colour, for the glass to show. */
private fun DrawScope.glows(colour: Color) {
    fun pool(x: Float, y: Float, r: Float, a: Float) {
        val at = Offset(size.width * x, size.height * y)
        val radius = size.width * r
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = a), colour.copy(alpha = 0f)), center = at, radius = radius), radius, at)
    }
    pool(0.05f, 0.08f, 0.95f, 0.26f)
    pool(1.0f, 0.44f, 0.85f, 0.18f)
    pool(0.15f, 0.88f, 1.0f, 0.22f)
}

/** Fine film grain: one small square of specks, repeated. */
private val grain by lazy {
    val side = 160
    val random = java.util.Random(7)
    val pixels = IntArray(side * side) {
        val tone = if (random.nextBoolean()) 0xFFFFFF else 0x000000
        (random.nextInt(34) shl 24) or tone
    }
    val tile = android.graphics.Bitmap.createBitmap(pixels, side, side, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}
