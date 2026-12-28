package com.music.bitchord.beta

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.music.bitchord.ui.components.prismChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane
import com.music.bitchord.ui.prismPage
import kotlinx.coroutines.delay

private fun ago(at: Long): String {
    if (at <= 0) return ""
    val minutes = ((System.currentTimeMillis() - at) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 1440 -> "${minutes / 60} h ago"
        else -> "${minutes / 1440} d ago"
    }
}

/** News over the whole app: the latest stories by region or subject, each read inside Audiomix. */
@Composable
internal fun NewsScreen() {
    val context = LocalContext.current
    remember { NewsLook.load(context); News.tidy(context); true }
    var story by remember { mutableStateOf<Story?>(null) }
    var options by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { if (options) options = false else if (story != null) story = null else BetaNav.news = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Paper {
            val cs = MaterialTheme.colorScheme
            Surface(Modifier.fillMaxSize(), color = cs.background) {
                // Black is left plain so it stays truly black.
                val page = if (NewsLook.paper == 3) Modifier.background(cs.background) else Modifier.prismPage(cs.background)
                Box(Modifier.fillMaxSize().then(page).statusBarsPadding().navigationBarsPadding()) {
                    var topic by remember { mutableStateOf(News.regions.first()) }
                    var showRead by remember { mutableStateOf(false) }
                    var stories by remember { mutableStateOf<List<Story>?>(null) }
                    var updated by remember { mutableStateOf(0L) }
                    var asked by remember { mutableIntStateOf(0) }
                    var forced by remember { mutableStateOf(false) }
                    val list = rememberLazyListState()
                    LaunchedEffect(topic, showRead) { list.scrollToItem(0) }
                    // Fetched when opened, and again every half hour while it stays open.
                    LaunchedEffect(topic, asked) {
                        while (true) {
                            val got = NewsLook.order(News.stories(context, topic, forced))
                            forced = false
                            stories = got
                            updated = News.fetchedAt(context, topic)
                            News.saveAhead(context, got.filterNot { NewsLook.isRead(it.link) }.take(40))
                            delay(if (got.isEmpty()) News.FRESH else (updated + News.FRESH - System.currentTimeMillis()).coerceAtLeast(60_000))
                        }
                    }
                    val all = stories
                    val shown = if (showRead) NewsLook.read.toList() else all?.filterNot { NewsLook.isRead(it.link) }
                    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(16.dp)) {
                                Box(Modifier.align(Alignment.CenterStart)) { Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { BetaNav.news = false } }
                                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("News", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground)
                                    val under = listOfNotNull(topic.name.takeIf { topic in News.subjects && !showRead }, "Updated ${ago(updated)}".takeIf { updated > 0 && !showRead })
                                    if (under.isNotEmpty()) Text(under.joinToString(" · "), fontSize = 12.sp, color = cs.onSurfaceVariant)
                                }
                                Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Round(Icons.Rounded.Tune, "Subjects and look") { options = true }
                                    Round(Icons.Rounded.Refresh, "Refresh") {
                                        // What was on top moves down, so a refresh always shows something else.
                                        NewsLook.pass(shown.orEmpty().take(6))
                                        showRead = false; forced = true; stories = null; asked++
                                    }
                                }
                            }
                        }
                        item {
                            Chips(News.regions.map { it.name } + "Read", if (showRead) "Read" else topic.name) { name ->
                                if (name == "Read") showRead = true
                                else {
                                    showRead = false
                                    val next = News.regions.first { it.name == name }
                                    if (next !== topic) { stories = null; topic = next }
                                }
                            }
                        }
                        when {
                            shown == null -> item { Message("Getting the latest ${topic.name.lowercase()} news…") }
                            shown.isEmpty() -> item {
                                Message(when {
                                    showRead -> "Stories you have read will be here."
                                    all.isNullOrEmpty() -> "Couldn't load the news. Check your internet and tap refresh."
                                    else -> "You've read them all. Tap refresh for more."
                                })
                            }
                            else -> items(shown, key = { it.link }) { one ->
                                val open = { story = one; NewsLook.markRead(context, one) }
                                if (NewsLook.layout == 0) Card(one, open) else Line(one, open)
                            }
                        }
                    }
                    story?.let { Reader(it, { options = true }) { story = null } }
                    if (options) Options(topic, onSubject = { chosen ->
                        if (chosen !== topic) { stories = null; topic = chosen }
                        showRead = false; options = false
                    }) { options = false }
                }
            }
        }
    }
}

