package com.gr4nt.aurabrowser.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Aura's own line icons, drawn for this app on a 24-unit grid with rounded 1.8-unit strokes.
 * They are not SF Symbols or Material icons.
 */
object AuraIcons {
    private fun icon(name: String, vararg paths: String, filled: Set<Int> = emptySet(), stroke: Float = 1.8f): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEachIndexed { i, d ->
            if (i in filled) {
                b.addPath(addPathNodes(d), fill = SolidColor(Color.Black))
            } else {
                b.addPath(
                    addPathNodes(d),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = stroke,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        return b.build()
    }

    val Back = icon("back", "M14.5 5L7.5 12l7 7")
    val Forward = icon("forward", "M9.5 5l7 7-7 7")
    val Share = icon("share", "M12 14.5V3.5", "M8 7l4-4 4 4", "M8.5 10H7a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7a2 2 0 0 0-2-2h-1.5")
    val Book = icon("book", "M12 6.5C10.2 5.2 7.6 4.8 4 5v13c3.6-.2 6.2.2 8 1.5", "M12 6.5c1.8-1.3 4.4-1.7 8-1.5v13c-3.6-.2-6.2.2-8 1.5", "M12 6.5v13")
    val Tabs = icon("tabs", "M8 8V6.5A2.5 2.5 0 0 1 10.5 4h7A2.5 2.5 0 0 1 20 6.5v7a2.5 2.5 0 0 1-2.5 2.5H16", "M4 10.5A2.5 2.5 0 0 1 6.5 8h7a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1-2.5 2.5h-7A2.5 2.5 0 0 1 4 17.5z")
    val Plus = icon("plus", "M12 5v14", "M5 12h14")
    val Close = icon("close", "M6.5 6.5l11 11", "M17.5 6.5l-11 11")
    val Search = icon("search", "M10.5 4a6.5 6.5 0 1 1 0 13 6.5 6.5 0 0 1 0-13z", "M15.5 15.5L20 20")
    val Reload = icon("reload", "M19 12a7 7 0 1 1-2.05-4.95", "M19 4.5V8h-3.5")
    val Lock = icon("lock", "M7 11V8.5a5 5 0 0 1 10 0V11", "M6.5 11h11a1.5 1.5 0 0 1 1.5 1.5v6a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 18.5v-6A1.5 1.5 0 0 1 6.5 11z", stroke = 2f)
    val PageMenu = icon("page_menu", "M7 4h7l4 4v10.5A1.5 1.5 0 0 1 16.5 20h-9A1.5 1.5 0 0 1 6 18.5v-13A1.5 1.5 0 0 1 7.5 4", "M9 12h6", "M9 15.5h4")
    val TextSize = icon("text_size", "M3.5 18l4-11 4 11", "M5 14h5", "M13.5 18l3-8 3 8", "M14.6 15.5h3.8")
    val Reader = icon("reader", "M5 6h14", "M5 10h14", "M5 14h14", "M5 18h9")
    val Translate = icon("translate", "M4 6h9", "M8.5 4v2", "M11 6c-.8 3.6-3.4 6.4-6.5 8", "M6.5 9.5c1 1.8 2.6 3.3 4.5 4.2", "M13 20l3.5-8 3.5 8", "M14.2 17.3h4.6")
    val Desktop = icon("desktop", "M4.5 5h15A1.5 1.5 0 0 1 21 6.5v9a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 15.5v-9A1.5 1.5 0 0 1 4.5 5z", "M9 20.5h6", "M12 17v3.5")
    val Find = icon("find", "M10 4.5a5.5 5.5 0 1 1 0 11 5.5 5.5 0 0 1 0-11z", "M14 14l5.5 5.5", "M7.8 10h4.4")
    val HideBars = icon("hide_bars", "M3 12s3.2-6 9-6 9 6 9 6-3.2 6-9 6-9-6-9-6z", "M12 9.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z", "M4 4l16 16")
    val Picker = icon("picker", "M12 3v4", "M12 17v4", "M3 12h4", "M17 12h4", "M12 8.5a3.5 3.5 0 1 1 0 7 3.5 3.5 0 0 1 0-7z")
    val Download = icon("download", "M12 4v11", "M7.5 10.5L12 15l4.5-4.5", "M5 19.5h14")
    val Shield = icon("shield", "M12 3.5l7 2.5v5.5c0 4.4-2.9 7.6-7 9-4.1-1.4-7-4.6-7-9V6z", "M9 12l2 2 4-4")
    val Star = icon("star", "M12 4l2.4 5 5.4.6-4 3.7 1.1 5.4L12 16l-4.9 2.7 1.1-5.4-4-3.7 5.4-.6z")
    val Bookmark = icon("bookmark", "M7 4.5h10a1 1 0 0 1 1 1V20l-6-4-6 4V5.5a1 1 0 0 1 1-1z")
    val Glasses = icon("reading_list", "M3 13.5a3.5 3.5 0 1 0 7 0 3.5 3.5 0 0 0-7 0z", "M14 13.5a3.5 3.5 0 1 0 7 0 3.5 3.5 0 0 0-7 0z", "M10 13.2c1.2-.8 2.8-.8 4 0", "M3.3 12.5l2-5.5", "M20.7 12.5l-2-5.5")
    val Clock = icon("history", "M12 3.5a8.5 8.5 0 1 1 0 17 8.5 8.5 0 0 1 0-17z", "M12 7.5V12l3 2")
    val Settings = icon("settings", "M4 7h9", "M17 7h3", "M15 5a2 2 0 1 1 0 4 2 2 0 0 1 0-4z", "M4 17h3", "M11 17h9", "M9 15a2 2 0 1 1 0 4 2 2 0 0 1 0-4z")
    val Sidebar = icon("sidebar", "M5 4.5h14A1.5 1.5 0 0 1 20.5 6v12a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18V6A1.5 1.5 0 0 1 5 4.5z", "M9.5 4.5v15")
    val More = icon("more", "M6 12h.01", "M12 12h.01", "M18 12h.01", stroke = 3f)
    val Private = icon("private", "M4 10c2-1.5 4.7-2.3 8-2.3s6 .8 8 2.3", "M6 10l1-4.5h10l1 4.5", "M5 15.5a2.5 2.5 0 1 0 5 0 2.5 2.5 0 0 0-5 0z", "M14 15.5a2.5 2.5 0 1 0 5 0 2.5 2.5 0 0 0-5 0z", "M10 15.2c1.3-.6 2.7-.6 4 0")
    val Group = icon("group", "M4 6.5A1.5 1.5 0 0 1 5.5 5h4L11 7h7.5A1.5 1.5 0 0 1 20 8.5v9a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 17.5z")
    val Grid = icon("grid", "M5 5h5.5v5.5H5z", "M13.5 5H19v5.5h-5.5z", "M5 13.5h5.5V19H5z", "M13.5 13.5H19V19h-5.5z")
    val List = icon("list", "M8.5 6.5H20", "M8.5 12H20", "M8.5 17.5H20", "M4 6.5h.01", "M4 12h.01", "M4 17.5h.01")
    val Check = icon("check", "M5 12.5l4.5 4.5L19 7.5")
    val Home = icon("home", "M4 11l8-6.5 8 6.5", "M6.5 9.5V19h11V9.5")
    val Trash = icon("trash", "M4.5 7h15", "M9.5 7V5h5v2", "M6.5 7l1 12.5h9l1-12.5")
    val ChevronDown = icon("chevron_down", "M6.5 9.5L12 15l5.5-5.5")
    val ChevronUp = icon("chevron_up", "M6.5 14.5L12 9l5.5 5.5")
    val Copy = icon("copy", "M9 9h9.5a1.5 1.5 0 0 1 1.5 1.5V19a1.5 1.5 0 0 1-1.5 1.5H10.5A1.5 1.5 0 0 1 9 19z", "M15 9V5.5A1.5 1.5 0 0 0 13.5 4h-8A1.5 1.5 0 0 0 4 5.5v8A1.5 1.5 0 0 0 5.5 15H9")
    val Pause = icon("pause", "M9 6.5v11", "M15 6.5v11", stroke = 2.2f)
    val Play = icon("play", "M8.5 5.8v12.4l9.6-6.2z")
    val Folder = icon("folder", "M3.5 7.5a2 2 0 0 1 2-2h4l2 2.2h7a2 2 0 0 1 2 2v7.8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z")
    val File = icon("file", "M7 3.5h6.5L18 8v11.5a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z", "M13.5 3.5V8H18")
    val Film = icon("film", "M4.5 5.5h15v13h-15z", "M8.5 5.5v13", "M15.5 5.5v13", "M4.5 12h4", "M15.5 12h4")
    val Music = icon("music", "M9 17.5V6l10-2v11.5", "M9 17.5a2.5 2.5 0 1 1-5 0a2.5 2.5 0 0 1 5 0z", "M19 15.5a2.5 2.5 0 1 1-5 0a2.5 2.5 0 0 1 5 0z")
    val Image = icon("image", "M4.5 5.5h15v13h-15z", "M4.5 15.5l4.5-4.5 4 4 2.5-2.5 4 4", "M15 9.5a1.2 1.2 0 1 1-2.4 0a1.2 1.2 0 0 1 2.4 0z")
    val Archive = icon("archive", "M4.5 7.5h15v11h-15z", "M3.5 4.5h17v3h-17z", "M10 11h4")
    val Phone = icon("phone", "M8 3.5h8a1.5 1.5 0 0 1 1.5 1.5v14a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 19V5A1.5 1.5 0 0 1 8 3.5z", "M11 17.5h2")
    val Mic = icon("mic", "M12 3.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3z", "M6 11.5a6 6 0 0 0 12 0", "M12 17.5v3")
}
