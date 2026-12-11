package com.frederikberg.mailverdict.kit.compose

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URLDecoder
import java.util.Base64

class ComposeHtmlParseResult(
    val document: ComposeDocument,
    /** Images the HTML carried as `data:` URIs, each given a fresh content id: they become inline attachments rather than base64 in the body. */
    val images: List<ComposeInlineImage>,
)

/**
 * Reads HTML (a paste, a reopened draft, a cancelled send) into the composer's document. Anything the
 * editor has no representation for degrades to its text rather than disappearing: a table becomes
 * one line per row with cells tab-separated, an unknown element contributes its children. Remote
 * images are dropped, since a message can only carry an image it attaches.
 */
object ComposeHtmlParser {
    fun parse(
        html: String,
        makeContentId: () -> String = ComposeContentId::make,
    ): ComposeHtmlParseResult {
        val builder = Builder(makeContentId)
        builder.walkChildren(Jsoup.parseBodyFragment(html).body(), Context())
        builder.flush()
        return ComposeHtmlParseResult(ComposeDocument(builder.blocks).normalized(), builder.images)
    }

    /** Only targets a recipient can follow; anything else keeps its text and loses the link. */
    fun safeLink(href: String?): String? {
        val trimmed = href?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lowered = trimmed.lowercase()
        val allowed = lowered.startsWith("http://") || lowered.startsWith("https://") || lowered.startsWith("mailto:")
        return if (allowed) trimmed else null
    }

    internal fun decodeDataUri(uri: String): Pair<String, ByteArray>? {
        val comma = uri.indexOf(',')
        if (comma < 0) return null
        val parameters = uri.substring(5, comma).split(";").map { it.lowercase() }
        val mime = parameters.firstOrNull()?.takeIf { '/' in it } ?: "application/octet-stream"
        if (!mime.startsWith("image/")) return null
        val payload = uri.substring(comma + 1)
        val data =
            if ("base64" in parameters) {
                runCatching { Base64.getMimeDecoder().decode(payload) }.getOrNull()
            } else {
                runCatching { URLDecoder.decode(payload, Charsets.UTF_8).toByteArray() }.getOrNull()
            }
        if (data == null || data.isEmpty()) return null
        return mime to data
    }

    private data class Context(
        val marks: Set<ComposeMark> = emptySet(),
        val link: String? = null,
        val block: ComposeBlockKind = ComposeBlockKind.Paragraph,
        val listDepth: Int = 0,
        val listKind: ComposeListKind? = null,
        val inPre: Boolean = false,
        val inCell: Boolean = false,
    )

    private class Builder(
        private val makeContentId: () -> String,
    ) {
        val blocks = mutableListOf<ComposeBlock>()
        val images = mutableListOf<ComposeInlineImage>()
        private var kind: ComposeBlockKind = ComposeBlockKind.Paragraph
        private var runs = mutableListOf<ComposeRun>()

        // HTML ignores one newline directly after `<pre>`'s opening tag.
        private var atPreStart = false

        fun walkChildren(
            element: Element,
            context: Context,
        ) {
            for (child in element.childNodes()) walk(child, context)
        }

        private fun walk(
            node: Node,
            context: Context,
        ) {
            if (node is TextNode) {
                appendText(node.wholeText, context)
                return
            }
            val element = node as? Element ?: return
            val tag = element.tagName().lowercase()
            if (tag in SKIPPED) return
            val inner = style(element, marks(tag, element, context))
            when (tag) {
                "br" ->
                    when {
                        context.inPre -> flush(emitEmpty = true)
                        context.inCell -> appendSeparatorSpace(context)
                        else -> runs += ComposeRun(ComposeInline.LineBreak, context.marks, context.link)
                    }
                "img" -> appendImage(element, inner)
                // A checkbox's state is read by the list item that owns it.
                "input" -> Unit
                "hr" -> if (!context.inCell) flush()
                "ul", "ol" -> list(element, ordered = tag == "ol", inner)
                "li" -> listItem(element, inner)
                "pre" -> pre(element, inner)
                "table", "thead", "tbody", "tfoot" -> {
                    if (!context.inCell) flush()
                    walkChildren(element, inner)
                    if (!context.inCell) flush()
                }
                "tr" -> row(element, inner)
                "blockquote" ->
                    block(element, if (inner.block.listKind != null) inner.block else ComposeBlockKind.Quote, inner)
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    val level = tag.drop(1).toIntOrNull() ?: 1
                    val blockKind =
                        if (inner.block ==
                            ComposeBlockKind.Paragraph
                        ) {
                            ComposeBlockKind.Heading(level)
                        } else {
                            inner.block
                        }
                    block(element, blockKind, inner)
                }
                else -> if (tag in BLOCKS) block(element, inner.block, inner) else walkChildren(element, inner)
            }
        }

