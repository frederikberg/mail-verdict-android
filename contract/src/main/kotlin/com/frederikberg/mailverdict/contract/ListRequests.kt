package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Questions that carry words, addresses, names or a cursor made of them travel in a body: an address is logged on its way.

/** The body of `POST /contacts/search`; [recent] adds people mailed with who are no contact. */
@Serializable
data class ContactSearchRequest(
    val q: String,
    val recent: Boolean? = null,
)

/** The body of `POST /contacts/list`; [cursor] is the page before's `next_cursor`. */
@Serializable
data class ContactListRequest(
    @SerialName("addressbook_id") val addressbookId: String? = null,
    val q: String? = null,
    val group: String? = null,
    val limit: Int? = null,
    val cursor: String? = null,
)

/** The body of `POST /contacts/resolve`. */
@Serializable
data class ContactResolveRequest(
    val email: String,
)

/** The body of `POST /calendar/events/search`: words in [q], or people in [attendee]. */
@Serializable
data class EventSearchRequest(
    val q: String? = null,
    val attendee: List<String>? = null,
    val tz: String? = null,
    val limit: Int? = null,
    val cursor: String? = null,
)

/** The body of `POST /orders/list`; [before] is the page before's `next_cursor`. */
@Serializable
data class OrderListRequest(
    val state: String? = null,
    val favorites: Boolean? = null,
    val kind: String? = null,
    val sort: String? = null,
    val q: String? = null,
    val before: String? = null,
    val limit: Int? = null,
)

/** The body of `POST /unified/mails`. */
@Serializable
data class UnifiedMessagesRequest(
    @SerialName("folder_name") val folderName: String,
    val threaded: Boolean? = null,
    @SerialName("is_seen") val isSeen: Boolean? = null,
    val before: String? = null,
    val after: String? = null,
    val around: String? = null,
    val limit: Int? = null,
)

/** The body of `POST /assistant/chats/list`. */
@Serializable
data class ChatListRequest(
    val cursor: String? = null,
    val limit: Int? = null,
)
