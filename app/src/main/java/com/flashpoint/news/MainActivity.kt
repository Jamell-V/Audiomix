package com.flashpoint.news

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private val Ember = Color(0xFFB4664A)

private val Day = lightColorScheme(
    primary = Ember, onPrimary = Color.White, background = Color(0xFFF7F2EC), onBackground = Color(0xFF1D1916),
    surface = Color(0xFFFFFBF7), onSurface = Color(0xFF1D1916), surfaceVariant = Color(0xFFEDE4DA), onSurfaceVariant = Color(0xFF6B6058),
)
private val Night = darkColorScheme(
    primary = Color(0xFFE0A184), onPrimary = Color(0xFF2B140A), background = Color(0xFF141110), onBackground = Color(0xFFF1EAE4),
    surface = Color(0xFF1E1A18), onSurface = Color(0xFFF1EAE4), surfaceVariant = Color(0xFF2B2522), onSurfaceVariant = Color(0xFFB9ADA4),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        accentNow = Ember
        News.warm(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Night else Day) { NewsScreen() }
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
