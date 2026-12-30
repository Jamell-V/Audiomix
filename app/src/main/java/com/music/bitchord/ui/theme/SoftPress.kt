package com.music.bitchord.ui.theme

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What a touch does: the thing under the finger gives a little and tints blue, at once. */
internal object SoftPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = SoftPressNode(interactionSource)
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = -7
}

private class SoftPressNode(private val source: InteractionSource) :
    Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val level = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var moving: Job? = null
            source.interactions.collect { touch ->
                if (touch !is PressInteraction) return@collect
                moving?.cancel()
                moving = launch {
                    // Eases in, then melts away slowly.
                    level.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
                    if (touch !is PressInteraction.Press) {
                        // The faintest tick, and only for a real tap: a scroll cancels instead.
                        if (touch is PressInteraction.Release) {
                            currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        // Springs back, going a whisker past its size before it settles.
                        level.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 260f))
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val p = level.value
        // A whole page or a big panel neither shrinks nor tints.
        if (p == 0f || size.height > 380.dp.toPx()) {
            drawContent()
            return
        }
        // The same few points in from the edge for a small button or a big card.
        val shrink = minOf(0.055f, 7.dp.toPx() / maxOf(size.width, size.height, 1f))
        scale(1f - shrink * p) { this@draw.drawContent() }
        // A rounded, faint wash: a square patch of colour reads as hard.
        drawRoundRect(
            com.music.bitchord.ui.components.accentNow,
            alpha = (0.09f * p).coerceIn(0f, 1f),
            // Small buttons and pills stay round; cards and rows turn their corners as the cards do.
            cornerRadius = CornerRadius(if (size.minDimension <= 56.dp.toPx()) size.minDimension / 2f else 10.dp.toPx()),
        )
    }
}
