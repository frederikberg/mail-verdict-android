package com.frederikberg.mailverdict.kit.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlFindLocatorTest {
    @Test
    fun `the query is a quoted literal, so no text of it runs as script`() {
        val script = HtmlFindLocator.script("""a"); alert(1); ("\ line""", 0)
        assertTrue(script.contains("""("a\"); alert(1); (\"\\ line",0)"""))
    }

    @Test
    fun `the ordinal is passed on as the number of searches to run`() {
        assertTrue(HtmlFindLocator.script("word", 4).endsWith("(\"word\",4)"))
    }

    @Test
    fun `a match box is read from the array the page returns`() {
        assertEquals(MatchBounds(1520.5f, 18f), HtmlFindLocator.parse("[1520.5,18]"))
    }

    @Test
    fun `no match, no result and a malformed result give no bounds`() {
        assertNull(HtmlFindLocator.parse("null"))
        assertNull(HtmlFindLocator.parse(null))
        assertNull(HtmlFindLocator.parse("[1,2,3]"))
        assertNull(HtmlFindLocator.parse("[a,b]"))
    }
}
