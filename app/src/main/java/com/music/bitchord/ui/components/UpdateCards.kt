package com.music.bitchord.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.windowInsetsPadding
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.BuildConfig
import com.music.bitchord.R
import com.music.bitchord.data.AppUpdateChecker
import kotlinx.coroutines.launch

/** A new version, told by a card at the top of Home rather than a pop-up. */
@Composable
fun UpdateHomeCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AppUpdateChecker.loadDismissed(context) }
    val update by AppUpdateChecker.available.collectAsStateWithLifecycle()
    val state by AppUpdateChecker.download.collectAsStateWithLifecycle()
    val dismissed by AppUpdateChecker.dismissed.collectAsStateWithLifecycle()
    val info = update ?: return
    if (info.version == dismissed) return
    val cs = MaterialTheme.colorScheme
    val busy = state is AppUpdateChecker.DownloadState.Downloading
    val (title, detail) = when (val s = state) {
        is AppUpdateChecker.DownloadState.Downloading -> "Downloading Audiomix ${info.version}" to "${(s.fraction * 100).toInt()}%"
        is AppUpdateChecker.DownloadState.Ready -> "Audiomix ${info.version} is ready" to "Tap to install"
        is AppUpdateChecker.DownloadState.Failed -> "The update didn't finish" to "Tap to try again. ${s.message}"
        else -> "Audiomix ${info.version} is available" to "Tap to update"
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    Column(
        Modifier.padding(start = 28.dp, end = 28.dp, top = 6.dp, bottom = 10.dp).fillMaxWidth()
            .clip(shape).background(cs.surface.copy(alpha = 0.7f)).border(1.dp, cs.primary.copy(alpha = 0.55f), shape)
            .clickable(enabled = !busy) {
                if (info.apkUrl != null) AppUpdateChecker.update(context)
                else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl)))
            },
    ) {
        Row(Modifier.padding(start = 16.dp, top = 0.dp, bottom = 0.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Upgrade, null, tint = cs.onSurface)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurface.copy(alpha = 0.75f))
            }
            if (!busy) IconButton(onClick = { AppUpdateChecker.dismiss(context, info.version) }) {
                Icon(Icons.Rounded.Close, "Dismiss", tint = cs.onSurface)
            }
        }
        (state as? AppUpdateChecker.DownloadState.Downloading)?.let { s ->
            LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp).fillMaxWidth().height(3.dp))
        }
    }
}

/** One line of the release's changes: its kind (New, Better, Fixed), a title and a sentence. */
internal data class ChangeItem(val tag: String, val title: String, val detail: String, val picture: String? = null)

/**
 * The release notes as changes. A line like "- New: Title — what it does" gives all three
 * parts; a plain line is a change with no detail; with no lines at all, the subject is
 * split on commas into short changes.
 */
internal fun parseChanges(notes: String?): List<ChangeItem> {
    if (notes.isNullOrBlank()) return emptyList()
    val lines = notes.lines().map { it.trim() }
    val bullets = lines.filter { it.startsWith("- ") || it.startsWith("* ") }.map { it.drop(2).trim() }
    val raw = bullets.ifEmpty {
        lines.firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty()
            .split(", ", "; ").map { it.trim() }.filter { it.length > 3 }
    }
    return raw.map { marked ->
        val picture = Regex("\\[pic (\\S+)]").find(marked)?.groupValues?.get(1)
        val line = marked.replace(Regex("\\s*\\[(pic|shot) [^]]*]"), "")
        val tagged = Regex("^(New|Changed|Better|Fixed|Fix|Improved)\\s*:\\s*(.*)$", RegexOption.IGNORE_CASE).find(line)
        val tag = tagged?.groupValues?.get(1)?.replaceFirstChar { it.uppercase() }?.let { if (it == "Fix") "Fixed" else if (it == "Improved") "Better" else it } ?: "New"
        val rest = tagged?.groupValues?.get(2) ?: line
        val parts = rest.split(" — ", " - ", ": ", limit = 2)
        val title = parts[0].trim().replaceFirstChar { it.uppercase() }
        val detail = parts.getOrNull(1)?.trim().orEmpty()
        ChangeItem(tag, title, detail, picture)
    }
}

