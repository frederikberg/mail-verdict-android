package com.frederikberg.mailverdict.kit.compose

/** What the format panel shows as active at the current selection. */
data class ComposeFormatState(
    val marks: Set<ComposeMark> = emptySet(),
    val block: ComposeBlockKind = ComposeBlockKind.Paragraph,
    val link: String? = null,
)

/** The editor after a command: its text, the selection to show, and what the next keystroke carries. */
data class ComposeEdit(
    val text: ComposeEditorText,
    val selectionStart: Int,
    val selectionEnd: Int,
    /** Set when a command changed what the caret types with; null leaves it to the text around the caret. */
    val typing: ComposeCharStyle?,
)

/**
 * One control on the format panel: every item the web editor's toolbar offers, plus indent and
 * outdent, which the web reaches with Tab and a phone keyboard has no key for.
 */
enum class ComposeFormatItem {
    Bold,
    Italic,
    Underline,
    Strikethrough,
    BulletList,
    NumberedList,
    Checklist,
    Quote,
    CodeBlock,
    Outdent,
    Indent,
    ClearFormatting,
    ;

    fun isActive(state: ComposeFormatState): Boolean =
        when (this) {
            Bold -> ComposeMark.Bold in state.marks
            Italic -> ComposeMark.Italic in state.marks
            Underline -> ComposeMark.Underline in state.marks
            Strikethrough -> ComposeMark.Strikethrough in state.marks
            BulletList -> state.block.listKind == ComposeListKind.Bullet
            NumberedList -> state.block.listKind == ComposeListKind.Ordered
            Checklist -> state.block.listKind == ComposeListKind.Checklist
            Quote -> state.block == ComposeBlockKind.Quote
            CodeBlock -> state.block == ComposeBlockKind.CodeBlock
            Outdent, Indent, ClearFormatting -> false
        }

    fun apply(
        text: ComposeEditorText,
        start: Int,
        end: Int,
        typing: ComposeCharStyle?,
    ): ComposeEdit =
        when (this) {
            Bold -> ComposeFormatting.toggleMark(ComposeMark.Bold, text, start, end, typing)
            Italic -> ComposeFormatting.toggleMark(ComposeMark.Italic, text, start, end, typing)
            Underline -> ComposeFormatting.toggleMark(ComposeMark.Underline, text, start, end, typing)
            Strikethrough -> ComposeFormatting.toggleMark(ComposeMark.Strikethrough, text, start, end, typing)
            BulletList -> ComposeFormatting.toggleList(ComposeListKind.Bullet, text, start, end, typing)
            NumberedList -> ComposeFormatting.toggleList(ComposeListKind.Ordered, text, start, end, typing)
            Checklist -> ComposeFormatting.toggleList(ComposeListKind.Checklist, text, start, end, typing)
            Quote -> ComposeFormatting.toggleBlock(ComposeBlockKind.Quote, text, start, end, typing)
            CodeBlock -> ComposeFormatting.toggleBlock(ComposeBlockKind.CodeBlock, text, start, end, typing)
            Outdent -> ComposeFormatting.changeIndent(-1, text, start, end, typing)
            Indent -> ComposeFormatting.changeIndent(1, text, start, end, typing)
            ClearFormatting -> ComposeFormatting.clearFormatting(text, start, end)
        }

    companion object {
        /** The panel's layout, row by row. */
        val rows =
            listOf(
                listOf(Bold, Italic, Underline, Strikethrough),
                listOf(BulletList, NumberedList, Checklist),
                listOf(Quote, CodeBlock, Outdent, Indent),
                listOf(ClearFormatting),
            )
    }
}

/** The editor's formatting commands, as edits to [ComposeEditorText]. */
object ComposeFormatting {
    fun formatState(
        text: ComposeEditorText,
        start: Int,
        end: Int,
        typing: ComposeCharStyle?,
    ): ComposeFormatState {
        val block = text.paragraphs[text.paragraphIndex(start)].kind
        if (start == end) {
            val style = typing ?: text.typingStyle(start, end)
            return ComposeFormatState(style.marks, block, style.link)
        }
        val marks = ComposeMark.entries.filter { mark -> everyCharacter(text, start, end) { mark in it.marks } }
        return ComposeFormatState(marks.toSet(), block, text.styles[start].link)
    }

