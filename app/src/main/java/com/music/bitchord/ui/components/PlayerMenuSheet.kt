package com.music.bitchord.ui.components

import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.HazeState
import com.music.bitchord.data.settings.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.glassOver
import com.music.bitchord.ui.glassPane
import coil3.toBitmap
import coil3.request.allowHardware
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.drawBehind
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.icons.SfIcons
import androidx.compose.ui.graphics.vector.ImageVector

/** One round button in the sheet's header: the heart, and Share. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MenuCircleButton(
    icon: ImageVector,
    active: Boolean = false,
    /** Draws in place of [icon], given its tint. */
    glyph: (@Composable (Color) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    // Audiomix: a tonal circle in the chosen Material colour, filled once on.
    val tone = accentNow
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = if (dark) androidx.compose.ui.graphics.lerp(tone, Color.White, 0.5f) else tone
    val rest = androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.background, tone, if (dark) 0.45f else 0.16f)
    val fill by androidx.compose.animation.animateColorAsState(if (active) accent else rest, tween(260), label = "headerFill")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val dip by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.88f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 400f), label = "headerDip",
    )
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        Modifier
            .size(48.dp)
            .graphicsLayer { scaleX = dip; scaleY = dip }
            .clip(CircleShape)
            .background(fill).glassPane(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onLongClick = onLongClick?.let { hold ->
                    { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); hold() }
                },
                onClick = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (!active) accent else if (accent.luminance() > 0.4f) Color(0xFF10131A) else Color.White
        if (glyph != null) {
            glyph(ink)
        } else {
            Icon(imageVector = icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * Audiomix: the player's song menu as a sheet that slides up from the bottom — a
 * cover, the title and a heart on top, the actions below — instead of a panel
 * hung off the ⋯ button. Not full height: it stops where its content does,
 * or at about three quarters of the screen, and a drag down or a tap outside
 * closes it.
 */
@Composable
fun PlayerMenuSheet(
    song: Song?,
    liked: Boolean,
    onToggleLike: (Song) -> Unit,
    onDismiss: () -> Unit,
    /** Sends the song's link out; null hides the share button. */
    onShare: ((Song) -> Unit)? = null,
    haze: HazeState? = null,
    content: @Composable (Song) -> Unit,
) {
    // Kept after it closes, so the sheet can slide away still showing the song.
    var shown by remember { mutableStateOf<Song?>(null) }
    if (song != null) shown = song
    val open = song != null
    BackHandler(enabled = open, onBack = onDismiss)

    // Audiomix: with a Home design on, the menu wears the design's colours rather than the player's.
    val design = com.music.bitchord.ui.HomeDesigns.rememberActive()
    androidx.compose.material3.MaterialTheme(
        colorScheme = design?.let { com.music.bitchord.ui.theme.designColorScheme(it.palette) } ?: androidx.compose.material3.MaterialTheme.colorScheme,
        typography = androidx.compose.material3.MaterialTheme.typography,
    ) {
    val (lookAccent, lookChip) = menuTones()
    val look = com.music.bitchord.ui.player.SheetLook(
        page = MaterialTheme.colorScheme.background,
        card = menuCardColor(),
        chip = lookChip,
        accent = lookAccent,
        ink = MaterialTheme.colorScheme.onBackground,
        faded = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    androidx.compose.runtime.SideEffect { com.music.bitchord.ui.player.PlayerRequests.connectLook = look }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = open, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(320)) { it },
            exit = slideOutVertically(tween(260)) { it },
        ) {
            val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.74f
            val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
            val s = shown
            if (s != null) {
                // Audiomix: the menu wears the playing album's own colour, softly.
                val albumColors = design?.palette?.let { dp -> listOf(dp.glow1, dp.covers[0].first, dp.covers[4].first) }
                    ?: com.music.bitchord.ui.player.rememberArtworkColors(s.thumbnailUrl).colors
                // A drag down anywhere, the cards included, carries the sheet with it and closes it.
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val pull = remember { androidx.compose.animation.core.Animatable(0f) }
                androidx.compose.runtime.LaunchedEffect(open) { if (open) pull.snapTo(0f) }
                val density = androidx.compose.ui.platform.LocalDensity.current
                val closeAfter = with(density) { 90.dp.toPx() }
                val dismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
                val nested = remember {
                    object : NestedScrollConnection {
                        var y = 0f
                        fun move(by: Float) {
                            y = (y + by).coerceAtLeast(0f)
                            val to = y
                            scope.launch { pull.snapTo(to) }
                        }
                        fun release(velocity: Float) {
                            if (y > closeAfter || (y > 0f && velocity > 900f)) {
                                dismiss()
                            } else if (y > 0f) {
                                scope.launch { pull.animateTo(0f) }
                            }
                            y = 0f
                        }
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (source != NestedScrollSource.UserInput || y <= 0f || available.y >= 0f) return Offset.Zero
                            val used = maxOf(available.y, -y)
                            move(used)
                            return Offset(0f, used)
                        }
                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                            move(available.y)
                            return Offset(0f, available.y)
                        }
                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (y <= 0f) return Velocity.Zero
                            release(available.y)
                            return available
                        }
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .graphicsLayer { translationY = pull.value }
                        .clip(shape)
                        // Solid with glass off; otherwise clear, frosted or liquid like the rest of the app.
                        .then(menuGlass(haze, MaterialTheme.colorScheme.background))
                        .glassPane(shape)
                        .nestedScroll(nested)
                        // The header, which does not scroll.
                        .draggable(
                            state = rememberDraggableState { nested.move(it) },
                            orientation = Orientation.Vertical,
                            onDragStopped = { nested.release(it) },
                        )
                        .navigationBarsPadding(),
                ) {
                    // The tinted top, as the artwork gives it.
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        (albumColors.firstOrNull() ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.30f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(top = 10.dp)
                                .width(44.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)).glassPane(CircleShape),
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = s.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(58.dp).clip(com.music.bitchord.ui.appCorner(12)).glassOver(com.music.bitchord.ui.appCorner(12)),
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    s.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    s.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            FireButton(liked) { onToggleLike(s) }
                            if (onShare != null) {
                                Spacer(Modifier.width(8.dp))
                                MenuCircleButton(icon = com.music.bitchord.ui.icons.SongMenuIcons.Share) { onShare(s) }
                            }
                        }
                    }
                    // Audiomix: the actions as grouped cards (menu design 06).
                    val cs = MaterialTheme.colorScheme
                    val lightPage = cs.background.luminance() >= 0.5f
                    // Solid cards, a step up from the panel, in the chosen Material colour.
                    val cardColor = if (lightPage) {
                        androidx.compose.ui.graphics.lerp(cs.background, com.music.bitchord.ui.components.accentNow, 0.08f)
                    } else {
                        androidx.compose.ui.graphics.lerp(cs.background, Color.White, 0.09f)
                    }
                    val groupStyle = GroupedMenuStyle(
                        // On glass, faded into the panel as the Library's cards are.
                        card = if (com.music.bitchord.ui.GlassLook.level == 0) cardColor else cs.surfaceContainer.copy(alpha = 0.55f),
                        divider = cs.onBackground.copy(alpha = 0.07f),
                        chevron = cs.onBackground.copy(alpha = 0.3f),
                    )
                    androidx.compose.runtime.CompositionLocalProvider(LocalGroupedMenu provides groupStyle) {
                        // The cards, their caps and their headings are the
                        // content's own — see SongActionsMenu.
                        Column(Modifier.weight(1f, fill = false).padding(bottom = 14.dp)) {
                            Box(Modifier.weight(1f, fill = false)) { content(s) }
                        }
                    }
                }
            }
        }
    }
    }
}


@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun menuGlass(haze: HazeState?, base: Color): Modifier {
    val level = com.music.bitchord.ui.GlassLook.level
    val noBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    return when {
        level == 0 -> Modifier.background(base)
        haze == null || noBlur -> Modifier.background(base.copy(alpha = 0.94f))
        else -> Modifier.optimizedHazeEffect(
            state = haze,
            style = HazeStyle(
                backgroundColor = base,
                tints = listOf(HazeTint(base.copy(alpha = when (level) { 1 -> 0.55f; 2 -> 0.74f; else -> 0.62f }))),
                blurRadius = when (level) { 1 -> 14.dp; 2 -> 44.dp; else -> 26.dp },
            ),
        )
    }
}
