package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactNameIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.MonthDay
import java.util.Locale

class ContactBookTest {
    private val lena =
        contact(
            "lena",
            "Lena Hofmann",
            "lena.hofmann@example.com",
            "lena@studio-kaltwasser.example.org",
            phones = listOf("+49 171 555 0142"),
            organization = "Studio Kaltwasser",
            title = "Product designer",
            notes = "Has the key to the climbing hall locker (no. 214).",
            categories = listOf("Climbing", "Book club"),
            urls = listOf("https://lena-hofmann.example.com"),
        )
    private val elodie = contact("elodie", "Élodie Martin", "elodie@example.fr")
    private val anna = contact("anna", "anna Schmitz", "anna.schmitz@example.com")
    private val zoe = contact("zoe", "Zoë Adler", "zoe@example.com", organization = "Webwerk GmbH")
    private val digits = contact("digits", "1Password Support", "support@1password.example")
    private val noName = contact("shop", "", "hello@shop.example")
    private val ben = contact("ben", "Ben Fischer", "ben@example.com", categories = listOf("Climbing"))

    private val book =
        ContactBook.of(
            listOf(zoe, noName, lena, digits, ben, elodie, anna),
            groupCards = listOf(ContactGroupCard("group_card:g1", "Neighbours", listOf("anna", "gone"))),
            locale = Locale.GERMANY,
        )

    @Test
    fun sectionsFollowTheShownNameWithAccentsFoldedAndOtherSignsLast() {
        val rows = book.rows(ContactFilter.All).map { it.key }

        assertEquals(
            listOf(
                "section:A",
                "anna",
                "section:B",
                "ben",
                "section:E",
                "elodie",
                "section:L",
                "lena",
                "section:Z",
                "zoe",
                "section:#",
                "digits",
                "shop",
            ),
            rows,
        )
    }

    private fun only(query: String): ContactMatch = book.search(query).single()

    @Test
    fun searchFindsEveryFieldAndSaysWhichMatched() {
        assertEquals(MatchField.Name, only("hofm").field)
        assertEquals(MatchField.Email, only("studio-kalt").field)
        assertEquals("lena@studio-kaltwasser.example.org", only("studio-kalt").text)
        assertEquals(MatchField.Phone, only("0171 5550142").field)
        assertEquals(MatchField.Company, only("webwerk").field)
        assertEquals(MatchField.Notes, only("locker").field)
        assertEquals(MatchField.Group, only("book club").field)
        assertEquals(MatchField.Group, only("neighbours").field)
        assertEquals(MatchField.Name, only("elodie").field)
        assertEquals(MatchField.Name, only("zoe").field)
    }

    @Test
    fun theHighlightPointsAtTheMatchInTheTextAsWritten() {
        val phone = only("5550142")
        assertEquals("555 0142", phone.text.substring(phone.highlight!!))
        val name = only("lodi")
        assertEquals("lodi", name.text.substring(name.highlight!!))
    }

    @Test
    fun everyWordHasToBeFoundAndANameStartBeatsAMatchElsewhere() {
        assertEquals(listOf("lena"), book.search("lena climbing").map { it.contact.id })
        assertEquals(emptyList<String>(), book.search("lena webwerk").map { it.contact.id })
        // Ben's name starts with it; the others hold it in a group (Book club, Neighbours) or a company (Webwerk).
        val ids = book.search("b").map { it.contact.id }
        assertEquals("ben", ids.first())
        assertEquals(setOf("anna", "lena", "zoe"), ids.drop(1).toSet())
    }

    @Test
    fun aChipCountsWhatItsListShows() {
        for (chip in book.chips()) {
            assertEquals(chip.label, chip.count, book.rows(chip.filter).count { it is ContactListItem.Row })
        }
    }

    @Test
    fun aBirthdayIsMarkedTodayAndInTheNextSevenDaysOnly() {
        val today = LocalDate.of(2026, 12, 22)
        assertEquals(BirthdayMark.Today, ContactBirthday.parse("1992-12-22")?.mark(today))
        assertEquals(BirthdayMark.Soon(LocalDate.of(2026, 12, 28)), ContactBirthday.parse("--12-28")?.mark(today))
        assertEquals(BirthdayMark.Soon(LocalDate.of(2026, 12, 29)), ContactBirthday.parse("19921229")?.mark(today))
        assertNull(ContactBirthday.parse("19921230")?.mark(today))
        assertEquals(35, ContactBirthday.parse("1992-03-12")?.turns(today))
        assertEquals(LocalDate.of(2027, 2, 28), ContactBirthday.parse("--02-29")?.next(today))
    }

