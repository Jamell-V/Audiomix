package com.flashpoint.news

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Settings, a page of its own: glass cards, no lines and no pop-ups. */
@Composable
internal fun SettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(cs.background).prismPage(cs.background)
            // Taps stay on this page.
            .clickable(interactionSource = null, indication = null) {}
            .statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground, modifier = Modifier.padding(start = 12.dp))
        }
        Group("Appearance") {
            Picks("Theme", Look.themes, Look.theme) { Look.setTheme(context, it) }
            Label("Colour")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val light = cs.background.luminance() > 0.5f
                Look.accents.forEachIndexed { i, (name, day, night) ->
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (light) day else night)
                            .border(if (Look.accent == i) 3.dp else 0.dp, if (Look.accent == i) cs.onSurface else Color.Transparent, CircleShape)
                            .clickable(onClickLabel = name) { Look.setAccent(context, i) },
                    )
                }
            }
            Picks("Glass", Look.glasses, Look.glass) { Look.setGlass(context, it) }
            Picks("Background", Look.backgrounds, Look.background) { Look.setBackground(context, it) }
        }
        Group("Reading") {
            Picks("Story layout", listOf("Big", "Small"), NewsLook.layout) { NewsLook.setLayout(context, it) }
            ReadingLook()
        }
        Group("News") {
            Picks("Save stories ahead on mobile data and Wi-Fi", Look.saving, Look.save) { Look.setSave(context, it) }
            var cleared by remember { mutableStateOf(false) }
            FilledTonalButton(onClick = { News.clear(context); cleared = true }) {
                Text(if (cleared) "Saved stories cleared" else "Clear saved stories")
            }
        }
        Group("Updates") {
            val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            Label("Flashpoint $version")
            Updater.said?.let { Text(it, fontSize = 13.sp, color = cs.onSurfaceVariant) }
            Button(onClick = { Updater.check(context) }) { Text("Check for updates") }
            UpdateCard(always = true)
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(glassFill(cs.surface)).glassPane(shape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = cs.primary)
        content()
    }
}

@Composable
private fun Label(text: String) =
    Text(text, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A named row of choices, the chosen one filled. */
@Composable
private fun Picks(title: String, names: List<String>, chosen: Int, onChoose: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Label(title)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEachIndexed { i, name ->
            Choice(chosen == i, Modifier.weight(1f).heightIn(min = 44.dp), { onChoose(i) }) {
                Text(name, color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}
