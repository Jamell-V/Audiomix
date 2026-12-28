package com.music.bitchord.beta

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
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
    var story by remember { mutableStateOf<Story?>(null) }
    Dialog(
        onDismissRequest = { if (story != null) story = null else BetaNav.news = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().prismPage(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                val context = LocalContext.current
                var topic by remember { mutableStateOf(News.regions.first()) }
                var stories by remember { mutableStateOf<List<Story>?>(null) }
                var updated by remember { mutableStateOf(0L) }
                var asked by remember { mutableIntStateOf(0) }
                var forced by remember { mutableStateOf(false) }
                val list = rememberLazyListState()
                LaunchedEffect(topic) { stories = null; list.scrollToItem(0) }
                // Fetched when opened, and again every half hour while it stays open.
                LaunchedEffect(topic, asked) {
                    while (true) {
                        stories = News.stories(context, topic, forced)
                        forced = false
                        updated = News.fetchedAt(context, topic)
                        delay(if (stories.isNullOrEmpty()) News.FRESH else (updated + News.FRESH - System.currentTimeMillis()).coerceAtLeast(60_000))
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { BetaNav.news = false }
                            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                                Text("News", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onBackground)
                                if (updated > 0) Text("Updated ${ago(updated)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Round(Icons.Rounded.Refresh, "Refresh") { forced = true; stories = null; asked++ }
                        }
                    }
                    item { Chips(News.regions, topic) { topic = it } }
                    item { Chips(News.subjects, topic) { topic = it } }
                    val all = stories
                    when {
                        all == null -> item { Message("Getting the latest ${topic.name.lowercase()} news…") }
                        all.isEmpty() -> item { Message("Couldn't load the news. Check your internet and tap refresh.") }
                        else -> {
                            item { Hero(all.first()) { story = all.first() } }
                            items(all.drop(1), key = { it.link }) { one -> Line(one) { story = one } }
                        }
                    }
                }
                story?.let { Reader(it) { story = null } }
            }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(glassFill(MaterialTheme.colorScheme.surfaceVariant)).glassPane(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun Chips(topics: List<NewsTopic>, chosen: NewsTopic, onChoose: (NewsTopic) -> Unit) {
    val cs = MaterialTheme.colorScheme
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
        items(topics) { topic ->
            val on = topic === chosen
            Text(
                topic.name, color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(CircleShape).background(if (on) cs.primaryContainer else glassFill(cs.surfaceVariant)).glassPane(CircleShape)
                    .clickable { onChoose(topic) }.padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))

@Composable
private fun Hero(story: Story, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(shape).background(glassFill(cs.surface)).glassPane(shape).clickable(onClick = onClick)) {
        story.image?.let { AsyncImage(it, null, Modifier.fillMaxWidth().aspectRatio(1.7f), contentScale = ContentScale.Crop) }
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(story.title, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
            if (story.about.isNotBlank()) Text(story.about, maxLines = 3, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, fontSize = 14.sp)
            Text("${story.source} · ${ago(story.at)}", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Line(story: Story, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(story.title, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            Text("${story.source} · ${ago(story.at)}", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        story.image?.let {
            AsyncImage(it, null, Modifier.padding(start = 14.dp).size(92.dp).clip(RoundedCornerShape(18.dp)).background(cs.surfaceVariant), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun Reader(story: Story, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var text by remember(story.link) { mutableStateOf<List<String>?>(null) }
    var image by remember(story.link) { mutableStateOf(story.image) }
    var size by remember { mutableStateOf(17) }
    LaunchedEffect(story.link) { News.read(story).let { text = it.first; image = it.second } }
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.clip(CircleShape).clickable { size = if (size >= 23) 15 else size + 2 }.padding(14.dp)) {
                        Text("Aa", fontWeight = FontWeight.Bold, color = cs.onBackground)
                    }
                }
            }
            item { Text(story.title, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground) }
            item { Text("${story.source} · ${ago(story.at)}", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            image?.let { item { AsyncImage(it, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.FillWidth) } }
            val words = text
            if (words == null) item { Text("Loading the story…", color = cs.onSurfaceVariant) }
            else items(words) { Text(it, fontSize = size.sp, lineHeight = (size * 1.55f).sp, color = cs.onBackground) }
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
