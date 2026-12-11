package com.frederikberg.mailverdict.kit.compose

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * The codecs every body goes through (paste, a reopened draft, an undone send, the editor's own
 * text) must agree with each other, or content changes shape each time it passes through one.
 */
class ComposeDocumentCodecTest {
    private val fixture =
        """
        <p>Hello <strong>bold <em>both</em></strong> and <a href="https://example.com/a?b=1&amp;c=2">a link</a></p>
        <h2>Title</h2>
        <p>line one<br>line two</p>
        <p></p>
        <ul><li><p>one</p><ol><li><p>sub</p></li><li><p>sub two</p></li></ol></li><li><p>two</p></li></ul>
        <ul data-type="taskList"><li data-checked="true" data-type="taskItem"><label><input type="checkbox" checked="checked"><span></span></label><div><p>done</p></div></li><li data-checked="false" data-type="taskItem"><label><input type="checkbox"><span></span></label><div><p>open</p></div></li></ul>
        <blockquote><p>quoted one</p><p>quoted two</p></blockquote>
        <pre><code>let a = 1

        let b = 2</code></pre>
        <p><u>under</u> <s>struck</s> <img src="cid:img1" alt="chart" width="320"></p>
        """.trimIndent()

    private fun parse(html: String) = ComposeHtmlParser.parse(html) { "generated" }.document

    private fun text(
        value: String,
        vararg marks: ComposeMark,
        link: String? = null,
    ) = ComposeRun.text(value, marks.toSet(), link)

    @Test
    fun theParserReadsEveryBlockKindTheEditorHas() {
        val blocks = parse(fixture).blocks
        val bullet = ComposeBlockKind.ListItem(ComposeListKind.Bullet)
        val ordered = ComposeBlockKind.ListItem(ComposeListKind.Ordered, level = 1)
        assertEquals(
            listOf(
                ComposeBlockKind.Paragraph,
                ComposeBlockKind.Heading(2),
                ComposeBlockKind.Paragraph,
                ComposeBlockKind.Paragraph,
                bullet,
                ordered,
                ordered,
                bullet,
                ComposeBlockKind.ListItem(ComposeListKind.Checklist, checked = true),
                ComposeBlockKind.ListItem(ComposeListKind.Checklist),
                ComposeBlockKind.Quote,
                ComposeBlockKind.Quote,
                ComposeBlockKind.CodeBlock,
                ComposeBlockKind.CodeBlock,
                ComposeBlockKind.CodeBlock,
                ComposeBlockKind.Paragraph,
            ),
            blocks.map { it.kind },
        )
        assertEquals(listOf(text("line one"), ComposeRun(ComposeInline.LineBreak), text("line two")), blocks[2].runs)
        assertEquals("an empty <p> is a blank line someone typed", emptyList<ComposeRun>(), blocks[3].runs)
        assertEquals("a blank line inside a code block survives", "", blocks[13].plainText)
        assertEquals(text("a link", link = "https://example.com/a?b=1&c=2"), blocks[0].runs.last())
        assertTrue(ComposeRun(ComposeInline.Image(ComposeImageRef("img1", "320", "chart"))) in blocks[15].runs)
    }

    /** Serialize, parse, serialize must be a fixed point, or a draft saved and reopened drifts every time. */
    @Test
    fun theHtmlRoundTripIsStable() {
        val first = parse(fixture)
        val html = ComposeHtmlSerializer.html(first)
        val second = parse(html)
        assertEquals(first, second)
        assertEquals(html, ComposeHtmlSerializer.html(second))
    }

    /** The editor holds the body as its own text; converting there and back must not change the document, or the dirty check reports edits nobody made. */
    @Test
    fun theEditorRoundTripPreservesTheDocument() {
        val document = parse(fixture)
        assertEquals(document, ComposeEditorText.from(document).toDocument())
    }

