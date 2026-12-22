package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Where one sender's photo is read from. [photoUrl] is either this server's own `/contacts/{id}/photo`
 * (an embedded photo, fetched with the app's credential) or, once the account allowlists the sender,
 * the photo's real third-party address.
 */
@Serializable
data class ContactPhotoIndexEntry(
    @SerialName("contact_id") val contactId: String,
    @SerialName("photo_url") val photoUrl: String,
    /** Changes whenever an embedded picture does; null for a third party's photo. */
    val version: String? = null,
)

/** Sender photos of the address book by lower-cased address; [partial] says the scan stopped before the end of the book. */
@Serializable
data class ContactPhotoIndexResponse(
    @SerialName("by_email") val byEmail: Map<String, ContactPhotoIndexEntry>,
    val partial: Boolean = false,
)
