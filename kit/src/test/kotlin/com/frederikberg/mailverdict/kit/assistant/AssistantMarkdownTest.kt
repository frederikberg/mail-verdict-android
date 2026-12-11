package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.kit.assistant.AssistantMarkdown.Block
import com.frederikberg.mailverdict.kit.assistant.AssistantMarkdown.Inline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantMarkdownTest {
    private fun texts(inlines: List<Inline>) = inlines.filterIsInstance<Inline.Text>()

    @Test
    fun listsParagraphsAndChipsInPlace() {
        val blocks =
            AssistantMarkdown.parse(
                "Two mails wait:\n\n- [[chip:0]] Lena asks\n- [[chip:1]] Mira suggests\n  Thursday\n\n1. first\n2. second",
            )

        assertEquals(3, blocks.size)
        val list = blocks[1] as Block.BulletList
        assertEquals(Inline.ChipRef(0), list.items[0].first())
        assertTrue(texts(list.items[1]).joinToString("") { it.text }.contains("Thursday"))
        assertEquals(1, (blocks[2] as Block.NumberedList).start)
        assertEquals(setOf(0, 1), AssistantMarkdown.referencedChips(blocks))
    }

    @Test
    fun emphasisStrongCodeAndLinksAreSpansNotMarkup() {
        val inlines =
            (
                AssistantMarkdown
                    .parse(
                        "Open **at 10**, *maybe* `snake_case` and [the page](https://x.example/a)",
                    ).single() as Block.Paragraph
            ).inlines
        val spans = texts(inlines)

        assertTrue(spans.any { it.strong && it.text == "at 10" })
        assertTrue(spans.any { it.emphasis && it.text == "maybe" })
        assertTrue(spans.any { it.code && it.text == "snake_case" })
        assertEquals("https://x.example/a", spans.single { it.text == "the page" }.link)
        assertTrue(spans.none { '*' in it.text || '`' in it.text })
    }

    @Test
    fun anImageOrAnUnsafeLinkNeverBecomesSomethingToLoadOrOpen() {
        val spans =
            texts(
                (
                    AssistantMarkdown
                        .parse(
                            "![tracker](https://evil.example/p.png) [click](javascript:alert(1)) <b>bold</b>",
                        ).single() as Block.Paragraph
                ).inlines,
            )

        assertNull(spans.single { it.text == "tracker" }.link)
        assertNull(spans.single { it.text == "click" }.link)
        assertTrue(spans.any { "<b>bold</b>" in it.text })
    }
}
