package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactAddressIn
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.contract.ContactPhoneIO
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * A phone number or mail address with its label. [type] is the label as the card stores it (`CELL`,
 * `INTERNET`, `work`, ...): kept as it was read until the person picks another, so an entry sent back
 * unchanged leaves its stored line as it is in every other app.
 */
@Serializable
data class LabelledValue(
    val value: String = "",
    val type: String? = null,
)

/** A postal address as the form's five fields, with its label kept as the card stores it. */
@Serializable
data class AddressFields(
    val label: String? = null,
    val street: String = "",
    @SerialName("postal_code") val postalCode: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = "",
) {
    val isBlank: Boolean get() = listOf(street, postalCode, city, region, country).all { it.isBlank() }

    companion object {
        /** An address from a server that sends only its text has that text as its street. */
        fun of(address: ContactAddressIO): AddressFields {
            val parts = listOf(address.street, address.postalCode, address.city, address.region, address.country)
            return if (parts.all { it.isNullOrEmpty() }) {
                AddressFields(address.label, street = address.text)
            } else {
                AddressFields(
                    address.label,
                    address.street.orEmpty(),
                    address.postalCode.orEmpty(),
                    address.city.orEmpty(),
                    address.region.orEmpty(),
                    address.country.orEmpty(),
                )
            }
        }
    }
}

/** The parts of the form a draft of an edit holds one by one; a list is one part, so nothing is merged inside it. */
enum class ContactField { Name, Company, Title, Phones, Emails, Addresses, Birthday, Urls, Groups, Notes, Photo }

/**
 * What the contact form holds. The prefix, middle name and suffix of a name are not shown but carried, so
 * a save writes them back as they were. [photo] is null for "as it is", "" to remove the photo and a
 * `data:` URL for a new one. [addressbookId] is where a new contact goes.
 */