    /** Newlines are ignored: a selection spanning two bold lines is bold. */
    private fun everyCharacter(
        text: ComposeEditorText,
        start: Int,
        end: Int,
        test: (ComposeCharStyle) -> Boolean,
    ): Boolean {
        var any = false
        for (i in start until end) {
            if (text.text[i] == '\n') continue
            any = true
            if (!test(text.styles[i])) return false
        }
        return any
    }

    /** On a selection: applies the mark unless every selected character already has it, then removes it. On a caret: flips it for the next keystroke. */
    fun toggleMark(
        mark: ComposeMark,
        text: ComposeEditorText,
        start: Int,
        end: Int,
        typing: ComposeCharStyle?,
    ): ComposeEdit {
        if (start == end) {
            val current = typing ?: text.typingStyle(start, end)
            val marks = if (mark in current.marks) current.marks - mark else current.marks + mark
            return ComposeEdit(text, start, end, current.copy(marks = marks))
        }
        val remove = everyCharacter(text, start, end) { mark in it.marks }
        val updated = text.withStyles(start, end) { it.copy(marks = if (remove) it.marks - mark else it.marks + mark) }
        return ComposeEdit(updated, start, end, null)
    }

    /** Removes every mark and link from the selection and turns its lines back into plain paragraphs. */
    fun clearFormatting(
        text: ComposeEditorText,
        start: Int,
        end: Int,
    ): ComposeEdit {
        var updated = text.withStyles(start, end) { it.copy(marks = emptySet(), link = null) }
        for (index in text.paragraphsCovering(start, end)) updated = updated.withKind(index, ComposeBlockKind.Paragraph)
        return ComposeEdit(updated, start, end, ComposeCharStyle.PLAIN)
    }

    /** Turns every selected line into a list of [kind], or back into paragraphs when all of them already are one. */
    fun toggleList(
        kind: ComposeListKind,
        text: ComposeEditorText,
        start: Int,
        end: Int,
        typing: ComposeCharStyle?,
    ): ComposeEdit {
        val covered = text.paragraphsCovering(start, end)
        val allAlready = covered.all { text.paragraphs[it].kind.listKind == kind }
        var updated = text
        for (index in covered) {
            val current = updated.paragraphs[index].kind
            val next =
                when {
                    allAlready -> ComposeBlockKind.Paragraph
                    current is ComposeBlockKind.ListItem ->
                        ComposeBlockKind.ListItem(
                            kind,
                            current.level,
                            current.kind == ComposeListKind.Checklist &&
                                kind == ComposeListKind.Checklist &&
                                current.checked,
                        )
                    else -> ComposeBlockKind.ListItem(kind)
                }
            updated = updated.withKind(index, next)
        }
        return ComposeEdit(updated, start, end, typing)
    }

    /** Quote or code block on or off for the selected lines. */
    fun toggleBlock(
        target: ComposeBlockKind,
        text: ComposeEditorText,
        start: Int,
        end: Int,
        typing: ComposeCharStyle?,
    ): ComposeEdit {
        val covered = text.paragraphsCovering(start, end)
        val allAlready = covered.all { text.paragraphs[it].kind == target }
        var updated = text
        for (index in covered) updated = updated.withKind(index, if (allAlready) ComposeBlockKind.Paragraph else target)
        return ComposeEdit(updated, start, end, typing)
    }

    /** Nests or un-nests the selected list items; an item never goes more than one level deeper than the item above it. */
    fun changeIndent(
        delta: Int,
        text: ComposeEditorText,
        start: Int,
        end: Int,
        typing: ComposeCharStyle?,
    ): ComposeEdit {
        var updated = text
        for (index in text.paragraphsCovering(start, end)) {
            val paragraph = updated.paragraphs[index]
            val kind = paragraph.kind as? ComposeBlockKind.ListItem ?: continue
            if (paragraph.continuation) continue
            var above = index - 1
            while (above >= 0 && updated.paragraphs[above].continuation) above--
            val ceiling =
                updated.paragraphs
                    .getOrNull(above)
                    ?.kind
                    ?.listLevel
                    ?.let { it + 1 } ?: 0
            val level = (kind.level + delta).coerceIn(0, minOf(ceiling, ComposeBlockKind.MAX_LIST_LEVEL))
            updated = updated.withKind(index, kind.copy(level = level))
        }
        return ComposeEdit(updated, start, end, typing)
    }

