package app.esc.hell.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Thin-stroke monochrome icon set (24dp grid). */
object EscIcons {

    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block
            )
        }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
        close()
    }

    private fun PathBuilder.roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
        moveTo(l + rad, t)
        lineTo(r - rad, t)
        arcToRelative(rad, rad, 0f, false, true, rad, rad)
        lineTo(r, b - rad)
        arcToRelative(rad, rad, 0f, false, true, -rad, rad)
        lineTo(l + rad, b)
        arcToRelative(rad, rad, 0f, false, true, -rad, -rad)
        lineTo(l, t + rad)
        arcToRelative(rad, rad, 0f, false, true, rad, -rad)
        close()
    }

    val Focus = icon("focus") {
        circle(12f, 12f, 8.5f)
        circle(12f, 12f, 3.5f)
        moveTo(12f, 1.8f); lineTo(12f, 3.5f)
    }

    val Apps = icon("apps") {
        roundRect(3.5f, 3.5f, 10.5f, 10.5f, 2.2f)
        roundRect(13.5f, 3.5f, 20.5f, 10.5f, 2.2f)
        roundRect(3.5f, 13.5f, 10.5f, 20.5f, 2.2f)
        roundRect(13.5f, 13.5f, 20.5f, 20.5f, 2.2f)
    }

    val Schedule = icon("schedule") {
        circle(12f, 12f, 8.5f)
        moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f)
    }

    val Insights = icon("insights") {
        moveTo(5f, 20f); lineTo(5f, 13f)
        moveTo(10f, 20f); lineTo(10f, 6f)
        moveTo(15f, 20f); lineTo(15f, 10f)
        moveTo(20f, 20f); lineTo(20f, 4f)
    }

    val Settings = icon("settings") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(4f, 17f); lineTo(20f, 17f)
        circle(9f, 7f, 2.3f)
        circle(15f, 17f, 2.3f)
    }

    val Lock = icon("lock") {
        roundRect(5f, 10.5f, 19f, 20.5f, 2.5f)
        moveTo(8f, 10.5f); lineTo(8f, 7.5f)
        arcToRelative(4f, 4f, 0f, false, true, 8f, 0f)
        lineTo(16f, 10.5f)
    }

    val Shield = icon("shield") {
        moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f)
        curveTo(19.5f, 16f, 16.2f, 19.4f, 12f, 21f)
        curveTo(7.8f, 19.4f, 4.5f, 16f, 4.5f, 11.5f)
        lineTo(4.5f, 6f); close()
    }

    val Check = icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    val Close = icon("close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val Plus = icon("plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Back = icon("back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val ChevronRight = icon("chevron") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val Backspace = icon("backspace") {
        moveTo(8f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(8f, 19f); lineTo(2.5f, 12f); close()
        moveTo(11f, 9f); lineTo(16f, 15f); moveTo(16f, 9f); lineTo(11f, 15f)
    }
    val Search = icon("search") {
        circle(10.5f, 10.5f, 6.5f)
        moveTo(15.5f, 15.5f); lineTo(20.5f, 20.5f)
    }
    val Home = icon("home") {
        moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f)
        moveTo(6.5f, 9.5f); lineTo(6.5f, 20f); lineTo(17.5f, 20f); lineTo(17.5f, 9.5f)
    }
    val Warning = icon("warning") {
        moveTo(12f, 3.5f); lineTo(21f, 20f); lineTo(3f, 20f); close()
        moveTo(12f, 10f); lineTo(12f, 14f)
        moveTo(12f, 17f); lineTo(12f, 17.2f)
    }
    val Trash = icon("trash") {
        moveTo(4f, 6.5f); lineTo(20f, 6.5f)
        moveTo(9f, 6.5f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 6.5f)
        moveTo(6f, 6.5f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6.5f)
    }
}
