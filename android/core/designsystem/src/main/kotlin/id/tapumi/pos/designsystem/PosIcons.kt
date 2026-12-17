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
    val CashIn = icon("M12 3v10M8 9l4 4 4-4M4 15v4h16v-4")
    val CashOut = icon("M12 13V3M8 7l4-4 4 4M4 15v4h16v-4")
    val Drawer = icon("M3 6h18v5H3zM5 11v8h14v-8M10 8.5h4")
    val Lock = icon("M6 11h12v9H6zM9 11V8a3 3 0 0 1 6 0v3")
    val Printer = icon("M7 9V4h10v5M5 9h14v7h-2M7 16H5V9M8 14h8v6H8z")
    val Sync = icon("M20 7a8 8 0 0 0-14.5-1.5M4 4v4h4M4 17a8 8 0 0 0 14.5 1.5M20 20v-4h-4")
    val Alert = icon("M12 8v5M12 16.5v.5M10.3 3.9 2.6 17.5A2 2 0 0 0 4.3 20.5h15.4a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z")
    val Scan = icon("M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M7 12h10")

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
