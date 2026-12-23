package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactResponse
import kotlinx.serialization.Serializable
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/** A group stored as a card of its own (a server's own groups): it filters the list but cannot be changed here. */
@Serializable
data class ContactGroupCard(
    /** The list filter's value, `group_card:<id>`. */
    val id: String,
    val name: String,
    val members: List<String>,
)

/** Which contacts the list shows. */
sealed interface ContactFilter {
    data object All : ContactFilter

    /** A name contacts carry (the server's category). */
    data class Category(
        val name: String,
    ) : ContactFilter

    data class GroupCard(
        val id: String,
    ) : ContactFilter

    data class Addressbook(
        val id: String,
    ) : ContactFilter
}

/** One chip above the list: what it filters to, its words and how many contacts that shows. */
data class ContactChip(
    val filter: ContactFilter,
    val label: String,
    val count: Int,
    /** A group card or a read-only address book: what it holds cannot be changed here. */
    val locked: Boolean = false,
)

/** A row of the list: a letter heading its section, or a contact. Both carry the key the list holds its place by. */
sealed interface ContactListItem {
    val key: String

    data class Header(
        val letter: String,
    ) : ContactListItem {
        override val key: String get() = "section:$letter"
    }

    data class Row(
        val contact: ContactResponse,
    ) : ContactListItem {
        override val key: String get() = contact.id
    }
}

/** Whose a phone number found in a mail is: "Lena Hofmann · mobile". */
data class PhoneOwner(
    val contactId: String,
    val name: String,
    val label: String,
) {
    val line: String get() = "$name · $label"
}

/**
 * The address book as the phone holds it, in the list's order: by the shown name, first name first, a prefix
 * stored apart left out ([ContactNames.filedAs]), letter sections in alphabetical order and
 * [ContactNames.OTHER_SECTION] last. Immutable; a change builds a new one.
 */
