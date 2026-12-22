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
     * The letter heading the contact's section: the first letter of the shown name without its accent
     * (Élodie under E), upper-cased. A contact without a name, or whose name starts with a digit or a
     * sign, goes under [OTHER_SECTION].
     */
    fun section(contact: ContactResponse): String {
        if (!hasName(contact)) return OTHER_SECTION
        val first = fold(shown(contact)).firstOrNull() ?: return OTHER_SECTION
        return if (Character.isLetter(first)) first.uppercaseChar().toString() else OTHER_SECTION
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
