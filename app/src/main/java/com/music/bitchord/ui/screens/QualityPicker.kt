package com.music.bitchord.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry

private class Tier(val quality: AudioQuality, val title: String, val sound: String, val megabytes: Int)

private val TIERS = listOf(
    Tier(AudioQuality.LOSSLESS, "Hi-Res FLAC", "24-bit", 300),
    Tier(AudioQuality.HIGH, "High", "320 kbps", 144),
    Tier(AudioQuality.MEDIUM, "Medium", "170 kbps", 77),
    Tier(AudioQuality.LOW, "Data saver", "64 kbps", 29),
)

/** What the Audio quality page opens: each is an editor hosted by the activity, or the full Sources page. */
class QualityDoors(
    val editSource: (SourceConfig) -> Unit = {},
    val allSources: () -> Unit = {},
    val webDav: () -> Unit = {},
    val smb: () -> Unit = {},
)

/** Audiomix: Audio quality — how much data the chosen sound uses, the choices, then where else music can come from. */
@Composable
internal fun QualityPicker(selected: AudioQuality, doors: QualityDoors, onSelect: (AudioQuality) -> Unit) {
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val addons = configs.filter { it.kind == SourceKind.ADDON || it.kind == SourceKind.CUSTOM_MODULE }
    val webDav by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val saver by AppSettings.mobileDataSaver.collectAsStateWithLifecycle()
    val type = MaterialTheme.typography
    val accent = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onBackground
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(20.dp)
    val tier = TIERS.first { it.quality == selected }
    val fill by animateFloatAsState(tier.megabytes / 300f, label = "data")

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().settingsGlassCard(shape).padding(18.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${tier.megabytes}", color = ink, style = type.displayMedium, fontWeight = FontWeight.Black)
                Text(" MB/h", color = soft, style = type.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            }
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(16.dp).clip(CircleShape).background(ink.copy(alpha = 0.10f))) {
                Box(Modifier.fillMaxWidth(fill).fillMaxHeight().clip(CircleShape).background(accent))
            }
        }
        Spacer(Modifier.height(2.dp))
        TIERS.forEach { option ->
            val on = option.quality == selected
            Row(
                Modifier.fillMaxWidth().settingsGlassCard(shape)
                    .background(if (on) accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                    .border(if (on) 1.5.dp else 0.dp, if (on) accent else androidx.compose.ui.graphics.Color.Transparent, shape)
                    .clickable { onSelect(option.quality) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).border(if (on) 6.dp else 2.dp, if (on) accent else ink.copy(alpha = 0.25f), CircleShape),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(option.title, color = ink, style = type.titleMedium, fontWeight = FontWeight.Bold)
                    // FLAC only comes from somewhere you add yourself, so say so until there is somewhere.
                    val needs = option.quality == AudioQuality.LOSSLESS && addons.isEmpty() && webDav.isBlank() && smbHost.isBlank()
                    Text(if (needs) "${option.sound} · needs an add-on" else option.sound, color = soft, style = type.bodySmall)
                }
                Text("${option.megabytes} MB/h", color = soft, style = type.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
        if (saver) {
            Row(
                Modifier.fillMaxWidth().settingsGlassCard(shape).clickable { AppSettings.setMobileDataSaver(false) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Mobile data is on data saver", color = ink, style = type.bodyMedium, modifier = Modifier.weight(1f))
                Text("Turn off", color = accent, style = type.labelLarge, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(2.dp))
        Column(Modifier.fillMaxWidth().settingsGlassCard(shape)) {
            addons.forEach { config ->
                Door("♪", config.displayName, if (config.enabled) "On ›" else "Off ›") { doors.editSource(config) }
            }
            Door("+", "Add an add-on", "›") { doors.editSource(SourceConfig(kind = SourceKind.ADDON)) }
            Door("☁", "WebDAV", if (webDav.isBlank()) "›" else "Connected ›", doors.webDav)
            Door("≡", "SMB", if (smbHost.isBlank()) "›" else "Connected ›", doors.smb)
            if (addons.isNotEmpty() || webDav.isNotBlank() || smbHost.isNotBlank()) Door("⚙", "Manage sources", "›", doors.allSources)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Door(mark: String, title: String, end: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(mark, color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
        Text(title, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(end, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
