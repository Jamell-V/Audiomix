package com.music.bitchord.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** The app's switch: Material 3's own, with a tick in the thumb while it is on. */
@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors? = null,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        thumbContent = thumbContent ?: if (checked) {
            { Icon(com.music.bitchord.ui.icons.PrismGlyphs.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else {
            null
        },
        enabled = enabled,
        colors = colors ?: SwitchDefaults.colors(
            // Audiomix: the chosen Material colour.
            checkedTrackColor = androidx.compose.ui.graphics.lerp(accentNow, Color.White, 0.2f),
            checkedThumbColor = Color.White,
            checkedIconColor = accentNow,
        ),
    )
}
