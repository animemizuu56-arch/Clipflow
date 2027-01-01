package com.affm.clipflow

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Ikon garis yang sama dengan versi web (index.html). */
object Ic {
    private fun icon(name: String, d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()

    val Film by lazy { icon("film", "M12.296 3.464l3.02 3.956 M20.2 6 3 11l-.9-2.4c-.3-1.1.3-2.2 1.3-2.5l13.5-4c1.1-.3 2.2.3 2.5 1.3z M3 11h18v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z M6.18 5.276l3.1 3.899") }
    val Upload by lazy { icon("upload", "M12 3v12 M17 8l-5-5-5 5 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4") }
    val Home by lazy { icon("home", "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8 M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z") }
    val Idea by lazy { icon("idea", "M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5 M9 18h6 M10 22h4") }
    val Script by lazy { icon("script", "M14.364 13.634a2 2 0 0 0-.506.854l-.837 2.87a.5.5 0 0 0 .62.62l2.87-.837a2 2 0 0 0 .854-.506l4.013-4.009a1 1 0 0 0-3.004-3.004z M14.487 7.858A1 1 0 0 1 14 7V2 M20 19.645V20a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l2.516 2.516 M8 18h1") }
    val Plan by lazy { icon("plan", "M8 2v3 M16 2v3 M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z M3 9h18 M8 13h.01 M12 13h.01 M16 13h.01 M8 17h.01 M12 17h.01 M16 17h.01") }
    val Library by lazy { icon("library", "M16 6l4 14 M12 6v14 M8 8v12 M4 4v16") }
    val Chart by lazy { icon("chart", "M3 3v16a2 2 0 0 0 2 2h16 M18 17V9 M13 17V5 M8 17v-3") }
    val Settings by lazy { icon("settings", "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915 M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val Plus by lazy { icon("plus", "M5 12h14 M12 5v14") }
    val More by lazy { icon("more", "M4 5h16 M4 12h16 M4 19h16") }
    val X by lazy { icon("x", "M18 6 6 18 M6 6l12 12") }
    val Download by lazy { icon("download", "M12 15V3 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5") }
    val Eye by lazy { icon("eye", "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0 M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val EyeOff by lazy { icon("eye-off", "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.8 10.8 0 0 1-1.444 2.49 M14.084 14.158a3 3 0 0 1-4.242-4.242 M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143 M2 2l20 20") }
    val Logout by lazy { icon("logout", "M16 17l5-5-5-5 M21 12H9 M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4") }
    val Search by lazy { icon("search", "M21 21l-4.34-4.34 M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z") }
    val Edit by lazy { icon("edit", "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z M15 5l4 4") }
    val Trash by lazy { icon("trash", "M10 11v6 M14 11v6 M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6 M3 6h18 M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2") }
    val Cycle by lazy { icon("cycle", "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8 M21 3v5h-5 M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16 M8 16H3v5") }
    val Check by lazy { icon("check", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z M16 9l-5.5 5.5L8 12") }
    val Left by lazy { icon("left", "M9 18l6-6-6-6") }
    val Play by lazy { icon("play", "M6 3l14 9-14 9z") }
    val Pause by lazy { icon("pause", "M7 4h3v16H7z M14 4h3v16h-3z") }
    val Chat by lazy { icon("chat", "M7.9 20A9 9 0 1 0 4 16.1L2 22Z") }
    val Send by lazy { icon("send", "M22 2L11 13 M22 2l-7 20-4-9-9-4z") }
    val Spark by lazy { icon("spark", "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9z M19 15v5 M16.5 17.5h5") }
    val Diamond by lazy { icon("diamond", "M12 3l9 9-9 9-9-9z") }
    val Scissors by lazy { icon("scissors", "M9 6a3 3 0 1 1-6 0a3 3 0 0 1 6 0z M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0z M8.1 8.1L12 12 M20 4L8.1 15.9 M14.8 14.8L20 20") }
    val Undo by lazy { icon("undo", "M9 14L4 9l5-5 M4 9h10.5a5.5 5.5 0 0 1 0 11H11") }
    val Redo by lazy { icon("redo", "M15 14l5-5-5-5 M20 9H9.500a5.500 5.500 0 0 0 0 11H13") }
    val Copy by lazy { icon("copy", "M9 9h11v11H9z M5 15H4V4h11v1") }
    val Speed by lazy { icon("speed", "M12 14l4-4 M3.34 19a10 10 0 1 1 17.32 0") }
    val Volume by lazy { icon("volume", "M11 5L6 9H2v6h4l5 4z M15.5 8.5a5 5 0 0 1 0 7 M19 5a10 10 0 0 1 0 14") }
    val Text by lazy { icon("text", "M4 7V4h16v3 M9 20h6 M12 4v16") }
    val Filter by lazy { icon("filter", "M14 9a5 5 0 1 1-10 0a5 5 0 0 1 10 0z M20 15a5 5 0 1 1-10 0a5 5 0 0 1 10 0z") }
    val Music by lazy { icon("music", "M9 18V5l12-2v13 M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0z M21 16a3 3 0 1 1-6 0a3 3 0 0 1 6 0z") }
    val Ratio by lazy { icon("ratio", "M6 3h12v18H6z") }
    val Zoom by lazy { icon("zoom", "M19 11a8 8 0 1 1-16 0a8 8 0 0 1 16 0z M21 21l-4.3-4.3 M11 8v6 M8 11h6") }
    val Wand by lazy { icon("wand", "M15 4V2 M15 16v-2 M8 9h2 M20 9h2 M17.8 11.8L19 13 M17.8 6.2L19 5 M3 21l9-9 M12.2 6.2L11 5") }
    val Back by lazy { icon("back", "M15 18l-6-6 6-6") }
    val Share by lazy { icon("share", "M4 12v8h16v-8 M16 6l-4-4-4 4 M12 2v13") }
    val ArrowLeft by lazy { icon("arrowleft", "M19 12H5 M12 19l-7-7 7-7") }
    val ArrowRight by lazy { icon("arrowright", "M5 12h14 M12 5l7 7-7 7") }
    val Bolt by lazy { icon("bolt", "M13 2L4 14h7l-1 8 9-12h-7z") }
    val Sliders by lazy { icon("sliders", "M4 6h9 M17 6h3 M15 4v4 M4 12h3 M11 12h9 M9 10v4 M4 18h11 M19 18h1 M17 16v4") }
    val Rotate by lazy { icon("rotate", "M21 12a9 9 0 1 1-3-6.7 M21 4v5h-5") }
    val Blend by lazy { icon("blend", "M4 4h10v10H4z M10 10h10v10H10z") }
    val Picture by lazy { icon("picture", "M4 4h16v16H4z M4 16l5-5 4 4 3-3 4 4 M15 8h.01") }
    val Marker by lazy { icon("marker", "M6 3h12v18l-6-4-6 4z") }
    val ToStart by lazy { icon("tostart", "M5 5v14 M20 12H9 M14 6l-6 6 6 6") }
    val ToEnd by lazy { icon("toend", "M19 5v14 M4 12h11 M10 6l6 6-6 6") }
    val Expand by lazy { icon("expand", "M4 9V4h5 M15 4h5v5 M20 15v5h-5 M9 20H4v-5") }
    val Shrink by lazy { icon("shrink", "M9 4v5H4 M20 9h-5V4 M15 20v-5h5 M4 15h5v5") }
    val Caption by lazy { icon("caption", "M3 5h18v14H3z M7 11h4 M14 11h3 M7 15h10") }
    val Layers by lazy { icon("layers", "M12 3l9 5-9 5-9-5z M3 13l9 5 9-5") }
    val Up by lazy { icon("up", "M12 19V5 M5 12l7-7 7 7") }
    val Down by lazy { icon("down", "M12 5v14 M19 12l-7 7-7-7") }
}
