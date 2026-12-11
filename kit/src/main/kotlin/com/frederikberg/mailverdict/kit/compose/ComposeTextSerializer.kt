package com.frederikberg.mailverdict.kit.compose

/**
 * The composer body as `body_text`: the markdown-flavoured plain text the web editor exports, so a
 * plain-text reader sees list markers, emphasis and link targets rather than bare words. Output only:
 * nothing the person types is read as markdown. One line per paragraph, since Return on a phone
 * keyboard starts a new line and a person who wants a blank line types one.
 */
object ComposeTextSerializer {
    fun text(document: ComposeDocument): String {
        val blocks = document.normalized().blocks
        val lines = mutableListOf<String>()
        // Per nesting level: the kind of list open there and the last number it used.
        val openLists = mutableListOf<Pair<ComposeListKind, Int>>()
        var index = 0
        while (index < blocks.size) {
            val block = blocks[index]
            val kind = block.kind
            if (kind !is ComposeBlockKind.ListItem) {
                openLists.clear()
                when (kind) {
                    ComposeBlockKind.CodeBlock -> {
                        lines += "```"
                        while (index < blocks.size && blocks[index].kind == ComposeBlockKind.CodeBlock) {
                            lines += blocks[index].plainText
                            index++
                        }
                        lines += "```"
                        continue
                    }
                    ComposeBlockKind.Quote -> {
                        val content = inline(block.runs)
                        lines += if (content.isEmpty()) ">" else "> $content"
                    }
                    is ComposeBlockKind.Heading -> lines += "#".repeat(kind.level) + " " + inline(block.runs)
                    else -> lines += inline(block.runs)
                }
                index++
                continue
            }

            val level = kind.level
            while (openLists.size > level + 1) openLists.removeAt(openLists.lastIndex)
            while (openLists.size < level) openLists += kind.kind to 0
            if (openLists.size == level + 1) {
                openLists[level] =
                    if (openLists[level].first ==
                        kind.kind
                    ) {
                        kind.kind to openLists[level].second + 1
                    } else {
                        kind.kind to 1
                    }
            } else {
                openLists += kind.kind to 1
            }
            val marker =
                when (kind.kind) {
                    ComposeListKind.Bullet -> "- "
                    ComposeListKind.Ordered -> "${openLists[level].second}. "
                    ComposeListKind.Checklist -> if (kind.checked) "- [x] " else "- [ ] "
                }
            lines += "  ".repeat(level) + marker + inline(block.runs)
            index++
        }
        return lines.joinToString("\n")
    }

    private val markOrder =
        listOf(ComposeMark.Bold, ComposeMark.Italic, ComposeMark.Strikethrough, ComposeMark.Code, ComposeMark.Underline)

    private fun delimiter(mark: ComposeMark): String =
        when (mark) {
            ComposeMark.Bold -> "**"
            ComposeMark.Italic -> "*"
            ComposeMark.Strikethrough -> "~~"
            ComposeMark.Code -> "`"
            // Markdown has no underline; the words still arrive, unmarked.
            ComposeMark.Underline -> ""
        }

    private fun inline(runs: List<ComposeRun>): String {
        val out = StringBuilder()
        var index = 0
        while (index < runs.size) {
            val link = runs[index].link
            val group = mutableListOf<ComposeRun>()
            while (index < runs.size && runs[index].link == link) {
                group += runs[index]
                index++
            }
            val body = marked(group)
            out.append(if (link != null) "[$body]($link)" else body)
        }
        return out.toString()
    }

    /** Opens and closes delimiters only where a mark starts or ends, so a bold phrase with one italic word reads `**a *b* c**`. */
    private fun marked(runs: List<ComposeRun>): String {
        val out = StringBuilder()
        val open = mutableListOf<ComposeMark>()

        fun close(from: Int) {
            for (mark in open.subList(from, open.size).reversed()) out.append(delimiter(mark))
            while (open.size > from) open.removeAt(open.lastIndex)
        }
        for (run in runs) {
            if (run.content == ComposeInline.LineBreak) {
                out.append("\n")
                continue
            }
            val stale = open.indexOfFirst { it !in run.marks }
            if (stale >= 0) close(stale)
            for (mark in markOrder) {
                if (mark in run.marks && mark !in open) {
                    out.append(delimiter(mark))
                    open += mark
                }
            }
            when (val content = run.content) {
                is ComposeInline.Text -> out.append(content.value)
                is ComposeInline.Image -> out.append("![${content.ref.alt.orEmpty()}](cid:${content.ref.contentId})")
                ComposeInline.LineBreak -> Unit
            }
        }
        close(0)
        return out.toString()
    }
}
