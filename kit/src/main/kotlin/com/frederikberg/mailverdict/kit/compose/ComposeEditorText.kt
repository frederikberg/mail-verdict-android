package com.frederikberg.mailverdict.kit.compose

/** One character's formatting in the editor. An image is the object replacement character carrying [image]. */
data class ComposeCharStyle(
    val marks: Set<ComposeMark> = emptySet(),
    val link: String? = null,
    val image: ComposeImageRef? = null,
) {
    companion object {
        val PLAIN = ComposeCharStyle()
    }
}

/**
 * One line of the editor. [continuation] marks a line that follows a line break inside the paragraph
 * above (`<br>` in HTML) rather than starting a paragraph of its own; it always shares that
 * paragraph's kind.
 */
data class ComposeParagraph(
    val kind: ComposeBlockKind = ComposeBlockKind.Paragraph,
    val continuation: Boolean = false,
)

/**
 * The body as the editor holds it: the text exactly as the text field shows it, one style per
 * character, and one [ComposeParagraph] per `\n`-separated line. Every edit the field makes is
 * replayed here through [replace], so formatting never has to be read back out of the field's spans.
 */
data class ComposeEditorText(
    val text: String = "",
    val styles: List<ComposeCharStyle> = emptyList(),
    val paragraphs: List<ComposeParagraph> = listOf(ComposeParagraph()),
) {
    init {
        require(styles.size == text.length) { "one style per character" }
        require(paragraphs.size == text.count { it == '\n' } + 1) { "one paragraph per line" }
    }

    /** Which line [offset] is on. */
    fun paragraphIndex(offset: Int): Int {
        var count = 0
        for (i in 0 until offset.coerceIn(0, text.length)) if (text[i] == '\n') count++
        return count
    }

    /** Where line [index] starts and ends, its newline excluded. */
    fun paragraphRange(index: Int): IntRange {
        var start = 0
        repeat(index) { start = text.indexOf('\n', start) + 1 }
        val newline = text.indexOf('\n', start)
        return start until (if (newline < 0) text.length else newline)
    }

    /** The lines a selection touches; a selection ending just after a newline does not reach the next line. */
    fun paragraphsCovering(
        start: Int,
        end: Int,
    ): IntRange {
        val last = if (end > start && text.getOrNull(end - 1) == '\n') end - 1 else end
        return paragraphIndex(start)..paragraphIndex(maxOf(start, last))
    }

    /**
     * What the next typed character carries: the formatting of the character before the caret, or
     * of the first character a replacement overwrites. A link continues only inside it, never off
     * its end.
     */
    fun typingStyle(
        start: Int,
        end: Int,
    ): ComposeCharStyle {
        val source =
            when {
                end > start -> styles[start]
                start > 0 -> styles[start - 1]
                else -> return ComposeCharStyle.PLAIN
            }
        val insideLink = source.link != null && styles.getOrNull(start)?.link == source.link
        return source.copy(image = null, link = if (end > start || insideLink) source.link else null)
    }

    /**
     * The field replaced `[start, end)` with [inserted], typed with [typing]. A new line continues
     * the kind of the line it was split from (a list item stays a list item, unticked; a heading's
     * empty next line is body text); joining two lines keeps the kind of the upper one.
     */
    fun replace(
        start: Int,
        end: Int,
        inserted: String,
        typing: ComposeCharStyle,
    ): ComposeEditorText {
        val plain = typing.copy(image = null)
        val p0 = paragraphIndex(start)
        val head = paragraphs[p0]
        val atLineStart = start == end && start == paragraphRange(p0).first
        val newlines = inserted.count { it == '\n' }
        val lines =
            if (newlines > 0 && atLineStart && inserted.all { it == '\n' } && !paragraphRange(p0).isEmpty()) {
                // Return at the start of a line pushes it down whole: the new lines go above it.
                List(newlines) { ComposeParagraph(next(head.kind)) } + head
            } else {
                listOf(head) + List(newlines) { ComposeParagraph(next(head.kind)) }
            }
        return splice(start, end, inserted, List(inserted.length) { plain }, lines).headingsSettled(p0, newlines)
    }

    /**
     * Pastes [fragment] over `[start, end)`. A fragment of one line joins the line it lands in; a
     * longer one keeps its own kinds, except that its last line takes over the kind of the line it
     * was pasted into when it now ends with that line's rest.
     */
    fun insert(
        start: Int,
        end: Int,
        fragment: ComposeEditorText,
    ): ComposeEditorText {
        val p0 = paragraphIndex(start)
        val restOfLine = end < paragraphRange(paragraphIndex(end)).last + 1
        val lines =
            when {
                fragment.paragraphs.size == 1 -> listOf(paragraphs[p0])
                restOfLine -> fragment.paragraphs.dropLast(1) + paragraphs[p0]
                else -> fragment.paragraphs
            }
        return splice(start, end, fragment.text, fragment.styles, lines)
    }

    /** Replaces the text and lines of `[start, end)`; [lines] stands for the line holding [start] and every line [inserted] adds. */
    private fun splice(
        start: Int,
        end: Int,
        inserted: String,
        insertedStyles: List<ComposeCharStyle>,
        lines: List<ComposeParagraph>,
    ): ComposeEditorText {
        val p0 = paragraphIndex(start)
        val p1 = paragraphIndex(end)
        return ComposeEditorText(
            text.substring(0, start) + inserted + text.substring(end),
            styles.subList(0, start) + insertedStyles + styles.subList(end, styles.size),
            paragraphs.subList(0, p0) + lines + paragraphs.subList(p1 + 1, paragraphs.size),
        )
    }

    private fun next(kind: ComposeBlockKind): ComposeBlockKind =
        when (kind) {
            is ComposeBlockKind.ListItem -> kind.copy(checked = false)
            else -> kind
        }

    /** A heading's new line is a heading only if it holds text, as a split of the heading's own words. */
    private fun headingsSettled(
        from: Int,
        count: Int,
    ): ComposeEditorText {
        if (count == 0 || paragraphs[from].kind !is ComposeBlockKind.Heading) return this
        val updated = paragraphs.toMutableList()
        for (index in from..from + count) {
            if (updated[index].kind is ComposeBlockKind.Heading && paragraphRange(index).isEmpty()) {
                updated[index] = updated[index].copy(kind = ComposeBlockKind.Paragraph)
            }
        }
        return copy(paragraphs = updated)
    }

    /** Sets line [index]'s kind, with every line joined to it by a line break, since they are one paragraph. */
    fun withKind(
        index: Int,
        kind: ComposeBlockKind,
    ): ComposeEditorText {
        val updated = paragraphs.toMutableList()
        var first = index
        while (first > 0 && updated[first].continuation) first--
        var last = index
        while (last + 1 < updated.size && updated[last + 1].continuation) last++
        for (i in first..last) updated[i] = updated[i].copy(kind = kind)
        return copy(paragraphs = updated)
    }

    fun withStyles(
        start: Int,
        end: Int,
        transform: (ComposeCharStyle) -> ComposeCharStyle,
    ): ComposeEditorText {
        if (start >= end) return this
        val updated = styles.toMutableList()
        for (i in start until end) if (text[i] != '\n') updated[i] = transform(updated[i])
        return copy(styles = updated)
    }

    /** What each line draws in front of it: a bullet, a number, a checkbox, or nothing. */
    fun listMarkers(): List<String?> {
        // Per nesting level: the kind of list open there and the number it reached.
        val open = mutableListOf<Pair<ComposeListKind, Int>>()
        return paragraphs.map { paragraph ->
            val kind = paragraph.kind as? ComposeBlockKind.ListItem
            if (kind == null) {
                open.clear()
                return@map null
            }
            if (paragraph.continuation) return@map null
            while (open.size > kind.level + 1) open.removeAt(open.lastIndex)
            while (open.size < kind.level) open += kind.kind to 0
            if (open.size == kind.level + 1 && open[kind.level].first == kind.kind) {
                open[kind.level] = kind.kind to open[kind.level].second + 1
            } else if (open.size == kind.level + 1) {
                open[kind.level] = kind.kind to 1
            } else {
                open += kind.kind to 1
            }
            when (kind.kind) {
                ComposeListKind.Bullet -> BULLETS[minOf(kind.level, BULLETS.lastIndex)]
                ComposeListKind.Ordered -> "${open[kind.level].second}."
                ComposeListKind.Checklist -> if (kind.checked) "☑" else "☐"
            }
        }
    }

    /** The document this text stands for, normalized, so an unchanged body compares equal to the one it came from. */
    fun toDocument(): ComposeDocument {
        val blocks = mutableListOf<ComposeBlock>()
        var start = 0
        paragraphs.forEachIndexed { index, paragraph ->
            val newline = text.indexOf('\n', start)
            val end = if (newline < 0) text.length else newline
            val runs = runs(start, end)
            if (paragraph.continuation && index > 0) {
                val previous = blocks.removeAt(blocks.lastIndex)
                blocks += previous.copy(runs = previous.runs + ComposeRun(ComposeInline.LineBreak) + runs)
            } else {
                blocks += ComposeBlock(paragraph.kind, runs)
            }
            start = end + 1
        }
        return ComposeDocument(blocks).normalized()
    }

    private fun runs(
        start: Int,
        end: Int,
    ): List<ComposeRun> {
        val runs = mutableListOf<ComposeRun>()
        var i = start
        while (i < end) {
            val style = styles[i]
            val image = style.image
            if (image != null) {
                runs += ComposeRun(ComposeInline.Image(image), style.marks, style.link)
                i++
                continue
            }
            var j = i
            while (j < end && styles[j] == style) j++
            runs += ComposeRun.text(text.substring(i, j), style.marks, style.link)
            i = j
        }
        return runs
    }

    companion object {
        const val OBJECT = '￼'
        private val BULLETS = listOf("•", "◦", "▪")

        fun from(document: ComposeDocument): ComposeEditorText {
            val text = StringBuilder()
            val styles = mutableListOf<ComposeCharStyle>()
            val paragraphs = mutableListOf<ComposeParagraph>()
            document.blocks.forEachIndexed { index, block ->
                if (index > 0) {
                    text.append('\n')
                    styles += ComposeCharStyle.PLAIN
                }
                paragraphs += ComposeParagraph(block.kind)
                for (run in block.runs) {
                    when (val content = run.content) {
                        is ComposeInline.Text -> {
                            text.append(content.value)
                            repeat(content.value.length) { styles += ComposeCharStyle(run.marks, run.link) }
                        }
                        ComposeInline.LineBreak -> {
                            text.append('\n')
                            styles += ComposeCharStyle(run.marks, run.link)
                            paragraphs += ComposeParagraph(block.kind, continuation = true)
                        }
                        is ComposeInline.Image -> {
                            text.append(OBJECT)
                            styles += ComposeCharStyle(run.marks, run.link, content.ref)
                        }
                    }
                }
            }
            if (paragraphs.isEmpty()) paragraphs += ComposeParagraph()
            return ComposeEditorText(text.toString(), styles, paragraphs)
        }

        /** Plain text as the field would hold it, unformatted. */
        fun plain(text: String): ComposeEditorText =
            ComposeEditorText(
                text,
                List(text.length) { ComposeCharStyle.PLAIN },
                List(text.count { it == '\n' } + 1) { ComposeParagraph() },
            )
    }
}
