package com.music.bitchord.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.icons.PrismGlyphs
import com.music.bitchord.ui.player.FireEffect
import com.music.bitchord.ui.player.FireFlames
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

/** The like button: a line-drawn flame like the other header button, with a soft fire on tap. */
@Composable
fun FireButton(liked: Boolean, onClick: () -> Unit) {
    val burn = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (burn.value < 1f) FireFlames(burn.value)
        MenuCircleButton(icon = if (liked) PrismGlyphs.FireFilled else PrismGlyphs.Fire, active = liked) {
            scope.launch { FireEffect.play(burn) }
            onClick()
        }
    }
}