class ContactBook private constructor(
    /** Every contact, in list order. */
    val contacts: List<ContactResponse>,
    val groupCards: List<ContactGroupCard>,
    val addressbooks: List<AddressbookSummaryResponse>,
) {
    val size: Int get() = contacts.size

    private val byId: Map<String, ContactResponse> by lazy { contacts.associateBy { it.id } }

    private val byEmail: Map<String, ContactResponse> by lazy {
        buildMap { contacts.forEach { c -> c.emails.forEach { putIfAbsent(it.email.lowercase(), c) } } }
    }

    private val cardsOf: Map<String, List<ContactGroupCard>> by lazy {
        buildMap<String, MutableList<ContactGroupCard>> {
            groupCards.forEach { card -> card.members.forEach { getOrPut(it) { mutableListOf() } += card } }
        }
    }

    private val searchEntries: List<ContactSearchEntry> by lazy {
        contacts.map { c -> ContactSearchEntry(c, c.categories + cardsOf[c.id].orEmpty().map { it.name }) }
    }

    fun contact(id: String): ContactResponse? = byId[id]

    /** The first contact carrying [email], whatever its case. */
    fun byEmail(email: String): ContactResponse? = byEmail[email.trim().lowercase()]

    /**
     * Whose number [number] is, however it is written ("+49 (171) 555-0142" is "+491715550142"), and the label
     * it has there: what a phone number in a mail names. Null for a number no contact has.
     */
    fun ownerOfPhone(number: String): PhoneOwner? {
        val digits = number.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        for (contact in contacts) {
            val phone = contact.phones.firstOrNull { it.number.filter(Char::isDigit) == digits } ?: continue
            return PhoneOwner(contact.id, ContactNames.shown(contact), ContactLabels.phone(phone.type))
        }
        return null
    }

    /** The group cards [contact] is a member of. */
    fun groupCardsOf(contact: ContactResponse): List<ContactGroupCard> = cardsOf[contact.id].orEmpty()

    /**
     * All, each category, each group card, then each address book when there is more than one. A count is
     * what the chip's list shows.
     */
    fun chips(): List<ContactChip> =
        buildList {
            add(ContactChip(ContactFilter.All, "", contacts.size))
            contacts
                .flatMap { it.categories.distinct() }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedWith(compareBy(collator()) { it.key })
                .forEach { (name, count) -> add(ContactChip(ContactFilter.Category(name), name, count)) }
            groupCards
                .sortedWith(compareBy(collator()) { it.name })
                .forEach { card ->
                    val count = card.members.count { it in byId }
                    add(ContactChip(ContactFilter.GroupCard(card.id), card.name, count, locked = true))
                }
            if (addressbooks.size > 1) {
                addressbooks.forEach { book ->
                    add(
                        ContactChip(
                            ContactFilter.Addressbook(book.id),
                            book.displayName,
                            contacts.count { it.addressbookId == book.id },
                            locked = book.readOnly,
                        ),
                    )
                }
            }
        }

    /** The names of the groups contacts carry (not the group cards), in the chips' order: what Add to group offers. */
    fun categoryNames(): List<String> = chips().mapNotNull { (it.filter as? ContactFilter.Category)?.name }

    /** The list for [filter]: each section's letter followed by its contacts. */
    fun rows(filter: ContactFilter): List<ContactListItem> {
        val shown = contacts.filter(predicate(filter))
        return buildList {
            var section: String? = null
            for (contact in shown) {
                val letter = ContactNames.section(contact)
                if (letter != section) {
                    add(ContactListItem.Header(letter))
                    section = letter
                }
                add(ContactListItem.Row(contact))
            }
        }
    }

    /** Every contact matching [query], best first: name starts with it, a word of the name does, the name holds it, another field does. */
    fun search(query: String): List<ContactMatch> {
        val parsed = SearchQuery(query)
        if (parsed.words.isEmpty()) return emptyList()
        return searchEntries
            .mapIndexedNotNull {
                index,
                entry,
                ->
                entry.match(parsed)?.let { (rank, match) -> Triple(rank, index, match) }
            }.sortedWith(compareBy({ it.first }, { it.second }))
            .map { it.third }
    }

    private fun predicate(filter: ContactFilter): (ContactResponse) -> Boolean =
        when (filter) {
            ContactFilter.All -> { _ -> true }
            is ContactFilter.Category -> { c -> filter.name in c.categories }
            is ContactFilter.GroupCard ->
                groupCards
                    .firstOrNull { it.id == filter.id }
                    ?.members
                    .orEmpty()
                    .toSet()
                    .let { members -> { c: ContactResponse -> c.id in members } }
            is ContactFilter.Addressbook -> { c -> c.addressbookId == filter.id }
        }

    /** Whether [filter] still names something in this book; a group whose last member left does not. */
    fun has(filter: ContactFilter): Boolean =
        when (filter) {
            ContactFilter.All -> true
            is ContactFilter.Category -> contacts.any { filter.name in it.categories }
            is ContactFilter.GroupCard -> groupCards.any { it.id == filter.id }
            is ContactFilter.Addressbook -> addressbooks.size > 1 && addressbooks.any { it.id == filter.id }
        }

    companion object {
        val EMPTY = ContactBook(emptyList(), emptyList(), emptyList())

        fun of(
            contacts: Collection<ContactResponse>,
            groupCards: List<ContactGroupCard> = emptyList(),
            addressbooks: List<AddressbookSummaryResponse> = emptyList(),
            locale: Locale = Locale.getDefault(),
        ): ContactBook {
            val collator = collator(locale)
            val sorted =
                contacts
                    .map { contact ->
                        val section = ContactNames.section(contact)
                        Sortable(
                            contact,
                            section == ContactNames.OTHER_SECTION,
                            collator.getCollationKey(section),
                            collator.getCollationKey(ContactNames.filedAs(contact)),
                        )
                    }.sortedWith(
                        compareBy<Sortable> { it.other }
                            .thenBy { it.section }
                            .thenBy { it.name }
                            .thenBy { it.contact.id },
                    ).map { it.contact }
            return ContactBook(sorted, groupCards, addressbooks)
        }

        private fun collator(locale: Locale = Locale.getDefault()): Collator =
            Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    }

    private class Sortable(
        val contact: ContactResponse,
        val other: Boolean,
        val section: CollationKey,
        val name: CollationKey,
    )
}
