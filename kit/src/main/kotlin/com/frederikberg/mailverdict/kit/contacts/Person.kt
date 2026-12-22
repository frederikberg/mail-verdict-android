package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.api.search
import com.frederikberg.mailverdict.kit.net.ApiClient

/**
 * What the four buttons of a person's page hand over to the phone's own apps. Each is every value the
 * person has for it, in the card's order: the button uses the first, a long press lists them all, and a
 * button with none is greyed.
 */
data class PersonActions(
    val mail: List<String>,
    val call: List<String>,
    val message: List<String>,
    val directions: List<String>,
) {
    companion object {
        fun of(contact: ContactResponse): PersonActions {
            val numbers = contact.phones.map { it.number.trim() }.filter { it.isNotEmpty() }
            return PersonActions(
                mail = contact.emails.map { it.email.trim() }.filter { it.isNotEmpty() },
                call = numbers,
                message = numbers,
                directions =
                    contact.addresses
                        .map { ContactNames.addressLines(it).joinToString(", ") }
                        .filter { it.isNotEmpty() },
            )
        }

        /** Someone known only by a mail address: mail is all there is. */
        fun ofAddress(
            email: String,
        ): PersonActions = PersonActions(listOf(email), emptyList(), emptyList(), emptyList())
    }
}

/** The words a line's label is shown in: the vCard types the server passes through, in the app's words. */
object ContactLabels {
    fun phone(type: String?): String =
        when (type?.lowercase()) {
            "cell", "mobile", "iphone" -> "mobile"
            null, "", "voice", "pref" -> "phone"
            else -> type.lowercase()
        }

    fun email(type: String?): String =
        when (type?.lowercase()) {
            "home" -> "private"
            null, "", "internet", "pref" -> "mail"
            else -> type.lowercase()
        }

    fun address(label: String?): String = label?.lowercase()?.takeIf { it.isNotEmpty() } ?: "address"

    /** Whether a number of this type can take a text message: not a fax or a pager. */
    fun takesMessages(type: String?): Boolean = type.orEmpty().lowercase().let { "fax" !in it && "pager" !in it }

    /** The short menu a phone's label is picked from: the word shown and the label the card stores. */
    val phoneChoices = listOf("mobile" to "cell", "home" to "home", "work" to "work", "other" to "other")

    val emailChoices = listOf("private" to "home", "work" to "work", "other" to "other")

    val addressChoices = listOf("home" to "home", "work" to "work", "other" to "other")
}

/**
 * The latest conversations with a person and how many messages there are with them in all. [total] is
 * null when it cannot be said truthfully: the server counts one address at a time, and a message to two
 * of the person's addresses would count twice.
 */
data class PersonMail(
    val latest: List<SearchResult>,
    val total: Int?,
)

object PersonMailLookup {
    /** How many conversations the page lists. */
    const val SHOWN = 3

    /**
     * Messages from or to any of [addresses] (the search's `from` and `to` fields; an address only in
     * copy is not found), newest first, one per conversation.
     */
    suspend fun of(
        api: ApiClient,
        addresses: List<String>,
    ): PersonMail {
        val distinct = addresses.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        if (distinct.isEmpty()) return PersonMail(emptyList(), 0)
        val answers = distinct.map { api.search(it, fields = FIELDS, limit = PER_ADDRESS) }
        val latest =
            answers
                .flatMap { it.results }
                .distinctBy { it.id }
                .sortedByDescending { it.receivedAt.orEmpty() }
                .distinctBy { it.threadId }
                .take(SHOWN)
        return PersonMail(latest, answers.singleOrNull()?.total)
    }

    private val FIELDS = listOf("from", "to")

    /** Enough messages per address that three conversations remain after a long thread is folded into one. */
    private const val PER_ADDRESS = 20
}
