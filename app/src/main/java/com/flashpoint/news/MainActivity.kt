package com.flashpoint.news

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color

private fun day(accent: Color) = lightColorScheme(
    primary = accent, onPrimary = Color.White, background = Color(0xFFF7F2EC), onBackground = Color(0xFF1D1916),
    surface = Color(0xFFFFFBF7), onSurface = Color(0xFF1D1916), surfaceVariant = Color(0xFFEDE4DA), onSurfaceVariant = Color(0xFF6B6058),
    secondaryContainer = Color(0xFFEDE4DA), onSecondaryContainer = Color(0xFF1D1916),
)
private fun night(accent: Color, black: Boolean) = darkColorScheme(
    primary = accent, onPrimary = Color(0xFF1C110C), background = if (black) Color.Black else Color(0xFF141110), onBackground = Color(0xFFF1EAE4),
    surface = if (black) Color(0xFF100E0D) else Color(0xFF1E1A18), onSurface = Color(0xFFF1EAE4), surfaceVariant = Color(0xFF2B2522), onSurfaceVariant = Color(0xFFB9ADA4),
    secondaryContainer = Color(0xFF2B2522), onSecondaryContainer = Color(0xFFF1EAE4),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Look.load(this)
        NewsLook.load(this)
        News.warm(this)
        setContent {
            val dark = Look.theme >= 2 || (Look.theme == 0 && isSystemInDarkTheme())
            val (_, onLight, onDark) = Look.accents[Look.accent]
            val accent = if (dark) onDark else onLight
            SideEffect { accentNow = accent }
            MaterialTheme(colorScheme = if (dark) night(accent, Look.theme == 3) else day(accent)) { NewsScreen() }
        }
    }

    override fun onResume() {
        super.onResume()
        Updater.check(this)
    }

    /** Closing the app fetches what the next opening will show. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) News.refreshAhead(this)
    }
}
