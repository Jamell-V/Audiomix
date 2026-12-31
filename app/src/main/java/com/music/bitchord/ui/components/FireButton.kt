package com.music.bitchord.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.Customize
import com.music.bitchord.ui.CustomizeStore
import com.music.bitchord.ui.icons.PrismGlyphs
import com.music.bitchord.ui.icons.SfIcons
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

/** The like button: the flame, or the heart it was once held into; fire plays in the flame on liking. */
@Composable
fun FireButton(liked: Boolean, onClick: () -> Unit) {
    val burn = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val heart = Customize.likeIcon.collectAsStateWithLifecycle().value == 1
    val swap = { CustomizeStore.set("like_icon", if (heart) 0 else 1) }
    if (heart) {
        MenuCircleButton(icon = if (liked) SfIcons.HeartFill else SfIcons.Heart, active = liked, onLongClick = swap, onClick = onClick)
    } else {
        MenuCircleButton(
            icon = PrismGlyphs.Fire,
            active = liked,
            glyph = { tint -> FireIcon(burn.value, liked, tint, if (liked) "Liked" else "Like", Modifier.size(24.dp), line = 2.2f, shaded = true) },
            onLongClick = swap,
        ) {
            // Fire is for liking; taking a like back drains it instead.
            scope.launch { if (liked) FireEffect.putOut(burn) else FireEffect.play(burn) }
            onClick()
        }
    }
}
