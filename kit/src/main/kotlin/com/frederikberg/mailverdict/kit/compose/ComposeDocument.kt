package com.frederikberg.mailverdict.kit.compose

import java.util.UUID

/**
 * A character-level format the composer can apply. The web editor's toolbar offers the first four;
 * [Code] only ever arrives through paste or a reopened draft, and is kept so neither loses it.
 */
enum class ComposeMark { Bold, Italic, Underline, Strikethrough, Code }

enum class ComposeListKind { Bullet, Ordered, Checklist }

/**
 * What one paragraph of the composer body is. A list item carries its own nesting level rather
 * than living inside a list container: one paragraph, one kind.
 */
sealed interface ComposeBlockKind {
    data object Paragraph : ComposeBlockKind

    data class Heading(
        val level: Int,
    ) : ComposeBlockKind

    data class ListItem(
        val kind: ComposeListKind,
        val level: Int = 0,
        val checked: Boolean = false,
    ) : ComposeBlockKind

    data object Quote : ComposeBlockKind

    data object CodeBlock : ComposeBlockKind

    val listKind: ComposeListKind? get() = (this as? ListItem)?.kind
    val listLevel: Int? get() = (this as? ListItem)?.level

    companion object {
        const val MAX_LIST_LEVEL = 5
    }
}

/** An inline image by reference: the bytes live in the composer's inline images, keyed by the content id the HTML's `cid:` source and the upload use. */
data class ComposeImageRef(
    val contentId: String,
    /** The HTML `width` attribute as written: a pixel count or a percentage. */
    val width: String? = null,
    val alt: String? = null,
)

sealed interface ComposeInline {
    data class Text(
        val value: String,
    ) : ComposeInline

    /** A line break inside one paragraph: `<br>` in HTML. */
    data object LineBreak : ComposeInline

    data class Image(
        val ref: ComposeImageRef,
    ) : ComposeInline
}

data class ComposeRun(
    val content: ComposeInline,
    val marks: Set<ComposeMark> = emptySet(),
    val link: String? = null,
) {
    companion object {
        fun text(
            value: String,
            marks: Set<ComposeMark> = emptySet(),
            link: String? = null,
        ) = ComposeRun(ComposeInline.Text(value), marks, link)
    }
}

data class ComposeBlock(
    val kind: ComposeBlockKind = ComposeBlockKind.Paragraph,
    val runs: List<ComposeRun> = emptyList(),
) {
    /** The block's text with every image and format dropped: what a code block serializes. */
    val plainText: String
        get() =
            runs.joinToString("") {
                when (val content = it.content) {
                    is ComposeInline.Text -> content.value
                    ComposeInline.LineBreak -> "\n"
                    is ComposeInline.Image -> ""
                }
            }
}

/**
 * The composer body: an ordered list of paragraphs. Every producer (the HTML parser, the editor)
 * hands back a [normalized] document, so two documents describing the same content compare equal,
 * which is what the composer's dirty check relies on.
 */
data class ComposeDocument(
    val blocks: List<ComposeBlock> = listOf(ComposeBlock()),
) {
    /** Nothing a recipient would see: no image, and no text beyond whitespace. */
    val isEmpty: Boolean
        get() =
            blocks.all { block ->
                block.runs.all {
                    when (val content = it.content) {
                        is ComposeInline.Text -> content.value.isBlank()
                        ComposeInline.LineBreak -> true
                        is ComposeInline.Image -> false
                    }
                }
            }

    /** Every inline image's content id, in document order, each once: the set a submission uploads. */
    val referencedContentIds: List<String>
        get() =
            blocks
                .flatMap { block -> block.runs.mapNotNull { (it.content as? ComposeInline.Image)?.ref?.contentId } }
                .distinct()

    /**
     * Merges adjacent runs that format identically, drops empty text, clamps levels into range, and
     * strips formatting a code block cannot carry. A list item never sits more than one level deeper
     * than the item before it, since no markup can express the skipped level.
     */
    fun normalized(): ComposeDocument {
        val result = mutableListOf<ComposeBlock>()
        for (block in blocks) {
            val kind =
                when (val kind = block.kind) {
                    is ComposeBlockKind.Heading -> ComposeBlockKind.Heading(kind.level.coerceIn(1, 6))
                    is ComposeBlockKind.ListItem -> {
                        val ceiling =
                            result
                                .lastOrNull()
                                ?.kind
                                ?.listLevel
                                ?.let { it + 1 } ?: 0
                        val level = kind.level.coerceIn(0, minOf(ceiling, ComposeBlockKind.MAX_LIST_LEVEL))
                        kind.copy(level = level, checked = kind.kind == ComposeListKind.Checklist && kind.checked)
                    }
                    else -> kind
                }
            val runs = mutableListOf<ComposeRun>()
            for (original in block.runs) {
                var run = original
                if (kind == ComposeBlockKind.CodeBlock) {
                    if (run.content is ComposeInline.Image) continue
                    run = run.copy(marks = emptySet(), link = null)
                }
                val content = run.content
                if (content is ComposeInline.Text) {
                    if (content.value.isEmpty()) continue
                    val last = runs.lastOrNull()
                    val previous = last?.content
                    if (previous is ComposeInline.Text && last.marks == run.marks && last.link == run.link) {
                        runs[runs.lastIndex] = last.copy(content = ComposeInline.Text(previous.value + content.value))
                        continue
                    }
                }
                runs += run
            }
            result += ComposeBlock(kind, runs)
        }
        if (result.isEmpty()) result += ComposeBlock()
        return ComposeDocument(result)
    }

    companion object {
        val EMPTY = ComposeDocument()

        /** Plain text, one paragraph per line: a `mailto:` body, or a recovery snapshot written before formatting existed. */
        fun fromText(text: String): ComposeDocument =
            ComposeDocument(
                text.split("\n").map { line ->
                    ComposeBlock(runs = if (line.isEmpty()) emptyList() else listOf(ComposeRun.text(line)))
                },
            ).normalized()
    }
}

/** An image shown inside the body, sent as an inline attachment the body references by `cid:<contentId>`. */
class ComposeInlineImage(
    val contentId: String,
    val filename: String,
    val contentType: String?,
    val data: ByteArray,
)

object ComposeContentId {
    /** Unique within a message is all a content id needs. */
    fun make(): String = "img" + UUID.randomUUID().toString().replace("-", "")
}
