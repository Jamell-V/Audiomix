package com.music.bitchord.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.icons.PrismGlyphs
import com.music.bitchord.ui.player.FireEffect
import com.music.bitchord.ui.player.FireIcon
import kotlinx.coroutines.launch

/** The fire effect's switch, kept on the phone. */
object FirePrefs {
    private fun store(context: Context) = context.getSharedPreferences("player_menu", Context.MODE_PRIVATE)
    fun load(context: Context) {
        FireEffect.enabled = store(context).getBoolean("fire_effect", true)
    }
    fun set(context: Context, on: Boolean) {
        FireEffect.enabled = on
        store(context).edit().putBoolean("fire_effect", on).apply()
    }
}

/** The like button: a line-drawn flame like the other header button, which catches fire inside on tap. */
@Composable
fun FireButton(liked: Boolean, onClick: () -> Unit) {
    val burn = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    MenuCircleButton(
        icon = PrismGlyphs.Fire,
        active = liked,
        glyph = { tint -> FireIcon(burn.value, liked, tint, if (liked) "Liked" else "Like", Modifier.size(24.dp)) },
    ) {
        scope.launch { FireEffect.play(burn) }
        onClick()
    }
}
