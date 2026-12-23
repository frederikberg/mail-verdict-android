package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import com.frederikberg.mailverdict.kit.format.MailFormat

/** A page of the calendar and contacts areas that a mail screen, the composer or an assistant chat leads to. */
sealed interface ConnectionPage {
    /** A person: a contact by [contactId], or whoever carries [email], with the [name] the mail gave them. */
    data class Person(
        val contactId: String? = null,
        val email: String? = null,
        val name: String? = null,
    ) : ConnectionPage

    data class Event(
        val objectId: String,
        val recurrenceId: String? = null,
    ) : ConnectionPage

    /** The calendar servers' state, where a calendar server's chip leads. */
    data object CalendarServers : ConnectionPage
}

/**
 * Where a person, an event or a calendar server named on a mail screen, in the composer or in an assistant
 * chat leads: their page, pushed on top of where the tap was. Every answer is null while the calendar and
 * contacts areas are off ([areasOn]), and the screen then shows exactly what it showed before those areas
 * existed: no menu line, no chip target.
 */
class Connections(
    val areasOn: Boolean,
) {
    /** A person's page as a menu line names it: "Show Lena Hofmann", or "Show lena@example.com" without a name. */
    data class PersonLink(
        val title: String,
        val page: ConnectionPage.Person,
    )

    /**
     * The page of the person behind an address as a header or a chip writes it ("Lena Hofmann
     * <lena@example.com>", or the bare address); the page finds the contact carrying the address, or shows
     * the address as someone who is not one.
     */
    fun person(written: String): PersonLink? {
        if (!areasOn) return null
        val email = MailFormat.email(written).trim()
        if (!EMAIL.matches(email)) return null
        val name = displayName(written, email)
        return PersonLink("Show ${name ?: email}", ConnectionPage.Person(email = email, name = name))
    }

    fun contact(contactId: String): ConnectionPage.Person? =
        if (areasOn) ConnectionPage.Person(contactId = contactId) else null

    fun event(
        objectId: String,
        recurrenceId: String? = null,
    ): ConnectionPage.Event? = if (areasOn) ConnectionPage.Event(objectId.lowercase(), recurrenceId) else null

    /**
     * An assistant chip's page: an event's, a contact's, or the calendar servers for a calendar server's chip.
     * Null for every other chip, and for these while the areas are off, where the chat keeps its own sheets.
     */
    fun page(chip: Chip): ConnectionPage? {
        if (!areasOn || chip.missing) return null
        return when (chip.kind) {
            ChipKind.Event -> event(chip.id, chip.recurrenceId)
            ChipKind.Contact -> contact(chip.id)
            ChipKind.Account -> if (chip.dav) ConnectionPage.CalendarServers else null
            else -> null
        }
    }

    companion object {
        private val EMAIL = Regex("""[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+""")

        /** The name a header gives an address; null when it gives none or only repeats the address. */
        internal fun displayName(
            written: String,
            email: String,
        ): String? {
            if ('<' !in written) return null
            val name =
                written
                    .substringBefore('<')
                    .trim()
                    .removeSurrounding("\"")
                    .trim()
            return name.takeIf { it.isNotEmpty() && !it.equals(email, ignoreCase = true) }
        }
    }
}

/**
 * A new event asked for from outside the calendar: from a mail ("New event from this mail"), with a person
 * ("New event with Lena"), or empty (the New Event shortcut). What the quick sheet opens with; the sheet
 * itself decides how the person and the title read.
 */
data class NewEventRequest(
    val title: String? = null,
    /** The person the event is with; the sheet names them and invites them only when asked. */
    val personName: String? = null,
    val personEmail: String? = null,
    /** The mail the event comes from, remembered as its source. */
    val sourceMessageId: String? = null,
) {
    companion object {
        /** From a mail: the subject without its reply and forward marks as the title; nothing is read from the text. */
        fun from(
            subject: String?,
            messageId: String,
        ) = NewEventRequest(title = strippingReplyMarks(subject.orEmpty()), sourceMessageId = messageId)

        /** "Re: Fwd: AW: Climbing on Saturday?" is "Climbing on Saturday?"; null when nothing is left. */
        internal fun strippingReplyMarks(subject: String): String? {
            var rest = subject.trim()
            while (true) {
                val colon = rest.indexOf(':')
                if (colon < 0 || rest.substring(0, colon).trim().lowercase() !in REPLY_MARKS) break
                rest = rest.substring(colon + 1).trimStart()
            }
            return rest.ifEmpty { null }
        }

        private val REPLY_MARKS = setOf("re", "fw", "fwd", "aw", "wg", "sv", "vs", "tr", "antw")
    }
}
