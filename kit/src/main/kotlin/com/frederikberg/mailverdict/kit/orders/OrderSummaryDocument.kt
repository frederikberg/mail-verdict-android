package com.frederikberg.mailverdict.kit.orders

/** One run of an order summary's text: bold for a `**…**` span, plain otherwise. */
data class SummaryInline(
    val text: String,
    val bold: Boolean,
)

/** One block of an order summary: a paragraph, or a run of bullet items. */
sealed interface SummaryBlock {
    data class Paragraph(
        val inlines: List<SummaryInline>,
    ) : SummaryBlock

    data class Bullets(
        val items: List<List<SummaryInline>>,
    ) : SummaryBlock
}

/**
 * Reads an order's `summary`: the small markdown subset the server's writer produces and nothing more.
 * A blank line ends a paragraph, a line starting `- ` or `* ` is a bullet, `**text**` is bold.
 * Everything else, headings, links and markup included, is plain text.
 */
object OrderSummaryDocument {
    fun parse(text: String): List<SummaryBlock> {
        val blocks = mutableListOf<SummaryBlock>()
        val paragraph = mutableListOf<String>()
        val bullets = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraph.isEmpty()) return
            blocks += SummaryBlock.Paragraph(inlines(paragraph.joinToString(" ")))
            paragraph.clear()
        }

        fun flushBullets() {
            if (bullets.isEmpty()) return
            blocks += SummaryBlock.Bullets(bullets.map(::inlines))
            bullets.clear()
        }

        for (line in text.split("\n")) {
            when {
                line.isBlank() -> {
                    flushParagraph()
                    flushBullets()
                }
                line.startsWith("- ") || line.startsWith("* ") -> {
                    flushParagraph()
                    bullets += line.drop(2)
                }
                else -> {
                    flushBullets()
                    paragraph += line
                }
            }
        }
        flushParagraph()
        flushBullets()
        return blocks
    }

    /** Splits a line on `**bold**` spans; an unmatched `**` stays as literal text, since the model's output need not balance. */
    internal fun inlines(line: String): List<SummaryInline> {
        val out = mutableListOf<SummaryInline>()
        var rest = line
        while (true) {
            val open = rest.indexOf(MARK)
            if (open < 0) break
            if (open > 0) out += SummaryInline(rest.substring(0, open), bold = false)
            val afterOpen = rest.substring(open + MARK.length)
            val close = afterOpen.indexOf(MARK)
            if (close < 0) {
                out += SummaryInline(MARK, bold = false)
                rest = afterOpen
                continue
            }
            out += SummaryInline(afterOpen.substring(0, close), bold = true)
            rest = afterOpen.substring(close + MARK.length)
        }
        if (rest.isNotEmpty()) out += SummaryInline(rest, bold = false)
        return out
    }

    private const val MARK = "**"
}
