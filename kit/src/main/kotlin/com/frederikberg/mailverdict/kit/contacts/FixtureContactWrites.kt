package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactAddressIn
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import java.util.UUID

/**
 * A fixture run's contact writes, answered as a server would: a new contact is the one that was sent, under an id
 * of its own, and an edit is the contact with the sent fields changed. Both stay for later reads (the contact by
 * its id, the last page of the list), so the page after a save shows what the person saved. Each write to a canned
 * contact still goes to the canned routes, which answer it with one fixed contact; a contact made in the run is
 * changed and deleted here alone. Nothing here is used outside a fixture run.
 */
class FixtureContactWrites(
    private val canned: ContactBookSource,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : ContactBookSource by canned {
    private val written = LinkedHashMap<String, ContactResponse>()

    /** The contacts made in this run, which the canned routes do not know. */
    private val made = HashSet<String>()

    override suspend fun contact(id: String): ContactResponse? =
        synchronized(this) { written[id] } ?: canned.contact(id)

    override suspend fun page(cursor: String?): ContactPage {
        val page = canned.page(cursor)
        if (page.hasMore) return page
        return synchronized(this) {
            val listed = page.contacts.map { written[it.id] ?: it }
            page.copy(contacts = listed + written.values.filter { new -> listed.none { it.id == new.id } })
        }
    }

    override suspend fun create(request: ContactCreateRequest): ContactResponse {
        // Sent as a server would get it, so what goes on the wire is what a test of the request reads.
        canned.create(request)
        val book = canned.addressbooks().firstOrNull { it.id == request.addressbookId }
        val made =
            ContactResponse(
                id = newId(),
                addressbookId = request.addressbookId,
                addressbookName = book?.displayName.orEmpty(),
                readOnly = false,
                summary =
                    request.summary
                        ?: shownName(request.name?.let { "${it.given} ${it.family}".trim() }, request)
                        ?: "",
                name = request.name,
                emails = request.emails,
                organization = request.organization,
                title = request.title,
                phones = request.phones,
                addresses = request.addresses.map { it.read() },
                birthday = request.birthday,
                urls = request.urls,
                notes = request.notes,
                categories = request.categories,
            )
        synchronized(this) {
            written[made.id] = made
            this.made += made.id
        }
        return made
    }

    override suspend fun update(
        id: String,
        request: ContactUpdateRequest,
    ): ContactResponse {
        // A contact made in this run is the run's own: the canned routes do not know its id. Every edit of a canned
        // contact, the second as the first, still goes to them.
        val own = synchronized(this) { id in made }
        val answer = if (own) null else canned.update(id, request)
        val base = contact(id) ?: return answer ?: error("no contact $id")
        val changed =
            base.copy(
                summary = request.summary ?: base.summary,
                name = request.name ?: base.name,
                emails = request.emails ?: base.emails,
                organization = request.organization ?: base.organization,
                title = request.title ?: base.title,
                phones = request.phones ?: base.phones,
                addresses = request.addresses?.map { it.read() } ?: base.addresses,
                birthday = request.birthday ?: base.birthday,
                urls = request.urls ?: base.urls,
                notes = request.notes ?: base.notes,
                categories = request.categories ?: base.categories,
            )
        synchronized(this) { written[id] = changed }
        return changed
    }

    override suspend fun delete(id: String) {
        val own =
            synchronized(this) {
                written.remove(id)
                made.remove(id)
            }
        if (!own) canned.delete(id)
    }

    /** The name a card is shown by, as the server names it: the person's name, company, address or number. */
    private fun shownName(
        name: String?,
        request: ContactCreateRequest,
    ): String? =
        name?.ifEmpty { null }
            ?: request.organization?.ifEmpty { null }
            ?: request.emails.firstOrNull()?.email
            ?: request.phones.firstOrNull()?.number

    private fun ContactAddressIn.read() =
        ContactAddressIO(
            text = listOf(street, city, region, postalCode, country).filter { it.isNotEmpty() }.joinToString(", "),
            label = label,
            street = street,
            postalCode = postalCode,
            city = city,
            region = region,
            country = country,
        )
}
