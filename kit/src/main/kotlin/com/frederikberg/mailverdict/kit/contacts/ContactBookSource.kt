package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactGroupKind
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.kit.api.contactChanges
import com.frederikberg.mailverdict.kit.api.createContact
import com.frederikberg.mailverdict.kit.api.deleteContact
import com.frederikberg.mailverdict.kit.api.getContact
import com.frederikberg.mailverdict.kit.api.listAddressbooks
import com.frederikberg.mailverdict.kit.api.listContactGroups
import com.frederikberg.mailverdict.kit.api.listContacts
import com.frederikberg.mailverdict.kit.api.recentContacts
import com.frederikberg.mailverdict.kit.api.updateContact
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError

/**
 * One page of the whole address book in the server's order. The first page alone carries [total], the size
 * of the book, and [syncToken], the moment a later `changes` call reads on from.
 */
data class ContactPage(
    val contacts: List<ContactResponse>,
    val nextCursor: String?,
    val hasMore: Boolean,
    val total: Int? = null,
    val syncToken: String? = null,
)

/** What changed in the book since a token: contacts to put in by id, ids to take out, and the next token. */
data class ContactChangeSet(
    val changed: List<ContactResponse>,
    val removed: List<String>,
    val syncToken: String,
)

/** What [ContactStore] reads from the server, and the writes whose answers it keeps. */
interface ContactBookSource {
    /** The page after [cursor], the first for null. */
    suspend fun page(cursor: String?): ContactPage

    /** What changed since [token]; null when the server asks for the whole book to be read again. */
    suspend fun changes(token: String): ContactChangeSet?

    /** One contact as it is now, or null when it no longer exists. */
    suspend fun contact(id: String): ContactResponse?

    suspend fun addressbooks(): List<AddressbookSummaryResponse>

    /** The group cards with the contacts in each. */
    suspend fun groupCards(): List<ContactGroupCard>

    /** The contacts last mailed with, most recent first. */
    suspend fun recent(): List<ContactResponse>

    suspend fun create(request: ContactCreateRequest): ContactResponse

    suspend fun update(
        id: String,
        request: ContactUpdateRequest,
    ): ContactResponse

    /** Deletes [id]; a contact that is already gone counts as deleted. */
    suspend fun delete(id: String)
}

/**
 * [ContactBookSource] over the server's routes. `GET /contacts` pages by a key (the shown name and the id
 * of the last contact read), so a contact deleted during a read shifts nothing.
 */
class ApiContactBookSource(
    private val api: ApiClient,
) : ContactBookSource {
    override suspend fun page(cursor: String?): ContactPage {
        val response = api.listContacts(limit = PAGE_SIZE, cursor = cursor)
        return ContactPage(response.contacts, response.nextCursor, response.hasMore, response.total, response.syncToken)
    }

    override suspend fun changes(token: String): ContactChangeSet? =
        try {
            api.contactChanges(token).let { ContactChangeSet(it.changed, it.removed, it.syncToken) }
        } catch (e: ApiError) {
            // 410: too old, or the calendar servers changed; 400: a token this server never issued.
            if (e.statusCode == GONE || e.statusCode == BAD_REQUEST) null else throw e
        }

    override suspend fun contact(id: String): ContactResponse? =
        try {
            api.getContact(id)
        } catch (e: ApiError) {
            if (e.statusCode == NOT_FOUND) null else throw e
        }

    override suspend fun addressbooks(): List<AddressbookSummaryResponse> = api.listAddressbooks()

    override suspend fun groupCards(): List<ContactGroupCard> =
        api.listContactGroups().groups.filter { it.kind == ContactGroupKind.GroupCard }.map { group ->
            val members = mutableListOf<String>()
            var cursor: String? = null
            do {
                val page = api.listContacts(group = group.id, limit = PAGE_SIZE, cursor = cursor)
                members += page.contacts.map { it.id }
                cursor = page.nextCursor
            } while (page.hasMore && cursor != null)
            ContactGroupCard(group.id, group.name, members)
        }

    override suspend fun recent(): List<ContactResponse> = api.recentContacts().contacts

    override suspend fun create(request: ContactCreateRequest): ContactResponse = api.createContact(request)

    override suspend fun update(
        id: String,
        request: ContactUpdateRequest,
    ): ContactResponse = api.updateContact(id, request)

    override suspend fun delete(id: String) {
        try {
            api.deleteContact(id)
        } catch (e: ApiError) {
            if (e.statusCode != NOT_FOUND) throw e
        }
    }

    companion object {
        /** The most the server hands over in one page. */
        const val PAGE_SIZE = 200
        private const val NOT_FOUND = 404
        private const val GONE = 410
        private const val BAD_REQUEST = 400
    }
}
