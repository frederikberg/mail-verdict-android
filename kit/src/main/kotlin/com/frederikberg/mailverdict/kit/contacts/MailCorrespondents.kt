package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.contract.ContactSource
import com.frederikberg.mailverdict.kit.api.searchContacts
import com.frederikberg.mailverdict.kit.net.ApiClient

/** People the person's mail accounts exchanged mail with who are in no address book, for a search's "From your mail" part. */
object MailCorrespondents {
    /**
     * The server's recent correspondents matching [query], less every address [book] already holds: the
     * server knows only its own address books, while the phone's copy may be newer.
     */
    suspend fun notInContacts(
        api: ApiClient,
        query: String,
        book: ContactBook,
    ): List<ContactSearchHitOut> {
        if (query.isBlank()) return emptyList()
        return api
            .searchContacts(query.trim())
            .filter { it.source == ContactSource.Recent && book.byEmail(it.email) == null }
            .distinctBy { it.email.lowercase() }
    }
}
