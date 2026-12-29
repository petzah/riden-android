package uk.znik.ridenpsu.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The few icons the app needs, drawn here instead of pulling in an icon library. */
object Icons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    val Back = icon("back", "M20 12H5M11 6L5 12L11 18")
    val Menu = icon("menu", "M12 5V5.01M12 12V12.01M12 19V19.01")
    val Add = icon("add", "M12 5V19M5 12H19")
    val Minus = icon("minus", "M5 12H19")
    val Power = icon("power", "M12 3V12M7 6.5A8 8 0 1 0 17 6.5")
    val Chevron = icon("chevron", "M9 6L15 12L9 18")
    val Eye = icon("eye", "M2 12C5 7 8 5 12 5C16 5 19 7 22 12C19 17 16 19 12 19C8 19 5 17 2 12M9 12A3 3 0 1 0 15 12A3 3 0 1 0 9 12")
}
