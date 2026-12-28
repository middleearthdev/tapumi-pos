package id.tapumi.pos.printer

/** Paper widths in characters of the printer's normal font (docs/PRINTING.md). */
enum class Paper(
    val columns: Int,
    val dots: Int
) {
    Mm58(32, 384),
    Mm80(48, 576)
}

enum class Align { Left, Center, Right }

/** One laid-out command; text already fits the paper, so drivers never wrap. */
sealed interface PrintLine {
    data class Text(
        val text: String,
        val align: Align = Align.Left,
        val bold: Boolean = false,
        val large: Boolean = false
    ) : PrintLine

    data class Feed(
        val lines: Int
    ) : PrintLine

    /** Dots already as wide as the paper. */
    data class Image(
        val image: Bitmap1
    ) : PrintLine

    data object Cut : PrintLine

    data object OpenDrawer : PrintLine
}

/** What a renderer produces and a driver encodes. */
data class PrintJob(
    val paper: Paper,
    val lines: List<PrintLine>
) {
    /** Plain text as it would come out of the printer, for snapshot tests and on-screen previews. */
    fun preview(): String =
        lines.joinToString("\n") { l ->
            when (l) {
                is PrintLine.Text -> {
                    val width = if (l.large) paper.columns / 2 else paper.columns
                    val pad = width - l.text.length
                    when (l.align) {
                        Align.Left -> l.text
                        Align.Center -> " ".repeat(pad / 2) + l.text
                        Align.Right -> " ".repeat(pad) + l.text
                    }.trimEnd()
                }
                is PrintLine.Feed -> ""
                is PrintLine.Image -> "[image]"
                PrintLine.Cut -> "--8<--"
                PrintLine.OpenDrawer -> "[drawer]"
            }
        }

    companion object {
        /** Only the drawer kick, for No sale and cash movements. */
        fun drawerOnly(paper: Paper) = PrintJob(paper, listOf(PrintLine.OpenDrawer))
    }
}
