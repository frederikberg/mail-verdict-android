package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.InvitationItemOut
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.Instant

/** One line of an invitation row: a sentence, some of its words in bold. */
data class InvitationLine(
    val text: String,
    val bold: List<String> = emptyList(),
)

/**
 * One item of the invitations list as it is drawn: its calendar's colour, the title, when it is, how soon, how it
 * repeats, where and who it is from, what it overlaps, and the buttons that decide it in place.
 */
data class InvitationRow(
    val item: InvitationItemOut,
    val title: String,
    /** The event's calendar's colour; null for an invitation in no calendar. */
    val color: String?,
    val lines: List<InvitationLine>,
    /** "Overlaps Dentist, 15:00 – 15:45 in Personal.", the overlapped events' names in bold. */
    val overlap: InvitationLine?,
    /** The server's reason an invitation could not be filed. */
    val failure: String?,
    /** "in 1 h 28 min", "Now · 28 min left": an event today, as the event's page and search say it. */
    val pill: EventPage.Pill?,
    val buttons: List<Button>,
    /** "Not now" or "Bring back", beside the title. */
    val aside: Button?,
    val opens: Opens,
) {
    val key: String get() = item.item

    sealed interface Button {
        val title: String

        /** Whether it needs the server now; offline it waits, and the list's line says why. */
        val needsConnection: Boolean get() = this !is OpenMail

        data class Answer(
            val reply: Reply,
        ) : Button {
            override val title get() = reply.label
        }

        /** What it does to the person's own calendar, apart from Accept: it tells nobody. */
        data object AcceptChange : Button {
            override val title = "Update my calendar"
        }

        data object ConfirmCancellation : Button {
            override val title = "Mark as cancelled"
        }

        data object AddToCalendar : Button {
            override val title = "Add to calendar…"
        }

        data class OpenMail(
            val messageId: String,
        ) : Button {
            override val title = "Open mail"
        }

        data object NotNow : Button {
            override val title = "Not now"
        }

        /** A row set aside, back among the counted ones: the menu's "Bring all back" for one row. */
        data object BringBack : Button {
            override val title = "Bring back"
        }
    }

    /** What a tap on the row opens. */
    sealed interface Opens {
        data class Event(
            val key: EventKey,
        ) : Opens

        data class Mail(
            val messageId: String,
        ) : Opens

        data object Nothing : Opens
    }
}

/** The list in its sections, in the order drawn: waiting for an answer, changed by the organizer, not in a calendar; then the two folds. */
data class InvitationSections(
    val waiting: List<InvitationRow> = emptyList(),
    val changed: List<InvitationRow> = emptyList(),
    val unfiled: List<InvitationRow> = emptyList(),
    val setAside: List<InvitationRow> = emptyList(),
    val spam: List<InvitationRow> = emptyList(),
) {
    /** The rows the count counts: the three open sections. */
    val count: Int get() = waiting.size + changed.size + unfiled.size

    val all: List<InvitationRow> get() = waiting + changed + unfiled + setAside + spam
}

/** The invitations list's rows and words: the iPhone kit's `MVInvitationsList`. */
object InvitationsList {
    /** " · " that never starts a line: the dot stays at the end of the line it follows. */
    const val SEPARATOR = "\u00A0· "

    /** [places]: each event's place by its object id, from the calendar's copy on the phone ([places]); the items carry none. */
    fun sections(
        items: List<InvitationItemOut>,
        calendars: List<CalendarResponse>,
        places: Map<String, String>,
        now: Instant,
        clock: CalendarClock,
    ): InvitationSections {
        val waiting = mutableListOf<InvitationRow>()
        val changed = mutableListOf<InvitationRow>()
        val unfiled = mutableListOf<InvitationRow>()
        val setAside = mutableListOf<InvitationRow>()
        val spam = mutableListOf<InvitationRow>()
        for (item in items) {
            val row = row(item, calendars, item.objectId?.let { places[it.lowercase()] }, now, clock)
            when {
                item.fromSpam -> spam += row
                item.setAside -> setAside += row
                item.kind == InvitationItemOut.NEEDS_ANSWER -> waiting += row
                item.kind == InvitationItemOut.PENDING_REVIEW -> changed += row
                else -> unfiled += row
            }
        }
        return InvitationSections(waiting, changed, unfiled, setAside, spam)
    }

    /** Each event's place by its object id (lower-cased), its first line, from the events the phone holds. */
    fun places(events: Collection<EventInstanceOut>): Map<String, String> {
        val places = HashMap<String, String>()
        for (event in events) {
            val id = event.objectId.lowercase()
            if (id in places) continue
            val place = event.location?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            places[id] = place.lineSequence().first().trim()
        }
        return places
    }

    /** "Waiting for your answer · 2". */
    fun header(
        title: String,
        count: Int,
    ) = "$title · $count"

    /** The empty list's words, from the same count. */
    fun emptyText(setAside: Int): Pair<String, String> =
        "No open invitations" to
            when (setAside) {
                0 -> "Invitations to answer show up here."
                1 -> "1 is set aside, below."
                else -> "$setAside are set aside, below."
            }

