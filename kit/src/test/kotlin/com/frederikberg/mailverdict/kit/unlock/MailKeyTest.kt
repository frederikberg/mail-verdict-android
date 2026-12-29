package com.frederikberg.mailverdict.kit.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MailKeyTest {
    /** Written by the server's own code. */
    private val made =
        listOf("000G4-0R40M-30E20-9185G-R38EG", "ZZZZZ-ZZZZZ-ZZZZZ-ZZZZZ-ZZZZK", "M6SC7-N75YR-3HGA9-T9DE6-TZMF3")

    private fun problem(typed: String) = (MailKey.read(typed) as MailKey.Reading.Problem).message

    @Test
    fun whatTheServerMadeIsReadHoweverItIsTyped() {
        for (text in made) {
            assertEquals(text, MailKey.orNull(text)?.text)
            assertEquals(text, MailKey.orNull(text.lowercase().replace('-', ' ') + "\n")?.text)
            assertEquals(text, MailKey.orNull(text.replace("-", ""))?.text)
        }
        assertEquals(made[0], MailKey.orNull(made[0].replace('0', 'o'))?.text)
    }

    @Test
    fun aSlipIsToldBeforeAnythingIsSent() {
        assertNull(problem("  "))
        assertEquals("A Mail Key has 25 characters. 1 is missing.", problem(made[2].dropLast(1)))
        assertEquals("A Mail Key has 25 characters. This has 26.", problem(made[2] + "A"))
        assertTrue(problem(made[2].replace("M6SC7", "M6SC8")).orEmpty().startsWith("This is not quite"))
        assertTrue(problem(made[2].replace("M6SC7", "M6SU7")).orEmpty().startsWith("This is not quite"))
    }

    @Test
    fun theKeyIsNeverPrinted() = assertEquals("MailKey", MailKey.orNull(made[2]).toString())
}
