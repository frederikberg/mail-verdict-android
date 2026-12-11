package com.frederikberg.mailverdict.kit.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Find in Message, phone numbers handed to the dialer, and the per-message canvas. */
class ReaderToolsTest {
    @Test
    fun findMatchesEveryOccurrenceIgnoringCase() {
        assertEquals(listOf(0..2, 8..10), TextFind.matches("Foo bar foo", " FOO "))
        assertTrue(TextFind.matches("Foo", "  ").isEmpty())
        assertEquals(listOf(0..1, 2..3), TextFind.matches("aaaa", "aa"))
    }

    @Test
    fun phoneNumbersAreLinkedButDatesAndOrderNumbersAreNot() {
        val text = "Call +49 241 123456 or (0241) 98 76 54 before 01.02.2026, order 2026123456789."
        val links = PlainText.links(text)
        assertEquals(listOf("tel:+49241123456", "tel:0241987654"), links.map { it.url })
        assertEquals("+49 241 123456", text.substring(links[0].start, links[0].end))
    }

    @Test
    fun aNumberInsideAWebLinkStaysPartOfTheLink() {
        val links = PlainText.links("See https://example.com/track/0241123456789 now")
        assertEquals(listOf("https://example.com/track/0241123456789"), links.map { it.url })
    }

    @Test
    fun anHtmlBodyGetsPhoneLinksOnlyOutsideExistingLinks() {
        val html = """<p>Hotline: 0800 123 4567</p><a href="https://x.example">0800 765 4321</a>"""
        val linked = ReaderDocument.linkPhoneNumbers(html)
        assertTrue(linked, linked.contains("""<a href="tel:08001234567">0800 123 4567</a>"""))
        assertFalse(linked, linked.contains("tel:08007654321"))
        assertEquals("<p>No numbers here</p>", ReaderDocument.linkPhoneNumbers("<p>No numbers here</p>"))
    }

    @Test
    fun aCanvasChoiceIsKeptPerMessageAndSurvivesARestart() {
        val saved = mutableListOf<Pair<String, Canvas>>()
        val storage =
            object : CanvasChoiceStorage {
                override fun load() = saved.toList()

                override fun save(choices: List<Pair<String, Canvas>>) {
                    saved.clear()
                    saved += choices
                }
            }
        val choices = CanvasChoices(storage)
        choices.toggle("m1", showing = Canvas.Dark)
        choices.toggle("m2", showing = Canvas.Light)
        assertEquals(mapOf("m1" to Canvas.Light, "m2" to Canvas.Dark), CanvasChoices(storage).choices.value)
    }

    @Test
    fun theOldestCanvasChoicesGoFirstPastTheCap() {
        val choices = CanvasChoices(NoCanvasChoiceStorage)
        repeat(2001) { choices.toggle("m$it", Canvas.Light) }
        assertFalse("m0" in choices.choices.value)
        assertTrue("m2000" in choices.choices.value)
    }
}
