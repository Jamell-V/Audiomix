package com.music.bitchord.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The player menu's own icons: one line weight, the one Download and Timer had,
 * over a soft fill of the same colour, as Connect was shaded.
 */
object SongMenuIcons {
    val Radio: ImageVector by lazy { icon("Radio", listOf("M7.4 12a4.6 4.6 0 1 0 9.2 0a4.6 4.6 0 1 0 -9.2 0z", "M5.6 18.4a9 9 0 0 1 0-12.8L8.5 8.5a4.9 4.9 0 0 0 0 7z", "M18.4 5.6a9 9 0 0 1 0 12.8L15.5 15.5a4.9 4.9 0 0 0 0-7z"), listOf("M8.5 15.5a4.9 4.9 0 0 1 0-7M15.5 8.5a4.9 4.9 0 0 1 0 7M5.6 18.4a9 9 0 0 1 0-12.8M18.4 5.6a9 9 0 0 1 0 12.8"), listOf("M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z")) }
    val Download: ImageVector by lazy { icon("Download", listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z"), listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z", "M12 7.2v6.6M9.2 11.2 12 14l2.8-2.8M8.6 16.9h6.8"), emptyList()) }
    val Downloaded: ImageVector by lazy { icon("Downloaded", listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z"), listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z", "M8 12.3l2.8 2.8L16.2 9.700"), emptyList()) }
    val Playlist: ImageVector by lazy { icon("Playlist", listOf("M15.4 12.4h3.4000000000000004a3 3 0 0 1 3 3v3.4000000000000004a3 3 0 0 1 -3 3h-3.4000000000000004a3 3 0 0 1 -3 -3v-3.4000000000000004a3 3 0 0 1 3 -3z", "M4 6.5H17L13 11.5L10 16.5H4z"), listOf("M4 6.5h13M4 11.5h9M4 16.500h6M17.100 14.200v5.800M14.200 17.100h5.800"), emptyList()) }
    val Timer: ImageVector by lazy { icon("Timer", listOf("M4.2 13a7.8 7.8 0 1 0 15.6 0a7.8 7.8 0 1 0 -15.6 0z"), listOf("M4.2 13a7.8 7.8 0 1 0 15.6 0a7.8 7.8 0 1 0 -15.6 0z", "M12 9.400V13l2.600 1.600M2.900 6.200 6.200 3M21.100 6.200 17.800 3"), emptyList()) }
    val Artist: ImageVector by lazy { icon("Artist", listOf("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M4.500 20c.6-3.7 3.7-5.8 7.500-5.800s6.900 2.1 7.500 5.800z"), listOf("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M4.500 20c.6-3.7 3.7-5.8 7.500-5.800s6.900 2.1 7.500 5.800"), emptyList()) }
    val Album: ImageVector by lazy { icon("Album", listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z"), listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z", "M9.3 12a2.7 2.7 0 1 0 5.4 0a2.7 2.7 0 1 0 -5.4 0z"), listOf("M11.1 12a0.9 0.9 0 1 0 1.8 0a0.9 0.9 0 1 0 -1.8 0z")) }
    val Details: ImageVector by lazy { icon("Details", listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z"), listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z", "M12 11.200v5.100"), listOf("M10.65 7.9a1.35 1.35 0 1 0 2.7 0a1.35 1.35 0 1 0 -2.7 0z")) }
    val Skip: ImageVector by lazy { icon("Skip", listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z"), listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z", "M8 12h8"), emptyList()) }
    val PlayNext: ImageVector by lazy { icon("PlayNext", listOf("M14.500 13.800v6.400l5.800-3.200z"), listOf("M4 6.500h15M4 11.500h15M4 16.500h6.500", "M14.500 13.800v6.400l5.800-3.200z"), emptyList()) }
    val Queue: ImageVector by lazy { icon("Queue", listOf("M12.700000000000001 17.6a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z"), listOf("M4 6.500h13M4 11.500h11M4 16.500h6", "M12.700000000000001 17.6a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z", "M17.900 17.600v-7.600l3 1.100"), emptyList()) }
    val Mic: ImageVector by lazy { icon("Mic", listOf("M12.0 3h0.0a3.2 3.2 0 0 1 3.2 3.2v5.199999999999999a3.2 3.2 0 0 1 -3.2 3.2h-0.0a3.2 3.2 0 0 1 -3.2 -3.2v-5.199999999999999a3.2 3.2 0 0 1 3.2 -3.2z"), listOf("M12.0 3h0.0a3.2 3.2 0 0 1 3.2 3.2v5.199999999999999a3.2 3.2 0 0 1 -3.2 3.2h-0.0a3.2 3.2 0 0 1 -3.2 -3.2v-5.199999999999999a3.2 3.2 0 0 1 3.2 -3.2z", "M5.500 11.200a6.500 6.500 0 0 0 13 0M12 17.700V21M8.800 21h6.400"), emptyList()) }
    val Connect: ImageVector by lazy { icon("Connect", listOf("M4.800000000000001 4.6h9.4a2.2 2.2 0 0 1 2.2 2.2v6.4a2.2 2.2 0 0 1 -2.2 2.2h-9.4a2.2 2.2 0 0 1 -2.2 -2.2v-6.4a2.2 2.2 0 0 1 2.2 -2.2z"), listOf("M17.500 7V6.800a2.2 2.2 0 0 0-2.2-2.200H4.800a2.2 2.2 0 0 0-2.200 2.200v6.400a2.2 2.2 0 0 0 2.2 2.2H11M7 19.500h4.500", "M16 10h3.4000000000000004a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-3.4000000000000004a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z", "M16.900 17.200h1.600"), emptyList()) }
    val Settings: ImageVector by lazy { icon("Settings", listOf("M10.11 4.95L10.55 2.81A9.3 9.3 0 0 1 13.45 2.81L13.89 4.95A7.3 7.3 0 0 1 15.65 5.68L15.65 5.68L17.47 4.48A9.3 9.3 0 0 1 19.52 6.53L18.32 8.35A7.3 7.3 0 0 1 19.05 10.11L19.05 10.11L21.19 10.55A9.3 9.3 0 0 1 21.19 13.45L19.05 13.89A7.3 7.3 0 0 1 18.32 15.65L18.32 15.65L19.52 17.47A9.3 9.3 0 0 1 17.47 19.52L15.65 18.32A7.3 7.3 0 0 1 13.89 19.05L13.89 19.05L13.45 21.19A9.3 9.3 0 0 1 10.55 21.19L10.11 19.05A7.3 7.3 0 0 1 8.35 18.32L8.35 18.32L6.53 19.52A9.3 9.3 0 0 1 4.48 17.47L5.68 15.65A7.3 7.3 0 0 1 4.95 13.89L4.95 13.89L2.81 13.45A9.3 9.3 0 0 1 2.81 10.55L4.95 10.11A7.3 7.3 0 0 1 5.68 8.35L5.68 8.35L4.48 6.53A9.3 9.3 0 0 1 6.53 4.48L8.35 5.68A7.3 7.3 0 0 1 10.11 4.95zM8.9 12a3.1 3.1 0 1 0 6.2 0a3.1 3.1 0 1 0 -6.2 0z"), listOf("M10.11 4.95L10.55 2.81A9.3 9.3 0 0 1 13.45 2.81L13.89 4.95A7.3 7.3 0 0 1 15.65 5.68L15.65 5.68L17.47 4.48A9.3 9.3 0 0 1 19.52 6.53L18.32 8.35A7.3 7.3 0 0 1 19.05 10.11L19.05 10.11L21.19 10.55A9.3 9.3 0 0 1 21.19 13.45L19.05 13.89A7.3 7.3 0 0 1 18.32 15.65L18.32 15.65L19.52 17.47A9.3 9.3 0 0 1 17.47 19.52L15.65 18.32A7.3 7.3 0 0 1 13.89 19.05L13.89 19.05L13.45 21.19A9.3 9.3 0 0 1 10.55 21.19L10.11 19.05A7.3 7.3 0 0 1 8.35 18.32L8.35 18.32L6.53 19.52A9.3 9.3 0 0 1 4.48 17.47L5.68 15.65A7.3 7.3 0 0 1 4.95 13.89L4.95 13.89L2.81 13.45A9.3 9.3 0 0 1 2.81 10.55L4.95 10.11A7.3 7.3 0 0 1 5.68 8.35L5.68 8.35L4.48 6.53A9.3 9.3 0 0 1 6.53 4.48L8.35 5.68A7.3 7.3 0 0 1 10.11 4.95z", "M8.9 12a3.1 3.1 0 1 0 6.2 0a3.1 3.1 0 1 0 -6.2 0z"), emptyList()) }
    val Menu: ImageVector by lazy { icon("Menu", listOf("M5.8 3.8h2.8a2 2 0 0 1 2 2v2.8a2 2 0 0 1 -2 2h-2.8a2 2 0 0 1 -2 -2v-2.8a2 2 0 0 1 2 -2z", "M15.4 13.4h2.8a2 2 0 0 1 2 2v2.8a2 2 0 0 1 -2 2h-2.8a2 2 0 0 1 -2 -2v-2.8a2 2 0 0 1 2 -2z"), listOf("M5.8 3.8h2.8a2 2 0 0 1 2 2v2.8a2 2 0 0 1 -2 2h-2.8a2 2 0 0 1 -2 -2v-2.8a2 2 0 0 1 2 -2z", "M15.4 3.8h2.8a2 2 0 0 1 2 2v2.8a2 2 0 0 1 -2 2h-2.8a2 2 0 0 1 -2 -2v-2.8a2 2 0 0 1 2 -2z", "M5.8 13.4h2.8a2 2 0 0 1 2 2v2.8a2 2 0 0 1 -2 2h-2.8a2 2 0 0 1 -2 -2v-2.8a2 2 0 0 1 2 -2z", "M15.4 13.4h2.8a2 2 0 0 1 2 2v2.8a2 2 0 0 1 -2 2h-2.8a2 2 0 0 1 -2 -2v-2.8a2 2 0 0 1 2 -2z"), emptyList()) }
    val Share: ImageVector by lazy { icon("Share", listOf("M6.75 10h10.5a2 2 0 0 1 2 2v6.5a2 2 0 0 1 -2 2h-10.5a2 2 0 0 1 -2 -2v-6.5a2 2 0 0 1 2 -2z"), listOf("M7.5 10H6.75a2 2 0 0 0-2 2v6.5a2 2 0 0 0 2 2h10.5a2 2 0 0 0 2-2V12a2 2 0 0 0-2-2h-.75", "M12 14.500V3.800M8.400 7.200 12 3.600l3.600 3.600"), emptyList()) }
    val Check: ImageVector by lazy { icon("Check", listOf("M3.1999999999999993 12a8.8 8.8 0 1 0 17.6 0a8.8 8.8 0 1 0 -17.6 0z"), listOf("M7 12.500l3.3 3.300L17 9"), emptyList()) }

    private fun icon(name: String, shade: List<String>, lines: List<String>, solid: List<String>): ImageVector =
        ImageVector.Builder("Menu$name", 24.dp, 24.dp, 24f, 24f).apply {
            val ink = SolidColor(Color.Black)
            shade.forEach { addPath(addPathNodes(it), pathFillType = PathFillType.EvenOdd, fill = ink, fillAlpha = 0.26f) }
            lines.forEach {
                addPath(addPathNodes(it), stroke = ink, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
            solid.forEach { addPath(addPathNodes(it), fill = ink) }
        }.build()
}
