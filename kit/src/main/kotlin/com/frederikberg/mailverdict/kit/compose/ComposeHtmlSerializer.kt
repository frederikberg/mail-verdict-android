package com.frederikberg.mailverdict.kit.compose

/**
 * The composer body as outgoing HTML: the shapes the web editor emits and the iPhone app writes, so
 * the server's outbound sanitizer treats a message from any client alike and a draft saved by one
 * reopens in another.
 */
object ComposeHtmlSerializer {
    /** `body_html` for a submission: the document followed by the quote wrapper, or null when there is neither text nor a quote. */
    fun body(
        document: ComposeDocument,
        quote: ComposeQuote?,
    ): String? {
        if (document.isEmpty && quote == null) return null
        return html(document) + (quote?.let(ComposeHtml::quoteHtml).orEmpty())
    }

    fun html(document: ComposeDocument): String {
        val blocks = document.normalized().blocks
        val out = StringBuilder()
        var index = 0
        while (index < blocks.size) {
            val block = blocks[index]
            when (val kind = block.kind) {
                ComposeBlockKind.Paragraph -> {
                    out.append("<p>").append(paragraphContent(block.runs)).append("</p>")
                    index++
                }
                is ComposeBlockKind.Heading -> {
                    out.append("<h${kind.level}>").append(paragraphContent(block.runs)).append("</h${kind.level}>")
                    index++
                }
                ComposeBlockKind.Quote -> {
                    out.append("<blockquote>")
                    while (index < blocks.size && blocks[index].kind == ComposeBlockKind.Quote) {
                        out.append("<p>").append(paragraphContent(blocks[index].runs)).append("</p>")
                        index++
                    }
                    out.append("</blockquote>")
                }
                ComposeBlockKind.CodeBlock -> {
                    val lines = mutableListOf<String>()
                    while (index < blocks.size && blocks[index].kind == ComposeBlockKind.CodeBlock) {
                        lines += ComposeHtml.escape(blocks[index].plainText)
                        index++
                    }
                    out.append("<pre><code>").append(lines.joinToString("\n")).append("</code></pre>")
                }
                is ComposeBlockKind.ListItem -> {
                    val items = mutableListOf<ComposeBlock>()
                    while (index < blocks.size && blocks[index].kind.listKind != null) {
                        items += blocks[index]
                        index++
                    }
                    val cursor = intArrayOf(0)
                    out.append(lists(items, cursor, level = 0))
                }
            }
        }
        return out.toString()
    }

    /**
     * Consecutive list items become nested `<ul>`/`<ol>` elements. A change of kind at the same level
     * closes one list and opens the next, which is the only way HTML can say it.
     */
    private fun lists(
        items: List<ComposeBlock>,
        cursor: IntArray,
        level: Int,
    ): String {
        val out = StringBuilder()
        while (cursor[0] < items.size) {
            val itemLevel = items[cursor[0]].kind.listLevel ?: break
            if (itemLevel < level) break
            val kind = items[cursor[0]].kind.listKind ?: break
            out.append(
                when (kind) {
                    ComposeListKind.Ordered -> "<ol>"
                    ComposeListKind.Checklist -> "<ul data-type=\"taskList\">"
                    ComposeListKind.Bullet -> "<ul>"
                },
            )
            // The first item is always consumed, whatever its level, so the loop always advances.
            do {
                val item = items[cursor[0]]
                cursor[0]++
                out.append(listItem(item))
                val next = items.getOrNull(cursor[0])?.kind?.listLevel
                if (next != null && next > level) out.append(lists(items, cursor, level + 1))
                out.append("</li>")
            } while (
                cursor[0] < items.size &&
                items[cursor[0]].kind.listLevel == level &&
                items[cursor[0]].kind.listKind == kind
            )
            out.append(if (kind == ComposeListKind.Ordered) "</ol>" else "</ul>")
        }
        return out.toString()
    }

    private fun listItem(item: ComposeBlock): String {
        val content = paragraphContent(item.runs)
        val kind = item.kind as ComposeBlockKind.ListItem
        if (kind.kind != ComposeListKind.Checklist) return "<li><p>$content</p>"
        val box = if (kind.checked) "<input type=\"checkbox\" checked=\"checked\">" else "<input type=\"checkbox\">"
        return "<li data-checked=\"${kind.checked}\" data-type=\"taskItem\"><label>$box<span></span></label>" +
            "<div><p>$content</p></div>"
    }

    /** An empty paragraph, or one ending in a line break, needs a trailing `<br>` to occupy the line it stands for. */
    private fun paragraphContent(runs: List<ComposeRun>): String {
        if (runs.isEmpty()) return "<br>"
        val out = inline(runs)
        return if (runs.last().content == ComposeInline.LineBreak) "$out<br>" else out
    }

    private val markTags =
        listOf(
            ComposeMark.Bold to "strong",
            ComposeMark.Italic to "em",
            ComposeMark.Underline to "u",
            ComposeMark.Strikethrough to "s",
            ComposeMark.Code to "code",
        )

    internal fun inline(runs: List<ComposeRun>): String {
        val out = StringBuilder()
        var index = 0
        while (index < runs.size) {
            val link = runs[index].link
            val group = StringBuilder()
            while (index < runs.size && runs[index].link == link) {
                group.append(markup(runs[index]))
                index++
            }
            if (link != null) {
                out
                    .append("<a href=\"")
                    .append(escapeAttribute(link))
                    .append("\">")
                    .append(group)
                    .append("</a>")
            } else {
                out.append(group)
            }
        }
        return out.toString()
    }

    private fun markup(run: ComposeRun): String {
        val inner =
            when (val content = run.content) {
                is ComposeInline.Text -> ComposeHtml.escape(content.value)
                ComposeInline.LineBreak -> "<br>"
                is ComposeInline.Image -> {
                    val ref = content.ref
                    val tag = StringBuilder("<img src=\"cid:").append(escapeAttribute(ref.contentId)).append('"')
                    ref.alt?.let { tag.append(" alt=\"").append(escapeAttribute(it)).append('"') }
                    ref.width?.let { tag.append(" width=\"").append(escapeAttribute(it)).append('"') }
                    tag.append('>').toString()
                }
            }
        val tags = markTags.filter { it.first in run.marks }.map { it.second }
        return tags.joinToString("") { "<$it>" } + inner + tags.reversed().joinToString("") { "</$it>" }
    }

    private fun escapeAttribute(value: String): String = ComposeHtml.escape(value).replace("\"", "&quot;")
}
