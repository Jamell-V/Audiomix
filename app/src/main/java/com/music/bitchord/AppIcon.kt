package com.music.bitchord

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The nine home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter; exactly one is enabled at a time.
 */
enum class AppIcon(val alias: String, val iconRes: Int, val labelRes: Int, val previewRes: Int? = null) {
    Default("LauncherDefault", R.mipmap.ic_launcher, R.string.app_icon_default),
    Cream("LauncherGlassLight", R.mipmap.ic_liquid_glass, R.string.app_icon_amx_cream),
    Peach("LauncherGlassDark", R.mipmap.ic_liquid_glass_dark, R.string.app_icon_amx_peach),
    Sage("LauncherGlassClear", R.mipmap.ic_liquid_glass_clear, R.string.app_icon_amx_sage),
    Dusk("LauncherGlassClearDark", R.mipmap.ic_liquid_glass_clear_dark, R.string.app_icon_amx_dusk),
    Rose("LauncherSamsungGlass", R.mipmap.ic_samsung_glass, R.string.app_icon_amx_rose),
    Sand("LauncherSamsungGlassDark", R.mipmap.ic_samsung_glass_dark, R.string.app_icon_amx_sand),
    Night("LauncherSamsungGlassClear", R.mipmap.ic_samsung_glass_clear, R.string.app_icon_amx_night),
    Black("LauncherMonochrome", R.mipmap.ic_monochrome, R.string.app_icon_amx_black);

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.music.bitchord.$alias")

    companion object {
        /** Choices that are gone; their aliases are only there so an old pick still has an icon until it is moved. */
        private val RETIRED = listOf(
            "LauncherSamsungGlassClearDark", "LauncherPixelGlass", "LauncherPixelGlassDark", "LauncherPixelGlassClear",
            "LauncherPixelGlassClearDark", "LauncherNeonSilver", "LauncherNeonCyan", "LauncherNeonViolet", "LauncherSamsungNeonSilver",
        )

        /** Moves a retired choice back to the main icon. */
        fun tidy(context: Context) {
            val pm = context.packageManager
            val old = RETIRED.map { ComponentName(context.packageName, "com.music.bitchord.$it") }
                .filter { pm.getComponentEnabledSetting(it) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            if (old.isEmpty()) return
            apply(context, Default)
            old.forEach { pm.setComponentEnabledSetting(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
        }

        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: Default
        }

        /** Enables [icon] before disabling the rest so there is never a moment with no launcher entry. */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
