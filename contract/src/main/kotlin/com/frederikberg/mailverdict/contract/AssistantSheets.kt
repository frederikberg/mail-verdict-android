package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The read model of one contact, as `GET /contacts/{id}` and the contact list answer it; the assistant's
 * contact chip sheet reads the same shape.
 */

@Serializable
data class ContactEmailIO(
    val email: String,
    val type: String? = null,
)

@Serializable
data class ContactPhoneIO(
    val number: String,
    val type: String? = null,
)

/**
 * A postal address as read: [text] is the filled parts joined by ", " (street, city, region, postal code,
 * country); the parts are always filled by the server, "" when empty, and absent only from an older one.
 */
@Serializable
data class ContactAddressIO(
    val text: String,
    val label: String? = null,
    val street: String? = null,
    @SerialName("postal_code") val postalCode: String? = null,
    val city: String? = null,
    val region: String? = null,
    val country: String? = null,
)

/** A contact's structured name (the card's N); each part is "" when empty. */
@Serializable
data class ContactNameIO(
    val given: String = "",
    val family: String = "",
    val additional: String = "",
    val prefix: String = "",
    val suffix: String = "",
)

/**
 * Where a contact's photo is: this server's own photo route, or a third party's address that is never
 * fetched as is. [version] changes whenever the picture does, so a cache keyed by it never shows an old one.
 */
@Serializable
data class ContactPhotoOut(
    val kind: ContactPhotoKind,
    val url: String,
    val version: String? = null,
)

/** `GET /contacts/{id}`: one contact, parsed from its vCard. */
@Serializable
data class ContactResponse(
    val id: String,
    @SerialName("addressbook_id") val addressbookId: String,
    @SerialName("addressbook_name") val addressbookName: String,
    @SerialName("read_only") val readOnly: Boolean,
    /** The name shown (the card's FN). */
    val summary: String,
    /** Null when the card has no N; a card written as one string reads as the whole name in [ContactNameIO.family]. */
    val name: ContactNameIO? = null,
    val emails: List<ContactEmailIO> = emptyList(),
    val organization: String? = null,
    val title: String? = null,
    val phones: List<ContactPhoneIO> = emptyList(),
    val addresses: List<ContactAddressIO> = emptyList(),
    val birthday: String? = null,
    val urls: List<String> = emptyList(),
    val notes: String? = null,
    val categories: List<String> = emptyList(),
    val photo: ContactPhotoOut? = null,
)
