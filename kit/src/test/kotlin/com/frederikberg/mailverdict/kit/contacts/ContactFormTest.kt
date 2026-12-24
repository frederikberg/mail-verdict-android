package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.contract.ContactPhoneIO
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.ContractJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactFormTest {
    private fun wire(
        request: ContactUpdateRequest,
    ) = ContractJson.encodeToString(ContactUpdateRequest.serializer(), request)

    private fun wire(request: ContactCreateRequest) =
        ContractJson.encodeToString(
            ContactCreateRequest.serializer(),
            request,
        )

    private val lena =
        contact(
            "lena",
            "Lena Hofmann",
            "lena@example.com",
            organization = "Studio Kaltwasser, ",
        ).copy(
            name = ContactNameIO(given = "Lena", family = "Hofmann", prefix = "Dr."),
            phones = listOf(ContactPhoneIO(" +49 171 555 0142", "CELL")),
            addresses =
                listOf(
                    ContactAddressIO(
                        "Lothringerstraße 61, Aachen, 52070",
                        "home",
                        street = "Lothringerstraße 61",
                        postalCode = "52070",
                        city = "Aachen",
                        region = "",
                        country = "",
                    ),
                ),
        )

    /** Another app's untidy stored text must not be rewritten by a save that never touched it. */
    @Test
    fun aSaveSendsOnlyWhatThePersonChanged() {
        val form = ContactForm.of(lena).copy(notes = "Climbs on Saturdays. ")

        assertEquals("""{"notes":"Climbs on Saturdays."}""", wire(form.updateRequest(lena)))
    }

    @Test
    fun aClearedFieldIsSentEmptyAndAChangedListWhole() {
        val form =
            ContactForm.of(lena).let {
                it.copy(company = "", phones = it.phones + LabelledValue("0241 555", "work"), addresses = emptyList())
            }

        val sent = form.updateRequest(lena)

        assertEquals("", sent.organization)
        assertEquals(emptyList<Any>(), sent.addresses)
        // The stored number keeps its label as the card wrote it, so its line stays as it is.
        assertEquals(listOf("CELL", "work"), sent.phones?.map { it.type })
        assertEquals(null, sent.name)
    }

    @Test
    fun aNameStoredAsOneStringOpensSplitAtTheLastSpaceAndAnySaveWritesItInParts() {
        val ivan =
            contact(
                "ivan",
                "Ivan van Petrov",
                "ivan@example.org",
            ).copy(name = ContactNameIO(family = "Ivan van Petrov"))

        val form = ContactForm.of(ivan)
        val sent = form.copy(title = "Pilot").updateRequest(ivan)

        assertEquals("Ivan van" to "Petrov", form.given to form.family)
        assertEquals(ContactNameIO(given = "Ivan van", family = "Petrov"), sent.name)
        assertEquals("Pilot", sent.title)
    }

    @Test
    fun aCardNamedByItsCompanyOrAddressOpensWithoutAPersonsName() {
        val shop = contact("shop", "Volkov & Sons", "dmitri@example.org", organization = "Volkov & Sons")
        val nameless = contact("x", "hello@shop.example", "hello@shop.example")

        assertEquals("" to "", ContactForm.of(shop).let { it.given to it.family })
        assertEquals("" to "", ContactForm.of(nameless).let { it.given to it.family })
        assertEquals(null, ContactForm.of(shop).updateRequest(shop).name)
    }

    @Test
    fun aNewContactSendsItsNameAndAddressInPartsAndNoNameAsOneString() {
        val form =
            ContactForm
                .forNew("tom.webster@example.co.uk", "Tom Webster", addressbookId = "book")
                .copy(addresses = listOf(AddressFields("home", street = "1 High Street", city = "Leeds")))

        val json = wire(form.createRequest())

        assertTrue(json, json.contains(""""name":{"given":"Tom","family":"Webster"}"""))
        assertFalse(json, json.contains("summary"))
        assertTrue(json, json.contains(""""street":"1 High Street""""))
        assertTrue(json, json.contains(""""city":"Leeds""""))
        assertFalse(json, json.contains(""""text""""))
    }

    /** A number alone is a contact, as on every phone; the server names it by the number. */
    @Test
    fun aContactNeedsANameACompanyAMailAddressOrAPhoneNumber() {
        assertTrue(ContactForm(phones = listOf(LabelledValue("0171 555"))).canSave)
        assertFalse(ContactForm(phones = listOf(LabelledValue(" "))).canSave)
        assertFalse(ContactForm(emails = listOf(LabelledValue("  "))).canSave)
        assertTrue(ContactForm(company = "Bikeshop").canSave)
        assertTrue(ContactForm(emails = listOf(LabelledValue("a@example.com"))).canSave)
        assertTrue(ContactForm(family = "Hofmann").canSave)
    }

    /** Words typed into a phone line are refused at that line; a number with letters beside it is a number. */
    @Test
    fun aPhoneLineWithoutADigitKeepsTheContactFromBeingSaved() {
        val form =
            ContactForm(
                given = "Lena",
                phones = listOf(LabelledValue("+49 171 555 0142"), LabelledValue("Lead designer")),
            )
        assertFalse(form.canSave)
        assertEquals(setOf(1), form.phonesWithoutDigit)
        assertTrue(form.knownBy)
        assertTrue(
            form.copy(phones = listOf(LabelledValue("1-800-FLOWERS"), LabelledValue("0241 555 ext. 12"))).canSave,
        )
    }

    @Test
    fun aNewContactsDraftIsTheWholeForm() {
        val typed = ContactForm.forNew("tom@example.co.uk", "Tom Webster", "book").copy(notes = "Hosting")

        val restored = ContactDrafts.restoreNew(ContactDrafts.ofNew(typed, 5))

        assertEquals(typed, restored.form)
        assertFalse(restored.contactChangedSince)
    }

    @Test
    fun anEditsDraftHoldsOnlyTheChangedFieldsAndIsLaidOverTheContactAsItIsNow() {
        val opened = ContactForm.of(lena)
        val typed = opened.copy(notes = "Has the key", title = "Lead designer")
        val draft = ContactDrafts.ofEdit(lena, opened, typed, null, 5)!!

        assertEquals(setOf(ContactField.Notes, ContactField.Title), draft.changed)
        assertEquals("", draft.form.company)

        // Another device changed the phone and the title since.
        val now = lena.copy(phones = listOf(ContactPhoneIO("+49 170 1", "CELL")), title = "Art director")
        val restored = ContactDrafts.restoreEdit(now, draft)

        assertEquals(listOf("+49 170 1"), restored.form.phones.map { it.value })
        assertEquals("Has the key", restored.form.notes)
        assertEquals("Lead designer", restored.form.title)
        assertTrue(restored.contactChangedSince)
        assertFalse(ContactDrafts.restoreEdit(lena, draft).contactChangedSince)
    }

    @Test
    fun anEditWithNothingChangedKeepsNoDraft() {
        val opened = ContactForm.of(lena)

        assertEquals(null, ContactDrafts.ofEdit(lena, opened, opened, null, 5))
    }
}
