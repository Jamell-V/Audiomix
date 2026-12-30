package com.music.bitchord.beta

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
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.AppUpdateChecker
import kotlinx.coroutines.launch

/** News settings, laid out as Flashpoint's are: glass cards, no lines and no pop-ups. */
@Composable
internal fun NewsSettings(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(cs.background).then(newsPage(cs.background))
            // Taps stay on this page.
            .clickable(interactionSource = null, indication = null) {}
            .statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart)) { Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack) }
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground)
        }
        Group("Appearance") {
            Picks("Theme", listOf("App", "Light", "Dim", "Black", "White"), NewsLook.paper) { NewsLook.setPaper(context, it) }
            Label("Colour")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val light = cs.background.luminance() > 0.5f
                // The first circle is Audiomix's own colour.
                (listOf(null) + NewsLook.accents).forEachIndexed { i, one ->
                    val fill = one?.let { if (light) it.second else it.third } ?: cs.onSurface.copy(alpha = 0.12f)
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(fill)
                            .border(if (NewsLook.accent == i) 3.dp else 0.dp, if (NewsLook.accent == i) cs.onSurface else Color.Transparent, CircleShape)
                            .clickable(onClickLabel = one?.first ?: "App colour") { NewsLook.setAccent(context, i) },
                        contentAlignment = Alignment.Center,
                    ) { if (one == null) Text("App", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = cs.onSurface) }
                }
            }
            Picks("Glass", NewsLook.glasses, NewsLook.glass) { NewsLook.setGlass(context, it) }
            Picks("Background", NewsLook.backgrounds, NewsLook.background) { NewsLook.setBackground(context, it) }
        }
        Group("Reading") {
            Picks("Story layout", NewsLook.layouts, NewsLook.layout) { NewsLook.setLayout(context, it) }
            ReadingLook(swatches = false)
        }
        Group("News") {
            Picks("Save stories ahead on mobile data and Wi-Fi", NewsLook.saving, NewsLook.save) { NewsLook.setSave(context, it) }
            var cleared by remember { mutableStateOf(false) }
            PillButton(if (cleared) "Saved stories cleared" else "Clear saved stories") { News.clear(context); cleared = true }
        }
        Group("Updates") {
            val scope = rememberCoroutineScope()
            var said by remember { mutableStateOf<String?>(null) }
            Label("Audiomix ${BuildConfig.VERSION_NAME}")
            said?.let { Text(it, fontSize = 13.sp, color = cs.onSurfaceVariant) }
            PillButton("Check for updates") {
                said = "Checking\u2026"
                scope.launch {
                    AppUpdateChecker.check()
                    said = if (AppUpdateChecker.available.value == null) "No newer version found." else null
                }
            }
            com.music.bitchord.ui.components.UpdateHomeCard()
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().premium(RoundedCornerShape(26.dp)).padding(18.dp),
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
