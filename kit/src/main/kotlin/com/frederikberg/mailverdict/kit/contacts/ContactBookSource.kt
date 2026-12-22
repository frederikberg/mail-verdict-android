package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactGroupKind
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.api.getContact
import com.frederikberg.mailverdict.kit.api.listAddressbooks
import com.frederikberg.mailverdict.kit.api.listContactGroups
import com.frederikberg.mailverdict.kit.api.listContacts
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError

/**
 * One page of the whole address book in the server's order. [total] is the size of the book when the
 * server says it, which `GET /contacts` does not yet: until it does, progress is a count alone.
 */
data class ContactPage(
    val contacts: List<ContactResponse>,
    val nextCursor: String?,
    val hasMore: Boolean,
    val total: Int? = null,
)

/** What [ContactStore] reads from the server. */
interface ContactBookSource {
    /** The page after [cursor], the first for null. */
    suspend fun page(cursor: String?): ContactPage

    /** One contact as it is now, or null when it no longer exists. */
    suspend fun contact(id: String): ContactResponse?

    suspend fun addressbooks(): List<AddressbookSummaryResponse>

    /** The group cards with the contacts in each. */
    suspend fun groupCards(): List<ContactGroupCard>
}

/**
 * [ContactBookSource] over the server's routes. `GET /contacts` pages by an offset into its order, so a
 * contact deleted while the book is read can shift the next page by one; [ContactStore] checks what
 * looks removed before dropping it.
 */
class ApiContactBookSource(
    private val api: ApiClient,
) : ContactBookSource {
    override suspend fun page(cursor: String?): ContactPage {
        val response = api.listContacts(limit = PAGE_SIZE, cursor = cursor)
        return ContactPage(response.contacts, response.nextCursor, response.hasMore)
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

    companion object {
        /** The most the server hands over in one page. */
        const val PAGE_SIZE = 200
        private const val NOT_FOUND = 404
    }
}
