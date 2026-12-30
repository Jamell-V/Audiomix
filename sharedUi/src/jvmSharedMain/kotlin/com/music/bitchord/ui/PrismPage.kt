package com.music.bitchord.ui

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
    var at by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { at = it.positionInWindow() }.clipToBounds().drawBehind {
        drawRect(fallback)
        val wide = if (screen.width > 0) screen.width.toFloat() else size.width
        val tall = if (screen.height > 0) screen.height.toFloat() else size.height
        inset(-at.x, -at.y, size.width + at.x - wide, size.height + at.y - tall) {
            if (!GlassLook.plain) PrismPage.picture?.let { drawImage(it) }
            glassGlows()
        }
    }
}
