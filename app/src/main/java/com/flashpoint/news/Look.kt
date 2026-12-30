package com.flashpoint.news

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The app's own settings, all remembered. */
internal object Look {
    val themes = listOf("System", "Light", "Dark", "Black")
    val glasses = listOf("Off", "Clear", "Frosted", "Liquid")
    val backgrounds = listOf("Plain", "Soft glow", "Grain")
    val saving = listOf("Always", "Wi-Fi only", "Off")

    /** Name, the colour on light pages, the colour on dark ones. */
    val accents = listOf(
        Triple("Terracotta", Color(0xFFB4664A), Color(0xFFE0A184)),
        Triple("Peach", Color(0xFFB9735A), Color(0xFFF0BFA6)),
        Triple("Sand", Color(0xFF8C7450), Color(0xFFD9C29A)),
        Triple("Sage", Color(0xFF5F7A62), Color(0xFFAECBB0)),
        Triple("Mist", Color(0xFF52708C), Color(0xFFA9C4DC)),
        Triple("Plum", Color(0xFF7E5F7C), Color(0xFFD3B3D0)),
    )

    var theme by mutableStateOf(0)
        private set
    var accent by mutableStateOf(0)
        private set
    var glass by mutableStateOf(2)
        private set
    var background by mutableStateOf(2)
        private set
    var save by mutableStateOf(0)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("flashpoint_look", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        theme = p.getInt("theme", 0).coerceIn(themes.indices)
        accent = p.getInt("accent", 0).coerceIn(accents.indices)
        glass = p.getInt("glass", 2).coerceIn(glasses.indices)
        background = p.getInt("background", 2).coerceIn(backgrounds.indices)
        save = p.getInt("save", 0).coerceIn(saving.indices)
        GlassLook.level = glass
    }

    private fun keep(context: Context, key: String, value: Int) = prefs(context).edit().putInt(key, value).apply()

    fun setTheme(context: Context, i: Int) { theme = i; keep(context, "theme", i) }
    fun setAccent(context: Context, i: Int) { accent = i; keep(context, "accent", i) }
    fun setGlass(context: Context, i: Int) { glass = i; GlassLook.level = i; keep(context, "glass", i) }
    fun setBackground(context: Context, i: Int) { background = i; keep(context, "background", i) }
    fun setSave(context: Context, i: Int) { save = i; keep(context, "save", i) }
}
