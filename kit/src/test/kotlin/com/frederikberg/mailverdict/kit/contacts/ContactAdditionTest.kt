package com.frederikberg.mailverdict.kit.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Add to a contact..." from a mail: what it writes, that it writes a value once, and what Undo takes off. */
class ContactAdditionTest {
    private val lena = contact("l", "Lena", "lena@example.com", phones = listOf("+49 171 555 0142"))

    @Test
    fun aNumberFromAMailJoinsAContactOnce() {
        val added = ContactAddition.Phone("0241 555 0100").request(lena)!!
        assertEquals(listOf("+49 171 555 0142", "0241 555 0100"), added.phones!!.map { it.number })
        assertNull("the emails are left as stored", added.emails)
        assertNull("the same digits are the same number", ContactAddition.Phone("+49 (171) 555-0142").request(lena))
    }

    @Test
    fun anAddressFromAMailJoinsAContactOnceWhateverItsCase() {
        assertEquals(
            listOf("lena@example.com", "lena@work.example"),
            ContactAddition
                .Email("lena@work.example")
                .request(lena)!!
                .emails!!
                .map { it.email },
        )
        assertNull(ContactAddition.Email("Lena@Example.com").request(lena))
    }

    @Test
    fun undoTakesOffOnlyWhatWasAdded() {
        val withNumber = contact("l", "Lena", phones = listOf("+49 171 555 0142", "0241 555 0100"))
        assertEquals(
            listOf("+49 171 555 0142"),
            ContactAddition
                .Phone("0241 555 0100")
                .undo(withNumber)!!
                .phones!!
                .map { it.number },
        )
        assertNull("gone already: nothing to write", ContactAddition.Email("tom@example.com").undo(lena))
    }
}
