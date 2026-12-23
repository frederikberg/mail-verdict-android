package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where people and events lead from the mail screens, the composer and an assistant chat, and that with the
 * calendar and contacts areas off none of it shows. The cases are the iPhone kit's `ConnectionsTests`.
 */
class ConnectionsTest {
    private val on = Connections(areasOn = true)
    private val off = Connections(areasOn = false)

    private fun chip(
        kind: ChipKind,
        id: String = "8b1c6a52-0000-4000-8000-000000000001",
        dav: Boolean = false,
        missing: Boolean = false,
    ) = Chip(kind = kind, id = id, label = "x", dav = dav, missing = missing)

    @Test
    fun withTheAreasOffNothingLeadsToTheirPages() {
        assertNull(off.person("Lena Hofmann <lena@example.com>"))
        assertNull(off.contact("c"))
        assertNull(off.event("e", null))
        for (target in listOf(chip(ChipKind.Event), chip(ChipKind.Contact), chip(ChipKind.Account, dav = true))) {
            assertNull(target.kind.raw, off.page(target))
        }
    }

    @Test
    fun anAddressAsAHeaderWritesItLeadsToThatPerson() {
        val named = on.person("\"Hofmann, Lena\" <Lena@Example.com>")!!
        assertEquals("Show Hofmann, Lena", named.title)
        assertEquals(ConnectionPage.Person(email = "Lena@Example.com", name = "Hofmann, Lena"), named.page)

        val bare = on.person("lena@example.com")!!
        assertEquals("Show lena@example.com", bare.title)
        assertEquals(ConnectionPage.Person(email = "lena@example.com"), bare.page)

        assertEquals(
            "a name that only repeats the address is none",
            "Show lena@example.com",
            on.person("lena@example.com <lena@example.com>")?.title,
        )
        assertNull("no address, no page", on.person("undisclosed-recipients:;"))
    }

    @Test
    fun anAssistantChipOpensItsPageAndOtherChipsKeepTheirOwnTarget() {
        val eventId = "8B1C6A52-0000-4000-8000-0000000000E1"
        assertEquals(ConnectionPage.Event(eventId.lowercase()), on.page(chip(ChipKind.Event, eventId)))
        assertEquals(ConnectionPage.Person(contactId = "c1"), on.page(chip(ChipKind.Contact, "c1")))
        assertEquals(ConnectionPage.CalendarServers, on.page(chip(ChipKind.Account, dav = true)))
        assertNull("a mail account keeps its own screen", on.page(chip(ChipKind.Account)))
        assertNull("a chip of something gone opens nothing", on.page(chip(ChipKind.Contact, missing = true)))
        assertNull(on.page(chip(ChipKind.Mail)))
    }

    @Test
    fun aNewEventFromAMailIsTitledByItsSubjectWithoutReplyMarks() {
        val request = NewEventRequest.from("Re: AW:Fwd:  Climbing on Saturday?", "m1")
        assertEquals("Climbing on Saturday?", request.title)
        assertEquals("m1", request.sourceMessageId)
        assertEquals("Regarding: the roof", NewEventRequest.from("Regarding: the roof", "m1").title)
        assertNull(NewEventRequest.from("Re:", "m1").title)
    }
}
