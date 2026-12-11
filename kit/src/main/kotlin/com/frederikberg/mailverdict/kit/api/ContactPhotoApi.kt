package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.ContactPhotoIndexResponse
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RawBody

/** The sender photos of the address book, by address; a third-party photo is listed only for a sender [accountId] allowlists. */
suspend fun ApiClient.getContactPhotoIndex(accountId: String?): ContactPhotoIndexResponse =
    send(
        ContactPhotoIndexResponse.serializer(),
        "/contacts/photo-index",
        query = query("account_id" to accountId),
    )

/** The embedded photo of a contact. */
suspend fun ApiClient.getContactPhoto(contactId: String): RawBody = sendRaw("/contacts/$contactId/photo")
