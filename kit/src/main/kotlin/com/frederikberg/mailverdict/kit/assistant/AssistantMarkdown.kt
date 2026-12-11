package com.frederikberg.mailverdict.kit.assistant

/**
 * The assistant's restricted Markdown, read into blocks a screen draws without any HTML: paragraphs,
 * bulleted and numbered lists, and within them emphasis, strong, inline code, links and `[[chip:N]]`
 * markers. Anything else (a heading, an image, a tag) is shown as the text it is and never loaded or
 * interpreted. A link is kept only for http, https and mailto; any other target is plain text.
 */
object AssistantMarkdown {
    sealed interface Block {
        data class Paragraph(
            val inlines: List<Inline>,
        ) : Block

        data class BulletList(
            val items: List<List<Inline>>,
        ) : Block

        data class NumberedList(
            val start: Int,
            val items: List<List<Inline>>,
        ) : Block
    }

    sealed interface Inline {
        data class Text(
            val text: String,
            val strong: Boolean = false,
            val emphasis: Boolean = false,
            val code: Boolean = false,
            val link: String? = null,
        ) : Inline

        /** `chips[index]` of the item, drawn in place. */
        data class ChipRef(
            val index: Int,
        ) : Inline
    }

    private val bullet = Regex("""^\s*[-*+]\s+(.*)$""")
    private val numbered = Regex("""^\s*(\d{1,9})[.)]\s+(.*)$""")
    private val heading = Regex("""^#{1,6}\s+""")

    fun parse(text: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val paragraph = mutableListOf<String>()
        var bullets: MutableList<List<Inline>>? = null
        var numbers: MutableList<List<Inline>>? = null
        var numberStart = 1

        fun flush() {
            if (paragraph.isNotEmpty()) {
                blocks += Block.Paragraph(inlines(paragraph.joinToString("\n")))
                paragraph.clear()
            }
            bullets?.let { blocks += Block.BulletList(it) }
            numbers?.let { blocks += Block.NumberedList(numberStart, it) }
            bullets = null
            numbers = null
        }

        for (raw in text.replace("\r\n", "\n").split("\n")) {
            val line = raw.trimEnd()
            val bulletMatch = bullet.matchEntire(line)
            val numberMatch = numbered.matchEntire(line)
            when {
                line.isBlank() -> flush()
                bulletMatch != null -> {
                    if (bullets == null) flush()
                    bullets = (bullets ?: mutableListOf()).also { it += inlines(bulletMatch.groupValues[1]) }
                }
                numberMatch != null -> {
                    if (numbers == null) {
                        flush()
                        numberStart = numberMatch.groupValues[1].toIntOrNull() ?: 1
                    }
                    numbers = (numbers ?: mutableListOf()).also { it += inlines(numberMatch.groupValues[2]) }
                }
                bullets != null || numbers != null -> {
                    // A line under a list item continues it.
                    val list = bullets ?: numbers!!
                    list[list.lastIndex] = list.last() + Inline.Text(" ") + inlines(line.trim())
                }
                else -> paragraph += line.replaceFirst(heading, "")
            }
        }
        flush()
        return blocks
    }

    /** The chip indexes [blocks] draw in place; the item lists the others under its text. */
    fun referencedChips(blocks: List<Block>): Set<Int> =
        blocks
            .flatMap {
                when (it) {
                    is Block.Paragraph -> it.inlines
                    is Block.BulletList -> it.items.flatten()
                    is Block.NumberedList -> it.items.flatten()
                }
            }.filterIsInstance<Inline.ChipRef>()
            .map { it.index }
            .toSet()

    private val chipMarker = Regex("""\[\[chip:(\d+)]]""")

    internal fun inlines(text: String): List<Inline> {
        val out = mutableListOf<Inline>()
        var last = 0
        for (match in chipMarker.findAll(text)) {
            out += spans(text.substring(last, match.range.first))
            match.groupValues[1].toIntOrNull()?.let { out += Inline.ChipRef(it) }
            last = match.range.last + 1
        }
        out += spans(text.substring(last))
        return out.filterNot { it is Inline.Text && it.text.isEmpty() }
    }

    /** Emphasis, strong, code and links within one run of text that holds no chip marker. */
    private fun spans(text: String): List<Inline> {
        val out = mutableListOf<Inline>()
        val plain = StringBuilder()
        var strong = false
        var emphasis = false

        fun emit() {
            if (plain.isNotEmpty()) {
                out += Inline.Text(plain.toString(), strong = strong, emphasis = emphasis)
                plain.clear()
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE -> {
                    plain.append(text[i + 1])
                    i += 2
                }
                c == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i) {
                        emit()
                        out += Inline.Text(text.substring(i + 1, end), code = true)
                        i = end + 1
                    } else {
                        plain.append(c)
                        i++
                    }
                }
                (c == '*' || c == '_') && text.startsWith("$c$c", i) && (strong || text.indexOf("$c$c", i + 2) > i) -> {
                    emit()
                    strong = !strong
                    i += 2
                }
                (c == '*' || c == '_') && (emphasis || text.indexOf(c, i + 1) > i + 1) && !isIntraword(text, i) -> {
                    emit()
                    emphasis = !emphasis
                    i++
                }
                c == '[' || (c == '!' && text.startsWith("![", i)) -> {
                    val image = c == '!'
                    val open = if (image) i + 1 else i
                    val link = linkAt(text, open)
                    if (link == null) {
                        plain.append(c)
                        i++
                    } else {
                        emit()
                        val (label, target, end) = link
                        val safe = target.takeIf { !image && isSafeLink(it) }
                        out += Inline.Text(label, strong = strong, emphasis = emphasis, link = safe)
                        i = end
                    }
                }
                else -> {
                    plain.append(c)
                    i++
                }
            }
        }
        emit()
        return out
    }

    /** `[label](target)` starting at [open]: the label, the target and the index after it. */
    private fun linkAt(
        text: String,
        open: Int,
    ): Triple<String, String, Int>? {
        val close = text.indexOf("](", open)
        if (close < 0) return null
        val end = text.indexOf(')', close + 2)
        if (end < 0) return null
        val label = text.substring(open + 1, close)
        if ('\n' in label) return null
        return Triple(label, text.substring(close + 2, end).trim(), end + 1)
    }

    /** A `_` inside a word (`snake_case`) is a letter, not emphasis. */
    private fun isIntraword(
        text: String,
        i: Int,
    ): Boolean =
        text[i] == '_' &&
            i > 0 &&
            text[i - 1].isLetterOrDigit() &&
            i + 1 < text.length &&
            text[i + 1].isLetterOrDigit()

    fun isSafeLink(target: String): Boolean {
        val lower = target.lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:")
    }

    private const val ESCAPABLE = "\\`*_[]()#+-.!"
}
