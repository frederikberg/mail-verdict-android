package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactPhoneIO
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.SearchRequest
import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.api.search
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.search.SearchContext
import com.frederikberg.mailverdict.kit.search.SearchField
import com.frederikberg.mailverdict.kit.search.SearchMode
import com.frederikberg.mailverdict.kit.search.SearchRowFormat
import java.time.Instant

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

/** One "All mail with" line: the mail search for one of the person's addresses, and how many messages the server counts for it. */
data class PersonAllMail(
    val address: String,
    val count: Int,
)

/**
 * The latest conversations with a person, across all of their addresses, and an "All mail with" line for
 * each address the server found mail for. The search takes one address at a time, so each line opens and
 * counts one address; the counts are never added up, since a message to two of the addresses is in both.
 */
data class PersonMail(
    val latest: List<SearchResult>,
    val allMail: List<PersonAllMail>,
    /** The address each of [latest] was found under, by message id: the search a row's reader pages through. */
    val foundUnder: Map<String, String> = emptyMap(),
) {
    /**
     * A row's line under its subject: which way the mail went, by the person's [name] and [addresses], then its first words ("from
     * Dana · Thanks, see you then", "to Dana"). A snippet that is the matched address header (the search found the
     * mail by its address) says nothing the direction does not, so it is left out, never printed as `"Name" <addr>`.
     */
    fun line(
        message: SearchResult,
        name: String,
        addresses: List<String>,
    ): String {
        val fromThem = (addresses + foundUnder.values).any { MailFormat.sameAddress(it, message.fromAddr) }
        val direction = "${if (fromThem) "from" else "to"} $name"
        val snippet = SearchRowFormat.snippetRuns(message.snippet).joinToString("") { it.text }.trim()
        return if (snippet.isEmpty() || '@' in snippet) direction else "$direction · $snippet"
    }

    /** A row's date as the mail list says it, with today's time on the calendar's [clock], as every time on the page. */
    fun date(
        message: SearchResult,
        now: Instant,
        clock: CalendarClock,
    ): String = MailFormat.listDate(message.receivedAt, now, clock.zone, time = clock::time)

    /** One line alone is called by the person's name ("All mail with Lena"); several each name their address. */
    val allMailNamesThePerson: Boolean get() = allMail.size == 1

    /** The account of the newest mail with the person: the one a new mail to them goes out from. */
    val lastAccountId: String? get() = latest.firstOrNull()?.accountId
}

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
        if (distinct.isEmpty()) return PersonMail(emptyList(), emptyList())
        val answers =
            distinct.map {
                it to
                    api.search(SearchRequest(it, fields = FIELDS.map { field -> field.wire }, limit = PER_ADDRESS))
            }
        val found =
            answers
                .flatMap { (address, answer) ->
                    answer.results.map { it to address }
                }.distinctBy { it.first.id }
        val latest =
            found
                .map { it.first }
                .sortedByDescending { it.receivedAt.orEmpty() }
                .distinctBy { it.threadId }
                .take(SHOWN)
        val under = found.associate { (result, address) -> result.id to address }
        return PersonMail(
            latest,
            answers
                .filter { (_, answer) -> answer.results.isNotEmpty() }
                .map { (address, answer) -> PersonAllMail(address, maxOf(answer.total, answer.results.size)) },
            latest.associate { it.id to under.getValue(it.id) },
        )
    }

    /** The mail search "All mail with ..." opens, and the one a row's reader pages through: from or to [address], as text. */
    fun search(address: String) = SearchContext(mode = SearchMode.Text, query = address, fields = FIELDS)

    private val FIELDS = listOf(SearchField.From, SearchField.To)

    /** Enough messages per address that three conversations remain after a long thread is folded into one. */
    private const val PER_ADDRESS = 20
}

/**
 * What "Add to a contact..." adds to an existing contact: a mail address, or a phone number found in a mail.
 * A value the contact already has (an address in any case, a number by its digits) writes nothing.
 */
sealed interface ContactAddition {
    val value: String

    /** The edit that adds [value] to [contact]; null when it is there already. */
    fun request(contact: ContactResponse): ContactUpdateRequest?

    /** The edit that takes the added [value] off [contact] again; null when it is no longer there. */
    fun undo(contact: ContactResponse): ContactUpdateRequest?

    data class Email(
        override val value: String,
    ) : ContactAddition {
        private fun ContactEmailIO.isIt() = email.trim().equals(value.trim(), ignoreCase = true)

        override fun request(contact: ContactResponse) =
            if (contact.emails.any { it.isIt() }) {
                null
            } else {
                ContactUpdateRequest(
                    emails =
                        contact.emails + ContactEmailIO(value.trim()),
                )
            }

        override fun undo(contact: ContactResponse): ContactUpdateRequest? {
            val at = contact.emails.indexOfLast { it.isIt() }
            return if (at < 0) null else ContactUpdateRequest(emails = contact.emails.filterIndexed { i, _ -> i != at })
        }
    }

    data class Phone(
        override val value: String,
    ) : ContactAddition {
        private fun ContactPhoneIO.isIt() = digits(number) == digits(value)

        override fun request(contact: ContactResponse) =
            if (contact.phones.any { it.isIt() }) {
                null
            } else {
                ContactUpdateRequest(
                    phones =
                        contact.phones + ContactPhoneIO(value.trim()),
                )
            }

        override fun undo(contact: ContactResponse): ContactUpdateRequest? {
            val at = contact.phones.indexOfLast { it.isIt() }
            return if (at < 0) null else ContactUpdateRequest(phones = contact.phones.filterIndexed { i, _ -> i != at })
        }

        private fun digits(number: String) = number.filter { it.isDigit() }
    }
}
