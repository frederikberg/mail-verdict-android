package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.AddressbookCreateRequest
import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactChangesResponse
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactGroupsResponse
import com.frederikberg.mailverdict.contract.ContactListRequest
import com.frederikberg.mailverdict.contract.ContactListResponse
import com.frederikberg.mailverdict.contract.ContactResolveRequest
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.contract.ContactSearchRequest
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.RecentContactsResponse
import com.frederikberg.mailverdict.kit.net.ApiClient
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable

/** The composer's recipient suggestions: one hit per address, matched by the server, people mailed with but not in a contact included. */
suspend fun ApiClient.searchContacts(query: String): List<ContactSearchHitOut> =
    send(
        ListSerializer(ContactSearchHitOut.serializer()),
        "/contacts/search",
        method = "POST",
        body = encode(ContactSearchRequest.serializer(), ContactSearchRequest(query, recent = true)),
        isRead = true,
    )

/**
 * One page of contacts by name. [query] matches names and addresses only; [group] is a group's filter
 * (`category:<name>` or `group_card:<id>`); [limit] is 1 to 200; [cursor] is the previous page's `next_cursor`.
 */
suspend fun ApiClient.listContacts(
    addressbookId: String? = null,
    query: String? = null,
    group: String? = null,
    limit: Int = 50,
    cursor: String? = null,
): ContactListResponse =
    send(
        ContactListResponse.serializer(),
        "/contacts/list",
        method = "POST",
        body =
            encode(
                ContactListRequest.serializer(),
                ContactListRequest(
                    addressbookId,
                    query?.takeIf {
                        it.isNotBlank()
                    },
                    group,
                    limit,
                    cursor,
                ),
            ),
        isRead = true,
    )

/**
 * What changed in the person's address books since [since] (a first page's or the previous answer's
 * `sync_token`). A 410 means the token is too old or the calendar servers changed: read the whole list
 * again; a 400 means the server never issued it.
 */
suspend fun ApiClient.contactChanges(since: String): ContactChangesResponse =
    send(ContactChangesResponse.serializer(), "/contacts/changes", query = query("since" to since))

/** The contacts last mailed with, most recent first; [limit] is 1 to 50. */
suspend fun ApiClient.recentContacts(limit: Int = 12): RecentContactsResponse =
    send(RecentContactsResponse.serializer(), "/contacts/recent", query = query("limit" to limit))

/** One contact. */
suspend fun ApiClient.getContact(contactId: String): ContactResponse =
    send(ContactResponse.serializer(), "/contacts/$contactId")

/** The first contact carrying [email], or null when none does. */
suspend fun ApiClient.resolveContact(email: String): ContactResponse? =
    send(
        ContactResponse.serializer().nullable,
        "/contacts/resolve",
        method = "POST",
        body = encode(ContactResolveRequest.serializer(), ContactResolveRequest(email)),
        isRead = true,
    )

suspend fun ApiClient.createContact(request: ContactCreateRequest): ContactResponse =
    send(
        ContactResponse.serializer(),
        "/contacts",
        method = "POST",
        body = encode(ContactCreateRequest.serializer(), request),
    )

suspend fun ApiClient.updateContact(
    contactId: String,
    request: ContactUpdateRequest,
): ContactResponse =
    send(
        ContactResponse.serializer(),
        "/contacts/$contactId",
        method = "PATCH",
        body = encode(ContactUpdateRequest.serializer(), request),
    )

suspend fun ApiClient.deleteContact(contactId: String) = sendNoContent("/contacts/$contactId", "DELETE")

/** The groups of one address book, or of all of them, each with the number of contacts in it. */
suspend fun ApiClient.listContactGroups(addressbookId: String? = null): ContactGroupsResponse =
    send(
        ContactGroupsResponse.serializer(),
        "/contacts/groups",
        query = query("addressbook_id" to addressbookId),
    )

suspend fun ApiClient.listAddressbooks(): List<AddressbookSummaryResponse> =
    send(ListSerializer(AddressbookSummaryResponse.serializer()), "/addressbooks")

suspend fun ApiClient.createAddressbook(request: AddressbookCreateRequest): AddressbookSummaryResponse =
    send(
        AddressbookSummaryResponse.serializer(),
        "/addressbooks",
        method = "POST",
        body = encode(AddressbookCreateRequest.serializer(), request),
    )