/** After an update: its changes, a page each, to swipe through or skip. */
@Composable
fun WhatsNewTour() {
    val context = LocalContext.current
    var changes by remember { mutableStateOf<List<ChangeItem>>(emptyList()) }
    val store = remember { context.getSharedPreferences("audiomix_update", Context.MODE_PRIVATE) }
    fun done() {
        store.edit().putString("toured", BuildConfig.VERSION_NAME).apply()
        changes = emptyList()
    }
    LaunchedEffect(Unit) {
        // Photographing the pop-up itself: what 1.0.349 shows someone coming from 348.
        if (com.music.bitchord.data.ShotMode.request == "tour") {
            changes = parseChanges(AppUpdateChecker.changesSince("1.0.348", "1.0.349"))
            return@LaunchedEffect
        }
        val seen = store.getString("toured", null)
        if (seen == BuildConfig.VERSION_NAME) return@LaunchedEffect
        val pkg = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        // A first install has nothing new to tell.
        if (seen == null && pkg != null && pkg.firstInstallTime == pkg.lastUpdateTime) {
            done()
            return@LaunchedEffect
        }
        // Unreachable GitHub: asked again next time.
        val notes = AppUpdateChecker.changesSince(seen) ?: return@LaunchedEffect
        // The pictures join a release a little after it: wait for them once.
        if ("[shot " in notes && store.getString("waited", null) != BuildConfig.VERSION_NAME) {
            store.edit().putString("waited", BuildConfig.VERSION_NAME).apply()
            return@LaunchedEffect
        }
        changes = parseChanges(notes)
        if (changes.isEmpty()) done()
    }
    if (changes.isEmpty()) return
    val pages = changes
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    androidx.activity.compose.BackHandler { done() }
    Box(Modifier.fillMaxSize()) {
    SoftBackdrop(cs.background)
    Column(
        Modifier.fillMaxSize()
            .clickable(interactionSource = null, indication = null) {}
            .windowInsetsPadding(com.music.bitchord.ui.theme.stableStatusBarInsets()).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("What's new", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = cs.onBackground, modifier = Modifier.weight(1f))
            TextButton(onClick = { done() }) { Text("Skip") }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val c = pages[i]
            TourPage(c, here = pager.currentPage == i) { ((pager.currentPage - i) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f) }
        }
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (pages.size <= 20) repeat(pages.size) { i ->
                // The page's dot stretches softly into a short bar.
                val on = i == pager.currentPage
                val wide by animateDpAsState(if (on) 22.dp else 7.dp, spring(dampingRatio = 0.8f, stiffness = 220f), label = "dot")
                val tone by animateColorAsState(if (on) cs.primary else cs.onBackground.copy(alpha = 0.18f), tween(420), label = "dotTone")
                Box(Modifier.width(wide).height(7.dp).clip(CircleShape).background(tone))
            } else Text("${pager.currentPage + 1} of ${pages.size}", color = cs.onBackground.copy(alpha = 0.6f))
        }
        Button(
            onClick = { if (pager.currentPage == pages.lastIndex) done() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1, animationSpec = tween(560, easing = FastOutSlowInEasing)) } },
            modifier = Modifier.padding(vertical = 12.dp).width(180.dp).height(48.dp),
        ) { Text(if (pager.currentPage == pages.lastIndex) "Done" else "Next") }
    }
    }
}

/**
 * One change: its picture floats up into a soft glow and keeps breathing gently, then
 * the label, the title and the sentence follow one after another. [away] is how far the
 * page is from the middle, for the picture to drift a little behind the swipe.
 */
@Composable
private fun TourPage(c: ChangeItem, here: Boolean, away: () -> Float) {
    val cs = MaterialTheme.colorScheme
    val rise = remember { Animatable(0f) }
    LaunchedEffect(here) {
        if (here) rise.animateTo(1f, tween(1100, easing = LinearEasing)) else rise.snapTo(0f)
    }
    // Each part takes its own stretch of the one clock, easing in softly.
    fun part(from: Float) = FastOutSlowInEasing.transform(((rise.value - from) / 0.55f).coerceIn(0f, 1f))
    val idle = rememberInfiniteTransition(label = "tourIdle")
    val float = idle.animateFloat(-1f, 1f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "float")
    Column(
        Modifier.fillMaxSize().padding(horizontal = 30.dp).graphicsLayer {
            alpha = 1f - 0.85f * kotlin.math.abs(away())
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        c.picture?.let {
            Box(
                Modifier.weight(1f, fill = false)
                    .graphicsLayer {
                        val t = part(0f)
                        alpha = t
                        val grow = 0.9f + 0.1f * t - 0.06f * kotlin.math.abs(away())
                        scaleX = grow
                        scaleY = grow
                        translationY = (1f - t) * 60.dp.toPx() + float.value * 5.dp.toPx()
                        translationX = away() * 70.dp.toPx()
                    }
                    .drawBehind {
                        drawCircle(
                            Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.3f), Color.Transparent), radius = size.maxDimension * 0.72f),
                            radius = size.maxDimension * 0.72f,
                        )
                    },
            ) {
                coil3.compose.AsyncImage(
                    it, null, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                        .border(1.dp, cs.onBackground.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(26.dp)),
                )
            }
        }
        fun Modifier.follow(from: Float) = graphicsLayer {
            val t = part(from)
            alpha = t
            translationY = (1f - t) * 22.dp.toPx()
        }
        Spacer(Modifier.height(24.dp))
        Text(
            c.tag, color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.follow(0.18f).clip(CircleShape).background(cs.primary.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 5.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            c.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = cs.onBackground,
            textAlign = TextAlign.Center, modifier = Modifier.follow(0.28f),
        )
        if (c.detail.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                c.detail, style = MaterialTheme.typography.bodyLarge, color = cs.onBackground.copy(alpha = 0.7f),
                textAlign = TextAlign.Center, modifier = Modifier.follow(0.4f),
            )
        }
    }
}
