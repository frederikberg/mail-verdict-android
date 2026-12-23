package com.frederikberg.mailverdict.kit.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Find in Message, phone numbers handed to the dialer, and the per-message scheme. */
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

    /**
     * A tapped number is shown and kept as the mail writes it, found by the digits its link dials, in a text
     * body and in what an HTML body shows; a link the text does not hold keeps its own number, escapes read.
     */
    @Test
    fun aTappedNumberIsNamedAsTheMailWritesIt() {
        val text = "Questions? Call +49 241 123456 or (0241) 98 76 54."
        assertEquals("+49 241 123456", PhoneNumbers.writtenIn(text, "tel:+49241123456"))
        assertEquals("(0241) 98 76 54", PhoneNumbers.writtenIn(text, "tel:0241987654"))
        assertEquals(null, PhoneNumbers.writtenIn(text, "tel:+4930123456"))
        val html = ReaderBody.Html("<p>Hotline: <b>0800 123 4567</b></p>", null)
        assertEquals("0800 123 4567", PhoneNumbers.writtenIn(html, "tel:08001234567"))
        assertEquals("+49 30 1234567", PhoneNumbers.number("tel:+49%2030%201234567"))
        assertEquals("+4930-1234567", PhoneNumbers.number("tel:+4930-1234567;ext=2"))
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
    fun aSchemeChoiceIsKeptPerMessageAndSurvivesARestart() {
        val saved = mutableListOf<Pair<String, MailScheme>>()
        val storage =
            object : SchemeChoiceStorage {
                override fun load() = saved.toList()

                override fun save(choices: List<Pair<String, MailScheme>>) {
                    saved.clear()
                    saved += choices
                }
            }
        val choices = SchemeChoices(storage)
        choices.toggle("m1", showing = MailScheme.Dark, themeScheme = MailScheme.Dark)
        choices.toggle("m2", showing = MailScheme.Light, themeScheme = MailScheme.Light)
        assertEquals(
            mapOf("m1" to MailScheme.Light, "m2" to MailScheme.Dark),
            SchemeChoices(storage).choices.value,
        )
    }

    @Test
    fun switchingAMessageBackMakesItFollowTheThemeAgain() {
        val choices = SchemeChoices(NoSchemeChoiceStorage)
        choices.toggle("m1", showing = MailScheme.Dark, themeScheme = MailScheme.Dark)
        choices.toggle("m1", showing = MailScheme.Light, themeScheme = MailScheme.Dark)
        assertTrue(choices.choices.value.isEmpty())
    }

    @Test
    fun theOldestSchemeChoicesGoFirstPastTheCap() {
        val choices = SchemeChoices(NoSchemeChoiceStorage)
        repeat(2001) { choices.toggle("m$it", MailScheme.Light, themeScheme = MailScheme.Light) }
        assertFalse("m0" in choices.choices.value)
        assertTrue("m2000" in choices.choices.value)
    }

    @Test
    fun onlyTheDarkThemeThatDarkensMailShowsMailDark() {
        assertEquals(MailScheme.Dark, MailScheme.forTheme(darkTheme = true, darkensMail = true))
        assertEquals(MailScheme.Light, MailScheme.forTheme(darkTheme = true, darkensMail = false))
        assertEquals(MailScheme.Light, MailScheme.forTheme(darkTheme = false, darkensMail = true))
    }
}