        /** A block closes whatever paragraph was open, and emits an empty paragraph of its own when it held nothing: `<p></p>` is a blank line someone typed. */
        private fun block(
            element: Element,
            blockKind: ComposeBlockKind,
            context: Context,
        ) {
            if (context.inCell) {
                appendSeparatorSpace(context)
                walkChildren(element, context)
                return
            }
            flush()
            val countBefore = blocks.size
            val outer = kind
            kind = blockKind
            walkChildren(element, context.copy(block = blockKind))
            flush(emitEmpty = blocks.size == countBefore)
            kind = outer
        }

        private fun list(
            element: Element,
            ordered: Boolean,
            context: Context,
        ) {
            if (context.inCell) {
                walkChildren(element, context)
                return
            }
            flush()
            val listKind =
                when {
                    ordered -> ComposeListKind.Ordered
                    element.attr("data-type") == "taskList" -> ComposeListKind.Checklist
                    else -> ComposeListKind.Bullet
                }
            walkChildren(element, context.copy(listDepth = context.listDepth + 1, listKind = listKind))
            flush()
        }

        private fun listItem(
            element: Element,
            context: Context,
        ) {
            var listKind = context.listKind ?: ComposeListKind.Bullet
            var checked = element.attr("data-checked") == "true"
            // Everywhere but this editor, a rendered checklist is an ordinary `<li>` with a checkbox in front of its text.
            ownCheckbox(element)?.let {
                listKind = ComposeListKind.Checklist
                checked = it.hasAttr("checked")
            }
            val level = maxOf(context.listDepth - 1, 0)
            block(
                element,
                ComposeBlockKind.ListItem(listKind, level, listKind == ComposeListKind.Checklist && checked),
                context,
            )
        }

        /** The item's own checkbox, never one belonging to a nested list inside it. */
        private fun ownCheckbox(element: Element): Element? {
            for (child in element.children()) {
                val tag = child.tagName().lowercase()
                if (tag == "ul" || tag == "ol") continue
                if (tag == "input" && child.attr("type").lowercase() == "checkbox") return child
                ownCheckbox(child)?.let { return it }
            }
            return null
        }

        private fun pre(
            element: Element,
            context: Context,
        ) {
            if (context.inCell) {
                walkChildren(element, context)
                return
            }
            flush()
            val outer = kind
            kind = ComposeBlockKind.CodeBlock
            atPreStart = true
            walkChildren(element, context.copy(inPre = true, block = ComposeBlockKind.CodeBlock))
            flush()
            atPreStart = false
            kind = outer
        }

        /** One paragraph per table row, cells separated by a tab: a row read left to right is what survives of a table in plain text too. */
        private fun row(
            element: Element,
            context: Context,
        ) {
            if (context.inCell) {
                walkChildren(element, context)
                return
            }
            flush()
            val outer = kind
            kind = context.block
            val inner = context.copy(inCell = true)
            var first = true
            for (cell in element.children()) {
                val tag = cell.tagName().lowercase()
                if (tag != "td" && tag != "th") continue
                if (!first) runs += ComposeRun.text("\t")
                first = false
                walkChildren(cell, inner)
            }
            flush()
            kind = outer
        }

        private fun appendText(
            raw: String,
            context: Context,
        ) {
            if (context.inPre) {
                var value = raw.replace("\r", "")
                if (atPreStart && value.startsWith("\n")) value = value.drop(1)
                if (value.isNotEmpty()) atPreStart = false
                value.split("\n").forEachIndexed { index, line ->
                    if (index > 0) flush(emitEmpty = true)
                    if (line.isNotEmpty()) runs += ComposeRun.text(line)
                }
                return
            }
            var value = raw.replace(WHITESPACE, " ")
            if (value.startsWith(" ") && atLineStart()) value = value.drop(1)
            if (value.isEmpty()) return
            runs += ComposeRun.text(value, context.marks, context.link)
        }

        /** Where a collapsed leading space would be invisible anyway: at a line's start, or after whitespace already written. */
        private fun atLineStart(): Boolean {
            val last = runs.lastOrNull() ?: return true
            return when (val content = last.content) {
                ComposeInline.LineBreak -> true
                is ComposeInline.Image -> false
                is ComposeInline.Text -> content.value.endsWith(" ") || content.value.endsWith("\t")
            }
        }

        private fun appendSeparatorSpace(context: Context) {
            if (!atLineStart()) runs += ComposeRun.text(" ", context.marks, context.link)
        }

        private fun appendImage(
            element: Element,
            context: Context,
        ) {
            val source = element.attr("src").trim()
            val width = element.attr("width").trim().ifEmpty { null }
            val alt = element.attr("alt").trim().ifEmpty { null }
            val ref =
                when {
                    source.lowercase().startsWith("cid:") -> ComposeImageRef(source.drop(4), width, alt)
                    source.lowercase().startsWith("data:") -> {
                        val (mime, data) = decodeDataUri(source) ?: return
                        val contentId = makeContentId()
                        val subtype = mime.substringAfterLast('/')
                        val extension = if (subtype == "jpeg") "jpg" else subtype
                        images +=
                            ComposeInlineImage(contentId, "pasted-image-${images.size + 1}.$extension", mime, data)
                        ComposeImageRef(contentId, width, alt)
                    }
                    else -> return
                }
            runs += ComposeRun(ComposeInline.Image(ref), context.marks, context.link)
        }

