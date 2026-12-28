package com.music.bitchord.beta

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Whether this is a television, driven with a remote. */
fun isTelevision(context: Context): Boolean =
    (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

/**
 * What the remote is on, on the phone pages shown on TV: it lifts a little, warms with a
 * soft glow and dips when OK is pressed. No outlines.
 */
object TvRing : IndicationNodeFactory {
    /** Set by the TV theme, so the glow is ink on light and white on dark. */
    var light = false

    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, onDark = false)
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this

    internal class Node(private val source: InteractionSource, private val onDark: Boolean) : androidx.compose.ui.Modifier.Node(), DrawModifierNode {
        private val lift = Animatable(0f)
        private val press = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect {
                    when (it) {
                        is FocusInteraction.Focus -> launch { lift.animateTo(1f, spring(0.75f, 380f)) }
                        is FocusInteraction.Unfocus -> launch { lift.animateTo(0f, spring(1f, 500f)) }
                        is PressInteraction.Press -> launch { press.animateTo(1f, spring(1f, 1400f)) }
                        is PressInteraction.Release, is PressInteraction.Cancel -> launch { press.animateTo(0f, spring(0.55f, 500f)) }
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            val up = lift.value
            val down = press.value
            if (up < 0.005f && down < 0.005f) {
                drawContent()
                return
            }
            // Cards grow more than wide rows, so nothing is pushed off the screen.
            val grow = minOf(0.07f, 12.dp.toPx() / size.width.coerceAtLeast(1f))
            val by = 1f + grow * up - grow * 0.8f * down
            val light = TvRing.light && !onDark
            val tint = if (light) Color.Black else Color.White
            val round = CornerRadius(6.dp.toPx())
            scale(by, by) {
                drawRoundRect(tint.copy(alpha = (if (light) 0.07f else 0.14f) * up), cornerRadius = round)
                this@draw.drawContent()
                drawRoundRect(tint.copy(alpha = (if (light) 0.04f else 0.07f) * up), cornerRadius = round)
            }
        }
    }
}

/** The same glow on pages that stay dark in the light theme, such as the player. */
object TvRingOnDark : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TvRing.Node(interactionSource, onDark = true)
    override fun hashCode() = 2
    override fun equals(other: Any?) = other === this
}
