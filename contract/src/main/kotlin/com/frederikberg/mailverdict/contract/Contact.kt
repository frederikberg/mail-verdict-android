package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One address `GET /contacts/search` offers the composer: a contact with three addresses is three hits.
 * A recent or typed address belongs to no contact, so [contactId] is null; [lastExchangedAt] is when
 * mail last went to or came from a recent one.
 */
@Serializable
data class ContactSearchHitOut(
    @SerialName("contact_id") val contactId: String? = null,
    val name: String,
    val email: String,
    val source: ContactSource,
    @SerialName("last_exchanged_at") val lastExchangedAt: String? = null,
)

/** Where a suggested address comes from: an address book, mail recently exchanged, or one typed before. */
@Serializable
@JvmInline
value class ContactSource(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Contact = ContactSource("contact")
        val Recent = ContactSource("recent")
        val Typed = ContactSource("typed")
        val known: Set<String> = setOf(Contact.raw, Recent.raw, Typed.raw)
    }
}

/**
 * `GET /contacts`: one page in the server's order (the shown name, then the id); pass [nextCursor] back for
 * the next while [hasMore]. The cursor names the last contact read, so a contact deleted meanwhile shifts
 * nothing. The first page alone carries [total] (null under a category filter) and [syncToken], the moment
 * `GET /contacts/changes` reads on from.
 */
@Serializable
data class ContactListResponse(
    val contacts: List<ContactResponse>,
    @SerialName("has_more") val hasMore: Boolean,
    @SerialName("next_cursor") val nextCursor: String? = null,
    val total: Int? = null,
    @SerialName("sync_token") val syncToken: String? = null,
)

/**
 * `GET /contacts/changes?since=`: every contact written in any of the person's address books since the
 * token, and the ids deleted (or turned into group cards). An entry can repeat across answers; [changed] is
 * applied by id and [removed] is idempotent.
 */
@Serializable
data class ContactChangesResponse(
    val changed: List<ContactResponse>,
    val removed: List<String>,
    @SerialName("sync_token") val syncToken: String,
)

/**
 * `GET /contacts/recent`: the contacts last mailed with, most recent first. Each also carries
 * `last_exchanged_at`, which the phone does not show.
 */
@Serializable
data class RecentContactsResponse(
    val contacts: List<ContactResponse>,
)

/**
 * A postal address as written: sent with any of its parts it is stored structured (the post office box and
 * extended address nobody shows are kept from the line it replaces), a part left out counting as empty.
 */
@Serializable
data class ContactAddressIn(
    val label: String? = null,
    val street: String = "",
    @SerialName("postal_code") val postalCode: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = "",
)

/**
 * What a contact group is made of: a `category` (a name contacts carry) or a `group_card` (a group stored
 * as a card of its own). The list filter `group` is `category:<name>` or `group_card:<id>`.
 */
@Serializable
@JvmInline
value class ContactGroupKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Category = ContactGroupKind("category")
        val GroupCard = ContactGroupKind("group_card")
        val known: Set<String> = setOf(Category.raw, GroupCard.raw)
    }
}

@Serializable
data class ContactGroupOut(
    val id: String,
    val name: String,
    val kind: ContactGroupKind,
    val count: Int,
)

/** `GET /contacts/groups`; [partial] says the server stopped counting before the end of the book. */
@Serializable
data class ContactGroupsResponse(
    val groups: List<ContactGroupOut>,
    val partial: Boolean = false,
)

/**
 * `POST /contacts`. Without [summary] the shown name is made from [name], else the company, else the first
 * mail address; a contact with none of them is refused. [photoDataUrl] is a `data:` URL of at most
 * 1,400,000 characters (jpeg, png, gif or webp).
 */
@Serializable
data class ContactCreateRequest(
    @SerialName("addressbook_id") val addressbookId: String,
    val summary: String? = null,
    val name: ContactNameIO? = null,
    val emails: List<ContactEmailIO> = emptyList(),
    val organization: String? = null,
    val title: String? = null,
    val phones: List<ContactPhoneIO> = emptyList(),
    val addresses: List<ContactAddressIn> = emptyList(),
    val birthday: String? = null,
    val urls: List<String> = emptyList(),
    val notes: String? = null,
    val categories: List<String> = emptyList(),
    @SerialName("photo_data_url") val photoDataUrl: String? = null,
)

/**
 * `PATCH /contacts/{id}`: a field left out stays as it is, a given one replaces the stored value whole,
 * and an empty text or list (an empty [photoDataUrl] for the photo) clears it. [name] without [summary]
 * also sets the shown name from it. An entry of a list sent back as it was read keeps its stored line.
 */
@Serializable
data class ContactUpdateRequest(
    val summary: String? = null,
    val name: ContactNameIO? = null,
    val emails: List<ContactEmailIO>? = null,
    val organization: String? = null,
    val title: String? = null,
    val phones: List<ContactPhoneIO>? = null,
    val addresses: List<ContactAddressIn>? = null,
    val birthday: String? = null,
    val urls: List<String>? = null,
    val notes: String? = null,
    val categories: List<String>? = null,
    @SerialName("photo_data_url") val photoDataUrl: String? = null,
)

/** `GET /addressbooks`. */
@Serializable
data class AddressbookSummaryResponse(
    val id: String,
    @SerialName("dav_account_id") val davAccountId: String,
    @SerialName("dav_account_name") val davAccountName: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("read_only") val readOnly: Boolean,
    @SerialName("total_count") val totalCount: Int,
)

/** `POST /addressbooks`: a new address book on one of the person's calendar servers. */
@Serializable
data class AddressbookCreateRequest(
    @SerialName("dav_account_id") val davAccountId: String,
    @SerialName("display_name") val displayName: String,
)