    fun row(
        item: InvitationItemOut,
        calendars: List<CalendarResponse>,
        place: String?,
        now: Instant,
        clock: CalendarClock,
    ): InvitationRow {
        val calendar = item.calendarId?.let { id -> calendars.firstOrNull { it.id.equals(id, ignoreCase = true) } }
        val start = MailFormat.parseInstant(item.start) ?: now
        val end = MailFormat.parseInstant(item.end) ?: start
        val whenText = EventPage.time(start, end, item.allDay, now, clock)
        val from = sender(item)
        val lines = mutableListOf<InvitationLine>()
        var buttons = mutableListOf<InvitationRow.Button>()
        var opens: InvitationRow.Opens = InvitationRow.Opens.Nothing
        var failure: String? = null
        val eventKey = item.objectId?.let { EventKey(it.lowercase(), item.recurrenceId) }
        when (item.kind) {
            InvitationItemOut.NEEDS_ANSWER -> {
                lines += InvitationLine(whenText)
                val repeats = RecurrenceSentence.describe(item.rrule, start, clock.zone)
                val second = listOfNotNull(repeats, place).joinToString(SEPARATOR)
                if (second.isNotEmpty()) lines += InvitationLine(second)
                from?.let { lines += InvitationLine("from $it") }
                buttons = Reply.entries.map { InvitationRow.Button.Answer(it) }.toMutableList()
                eventKey?.let { opens = InvitationRow.Opens.Event(it) }
            }
            InvitationItemOut.PENDING_REVIEW -> {
                if (item.method == InvitationsStore.CANCEL) {
                    lines += InvitationLine("Cancelled: $whenText.", listOf("Cancelled:"))
                    lines += InvitationLine(sentences(organizerLine(item), "Your calendar still shows it."))
                    buttons += InvitationRow.Button.ConfirmCancellation
                } else {
                    val was =
                        MailFormat.parseInstant(item.oldStart)?.let { oldStart ->
                            val oldEnd = MailFormat.parseInstant(item.oldEnd) ?: oldStart
                            "Was ${EventPage.time(oldStart, oldEnd, item.allDay, now, clock)}."
                        }
                    val new = "Now $whenText."
                    lines += InvitationLine(listOfNotNull(was, new).joinToString(" "), listOf(new))
                    lines += InvitationLine(sentences(organizerLine(item), "Your calendar still shows the old time."))
                    buttons += InvitationRow.Button.AcceptChange
                }
                item.messageId?.let { buttons += InvitationRow.Button.OpenMail(it) }
                opens =
                    eventKey?.let { InvitationRow.Opens.Event(it) }
                        ?: item.messageId?.let { InvitationRow.Opens.Mail(it) }
                        ?: InvitationRow.Opens.Nothing
            }
            else -> {
                lines += InvitationLine(whenText)
                from?.let { lines += InvitationLine("from $it") }
                forwardedBy(item)?.let { lines += InvitationLine("Forwarded by $it") }
                if (item.status == "failed") {
                    failure = item.error?.let { "Could not be filed: $it" } ?: "Could not be filed."
                }
                buttons += InvitationRow.Button.AddToCalendar
                item.messageId?.let {
                    buttons += InvitationRow.Button.OpenMail(it)
                    opens = InvitationRow.Opens.Mail(it)
                }
            }
        }
        val overlap =
            OverlapSentence.text(item.overlaps, calendars, now, clock)?.let { sentence ->
                InvitationLine(sentence, item.overlaps.map { EventPage.title(it.summary) })
            }
        // Spam is never counted, so there is nothing to set it aside from.
        val aside =
            when {
                item.fromSpam -> null
                item.setAside -> InvitationRow.Button.BringBack
                else -> InvitationRow.Button.NotNow
            }
        // Only what decides the order of work: running now, or later today.
        val pill = EventPage.pill(start, end, item.allDay, now, clock)?.takeIf { it.tone != EventPage.Pill.Tone.Plain }
        return InvitationRow(
            item,
            EventPage.title(item.summary),
            calendar?.let(CalendarColor::resolve),
            lines,
            overlap,
            failure,
            pill,
            buttons,
            aside,
            opens,
        )
    }

    private fun sentences(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" ")

    /** The organizer's name, else the name or address the mail came from. */
    private fun sender(item: InvitationItemOut): String? =
        item.organizer?.let(EventReplyConfirmation::name) ?: item.fromAddr?.let(MailFormat::participantShown)

    /**
     * The mail's sender, by name, where it is not the organizer the invitation names. The addresses are compared
     * bare: the sender comes as a header (`"Dana" <dana@…>`).
     */
    private fun forwardedBy(item: InvitationItemOut): String? {
        val from = item.fromAddr ?: return null
        val organizer = item.organizer ?: return null
        return if (MailFormat.sameAddress(from, organizer.email)) null else MailFormat.participantShown(from)
    }

    /**
     * "Sent by Ada Lovelace, the organizer." A change sent by someone other than the organizer it names says both
     * addresses, so a forged one is seen before it is applied.
     */
    private fun organizerLine(item: InvitationItemOut): String {
        val from =
            item.fromAddr
                ?: return item.organizer?.let { "Sent by ${EventReplyConfirmation.name(it)}, the organizer." }.orEmpty()
        val organizer = item.organizer
        if (organizer == null || MailFormat.sameAddress(from, organizer.email)) {
            val name = organizer?.let(EventReplyConfirmation::name) ?: MailFormat.participantShown(from)
            return "Sent by $name, the organizer."
        }
        // Bare addresses on both sides: a display name is what a forged sender would copy.
        return "Sent by ${MailFormat.email(from).trim()}; the organizer it names is ${organizer.email}."
    }
}