    @Test
    fun theSerializerWritesTheShapesTheIphoneAppWrites() {
        assertEquals(
            "<p>Hi Ada,</p><p><br></p><p>Fine &amp; &lt;done&gt;.</p>",
            ComposeHtmlSerializer.html(ComposeDocument.fromText("Hi Ada,\n\nFine & <done>.")),
        )
        val document =
            ComposeDocument(
                listOf(
                    ComposeBlock(
                        runs =
                            listOf(
                                text("a", ComposeMark.Bold, ComposeMark.Italic),
                                text("b", link = "https://x.test/?q=\"1\""),
                            ),
                    ),
                    ComposeBlock(ComposeBlockKind.ListItem(ComposeListKind.Bullet), listOf(text("one"))),
                    ComposeBlock(ComposeBlockKind.ListItem(ComposeListKind.Bullet, level = 1), listOf(text("nested"))),
                    ComposeBlock(ComposeBlockKind.ListItem(ComposeListKind.Ordered), listOf(text("first"))),
                    ComposeBlock(
                        ComposeBlockKind.ListItem(ComposeListKind.Checklist, checked = true),
                        listOf(text("done")),
                    ),
                    ComposeBlock(ComposeBlockKind.Quote, listOf(text("q"))),
                    ComposeBlock(ComposeBlockKind.CodeBlock, listOf(text("x < 1"))),
                ),
            )
        assertEquals(
            "<p><strong><em>a</em></strong><a href=\"https://x.test/?q=&quot;1&quot;\">b</a></p>" +
                "<ul><li><p>one</p><ul><li><p>nested</p></li></ul></li></ul>" +
                "<ol><li><p>first</p></li></ol>" +
                "<ul data-type=\"taskList\"><li data-checked=\"true\" data-type=\"taskItem\"><label>" +
                "<input type=\"checkbox\" checked=\"checked\"><span></span></label><div><p>done</p></div></li></ul>" +
                "<blockquote><p>q</p></blockquote>" +
                "<pre><code>x &lt; 1</code></pre>",
            ComposeHtmlSerializer.html(document),
        )
        assertEquals(
            "***a***[b](https://x.test/?q=\"1\")" +
                "\n- one\n  - nested\n1. first\n- [x] done\n> q\n```\nx < 1\n```",
            ComposeTextSerializer.text(document),
        )
    }

    @Test
    fun aBrowsersChecklistPasteBecomesChecklistItems() {
        val blocks =
            parse(
                """<ul><li><input type="checkbox" checked disabled> Buy milk</li><li><input type="checkbox"> Call Ann</li></ul>""",
            ).blocks
        assertEquals(
            listOf(
                ComposeBlockKind.ListItem(ComposeListKind.Checklist, checked = true),
                ComposeBlockKind.ListItem(ComposeListKind.Checklist),
            ),
            blocks.map { it.kind },
        )
        assertEquals(listOf("Buy milk", "Call Ann"), blocks.map { it.plainText })
    }

    /** The server's outbound sanitizer turns checklist items into ballot-box glyphs, so that is the shape a saved draft comes back in. */
    @Test
    fun sanitizedChecklistGlyphsReadBackAsAChecklist() {
        val blocks = parse("<ul><li>☑ Done</li><li>☐ Todo</li></ul>").blocks
        assertEquals(
            listOf(
                ComposeBlockKind.ListItem(ComposeListKind.Checklist, checked = true),
                ComposeBlockKind.ListItem(ComposeListKind.Checklist),
            ),
            blocks.map { it.kind },
        )
        assertEquals(listOf("Done", "Todo"), blocks.map { it.plainText })
    }

    @Test
    fun aTableBecomesOneTabSeparatedParagraphPerRow() {
        val blocks =
            parse(
                "<table><tr><th>Name</th><th>Qty</th></tr><tr><td><p>Apples</p></td><td>3</td></tr></table>",
            ).blocks
        assertEquals(listOf("Name\tQty", "Apples\t3"), blocks.map { it.plainText })
    }

    @Test
    fun aDataImageBecomesAnInlineAttachmentRatherThanBase64() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val result =
            ComposeHtmlParser.parse(
                "<p>see <img src=\"data:image/png;base64,${Base64.getEncoder().encodeToString(png)}\"></p>",
            ) {
                "cid42"
            }
        val image = result.images.single()
        assertEquals("cid42", image.contentId)
        assertEquals("pasted-image-1.png", image.filename)
        assertEquals("image/png", image.contentType)
        assertArrayEquals(png, image.data)
        assertEquals(listOf("cid42"), result.document.referencedContentIds)
        assertFalse(ComposeHtmlSerializer.html(result.document).contains("base64"))
    }

    @Test
    fun aRemoteImageIsDropped() {
        assertEquals(listOf(text("a")), parse("<p>a<img src=\"https://tracker.test/p.gif\"></p>").blocks[0].runs)
    }

    @Test
    fun inlineStylesAreReadAfterTagMarks() {
        val runs =
            parse(
                """<b style="font-weight:normal"><span style="font-weight:700">bold</span> plain</b>""",
            ).blocks[0].runs
        assertEquals(listOf(text("bold", ComposeMark.Bold), text(" plain")), runs)
    }

    @Test
    fun anUnsafeLinkKeepsItsTextAndLosesTheTarget() {
        assertEquals(listOf(text("click")), parse("""<a href="javascript:alert(1)">click</a>""").blocks[0].runs)
    }

    @Test
    fun whitespaceCollapsesAsHtmlRendersIt() {
        assertEquals(listOf(text("a b")), parse("<p>  a \n   b  </p>").blocks[0].runs)
    }
}
