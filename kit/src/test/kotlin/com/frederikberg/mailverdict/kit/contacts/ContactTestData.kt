package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactPhoneIO
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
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
 * The server's contact routes as they behave: `GET /contacts` pages in the order of the shown name and the
 * id, the cursor naming the last contact read; the first page carries the book's size and a token, and
 * `changes` answers every contact written and every id removed after a token. [contacts] can be replaced
 * between calls, as the book changes on the server, and each change is stamped with the next moment;
 * [failAt] makes the page starting after that many contacts fail as with no reception, [expired] makes
 * `changes` ask for the whole book.
 */
internal class FakeBookSource(
    contacts: List<ContactResponse>,
    private val pageSize: Int = 200,
) : ContactBookSource {
    private var now = 0
    private val written = LinkedHashMap<String, Pair<ContactResponse, Int>>()
    private val removedAt = HashMap<String, Int>()

    init {
        contacts.forEach { written[it.id] = it to now }
    }

    var contacts: List<ContactResponse>
        get() = written.values.map { it.first }
        set(value) {
            val ids = value.map { it.id }.toSet()
            (written.keys - ids).forEach {
                written.remove(it)
                removedAt[it] = ++now
            }
            value.forEach { contact ->
                if (written[contact.id]?.first != contact) written[contact.id] = contact to ++now
            }
        }

    var failAt: Int? = null
    var expired = false
    val cursorsAsked = mutableListOf<String?>()
    val tokensAsked = mutableListOf<String>()
    val contactsAsked = mutableListOf<String>()

    /** Runs after a page is answered, before the next is asked for: the book changing under a read. */
    var afterPage: (Int) -> Unit = {}

    var books: List<AddressbookSummaryResponse> = emptyList()
    var cards: List<ContactGroupCard> = emptyList()
    var lastMailed: List<String> = emptyList()

    /** What a write answers instead of succeeding, per contact id ("new" for a create). */
    val refusals = HashMap<String, ApiError>()

    private fun ordered() = contacts.sortedWith(compareBy({ it.summary }, { it.id }))

    override suspend fun page(cursor: String?): ContactPage {
        cursorsAsked += cursor
        val all = ordered()
        val offset =
            cursor?.let { last -> all.count { compareKeys(it.summary to it.id, keyOf(last)) <= 0 } } ?: 0
        if (offset == failAt) throw ApiError.Transport("no route to host")
        val slice = all.drop(offset).take(pageSize)
        val more = offset + slice.size < all.size
        val page =
            ContactPage(
                slice,
                if (more) cursorOf(slice.last()) else null,
                more,
                total = all.size.takeIf { cursor == null },
                syncToken = now.toString().takeIf { cursor == null },
            )
        afterPage(cursorsAsked.size)
        return page
    }

    private fun keyOf(cursor: String) = cursor.substringBefore('|') to cursor.substringAfter('|')

    private fun compareKeys(
        a: Pair<String, String>,
        b: Pair<String, String>,
    ): Int = compareBy<Pair<String, String>>({ it.first }, { it.second }).compare(a, b)

    /** The changes feed names nothing: what it answers for contacts that came back with their address book. */
    var feedMissesRevived = false

    override suspend fun changes(token: String): ContactChangeSet? {
        tokensAsked += token
        if (expired) return null
        if (feedMissesRevived) return ContactChangeSet(emptyList(), emptyList(), now.toString())
        val since = token.toInt()
        return ContactChangeSet(
            written.values.filter { it.second > since }.map { it.first },
            removedAt.filterValues { it > since }.keys.toList(),
            now.toString(),
        )
    }

    override suspend fun contact(id: String): ContactResponse? {
        contactsAsked += id
        return written[id]?.first
    }

    override suspend fun addressbooks() = books

    override suspend fun groupCards() = cards

    override suspend fun recent() = lastMailed.mapNotNull { written[it]?.first }

    override suspend fun create(request: ContactCreateRequest): ContactResponse {
        refusals["new"]?.let { throw it }
        val made = contact("new${written.size}", request.name?.let { "${it.given} ${it.family}".trim() } ?: "")
        contacts = contacts + made
        return made
    }

    override suspend fun update(
        id: String,
        request: ContactUpdateRequest,
    ): ContactResponse {
        refusals[id]?.let { throw it }
        val was = written.getValue(id).first
        val changed = was.copy(notes = request.notes ?: was.notes, categories = request.categories ?: was.categories)
        contacts = contacts.map { if (it.id == id) changed else it }
        return changed
    }

    override suspend fun delete(id: String) {
        refusals[id]?.let { throw it }
        contacts = contacts.filterNot { it.id == id }
    }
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

/** The cursor the fake server hands out after [contact]: its shown name and id, the key the pages are ordered by. */
internal fun cursorOf(contact: ContactResponse) = "${contact.summary}|${contact.id}"

internal fun people(count: Int): List<ContactResponse> =
    (1..count).map { n ->
        val id = "c" + n.toString().padStart(4, '0')
        contact(id, "Person $id", "$id@example.com")
    }
