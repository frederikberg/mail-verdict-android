package com.frederikberg.mailverdict.kit.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderDocumentTest {
    @Test
    fun theFirstReplyQuoteIsFoldedAndNothingElseChanges() {
        val html =
            "<p>Thanks!</p><blockquote type=\"cite\"><p>Original</p></blockquote><p>-- <b>Ada</b></p>" +
                "<blockquote type=\"cite\">second</blockquote>"
        val folded = ReaderDocument.collapseReplyQuote(html)
        assertTrue(folded, folded.contains("<details class=\"mv-quote\">"))
        assertEquals("only one quote is wrapped", 1, Regex("<details").findAll(folded).count())
        assertTrue(folded.indexOf("<p>Thanks!</p>") < folded.indexOf("<details"))
        assertTrue("the quote sits inside the toggle", folded.indexOf("<details") < folded.indexOf("Original"))
        assertTrue(folded.contains("<p>-- <b>Ada</b></p>"))
    }

    @Test
    fun aQuoteIsRecognisedByTheClassMailClientsGiveIt() {
        val gmail = "<div class=\"gmail_quote\"><blockquote>old</blockquote></div>"
        assertTrue(ReaderDocument.collapseReplyQuote(gmail).contains("mv-quote"))
    }

    @Test
    fun anEditorialPullQuoteIsLeftVisible() {
        val html = "<blockquote>Words that are the article's own</blockquote>"
        assertEquals(html, ReaderDocument.collapseReplyQuote(html))
    }

    @Test
    fun linksInPlainTextAreFoundBeforeLayoutAndStopBeforeTheSentenceEnds() {
        val body = PlainText.prepare("See https://example.com/a?b=1, or (https://example.org/x). Done.")
        assertEquals(listOf("https://example.com/a?b=1", "https://example.org/x"), body.links.map { it.url })
        body.links.forEach { assertEquals(it.url, body.text.substring(it.start, it.end)) }
    }

    @Test
    fun aHugePlainTextBodyIsCutAndSaysSo() {
        val body = PlainText.prepare("x".repeat(PlainText.MAX_CHARS + 5))
        assertEquals(PlainText.MAX_CHARS, body.text.length)
        assertTrue(body.truncated)
        assertFalse(PlainText.prepare("short").truncated)
    }
}
