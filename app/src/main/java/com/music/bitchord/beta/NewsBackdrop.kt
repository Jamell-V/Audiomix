package com.music.bitchord.beta

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.music.bitchord.ui.prismPage

/** What lies behind a News page: Audiomix's own, or the one chosen for News. */
@Composable
internal fun newsPage(color: Color): Modifier {
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val choice = NewsLook.background
    return when {
        choice == 0 && NewsLook.paper == 0 -> Modifier.prismPage(color)
        choice <= 1 -> Modifier.background(color)
        else -> Modifier.background(color).drawBehind {
            glows(accent)
            if (choice == 3) drawRect(grain, alpha = 0.55f)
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
