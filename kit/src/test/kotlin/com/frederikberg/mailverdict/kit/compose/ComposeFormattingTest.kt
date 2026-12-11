package com.frederikberg.mailverdict.kit.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComposeFormattingTest {
    private val bullet = ComposeBlockKind.ListItem(ComposeListKind.Bullet)

    private fun editor(vararg blocks: ComposeBlock) = ComposeEditorText.from(ComposeDocument(blocks.toList()))

    private fun block(
        kind: ComposeBlockKind,
        text: String,
        vararg marks: ComposeMark,
    ) = ComposeBlock(kind, if (text.isEmpty()) emptyList() else listOf(ComposeRun.text(text, marks.toSet())))

    /** Typing replayed character by character, as the text field reports it. */
    private fun ComposeEditorText.type(
        at: Int,
        value: String,
        typing: ComposeCharStyle? = null,
    ): ComposeEditorText =
        value.foldIndexed(this) { i, text, char ->
            text.replace(at + i, at + i, char.toString(), typing ?: text.typingStyle(at + i, at + i))
        }

    @Test
    fun aMarkOnAPartlyBoldSelectionBoldsAllThenUnboldsAll() {
        val text =
            editor(ComposeBlock(runs = listOf(ComposeRun.text("ab", setOf(ComposeMark.Bold)), ComposeRun.text("cd"))))
        val bold = ComposeFormatting.toggleMark(ComposeMark.Bold, text, 0, 4, null).text
        assertEquals(listOf(ComposeRun.text("abcd", setOf(ComposeMark.Bold))), bold.toDocument().blocks[0].runs)
        val plain = ComposeFormatting.toggleMark(ComposeMark.Bold, bold, 0, 4, null).text
        assertEquals(listOf(ComposeRun.text("abcd")), plain.toDocument().blocks[0].runs)
    }

    /** Bold switched on at a caret reaches what is typed next, and typing on carries it until it is switched off. */
    @Test
    fun aMarkToggledAtTheCaretFormatsWhatIsTypedNext() {
        val start = ComposeEditorText.plain("Hi ")
        val on = ComposeFormatting.toggleMark(ComposeMark.Bold, start, 3, 3, null)
        val typed = on.text.type(3, "you", on.typing).type(6, " all")
        val off = ComposeFormatting.toggleMark(ComposeMark.Bold, typed, 10, 10, null)
        val done = off.text.type(10, "!", off.typing)
        assertEquals(
            listOf(ComposeRun.text("Hi "), ComposeRun.text("you all", setOf(ComposeMark.Bold)), ComposeRun.text("!")),
            done.toDocument().blocks[0].runs,
        )
    }

    @Test
    fun aListTogglesOnEverySelectedLineAndBack() {
        val text = editor(block(ComposeBlockKind.Paragraph, "a"), block(ComposeBlockKind.Paragraph, "b"))
        val ordered = ComposeFormatting.toggleList(ComposeListKind.Ordered, text, 0, 3, null).text
        assertEquals(
            List(2) {
                ComposeBlockKind.ListItem(ComposeListKind.Ordered)
            },
            ordered.toDocument().blocks.map { it.kind },
        )
        assertEquals(listOf("1.", "2."), ordered.listMarkers())
        val back = ComposeFormatting.toggleList(ComposeListKind.Ordered, ordered, 0, 3, null).text
        assertEquals(List(2) { ComposeBlockKind.Paragraph }, back.toDocument().blocks.map { it.kind })
    }

    /** Return in a list item starts the next item, unticked; Return on the empty one steps out a level, then out of the list. */
    @Test
    fun returnContinuesAListAndLeavesItFromAnEmptyItem() {
        val checklist = ComposeBlockKind.ListItem(ComposeListKind.Checklist, checked = true)
        val split = editor(block(checklist, "done")).type(4, "\n")
        assertEquals(listOf(checklist, checklist.copy(checked = false)), split.paragraphs.map { it.kind })

        val nested =
            editor(block(bullet, "a"), block(bullet.copy(level = 1), ""), block(ComposeBlockKind.Paragraph, "after"))
        val out = ComposeFormatting.handleReturn(nested, 2)!!
        assertEquals(bullet, out.paragraphs[1].kind)
        val left = ComposeFormatting.handleReturn(out, 2)!!
        assertEquals(ComposeBlockKind.Paragraph, left.paragraphs[1].kind)
        assertNull("an empty plain line takes the newline", ComposeFormatting.handleReturn(left, 2))
        assertNull("a line with text takes the newline", ComposeFormatting.handleReturn(nested, 1))
    }

    @Test
    fun backspaceAtTheStartOfAListItemTakesTheFormatOffInsteadOfMerging() {
        val text = editor(block(ComposeBlockKind.Paragraph, "a"), block(bullet, "b"))
        val plain = ComposeFormatting.handleBackspace(text, 1)!!
        assertEquals(listOf(ComposeBlockKind.Paragraph, ComposeBlockKind.Paragraph), plain.paragraphs.map { it.kind })
        assertNull(ComposeFormatting.handleBackspace(plain, 1))
        val merged = plain.replace(1, 2, "", ComposeCharStyle.PLAIN)
        assertEquals("ab", merged.text)
        assertEquals(1, merged.paragraphs.size)
    }

    /** Joining two lines keeps the upper line's kind, the line the caret moves into. */
    @Test
    fun deletingAcrossLinesKeepsTheKindOfTheFirst() {
        val text =
            editor(block(ComposeBlockKind.Quote, "ab"), block(bullet, "cd"), block(ComposeBlockKind.Paragraph, "ef"))
        val joined = text.replace(1, 7, "", ComposeCharStyle.PLAIN)
        assertEquals("af", joined.text)
        assertEquals(listOf(ComposeBlockKind.Quote), joined.paragraphs.map { it.kind })
    }

    @Test
    fun indentNeverSkipsALevel() {
        val text = editor(block(bullet, "a"), block(bullet, "b"))
        val once = ComposeFormatting.changeIndent(1, text, 2, 2, null).text
        val twice = ComposeFormatting.changeIndent(1, once, 2, 2, null).text
        assertEquals(bullet.copy(level = 1), twice.paragraphs[1].kind)
        val first = ComposeFormatting.changeIndent(1, twice, 0, 0, null).text
        assertEquals(bullet, first.paragraphs[0].kind)
        assertEquals(listOf("•", "◦"), twice.listMarkers())
    }

    @Test
    fun aLinkWithoutSelectionInsertsTheUrlAsItsTextAndAnEmptyUrlRemovesIt() {
        val text = ComposeEditorText.plain("go ")
        val linked = ComposeFormatting.setLink("https://x.test", text, 3, 3)
        assertEquals(17, linked.selectionStart)
        assertEquals(
            listOf(ComposeRun.text("go "), ComposeRun.text("https://x.test", link = "https://x.test")),
            linked.text
                .toDocument()
                .blocks[0]
                .runs,
        )
        val typedAfter = linked.text.type(17, "!")
        assertEquals(
            "typing on past a link's end is not part of it",
            ComposeRun.text("!"),
            typedAfter
                .toDocument()
                .blocks[0]
                .runs
                .last(),
        )
        val removed = ComposeFormatting.setLink("", linked.text, 5, 5)
        assertEquals(
            listOf(ComposeRun.text("go https://x.test")),
            removed.text
                .toDocument()
                .blocks[0]
                .runs,
        )
        assertEquals("https://x.test", ComposeFormatting.normalizedUrl(" x.test "))
    }

    /** A pasted piece of one line joins the line it lands in; a longer one brings its kinds, and its last line ends the line pasted into. */
    @Test
    fun aPasteKeepsTheLineItLandsIn() {
        val into = editor(block(bullet, "ab"))
        val word = into.insert(1, 1, ComposeEditorText.plain("X"))
        assertEquals(listOf(bullet), word.paragraphs.map { it.kind })
        assertEquals("aXb", word.text)

        val piece = editor(block(ComposeBlockKind.Quote, "q"), block(ComposeBlockKind.Paragraph, "p"))
        val lines = into.insert(1, 1, piece)
        assertEquals("aq\npb", lines.text)
        assertEquals(listOf(ComposeBlockKind.Quote, bullet), lines.paragraphs.map { it.kind })
    }

    @Test
    fun anImageIsOneCharacterThatDeletesWithItsReference() {
        val ref = ComposeImageRef("img1")
        val text =
            editor(
                ComposeBlock(
                    runs = listOf(ComposeRun.text("a"), ComposeRun(ComposeInline.Image(ref)), ComposeRun.text("b")),
                ),
            )
        assertEquals("a￼b", text.text)
        assertEquals(listOf("img1"), text.toDocument().referencedContentIds)
        val sized = ComposeFormatting.setImageWidth(text, 1, "320")
        assertEquals(
            listOf(ComposeRun(ComposeInline.Image(ref.copy(width = "320")))),
            sized
                .toDocument()
                .blocks[0]
                .runs
                .subList(1, 2),
        )
        val deleted = text.replace(1, 2, "", ComposeCharStyle.PLAIN)
        assertEquals(emptyList<String>(), deleted.toDocument().referencedContentIds)
    }

    /** A line break inside a paragraph (a `<br>` from the web or a paste) stays one, so the HTML comes back as it went in. */
    @Test
    fun aLineBreakInsideAParagraphSurvivesTheEditor() {
        val html = "<ul><li><p>one<br>two</p></li></ul>"
        val text = ComposeEditorText.from(ComposeHtmlParser.parse(html).document)
        assertEquals(listOf("•", null), text.listMarkers())
        assertEquals(html, ComposeHtmlSerializer.html(text.toDocument()))
        val numbered = ComposeFormatting.toggleList(ComposeListKind.Ordered, text, 5, 5, null).text
        assertEquals("<ol><li><p>one<br>two</p></li></ol>", ComposeHtmlSerializer.html(numbered.toDocument()))
    }
}
