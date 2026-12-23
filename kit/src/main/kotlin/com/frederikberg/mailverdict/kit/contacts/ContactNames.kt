package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactResponse
import java.text.Normalizer

/**
 * How a contact is named on screen and where the list files it. The name shown is the card's own (`summary`,
 * first name first); every screen reads it through [shown].
 */
object ContactNames {
    /** The section of contacts whose shown name starts with no letter, a contact without a name included. */
    const val OTHER_SECTION = "#"

    /** The name, else the company, else the first mail address, else the first phone number. */
    fun shown(contact: ContactResponse): String =
        contact.summary.trim().ifEmpty {
            contact.organization?.trim()?.takeIf { it.isNotEmpty() }
                ?: contact.emails.firstOrNull()?.email
                ?: contact.phones.firstOrNull()?.number
                ?: ""
        }

    /** Whether the contact has a name of its own, rather than one borrowed from its company or an address. */
    fun hasName(contact: ContactResponse): Boolean = contact.summary.isNotBlank()

    /**
     * What "Mail with Lena" calls the contact: a person by their first name, "Dr. Petra Weber" by "Petra". A
     * contact named by its company or by an address, or whose name in parts has no first name, keeps the
     * whole name shown.
     */
    fun called(contact: ContactResponse): String {
        val shown = shown(contact)
        if (!hasName(contact) || shown.equals(contact.organization?.trim(), ignoreCase = true)) return shown
        val name = contact.name
        // A name stored as one string in the family part is read word by word, as a server without parts sends it.
        if (name != null && name.family.trim() != contact.summary.trim()) return name.given.trim().ifEmpty { shown }
        return withoutTitles(shown).substringBefore(' ')
    }

    /**
     * [name] without the titles in front of it ("Dr.", "Prof.", "Mr."), which an avatar's initials and a first
     * name leave out: "Petra Weber" for "Dr. Petra Weber".
     */
    fun withoutTitles(name: String): String {
        val words = name.trim().split(' ').filter { it.isNotEmpty() }
        return words.dropWhile { it.lowercase().trimEnd('.') in TITLES }.ifEmpty { words }.joinToString(" ")
    }

    private val TITLES = setOf("dr", "prof", "mr", "mrs", "ms")

    /**
     * The letter heading the contact's section: the first letter of the shown name without its accent
     * (Élodie under E), upper-cased. A contact without a name, or whose name starts with a digit or a
     * sign, goes under [OTHER_SECTION].
     */
    fun section(contact: ContactResponse): String {
        if (!hasName(contact)) return OTHER_SECTION
        val first = fold(filedAs(contact)).firstOrNull() ?: return OTHER_SECTION
        return if (Character.isLetter(first)) first.uppercaseChar().toString() else OTHER_SECTION
    }

    /**
     * The name the list files the contact by: the shown name, without a prefix the card stores apart ("Dr." of
     * "Dr. Petra Weber" filed under P, beside the initials PW). A title typed as part of one name string stays,
     * since nothing says it is one.
     */
    fun filedAs(contact: ContactResponse): String {
        val shown = shown(contact)
        val prefix =
            contact.name
                ?.prefix
                ?.trim()
                .orEmpty()
        if (prefix.isEmpty() || !shown.startsWith(prefix)) return shown
        return shown.removePrefix(prefix).trim().ifEmpty { shown }
    }

    /** "Product designer · Studio Kaltwasser": the job title and the company, whichever exist. */
    fun role(contact: ContactResponse): String =
        listOfNotNull(contact.title, contact.organization)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

    /**
     * A postal address as the lines it is read in: street, postal code and city, region, country. An
     * address from a server without the parts is its text split where the parts were joined.
     */
    fun addressLines(address: ContactAddressIO): List<String> {
        val parts = listOf(address.street, address.postalCode, address.city, address.region, address.country)
        if (parts.all { it.isNullOrBlank() }) {
            return address.text
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        return listOf(
            address.street.orEmpty(),
            "${address.postalCode.orEmpty().trim()} ${address.city.orEmpty().trim()}",
            address.region.orEmpty(),
            address.country.orEmpty(),
        ).flatMap { it.lines() }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    /** Lower case, accents taken off: what search and sections compare. */
    internal fun fold(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFD)
            .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
            .lowercase()
}
