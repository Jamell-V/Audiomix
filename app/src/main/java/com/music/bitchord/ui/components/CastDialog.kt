package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import com.music.bitchord.ui.utils.containSheetGestures
import com.music.bitchord.R
import com.music.bitchord.playback.cast.CastController
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState

/**
 * Audiomix: the receiver picker, a sheet that slides up from the bottom in the song
 * menu's colours, each receiver on its own card. The list is live, and the router
 * is asked to scan only for as long as the sheet is open.
 */
@Composable
fun CastDialog(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cast by CastController.state.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    // Set by tapping a receiver, so the sheet closes itself when that receiver
    // connects, but not when somebody opens it while already casting.
    var picked by remember { mutableStateOf(false) }

    DisposableEffect(cast.supported) {
        val stop = CastController.discover(active = true)
        onDispose(stop)
    }
    val up = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { up.targetState = false }
    LaunchedEffect(cast.connectedName, picked) {
        if (picked && cast.connectedName != null) close()
    }
    // Gone only once it has slid away.
    LaunchedEffect(up.isIdle, up.currentState) {
        if (up.isIdle && !up.currentState && !up.targetState) onDismiss()
    }
    BackHandler(onBack = close)

    val look = com.music.bitchord.ui.player.PlayerRequests.connectLook
    val page = look?.page ?: MaterialTheme.colorScheme.background
    val card = look?.card ?: MaterialTheme.colorScheme.surfaceVariant
    val chip = look?.chip ?: MaterialTheme.colorScheme.secondaryContainer
    val accent = look?.accent ?: MaterialTheme.colorScheme.primary
    val ink = look?.ink ?: MaterialTheme.colorScheme.onBackground
    val faded = look?.faded ?: MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)

    Box(modifier.fillMaxSize().containSheetGestures()) {
        AnimatedVisibility(up, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
            )
        }
        AnimatedVisibility(
            up,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(320)) { it },
            exit = slideOutVertically(tween(260)) { it },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(page)
                    .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent), endY = 420f))
                    // A tap on the sheet stays on the sheet.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp)
                        .width(44.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(faded.copy(alpha = 0.35f)),
                )
                Text(
                    stringResource(R.string.cast_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = ink,
                    modifier = Modifier.padding(start = 4.dp, top = 16.dp),
                )
                Text(
                    stringResource(R.string.cast_dialog_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = faded,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 14.dp),
                )
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (cast.devices.isEmpty()) {
                        CastCard(card, onClick = null) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), color = accent, strokeWidth = 2.5.dp)
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.cast_searching), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = ink)
                                Text(stringResource(R.string.cast_searching_hint), style = MaterialTheme.typography.labelMedium, color = faded)
                            }
                        }
                    }
                    cast.devices.forEach { device ->
                        val connected = cast.casting && device.connected
                        CastCard(
                            card,
                            onClick = {
                                if (!device.connected) {
                                    haptics.play(Haptic.Select)
                                    picked = true
                                    CastController.connect(device.id)
                                }
                            },
                        ) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(if (connected) accent else chip),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    com.music.bitchord.ui.icons.PrismGlyphs.Cast,
                                    contentDescription = null,
                                    tint = if (connected) page else accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f)) {
                                Text(device.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (device.connecting || connected) {
                                    Text(
                                        stringResource(if (device.connecting) R.string.cast_device_connecting else R.string.cast_device_connected),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = faded,
                                    )
                                }
                            }
                            if (device.connecting) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
                            } else if (connected) {
                                Icon(com.music.bitchord.ui.icons.PrismGlyphs.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                if (cast.casting) {
                    Spacer(Modifier.height(8.dp))
                    CastCard(
                        card,
                        onClick = {
                            haptics.play(Haptic.Select)
                            CastController.disconnect(resumeHere = true)
                            close()
                        },
                    ) {
                        Text(
                            stringResource(R.string.cast_stop),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** One card of the Cast sheet. */
@Composable
private fun CastCard(color: Color, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
