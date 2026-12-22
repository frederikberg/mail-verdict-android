package com.frederikberg.mailverdict.kit.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A button is live exactly when the person has what it hands over; a value that is only spaces is none. */
class PersonActionsTest {
    @Test
    fun aContactWithAnAddressOnlyCanBeMailedAndNothingElse() {
        val actions = PersonActions.of(contact("a", "Ada", "ada@example.com"))
        assertEquals(listOf("ada@example.com"), actions.mail)
        assertTrue(actions.call.isEmpty() && actions.message.isEmpty() && actions.directions.isEmpty())
    }

    @Test
    fun numbersCallAndMessageAndAPostalAddressGivesDirections() {
        val actions =
            PersonActions.of(
                contact(
                    "l",
                    "Lena",
                    phones = listOf("+49 171 555 0142", "  "),
                    addresses = listOf("Lothringerstraße 61, 52070 Aachen", " , "),
                ),
            )
        assertTrue(actions.mail.isEmpty())
        assertEquals(listOf("+49 171 555 0142"), actions.call)
        assertEquals(actions.call, actions.message)
        assertEquals(listOf("Lothringerstraße 61, 52070 Aachen"), actions.directions)
    }

    @Test
    fun someoneKnownByAnAddressOnlyCanBeMailed() {
        val actions = PersonActions.ofAddress("tom@example.co.uk")
        assertEquals(listOf("tom@example.co.uk"), actions.mail)
        assertTrue(actions.call.isEmpty() && actions.message.isEmpty() && actions.directions.isEmpty())
    }
}
