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
    val forward = make("M10 6l6 6-6 6", mirror = true)
}
