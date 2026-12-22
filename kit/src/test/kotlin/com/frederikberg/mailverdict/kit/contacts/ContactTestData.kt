package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactPhoneIO
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.net.ApiError

internal fun contact(
    id: String,
    name: String,
    vararg emails: String,
    phones: List<String> = emptyList(),
    organization: String? = null,
    title: String? = null,
    notes: String? = null,
    categories: List<String> = emptyList(),
    urls: List<String> = emptyList(),
    addresses: List<String> = emptyList(),
    birthday: String? = null,
    book: String = "book",
) = ContactResponse(
    id = id,
    addressbookId = book,
    addressbookName = "Contacts",
    readOnly = false,
    summary = name,
    emails = emails.map { ContactEmailIO(it, "home") },
    organization = organization,
    title = title,
    phones = phones.map { ContactPhoneIO(it, "cell") },
    addresses = addresses.map { ContactAddressIO(it, "home") },
    birthday = birthday,
    urls = urls,
    notes = notes,
    categories = categories,
)

/**
 * The server's `GET /contacts` as it behaves: pages in its order, the cursor an offset into that order.
 * [contacts] can be replaced between calls, as the book changes on the server; [failAt] makes the
 * request starting at that offset fail as with no reception.
 */
internal class FakeBookSource(
    var contacts: List<ContactResponse>,
    private val pageSize: Int = 200,
) : ContactBookSource {
    var failAt: Int? = null
    val cursorsAsked = mutableListOf<String?>()
    val contactsAsked = mutableListOf<String>()

    /** What `GET /contacts/{id}` answers; by default whatever the book holds. */
    var single: (String) -> ContactResponse? = { id -> contacts.firstOrNull { it.id == id } }

    var books: List<AddressbookSummaryResponse> = emptyList()
    var cards: List<ContactGroupCard> = emptyList()

    override suspend fun page(cursor: String?): ContactPage {
        cursorsAsked += cursor
        val offset = cursor?.toInt() ?: 0
        if (offset == failAt) throw ApiError.Transport("no route to host")
        val slice = contacts.drop(offset).take(pageSize)
        val next = offset + slice.size
        val more = next < contacts.size
        return ContactPage(slice, if (more) next.toString() else null, more)
    }

    override suspend fun contact(id: String): ContactResponse? {
        contactsAsked += id
        return single(id)
    }

    override suspend fun addressbooks() = books

    override suspend fun groupCards() = cards
}

/** A copy kept in memory, shared by two stores the way two launches share the file. */
internal class MemoryCopy(
    var saved: SavedContacts? = null,
) : ContactCopy {
    override suspend fun read(): SavedContacts? = saved

    override suspend fun write(saved: SavedContacts) {
        this.saved = saved
    }
}

internal fun people(count: Int): List<ContactResponse> =
    (1..count).map { n ->
        val id = "c" + n.toString().padStart(4, '0')
        contact(id, "Person $id", "$id@example.com")
    }