        private fun marks(
            tag: String,
            element: Element,
            context: Context,
        ): Context =
            when (tag) {
                "b", "strong" -> context.copy(marks = context.marks + ComposeMark.Bold)
                "i", "em", "cite", "dfn", "var" -> context.copy(marks = context.marks + ComposeMark.Italic)
                "u", "ins" -> context.copy(marks = context.marks + ComposeMark.Underline)
                "s", "strike", "del" -> context.copy(marks = context.marks + ComposeMark.Strikethrough)
                "code", "kbd", "samp", "tt" ->
                    if (context.inPre) context else context.copy(marks = context.marks + ComposeMark.Code)
                "a" -> context.copy(link = safeLink(element.attr("href")))
                else -> context
            }

        /** Inline styles after tag marks, because some sources wrap everything in `<b style="font-weight:normal">` and mean the style. */
        private fun style(
            element: Element,
            context: Context,
        ): Context {
            val style = element.attr("style")
            if (style.isEmpty()) return context
            var marks = context.marks
            for (declaration in style.lowercase().split(";")) {
                val pair = declaration.split(":", limit = 2).map { it.trim() }
                if (pair.size != 2) continue
                val value = pair[1]
                when (pair[0]) {
                    "font-weight" -> {
                        val number = value.toIntOrNull()
                        if (value == "bold" || value == "bolder" || (number ?: 0) >= 600) {
                            marks = marks + ComposeMark.Bold
                        } else if (value == "normal" || value == "lighter" || (number != null && number < 600)) {
                            marks = marks - ComposeMark.Bold
                        }
                    }
                    "font-style" ->
                        if (value.startsWith("italic") || value.startsWith("oblique")) {
                            marks = marks + ComposeMark.Italic
                        } else if (value == "normal") {
                            marks = marks - ComposeMark.Italic
                        }
                    "text-decoration", "text-decoration-line" -> {
                        if ("underline" in value) marks = marks + ComposeMark.Underline
                        if ("line-through" in value) marks = marks + ComposeMark.Strikethrough
                    }
                }
            }
            return context.copy(marks = marks)
        }

        /** Closes the open paragraph. One trailing line break is dropped: it is the filler an empty or break-ended paragraph carries, not content. */
        fun flush(emitEmpty: Boolean = false) {
            if (kind != ComposeBlockKind.CodeBlock) {
                if (runs.lastOrNull()?.content == ComposeInline.LineBreak) runs.removeAt(runs.lastIndex)
                trimTrailingWhitespace()
            }
            if (runs.isEmpty() && !emitEmpty) return
            var blockKind = kind
            val current = blockKind
            if (current is ComposeBlockKind.ListItem) {
                checklistGlyph()?.let { checked ->
                    blockKind = ComposeBlockKind.ListItem(ComposeListKind.Checklist, current.level, checked)
                }
            }
            blocks += ComposeBlock(blockKind, runs.toList())
            runs = mutableListOf()
        }

        private fun trimTrailingWhitespace() {
            while (true) {
                val last = runs.lastOrNull() ?: return
                val content = last.content as? ComposeInline.Text ?: return
                val trimmed = content.value.trimEnd(' ', '\t')
                if (trimmed.isEmpty()) {
                    runs.removeAt(runs.lastIndex)
                    continue
                }
                runs[runs.lastIndex] = last.copy(content = ComposeInline.Text(trimmed))
                return
            }
        }

        /** The server's sanitizer sends a checklist as list items starting with a ballot box; reading the glyph restores the checklist. Consumes it from the runs. */
        private fun checklistGlyph(): Boolean? {
            val first = runs.firstOrNull() ?: return null
            val value = (first.content as? ComposeInline.Text)?.value ?: return null
            val glyph = value.firstOrNull() ?: return null
            if (glyph != UNCHECKED && glyph != CHECKED) return null
            var rest = value.drop(1)
            if (rest.startsWith(' ') || rest.startsWith(' ')) rest = rest.drop(1)
            if (rest.isEmpty()) runs.removeAt(0) else runs[0] = first.copy(content = ComposeInline.Text(rest))
            return glyph == CHECKED
        }
    }

    private const val UNCHECKED = '☐'
    private const val CHECKED = '☑'
    private val WHITESPACE = Regex("[ \\t\\n\\r\\u000c]+")

    private val SKIPPED =
        setOf(
            "script",
            "style",
            "head",
            "title",
            "meta",
            "link",
            "template",
            "noscript",
            "iframe",
            "object",
            "svg",
            "button",
            "select",
            "textarea",
        )

    private val BLOCKS =
        setOf(
            "p",
            "div",
            "section",
            "article",
            "header",
            "footer",
            "main",
            "aside",
            "nav",
            "address",
            "figure",
            "figcaption",
            "center",
            "dl",
            "dt",
            "dd",
            "caption",
            "details",
            "summary",
        )
}
