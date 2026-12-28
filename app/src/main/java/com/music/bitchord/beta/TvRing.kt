package com.music.bitchord.beta

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Whether this is a television, driven with a remote. */
fun isTelevision(context: Context): Boolean =
    (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

/** A clear ring round whatever the remote is on, for the phone pages shown on TV. */
object TvRing : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this

    private class Node(private val source: InteractionSource) : androidx.compose.ui.Modifier.Node(), DrawModifierNode {
        private var focused = false

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect {
                    if (it is FocusInteraction.Focus) focused = true
                    if (it is FocusInteraction.Unfocus) focused = false
                    invalidateDraw()
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (focused) {
                val line = 3.dp.toPx()
                val round = CornerRadius(14.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = round)
                drawRoundRect(Color.White, cornerRadius = round, style = Stroke(line))
                drawRoundRect(Color(0xFFFF7A59), cornerRadius = round, style = Stroke(line / 2))
            }
        }
    }
}
