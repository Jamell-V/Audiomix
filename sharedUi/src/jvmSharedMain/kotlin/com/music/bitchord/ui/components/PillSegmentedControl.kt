package com.music.bitchord.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * Audiomix: "pick one of these" as separate Prism chips, each its own button, all whole
 * and on one row.
 */
@Composable
fun PillSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Choices shown but not offered: dimmed, taps ignored. */
    disabled: Set<Int> = emptySet(),
) {
    val haptics = LocalHapticFeedback.current
    val ink = MaterialTheme.colorScheme.onBackground
    FitRow(options, MaterialTheme.typography.labelLarge, modifier) { i, size, style ->
        val on = i == selectedIndex
        val off = !enabled || i in disabled
        Box(
            size.height(36.dp).prismChip(on)
                .clickable(enabled = !off) {
                    if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(i)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(options[i], style = style, color = if (off) ink.copy(alpha = 0.35f) else if (on) Color.White else ink, maxLines = 1, softWrap = false)
        }
    }
}