/** The background and font chosen for News, over the app's own. */
@Composable
private fun Paper(content: @Composable () -> Unit) {
    val app = MaterialTheme.colorScheme
    val colors = when (NewsLook.paper) {
        1 -> lightColorScheme(background = Color(0xFFF7F7F8), surface = Color.White, surfaceVariant = Color(0xFFE9EAEE),
            onBackground = Color(0xFF111114), onSurface = Color(0xFF111114), onSurfaceVariant = Color(0xFF5E6068), primary = app.primary)
        2 -> darkColorScheme(background = Color(0xFF22242A), surface = Color(0xFF2C2F37), surfaceVariant = Color(0xFF363A44),
            onBackground = Color(0xFFEDEEF2), onSurface = Color(0xFFEDEEF2), onSurfaceVariant = Color(0xFFB4B7C2))
        3 -> darkColorScheme(background = Color.Black, surface = Color(0xFF0E0E10), surfaceVariant = Color(0xFF1C1C20),
            onBackground = Color(0xFFF2F2F4), onSurface = Color(0xFFF2F2F4), onSurfaceVariant = Color(0xFFA6A6AE))
        else -> app
    }
    // The clock and battery at the top must stay readable on the chosen background.
    val light = colors.background.luminance() > 0.5f
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
        }
    }
    val family = remember(NewsLook.font) { NewsLook.family(NewsLook.font) }
    val type = MaterialTheme.typography
    MaterialTheme(
        colorScheme = colors,
        typography = if (family == null) type else type.copy(bodyLarge = type.bodyLarge.copy(fontFamily = family), bodySmall = type.bodySmall.copy(fontFamily = family)),
        content = content,
    )
}

@Composable
private fun Round(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(glassFill(MaterialTheme.colorScheme.surfaceVariant)).glassPane(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface) }
}

/** Chips that wrap onto the next line, so none is cut off; the chosen one lights as on Home. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(names: List<String>, chosen: String?, onChoose: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        names.forEach { name ->
            val on = name == chosen
            Text(
                name, color = if (on) Color.White else MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                modifier = Modifier.prismChip(on).clickable { onChoose(name) }.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))

/** Subjects, and how News looks. */
@Composable
private fun Options(topic: NewsTopic, onSubject: (NewsTopic) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Row(Modifier.padding(16.dp)) { Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack) }
            @Composable
            fun Part(title: String, names: List<String>, chosen: String?, onChoose: (String) -> Unit) {
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = cs.onBackground,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp))
                Chips(names, chosen, onChoose)
            }
            Part("Subjects", News.subjects.map { it.name }, topic.name) { name -> onSubject(News.subjects.first { it.name == name }) }
            Part("Layout", NewsLook.layouts, NewsLook.layouts[NewsLook.layout]) { NewsLook.setLayout(context, NewsLook.layouts.indexOf(it)) }
            val sizes = NewsLook.sizes.map { it.first }
            Part("Text size", sizes, sizes[NewsLook.size]) { NewsLook.setSize(context, sizes.indexOf(it)) }
            val fonts = NewsLook.fonts.map { it.first }
            Part("Font", fonts, fonts[NewsLook.font]) { NewsLook.setFont(context, fonts.indexOf(it)) }
            Part("Background", NewsLook.papers, NewsLook.papers[NewsLook.paper]) { NewsLook.setPaper(context, NewsLook.papers.indexOf(it)) }
        }
    }
}

@Composable
private fun Picture(url: String, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val model = remember(url) { News.picture(context, url) }
    AsyncImage(model, null, modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentScale = scale)
}

@Composable
private fun Card(story: Story, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val k = NewsLook.scale
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 7.dp).fillMaxWidth().clip(shape).background(glassFill(cs.surface)).glassPane(shape).clickable(onClick = onClick)) {
        (story.image ?: News.leads[story.link])?.let { Picture(it, Modifier.fillMaxWidth().aspectRatio(2.2f)) }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(story.title, fontSize = (19 * k).sp, lineHeight = (25 * k).sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
            if (story.about.isNotBlank()) Text(story.about, maxLines = 2, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, fontSize = (13 * k).sp, lineHeight = (18 * k).sp)
            Text("${story.source} · ${ago(story.at)}", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Line(story: Story, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val k = NewsLook.scale
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(story.title, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = (16 * k).sp, lineHeight = (21 * k).sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            Text("${story.source} · ${ago(story.at)}", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        (story.image ?: News.leads[story.link])?.let { Picture(it, Modifier.padding(start = 14.dp).size(92.dp).clip(RoundedCornerShape(18.dp))) }
    }
}

@Composable
private fun Reader(story: Story, onLook: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var article by remember(story.link) { mutableStateOf<Article?>(null) }
    val size = 17 * NewsLook.scale
    LaunchedEffect(story.link) { article = News.article(context, story) }
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.clip(CircleShape).clickable(onClick = onLook).padding(14.dp)) {
                        Text("Aa", fontWeight = FontWeight.Bold, color = cs.onBackground)
                    }
                }
            }
            item { Text(story.title, fontSize = (26 * NewsLook.scale).sp, lineHeight = (32 * NewsLook.scale).sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground) }
            item { Text("${story.source} · ${ago(story.at)}", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            (story.image ?: article?.lead)?.let { item { Picture(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), ContentScale.FillWidth) } }
            val blocks = article?.blocks
            if (blocks == null) item { Text("Loading the story…", color = cs.onSurfaceVariant) }
            else items(blocks) { block ->
                if (block.picture != null) Picture(block.picture, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), ContentScale.FillWidth)
                else Text(block.text, fontSize = size.sp, lineHeight = (size * 1.55f).sp, color = cs.onBackground)
            }
            item {
                Text(
                    "Read at the source", color = cs.primary, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(story.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }.padding(vertical = 8.dp),
                )
            }
        }
    }
}
