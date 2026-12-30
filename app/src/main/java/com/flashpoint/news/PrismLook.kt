package com.flashpoint.news

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** Audiomix: the app's blue, taken from the pictures you sent. */
val PrismViolet: Color get() = accentNow

/** Audiomix: the buttons' colour, set from Settings, Appearance. */
var accentNow by androidx.compose.runtime.mutableStateOf(Color(0xFF3B5BA8))

/** A button as in those pictures: soft blue-grey, and deep blue once chosen. */
@Composable
fun Modifier.prismChip(on: Boolean): Modifier {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val fill by animateColorAsState(
        if (on) PrismViolet else MaterialTheme.colorScheme.surfaceVariant,
        spring(stiffness = 500f), label = "chip",
    )
    return clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = if (on) 0f else 0.08f), CircleShape).background(glassFill(fill)).then(Modifier.glassPane(CircleShape))
}
