package com.music.bitchord.beta

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import com.music.bitchord.R
import com.music.bitchord.ui.GlassLook
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalTextApi::class)
private val nameFace = FontFamily(Font(R.font.prism_fraunces, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))))

/** A raised surface: a soft shadow, a little light from above and a hairline edge. */
@Composable
internal fun Modifier.premium(shape: Shape): Modifier {
    val cs = MaterialTheme.colorScheme
    val light = cs.background.luminance() > 0.5f
    val top = if (light) Color.White else lerp(cs.surface, Color.White, 0.07f)
    val solid = GlassLook.level == 0
    return this
        .then(if (solid || light) Modifier.shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f)) else Modifier)
        .clip(shape)
        // Solid under the shadow on light pages, so it never shows through.
        .background(Brush.verticalGradient(listOf(if (solid || light) top else glassFill(top), if (solid || light) cs.surface else glassFill(cs.surface))))
        .glassPane(shape, if (light) 1f else 0.35f)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (light) 0.9f else 0.18f), cs.onSurface.copy(alpha = 0.07f))), shape)
}

/** The main button: a pill filled with the chosen colour. */
@Composable
internal fun PillButton(text: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(CircleShape)
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(cs.primary, androidx.compose.ui.graphics.Color.White, 0.12f), cs.primary)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = cs.onPrimary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 14.sp) }
}

/** The top of a page: buttons to each side, and between them the name, or with no name just [under]. */
@Composable
internal fun Masthead(title: String, under: String, left: @Composable RowScope.() -> Unit, right: @Composable RowScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    // Sized in dp, so a large system font never pushes the name under the buttons.
    val size = with(LocalDensity.current) { 27.dp.toSp() }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).heightIn(min = 52.dp)) {
        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(8.dp), content = left)
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            if (title.isNotEmpty()) Text(title, fontFamily = nameFace, fontSize = size, color = cs.onBackground, maxLines = 1, softWrap = false)
            // Kept clear of the two buttons on each side; a long line wraps.
            if (under.isNotEmpty()) Text(under, fontSize = 13.sp, fontWeight = FontWeight.Light, color = cs.onSurfaceVariant, maxLines = 2, textAlign = TextAlign.Center,
                // With no name above it, the line sits lower, clear of the camera notch.
                modifier = Modifier.padding(start = 100.dp, end = 100.dp, top = if (title.isEmpty()) 12.dp else 0.dp))
        }
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp), content = right)
    }
}