    /** Other apps store a birthday without its year as `--MM-DD` or, in Apple's older cards, in the year 1604. */
    @Test
    fun aBirthdayWithoutItsYearHasNoAgeInEitherForm() {
        val today = LocalDate.of(2026, 12, 22)
        for (raw in listOf("--03-12", "--0312", "1604-03-12", "16040312")) {
            val birthday = ContactBirthday.parse(raw)
            assertEquals(raw, MonthDay.of(3, 12), birthday?.monthDay)
            assertNull(raw, birthday?.turns(today))
        }
        assertEquals(LocalDate.of(2027, 2, 28), ContactBirthday.parse("1604-02-29")?.next(today))
        assertEquals(422, ContactBirthday.parse("1605-03-12")?.turns(today))
    }

    /**
     * "Year unknown" switched on and off again gives back the stored year, written as it was stored, so a look at
     * the switch never writes a made-up year to every device; only a birthday that never had one gets one.
     */
    @Test
    fun yearUnknownOnAndOffAgainKeepsTheStoredYear() {
        val today = LocalDate.of(2026, 12, 22)
        val stored = "19920312"
        val off = ContactBirthday.text(ContactBirthday.parse(stored)!!.monthDay, null)
        assertEquals("--03-12", off)
        assertEquals(stored, ContactBirthday.withYearAgain(off, stored, today))
        // The day changed while the year was out: the year comes back with the new day.
        assertEquals("1992-03-14", ContactBirthday.withYearAgain("--03-14", stored, today))
        // Never had a year in this form: thirty years back, for the pickers to start from.
        assertEquals("1996-03-12", ContactBirthday.withYearAgain("--03-12", "--03-12", today))
        assertEquals("1996-03-12", ContactBirthday.withYearAgain("--03-12", null, today))
        assertEquals("1993-02-28", ContactBirthday.text(MonthDay.of(2, 29), 1993))
    }

    /** A number in a mail names the contact who has it, however either writes it; a number nobody has names no one. */
    @Test
    fun aNumberInAMailIsKnownAsItsContacts() {
        assertEquals("Lena Hofmann · mobile", book.ownerOfPhone("+491715550142")?.line)
        assertEquals("lena", book.ownerOfPhone("+49 (171) 555-0142")?.contactId)
        assertNull(book.ownerOfPhone("+49 171 555 0143"))
        assertNull(book.ownerOfPhone("call me"))
    }

    /** A title the card keeps apart is no part of where the name is filed; one typed into the name is. */
    @Test
    fun aPrefixStoredApartIsLeftOutOfTheNamesSection() {
        val stored =
            contact("p", "Dr. Petra Weber", "praxis@weber.example.com")
                .copy(name = ContactNameIO(given = "Petra", family = "Weber", prefix = "Dr."))
        val typed = contact("d", "Dr. Dora Klein", "dora@example.com")
        val rows =
            ContactBook
                .of(
                    listOf(stored, typed, ben),
                    locale = Locale.GERMANY,
                ).rows(ContactFilter.All)
                .map { it.key }
        assertEquals(listOf("section:B", "ben", "section:D", "d", "section:P", "p"), rows)
    }

    @Test
    fun aPersonIsCalledByTheirFirstNameAndAnythingElseByItsWholeName() {
        assertEquals("Petra", ContactNames.called(contact("p", "Dr. Petra Weber", "praxis@weber.example.com")))
        assertEquals("Petra Weber", ContactNames.withoutTitles("Dr. Petra Weber"))
        val parts =
            contact(
                "m",
                "Anna Maria Schmitz",
                "am@example.com",
            ).copy(name = ContactNameIO("Anna Maria", "Schmitz"))
        assertEquals("Anna Maria", ContactNames.called(parts))
        val oneString =
            contact(
                "i",
                "Ivan Petrov",
                "ivan@example.org",
            ).copy(name = ContactNameIO(family = "Ivan Petrov"))
        assertEquals("Ivan", ContactNames.called(oneString))
        val desk =
            contact(
                "d",
                "Studio front desk",
                "desk@example.com",
            ).copy(name = ContactNameIO(family = "Front desk"))
        assertEquals("Studio front desk", ContactNames.called(desk))
        assertEquals(
            "Volkov & Sons",
            ContactNames.called(contact("v", "Volkov & Sons", organization = "Volkov & Sons")),
        )
        assertEquals("hello@shop.example", ContactNames.called(noName))
    }
}
