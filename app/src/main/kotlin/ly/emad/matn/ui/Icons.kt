package ly.emad.matn.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** أيقونات التطبيق، خطوط بسماكة واحدة. [mirror] لما له اتجاه يتبع لغة الواجهة. */
object Icons {
    private fun make(d: String, mirror: Boolean = false, fill: Boolean = false): ImageVector = ImageVector.Builder("i", 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
        .addPath(addPathNodes(d), fill = if (fill) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    private const val STAR_PATH = "M12 4l2.4 5 5.6 0.7-4.1 3.8 1 5.5-4.9-2.700L7.100 19l1-5.500L4 9.700 9.600 9z"
    val star = make(STAR_PATH); val starFull = make(STAR_PATH, fill = true)
    val plus = make("M12 5v14M5 12h14")
    val search = make("M10.500 4a6.500 6.500 0 1 1 0 13a6.500 6.500 0 0 1 0-13zM15.500 15.500L20 20")
    val docs = make("M7 3.500h7l4 4v13H7zM14 3.500v4h4M10 12h5M10 15.500h5")
    val trash = make("M5 7h14M9.500 7V4.500h5V7M7 7l0.800 13h8.400L17 7M10.500 10.500v6M13.500 10.500v6")
    val gear = make("M12 9a3 3 0 1 1 0 6a3 3 0 0 1 0-6zM12 3v3M12 18v3M3 12h3M18 12h3M5.600 5.600l2.100 2.100M16.300 16.300l2.100 2.100M18.400 5.600l-2.100 2.100M7.700 16.300l-2.100 2.100")
    val back = make("M19 12H5M11 6l-6 6 6 6", mirror = true)
    val check = make("M5 12.500l4.500 4.500L19 7.500")
    val share = make("M12 15V4M8 7.500L12 3.500l4 4M5 12v8h14v-8")
    val more = make("M12 5.900v0.200M12 11.900v0.200M12 17.900v0.200")
    val dots = make("M6 11.900v0.200M12 11.900v0.200M18 11.900v0.200")
    val warn = make("M12 4l9 16H3zM12 10v4.500M12 17.300v0.100")
    val restore = make("M4 12a8 8 0 1 0 8-8a8 8 0 0 0-6 2.700L4 9M4 4v5h5")
    val close = make("M6 6l12 12M18 6L6 18")
    val sort = make("M8 5v14M4.500 15.500L8 19l3.500-3.500M14 7h6M14 12h4M14 17h2")
    val pen = make("M5 19l1-4L16.500 4.500l3 3L9 18zM14.500 6.500l3 3")
    val copy = make("M9 8.500h10v12H9zM15 8.500v-5H5v12h4")
    val phone = make("M7.500 3h9v18h-9zM11 18h2")
    val lock = make("M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 7 0v3")
    val undo = make("M9 14L4 9l5-5M4 9h10.500a5.500 5.500 0 0 1 0 11H11", mirror = true)
    val redo = make("M15 14l5-5-5-5M20 9H9.500a5.500 5.500 0 0 0 0 11H13", mirror = true)
    val font = make("M3.500 18L8.500 6l5 12M5.300 14h6.400M14.500 18l3-7.500 3 7.500M15.600 15.500h3.800")
    val drop = make("M12 3.500c3.200 3.600 5.700 6.500 5.700 10a5.700 5.700 0 0 1-11.400 0c0-3.500 2.500-6.400 5.700-10z")
    val lines = make("M4 6h16M4 10h10M4 14h16M4 18h10", mirror = true)
    val alignLeft = make("M4 6h16M4 10h10M4 14h16M4 18h10"); val alignRight = make("M4 6h16M10 10h10M4 14h16M10 18h10"); val alignCenter = make("M4 6h16M7 10h10M4 14h16M7 18h10"); val justify = make("M4 6h16M4 10h16M4 14h16M4 18h16")
    val bullets = make("M9 6.500h11M9 12h11M9 17.500h11M4.500 6.400v0.200M4.500 11.900v0.200M4.500 17.400v0.200", mirror = true)
    val numbersLtr = make("M10 6.500h10M10 12h10M10 17.500h10M4 5l1.500-1V9M3.900 14.800a1.300 1.300 0 1 1 2.300 0.900L3.900 19h2.700")
    val numbersRtl = make("M4 6.500h10M4 12h10M4 17.500h10M18.200 5l1.500-1V9M17.900 14.800a1.300 1.300 0 1 1 2.300 0.900L17.900 19h2.700")
    val indent = make("M4 5.500h16M11 10h9M11 14h9M4 18.500h16M4 9.500l3 2.500-3 2.500", mirror = true); val outdent = make("M4 5.500h16M11 10h9M11 14h9M4 18.500h16M7 9.500L4 12l3 2.500", mirror = true)
    val up = make("M6 15l6-6 6 6"); val down = make("M6 9l6 6 6-6")
    val clear = make("M5 6h12M11 6L9 18M14 13.500l5 5M19 13.500l-5 5")
    val none = make("M12 4a8 8 0 1 1 0 16a8 8 0 0 1 0-16zM6.500 17.500l11-11")
    val camera = make("M4 8h3.500l1.500-2.500h6L16.500 8H20v11H4zM12 10a3.300 3.300 0 1 1 0 6.600a3.300 3.300 0 0 1 0-6.600z")
    val picture = make("M4 5h16v14H4zM4 16l4.500-4.500 4 4 2.500-2.500 5 5M15.500 8.500a1 1 0 1 1 0 2a1 1 0 0 1 0-2z")
    val turn = make("M19.500 12a7.500 7.500 0 1 1-2.500-5.600L19.500 9M19.500 4v5h-5")
    val whole = make("M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5")
    val tune = make("M4 7h9M17 7h3M4 12h3M11 12h9M4 17h11M19 17h1M15 5v4M9 10v4M17 15v4")
    val eye = make("M3 12c2.500-4.200 5.500-6 9-6s6.500 1.800 9 6c-2.500 4.200-5.500 6-9 6s-6.500-1.800-9-6zM12 9.500a2.500 2.500 0 1 1 0 5a2.500 2.500 0 0 1 0-5z")
    val export = make("M12 4v11M8 11.500l4 4 4-4M5 14v6h14v-6")
    val ahead = make("M5 12h14M13 6l6 6-6 6", mirror = true)
    val history = make("M12 4a8 8 0 1 1-7.300 4.700M4 4v5h5M12 8v4.500l3 2")
    val brush = make("M5 4h12v5H5zM17 6.500h2.500V12H11v3M9.500 15h3v5.500h-3z"); val swap = make("M4 8h14M15 5l3 3-3 3M20 16H6M9 13l-3 3 3 3")
    val minus = make("M5 12h14")
    val forward = make("M10 6l6 6-6 6", mirror = true)
}
