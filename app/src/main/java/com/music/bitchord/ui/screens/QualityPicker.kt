package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.sources.SourceRegistry

private class Tier(val quality: AudioQuality, val badge: String, val title: String, val text: String, val data: String)

private val TIERS = listOf(
    Tier(AudioQuality.LOSSLESS, "FLAC", "Hi-Res & Lossless", "Studio FLAC, up to 24-bit, from your add-ons or your own server. Any other song plays in the best quality found.", "300 MB an hour or more"),
    Tier(AudioQuality.HIGH, "320", "High", "Up to 320 kbps when an add-on or JioSaavn has the song. Otherwise the best YouTube has.", "About 144 MB an hour"),
    Tier(AudioQuality.MEDIUM, "OPUS", "Medium", "The best YouTube has, about 170 kbps. No add-on needed.", "About 77 MB an hour"),
    Tier(AudioQuality.LOW, "64", "Data saver", "About 64 kbps. Starts fastest and uses the least data.", "About 29 MB an hour"),
)

/** Audiomix: the quality to stream at, one card each, with the way to FLAC underneath. */
@Composable
internal fun QualityPicker(selected: AudioQuality, connection: String, onSources: () -> Unit, onSelect: (AudioQuality) -> Unit) {
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val connected = configs.count { it.kind.isUserAdded && it.enabled && it.isComplete }
    val accent = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onBackground
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TIERS.forEach { tier ->
            val on = tier.quality == selected
            Row(
                Modifier.fillMaxWidth().clip(shape)
                    .background(if (on) accent.copy(alpha = 0.14f) else ink.copy(alpha = 0.05f))
                    .border(if (on) 1.5.dp else 1.dp, if (on) accent else ink.copy(alpha = 0.08f), shape)
                    .clickable { onSelect(tier.quality) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(if (on) accent else ink.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tier.badge, color = if (on) MaterialTheme.colorScheme.onPrimary else ink, fontSize = 13.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(tier.title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(tier.text, color = soft, fontSize = 13.sp, lineHeight = 18.sp)
                    Text(tier.data, color = soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (on) accent else ink.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
                    if (on) Box(Modifier.size(9.dp).clip(CircleShape).background(accent))
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(shape).background(ink.copy(alpha = 0.05f)).clickable(onClick = onSources).padding(16.dp),
        ) {
            Text("Add-ons for FLAC and Hi-Res", color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                "YouTube does not offer FLAC. Add an add-on link or your own music server to get it.",
                color = soft, fontSize = 13.sp, lineHeight = 18.sp,
            )
            Text(
                if (connected == 0) "None added yet  ·  Add one ›" else "$connected added  ·  Manage ›",
                color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp),
            )
        }
        Text("This sets the quality on $connection.", color = soft, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
    }
}
