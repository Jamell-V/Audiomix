package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Audiomix: a single row of chips that are never cut off. They sit at their own size while
 * there is room; on a narrow screen or with large text the padding closes up first and then
 * the words get smaller, so every one stays whole and on the same line.
 */
@Composable
fun FitRow(
    labels: List<String>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    padding: Dp = 18.dp,
    /** Share out the whole width even when there is room to spare. */
    fill: Boolean = false,
    chip: @Composable (index: Int, size: Modifier, style: TextStyle) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    // In the app's own font, like the words round it.
    @Suppress("NAME_SHADOWING") val style = androidx.compose.material3.LocalTextStyle.current.merge(style)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val words = labels.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toFloat() }
        val all = words.sum()
        val count = labels.size
        val room: Float
        val side: Float
        val least: Float
        with(density) {
            room = maxWidth.toPx() - gap.toPx() * (count - 1)
            side = padding.toPx()
            least = 6.dp.toPx()
        }
        val natural = all + side * 2 * count
        val tight = fill || natural > room
        // A hair under, so rounding never costs the last letter.
        val scale = if (tight) ((room - least * 2 * count) / all).coerceAtMost(1f) * 0.98f else 1f
        val used = if (scale > 0.97f) 1f else scale
        val spare = if (tight) ((room - all * used) / count).coerceAtLeast(0f) else side * 2
        val words2 = if (used < 1f) style.copy(fontSize = style.fontSize * used, letterSpacing = 0.sp) else style
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            repeat(count) { i ->
                chip(i, Modifier.width(with(density) { (words[i] * used + spare).toInt().toDp() }), words2)
            }
        }
    }
}
