package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The read model behind a contact chip's sheet: the app has no contacts screen, so a chip naming a
 * contact opens a small read-only view of `GET /contacts/{id}`.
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

@Serializable
data class ContactAddressIO(
    val text: String,
    val label: String? = null,
)

/** Where a contact's photo is: this server's own photo route, or a third party's address that is never fetched as is. */
@Serializable
data class ContactPhotoOut(
    val kind: ContactPhotoKind,
    val url: String,
)

/** `GET /contacts/{id}`: one contact, parsed from its vCard. */
@Serializable
data class ContactResponse(
    val id: String,
    @SerialName("addressbook_id") val addressbookId: String,
    @SerialName("addressbook_name") val addressbookName: String,
    @SerialName("read_only") val readOnly: Boolean,
    val summary: String,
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