@Serializable
data class ContactForm(
    val given: String = "",
    val family: String = "",
    val prefix: String = "",
    val additional: String = "",
    val suffix: String = "",
    val company: String = "",
    val title: String = "",
    val phones: List<LabelledValue> = emptyList(),
    val emails: List<LabelledValue> = emptyList(),
    val addresses: List<AddressFields> = emptyList(),
    /** `1992-03-12`, `--03-12` without a year, or "" for none. */
    val birthday: String = "",
    val urls: List<String> = emptyList(),
    val groups: List<String> = emptyList(),
    val notes: String = "",
    val photo: String? = null,
    val addressbookId: String? = null,
) {
    /** The one rule for when a contact can be saved: it is [knownBy] something, and no phone line lacks a digit. */
    val canSave: Boolean
        get() = knownBy && phonesWithoutDigit.isEmpty()

    /** A name, a company, a mail address or a phone number: what a contact is known by. */
    val knownBy: Boolean
        get() =
            listOf(given, family, company).any { it.isNotBlank() } ||
                emails.any { it.value.isNotBlank() } ||
                phones.any { it.value.isNotBlank() }

    /**
     * The places of the phone lines holding text but no digit, such as words typed into the wrong field: never
     * saved as a number. Letters beside digits stay (a vanity number, an extension).
     */
    val phonesWithoutDigit: Set<Int>
        get() = phones.indices.filter { phones[it].value.isNotBlank() && phones[it].value.none(Char::isDigit) }.toSet()

    /**
     * What the list and the page will call the contact while no name is typed: its company, else its first mail
     * address, else its first number, the order the server names such a card by. Null while a name is typed, or
     * while nothing could name it (Save then says why it is off).
     */
    val borrowedName: String?
        get() {
            if (given.isNotBlank() || family.isNotBlank()) return null
            return (listOf(company) + emails.map { it.value } + phones.map { it.value })
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
        }

    /** The fields in which this form differs from [base]. */
    fun changedFrom(
        base: ContactForm,
    ): Set<ContactField> = ContactField.entries.filter { read(it) != base.read(it) }.toSet()

    /** This form with [fields] taken from [other]. */
    fun with(
        other: ContactForm,
        fields: Set<ContactField>,
    ): ContactForm =
        fields.fold(this) { form, field ->
            when (field) {
                ContactField.Name ->
                    form.copy(
                        given = other.given,
                        family = other.family,
                        prefix = other.prefix,
                        additional = other.additional,
                        suffix = other.suffix,
                    )
                ContactField.Company -> form.copy(company = other.company)
                ContactField.Title -> form.copy(title = other.title)
                ContactField.Phones -> form.copy(phones = other.phones)
                ContactField.Emails -> form.copy(emails = other.emails)
                ContactField.Addresses -> form.copy(addresses = other.addresses)
                ContactField.Birthday -> form.copy(birthday = other.birthday)
                ContactField.Urls -> form.copy(urls = other.urls)
                ContactField.Groups -> form.copy(groups = other.groups)
                ContactField.Notes -> form.copy(notes = other.notes)
                ContactField.Photo -> form.copy(photo = other.photo)
            }
        }

    private fun read(field: ContactField): Any? =
        when (field) {
            ContactField.Name -> listOf(given, family, prefix, additional, suffix)
            ContactField.Company -> company
            ContactField.Title -> title
            ContactField.Phones -> phones
            ContactField.Emails -> emails
            ContactField.Addresses -> addresses
            ContactField.Birthday -> birthday
            ContactField.Urls -> urls
            ContactField.Groups -> groups
            ContactField.Notes -> notes
            ContactField.Photo -> photo
        }

    private fun name(): ContactNameIO =
        ContactNameIO(given.trim(), family.trim(), additional.trim(), prefix.trim(), suffix.trim())

    private fun phonesOut() = phones.filter { it.value.isNotBlank() }.map { ContactPhoneIO(it.value.trim(), it.type) }

    private fun emailsOut() = emails.filter { it.value.isNotBlank() }.map { ContactEmailIO(it.value.trim(), it.type) }

    private fun addressesOut() = addresses.filterNot { it.isBlank }.map { it.trimmed() }

    private fun urlsOut() = urls.map { it.trim() }.filter { it.isNotEmpty() }

    private fun groupsOut() = groups.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** `POST /contacts` for a new contact: the structured name and address parts, never a name as one string. */
    fun createRequest(): ContactCreateRequest =
        ContactCreateRequest(
            addressbookId = requireNotNull(addressbookId) { "a new contact needs an address book" },
            name = name().takeIf { it != ContactNameIO() },
            emails = emailsOut(),
            organization = company.trim().ifEmpty { null },
            title = title.trim().ifEmpty { null },
            phones = phonesOut(),
            addresses = addressesOut().map { it.wire() },
            birthday = birthday.ifEmpty { null },
            urls = urlsOut(),
            notes = notes.trim().ifEmpty { null },
            categories = groupsOut(),
            photoDataUrl = photo?.ifEmpty { null },
        )

    /**
     * `PATCH /contacts/{id}` with only the fields the person changed from [contact] as stored, each cleaned
     * as a new contact's are; a cleared field is "" or [], an untouched one is left out, so its stored lines
     * stay as they are. A name stored the old way, as one string, differs from the first and last name the
     * form opened with, so any save writes it structured.
     */
    fun updateRequest(contact: ContactResponse): ContactUpdateRequest {
        val changed = changedFrom(of(contact))

        fun <T> ifChanged(
            field: ContactField,
            value: () -> T,
        ): T? = if (field in changed) value() else null
        val wantedName =
            if (ContactField.Name in changed) name() else ContactNameIO(given, family, additional, prefix, suffix)
        return ContactUpdateRequest(
            name = wantedName.takeIf { it != (contact.name ?: ContactNameIO()) },
            emails = ifChanged(ContactField.Emails) { emailsOut() },
            organization = ifChanged(ContactField.Company) { company.trim() },
            title = ifChanged(ContactField.Title) { title.trim() },
            phones = ifChanged(ContactField.Phones) { phonesOut() },
            addresses = ifChanged(ContactField.Addresses) { addressesOut().map { it.wire() } },
            birthday = ifChanged(ContactField.Birthday) { birthday },
            urls = ifChanged(ContactField.Urls) { urlsOut() },
            notes = ifChanged(ContactField.Notes) { notes.trim() },
            categories = ifChanged(ContactField.Groups) { groupsOut() },
            photoDataUrl = photo,
        )
    }

    companion object {
        /**
         * The form for [contact] as it is stored. A name stored the old way (the whole name in the family
         * name, nothing else) opens split at its last space, as a new contact's name from a mail is.
         */
        fun of(contact: ContactResponse): ContactForm {
            val stored = contact.name
            val (given, family) =
                when {
                    // A card without a name shows its company or its address; neither is a person's name.
                    stored == null && contact.summary.isBorrowed(contact) -> "" to ""
                    stored == null -> split(contact.summary)
                    stored.isOneString(contact.summary) -> split(stored.family)
                    else -> stored.given to stored.family
                }
            return ContactForm(
                given = given,
                family = family,
                prefix = stored?.prefix.orEmpty(),
                additional = stored?.additional.orEmpty(),
                suffix = stored?.suffix.orEmpty(),
                company = contact.organization.orEmpty(),
                title = contact.title.orEmpty(),
                phones = contact.phones.map { LabelledValue(it.number, it.type) },
                emails = contact.emails.map { LabelledValue(it.email, it.type) },
                addresses = contact.addresses.map(AddressFields::of),
                birthday = contact.birthday.orEmpty(),
                urls = contact.urls,
                groups = contact.categories,
                notes = contact.notes.orEmpty(),
            )
        }

        /**
         * A new contact for someone known from a mail: [name] split at its last space, [email] its address under
         * the first label of the mail menu ("private"), as a new address typed in the form gets.
         */
        fun forNew(
            email: String? = null,
            name: String? = null,
            addressbookId: String? = null,
        ): ContactForm {
            val (given, family) = split(name.orEmpty())
            val label = ContactLabels.emailChoices.first().second
            return ContactForm(
                given = given,
                family = family,
                emails = listOfNotNull(email?.trim()?.takeIf { it.isNotEmpty() }?.let { LabelledValue(it, label) }),
                addressbookId = addressbookId,
            )
        }

        /** "Lena Hofmann" as first name "Lena" and last name "Hofmann"; one word is a first name. */
        fun split(name: String): Pair<String, String> {
            val trimmed = name.trim()
            val at = trimmed.lastIndexOf(' ')
            return if (at < 0) trimmed to "" else trimmed.substring(0, at).trim() to trimmed.substring(at + 1)
        }

        private fun String.isBorrowed(contact: ContactResponse): Boolean =
            trim() == contact.organization?.trim() || contact.emails.any { it.email.trim() == trim() }

        private fun ContactNameIO.isOneString(summary: String): Boolean =
            given.isEmpty() &&
                additional.isEmpty() &&
                prefix.isEmpty() &&
                suffix.isEmpty() &&
                family.isNotBlank() &&
                family.trim() == summary.trim() &&
                family.trim().contains(' ')

        /** A hash of [contact] as the form shows it, so a draft can tell that the contact changed since it began. */
        fun fingerprint(contact: ContactResponse): String {
            val json = ContractJson.encodeToString(serializer(), of(contact))
            return MessageDigest
                .getInstance("SHA-256")
                .digest(json.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }
    }
}

private fun AddressFields.trimmed() =
    AddressFields(label, street.trim(), postalCode.trim(), city.trim(), region.trim(), country.trim())

private fun AddressFields.wire() = ContactAddressIn(label, street, postalCode, city, region, country)
