package id.tapumi.pos.designsystem

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Small line icons drawn from 24-unit paths, so the APK carries no icon pack. */
object PosIcons {
    val Register = icon("M4 5h16v10H4zM8 19h8M12 15v4")
    val Bills = icon("M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6")
    val Orders = icon("M12 7v5l3 2M12 21a9 9 0 1 1 0-18 9 9 0 0 1 0 18z")
    val Receipts = icon("M7 3h10v18l-2.5-1.5L12 21l-2.5-1.5L7 21zM10 8h4M10 12h4")
    val Shift = icon("M3 7h18v12H3zM3 11h18M8 15h3")
    val Search = icon("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5")
    val Settings = icon(
        "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 " +
            "1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 " +
            "1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 " +
            "2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 " +
            "2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"
    )
    val Back = icon("M15 6l-6 6 6 6", stroke = 2f)
    val Close = icon("M6 6l12 12M18 6L6 18", stroke = 2f)
    val Check = icon("M5 12.5l4.5 4.5L19 7.5", stroke = 2.4f)
    val Dash = icon("M5 12h14", stroke = 2.4f)
    val Cash = icon("M3 7h18v10H3zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zM6 10v4M18 10v4")
    val Qris = icon("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 18h2v2h-2zM14 18h2")
    val Debit = icon("M3 6h18v12H3zM3 10h18M7 15h4")
    val Credit = icon("M3 6h18v12H3zM3 10h18M15 15h2")
    val Transfer = icon("M4 9h14l-4-4M20 15H6l4 4")

    private fun icon(path: String, stroke: Float = 1.8f): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(androidx.compose.ui.graphics.Color.Black),
                strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            .build()
}