    /** Ticks or unticks the checklist item on line [index]; anything else is left alone. */
    fun toggleChecked(
        text: ComposeEditorText,
        index: Int,
    ): ComposeEditorText {
        val kind = text.paragraphs.getOrNull(index)?.kind as? ComposeBlockKind.ListItem ?: return text
        if (kind.kind != ComposeListKind.Checklist) return text
        return text.withKind(index, kind.copy(checked = !kind.checked))
    }

    /** The link under or just before [location]: the range a caret inside a link edits. */
    fun linkRange(
        text: ComposeEditorText,
        location: Int,
    ): IntRange? {
        for (probe in listOf(location, location - 1)) {
            val link = text.styles.getOrNull(probe)?.link ?: continue
            var first = probe
            while (first > 0 && text.styles[first - 1].link == link) first--
            var last = probe
            while (last + 1 < text.styles.size && text.styles[last + 1].link == link) last++
            return first..last
        }
        return null
    }

    /**
     * Links the selection, or the link the caret sits in, to [url]; an empty or null URL removes the
     * link. With nothing selected and no link to edit, the URL itself is inserted as the link's text.
     */
    fun setLink(
        url: String?,
        text: ComposeEditorText,
        start: Int,
        end: Int,
    ): ComposeEdit {
        val existing = if (start == end) linkRange(text, start) else null
        val from = existing?.first ?: start
        val to = existing?.let { it.last + 1 } ?: end
        val value = url?.trim().orEmpty()
        if (value.isEmpty()) {
            return ComposeEdit(text.withStyles(from, to) { it.copy(link = null) }, start, end, null)
        }
        if (from == to) {
            val style = text.typingStyle(start, end).copy(link = value)
            val inserted = text.insert(start, end, ComposeEditorText(value, List(value.length) { style }))
            return ComposeEdit(inserted, start + value.length, start + value.length, null)
        }
        return ComposeEdit(text.withStyles(from, to) { it.copy(link = value) }, from, to, null)
    }

    /** What a typed link target means: an empty one removes the link, a bare host gains `https://`. */
    fun normalizedUrl(raw: String): String {
        val url = raw.trim()
        if (url.isEmpty() || "://" in url || url.lowercase().startsWith("mailto:")) return url
        return "https://$url"
    }

    /**
     * Return on an empty list item, quote, heading or code line leaves that format (a nested item
     * steps out one level) instead of adding another empty one. Null when Return should just insert
     * its newline.
     */
    fun handleReturn(
        text: ComposeEditorText,
        caret: Int,
    ): ComposeEditorText? {
        val index = text.paragraphIndex(caret)
        if (!text.paragraphRange(index).isEmpty()) return null
        val next =
            when (val kind = text.paragraphs[index].kind) {
                ComposeBlockKind.Paragraph -> return null
                is ComposeBlockKind.ListItem ->
                    if (kind.level >
                        0
                    ) {
                        kind.copy(level = kind.level - 1, checked = false)
                    } else {
                        ComposeBlockKind.Paragraph
                    }
                else -> ComposeBlockKind.Paragraph
            }
        return text.withKind(index, next)
    }

    /**
     * Backspace deleting the newline in front of a formatted line takes the format off (a nested
     * item steps out one level) rather than merging the line into the one above. Null when the
     * deletion should go ahead.
     */
    fun handleBackspace(
        text: ComposeEditorText,
        deleting: Int,
    ): ComposeEditorText? {
        if (text.text.getOrNull(deleting) != '\n') return null
        val index = text.paragraphIndex(deleting) + 1
        val following = text.paragraphs[index]
        if (following.continuation) return null
        val next =
            when (val kind = following.kind) {
                ComposeBlockKind.Paragraph -> return null
                is ComposeBlockKind.ListItem ->
                    if (kind.level > 0) kind.copy(level = kind.level - 1) else ComposeBlockKind.Paragraph
                else -> ComposeBlockKind.Paragraph
            }
        return text.withKind(index, next)
    }

    /** Sets or clears an inline image's width; [range] is its one character. */
    fun setImageWidth(
        text: ComposeEditorText,
        offset: Int,
        width: String?,
    ): ComposeEditorText {
        val image = text.styles.getOrNull(offset)?.image ?: return text
        return text.withStyles(offset, offset + 1) { it.copy(image = image.copy(width = width)) }
    }
}
