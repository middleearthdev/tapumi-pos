package id.tapumi.pos.printer

import java.text.Normalizer

/** Builds lines for one paper width: wrapping, two columns, dividers. */
class Layout(
    val paper: Paper
) {
    private val out = mutableListOf<PrintLine>()
    val width get() = paper.columns

    fun text(
        s: String,
        align: Align = Align.Left,
        bold: Boolean = false,
        large: Boolean = false,
        indent: Int = 0
    ) {
        val w = (if (large) width / 2 else width) - indent
        val pad = " ".repeat(indent)
        wrap(clean(s), w).forEach { out += PrintLine.Text(pad + it, align, bold, large) }
    }

    /** Centered owner text: line breaks are kept, several blank lines become one. */
    fun paragraph(s: String) {
        s.trim().split(Regex("\\r?\\n(?:[ \\t]*\\r?\\n)+")).forEachIndexed { i, block ->
            if (i > 0) feed()
            block.lines().forEach { text(it, Align.Center) }
        }
    }

    /** Left text and a right-aligned amount on its first line; wrapped text lines up after [lead]. */
    fun row(
        left: String,
        right: String,
        bold: Boolean = false,
        indent: Int = 0,
        lead: String = ""
    ) {
        val r = clean(right)
        val pad = " ".repeat(indent)
        val room = width - r.length - 1 - indent - lead.length
        val parts = wrap(clean(left), room.coerceAtLeast(MIN_LEFT))
        parts.forEachIndexed { i, part ->
            val line =
                if (i == 0) {
                    pad + lead + part + " ".repeat((width - indent - lead.length - part.length - r.length).coerceAtLeast(1)) + r
                } else {
                    pad + " ".repeat(lead.length) + part
                }
            out += PrintLine.Text(line, Align.Left, bold)
        }
    }

    /** Centered by padding to the paper width: not every printer applies alignment to images. */
    fun image(dots: Bitmap1) {
        val w = minOf(dots.width, paper.dots)
        val left = (paper.dots - w) / 2
        val full = Bitmap1(paper.dots, dots.height)
        for (y in 0 until dots.height) for (x in 0 until w) full[left + x, y] = dots[x, y]
        out += PrintLine.Image(full)
    }

    fun divider(c: Char = '-') {
        out += PrintLine.Text(c.toString().repeat(width))
    }

    fun feed(lines: Int = 1) {
        out += PrintLine.Feed(lines)
    }

    fun cut() {
        out += PrintLine.Feed(CUT_FEED)
        out += PrintLine.Cut
    }

    fun drawer() {
        out += PrintLine.OpenDrawer
    }

    fun build() = PrintJob(paper, out.toList())

    companion object {
        private const val MIN_LEFT = 8

        // the cutter sits a few lines above the print head
        private const val CUT_FEED = 3

        private val replacements =
            mapOf(
                '‘' to "'", '’' to "'", '“' to "\"", '”' to "\"", '–' to "-", '—' to "-", '…' to "...",
                '×' to "x", '•' to "*", '·' to "-", ' ' to " ", 'ß' to "ss", 'æ' to "ae", 'ø' to "o"
            )

        /** ASCII only: accents dropped, typographic marks replaced, emoji and other scripts removed (docs/PRINTING.md → Encoding). */
        fun clean(s: String): String {
            val sb = StringBuilder()
            Normalizer.normalize(s, Normalizer.Form.NFD).forEach { c ->
                when {
                    c in ' '..'~' -> sb.append(c)
                    c == '\n' || c == '\t' -> sb.append(' ')
                    c in replacements -> sb.append(replacements.getValue(c))
                }
            }
            return sb.toString().replace(Regex(" {2,}"), " ").trim()
        }

        /** Word wrap; a word longer than the width is split. */
        fun wrap(
            s: String,
            width: Int
        ): List<String> {
            if (s.isEmpty()) return listOf("")
            val lines = mutableListOf<String>()
            var cur = StringBuilder()
            for (word in s.split(' ')) {
                var w = word
                while (w.length > width) {
                    if (cur.isNotEmpty()) {
                        lines += cur.toString()
                        cur = StringBuilder()
                    }
                    lines += w.take(width)
                    w = w.drop(width)
                }
                if (w.isEmpty()) continue
                if (cur.isEmpty()) {
                    cur.append(w)
                } else if (cur.length + 1 + w.length <= width) {
                    cur.append(' ').append(w)
                } else {
                    lines += cur.toString()
                    cur = StringBuilder(w)
                }
            }
            if (cur.isNotEmpty()) lines += cur.toString()
            return lines
        }
    }
}
