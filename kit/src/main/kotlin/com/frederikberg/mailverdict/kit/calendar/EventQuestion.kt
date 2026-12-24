package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiError
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The one question asked before a save or a delete that would mail other people or touch more than one
 * event, and only then: which events of a series it applies to, whether the guests are told, and a button
 * that says the outcome. A change of only what is the person's own (their reminders, Busy or Free, the
 * calendar it sits in) asks nothing and mails nobody. The rules and their cases are the iPhone kit's
 * (`MVEventQuestion`).
 */
data class EventQuestion(
    val kind: Kind,
    val title: String,
    val message: String?,
    /** What the change does, so a slip is caught before anyone is mailed: "Moves to Mon 21 Dec, 12:00 – 13:30". */
    val change: String? = null,
    val scope: ScopeChoice?,
    /** Said in place of the scope choice when the change can only apply to every event of the series. */
    val seriesNote: String? = null,
    val mail: MailPart?,
    /** Said in place of the mail switch when the guests cannot be told at all. */
    val mailNote: String? = null,
) {
    /** Nothing to choose and nobody to tell: a delete like this goes at once, with Undo instead of a question. */
    val asksNothing: Boolean get() = scope == null && seriesNote == null && mail == null && mailNote == null

    enum class Kind {
        /** A new event with guests, or the first guests added to an event that had none: Save and send, Save without sending, Cancel. */
        SendInvitations,
        Change,
        Delete,
    }

    /** Which events of a series: this occurrence or all of them. */
    data class ScopeChoice(
        /** "Only this event, 21 Dec". */
        val thisLabel: String,
        val allLabel: String,
    )

    /** The switch that tells the guests, on unless the person turns it off. */
    data class MailPart(
        /** Everyone who would get a mail. */
        val count: Int,
        /** "Tell the 3 guests by mail", "Tell them by mail" when the list itself changed. */
        val switchTitle: String,
        /** "Mira Klein, Ben Fischer, Ada Lovelace · from sam@example.com". */
        val detail: String?,
        /** When the guest list changed, who gets what: "Lena Hofmann gets an invitation". */
        val lines: List<String>,
    )

    val isDestructive: Boolean get() = kind == Kind.Delete

    /** The change reaches every event of the series whatever is picked. */
    val forcesWholeSeries: Boolean get() = seriesNote != null

    /** What is sent as `notify`: mail only when the question offered the switch and it is on; false in every other case, so the server's own default (mail) never decides. */
    fun notify(mail: Boolean): Boolean = this.mail != null && mail

    /** The button that repeats what will happen, with the switch and the scope as they are set. */
    fun confirmTitle(
        mail: Boolean,
        wholeSeries: Boolean,
    ): String {
        val verb = if (kind == Kind.Delete) "Delete" else "Save"
        if (kind == Kind.SendInvitations) return if (mail) "Save and send" else "Save without sending"
        val part = this.mail
        if (forcesWholeSeries) {
            if (part == null) return "Save for all events"
            return if (mail) "Save all and mail ${guests(part.count)}" else "Save all without mailing"
        }
        if (part != null) return if (mail) "$verb and mail ${guests(part.count)}" else "$verb without mailing"
        if (scope != null) {
            if (kind == Kind.Delete) return if (wholeSeries) "Delete all events" else "Delete this event"
            return if (wholeSeries) "Save for all events" else "Save for this event"
        }
        return if (kind == Kind.Delete) "Delete event" else "Save"
    }

    companion object {
        /** The calendar has no address to send from: the server mails nobody, so the switch would promise what cannot happen. */
        const val NO_SENDER_NOTE = "This calendar has no address to send from, so the guests are not told."

        fun guests(count: Int): String = if (count == 1) "1 guest" else "$count guests"

        /** The question before saving a new event: only when it has guests. */
        fun forNew(
            guests: List<EventForm.Guest>,
            from: String?,
        ): EventQuestion? = if (guests.isEmpty()) null else sendInvitations(guests, from)

        private fun sendInvitations(
            guests: List<EventForm.Guest>,
            from: String?,
        ): EventQuestion {
            val sender = from?.let { " from $it" }.orEmpty()
            return EventQuestion(
                Kind.SendInvitations,
                "Send invitations?",
                "An invitation is mailed to ${spokenList(guests.map { it.email })}$sender. " +
                    "It is sent at once and cannot be recalled.",
                scope = null,
                mail = MailPart(guests.size, "", null, emptyList()),
            )
        }

        /**
         * The question before saving a change to [event], or null when nothing needs asking. [organizedBySelf]:
         * the person's calendar organizes the event, so a change can mail its guests at all. A change made from
         * one occurrence that can only apply to the whole series (its repeat rule, its guests, its calendar)
         * always asks, and says so.
         */
        fun forChange(
            event: EventInstanceOut,
            form: EventForm,
            base: EventForm,
            organizedBySelf: Boolean,
            from: String?,
            clock: CalendarClock,
            now: Instant,
        ): EventQuestion? {
            val fields = form.changedFields(base)
            if (fields.isEmpty()) return null
            val occurrence = event.isRecurring && event.recurrenceId != null
            val seriesWide = occurrence && fields.any { it in EventForm.wholeSeriesFields }
            if (!seriesWide && EventForm.ownSideFields.containsAll(fields)) return null
            if (organizedBySelf && base.guests.isEmpty() && form.guests.isNotEmpty() && !seriesWide) {
                return sendInvitations(form.guests, from)
            }
            val scope = if (seriesWide) null else scopeChoice(event, fields, clock, now)
            val seriesNote = if (seriesWide) seriesNote(fields, form) else null
            var mail: MailPart? = null
            var mailNote: String? = null
            val hasGuests = base.guests.isNotEmpty() || form.guests.isNotEmpty()
            if (organizedBySelf && hasGuests && !EventForm.ownSideFields.containsAll(fields)) {
                if (from == null) {
                    mailNote = NO_SENDER_NOTE
                } else if (EventForm.Field.Guests in fields) {
                    mail = changedListPart(base.guests, form.guests)
                } else {
                    mail =
                        MailPart(
                            form.guests.size,
                            "Tell ${the(form.guests.size)} by mail",
                            detail(form.guests, from),
                            emptyList(),
                        )
                }
            }
            if (scope == null && seriesNote == null && mail == null && mailNote == null) return null
            val message = if (occurrence) repeatMessage(event, clock) else null
            val today = now.atZone(clock.zone).toLocalDate()
            return EventQuestion(
                Kind.Change,
                if (seriesWide) "Change all events?" else "Save this change?",
                message,
                changeLine(fields, form, clock, today),
                scope,
                seriesNote,
                mail,
                mailNote,
            )
        }

        /** "This changes all events of the series: …", naming what belongs to all of them and what else goes along. */
        private fun seriesNote(
            fields: Set<EventForm.Field>,
            form: EventForm,
        ): String {
            val reasons = mutableListOf<String>()
            if (EventForm.Field.RepeatRule in fields) {
                reasons +=
                    if (form.rrule.isNullOrEmpty()) {
                        "with Repeat set to Never only the first event of the series stays, every other one is removed"
                    } else {
                        "the new repeat rule replaces the old one for every event"
                    }
            }
            if (EventForm.Field.Guests in fields) reasons += "the guest list is the same for every event"
            if (EventForm.Field.Calendar in fields) reasons += "every event moves to the other calendar"
            val others = fields - EventForm.wholeSeriesFields
            if (EventForm.Field.When in others) {
                reasons += "the new time applies to every event too"
            } else if (others.isNotEmpty()) {
                reasons += "your other changes apply to every event too"
            }
            return "This changes all events of the series: ${spokenList(reasons)}."
        }

        /** "Moves to Mon 21 Dec, 12:00 – 13:30" when the time changed; null otherwise. */
        private fun changeLine(
            fields: Set<EventForm.Field>,
            form: EventForm,
            clock: CalendarClock,
            today: LocalDate,
        ): String? {
            if (EventForm.Field.When !in fields) return null
            val day = clock.shortDay(form.startDay, today)
            if (form.allDay) {
                val last = if (form.endDay > form.startDay) " – ${clock.shortDay(form.endDay, today)}" else ""
                return "Moves to $day$last, all day"
            }
            return "Moves to $day, ${time(clock, form.startMinute)} – ${time(clock, form.endMinute)}"
        }

        /**
         * The question before deleting [event]. Asked only where it has something to ask (which events of a series,
         * whether the guests are told); otherwise [asksNothing] and the delete waits out its Undo instead.
         */
        fun forDelete(
            event: EventInstanceOut,
            guests: List<EventForm.Guest>,
            organizedBySelf: Boolean,
            from: String?,
            clock: CalendarClock,
            now: Instant,
        ): EventQuestion {
            val scope = scopeChoice(event, emptySet(), clock, now)
            var mail: MailPart? = null
            var mailNote: String? = null
            if (organizedBySelf && guests.isNotEmpty()) {
                if (from == null) {
                    mailNote = NO_SENDER_NOTE
                } else {
                    mail =
                        MailPart(
                            guests.size,
                            "Tell ${the(guests.size)} by mail",
                            "A cancellation to ${guests.joinToString(", ") { it.shown }}",
                            emptyList(),
                        )
                }
            }
            return EventQuestion(
                Kind.Delete,
                "Delete this event?",
                "This cannot be undone.",
                null,
                scope,
                null,
                mail,
                mailNote,
            )
        }

        private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

        /** An occurrence of a series asks which events, unless the change can only apply to the whole series. */
        private fun scopeChoice(
            event: EventInstanceOut,
            fields: Set<EventForm.Field>,
            clock: CalendarClock,
            now: Instant,
        ): ScopeChoice? {
            if (!event.isRecurring || event.recurrenceId == null) return null
            if (fields.any { it in EventForm.wholeSeriesFields }) return null
            val start = MailFormat.parseInstant(event.dtstart) ?: now
            val day = EventPage.firstDay(start, event.allDay, clock.zone)
            val today = now.atZone(clock.zone).toLocalDate()
            val label = dayMonth.format(day).let { if (day.year == today.year) it else "$it ${day.year}" }
            return ScopeChoice("Only this event, $label", "All events of the series")
        }

        /** "Design review repeats every 2 weeks on Monday.", a long title shortened so the sentence stays a line or two. */
        private fun repeatMessage(
            event: EventInstanceOut,
            clock: CalendarClock,
        ): String? {
            val start = MailFormat.parseInstant(event.dtstart) ?: return null
            val sentence = RecurrenceSentence.describe(event.rrule, start, clock.zone) ?: return null
            val rest = sentence.take(1).lowercase() + sentence.drop(1)
            return "${shortTitle(EventPage.title(event.summary))} repeats $rest."
        }

        /** At most 40 characters, cut at a word with "…". */
        fun shortTitle(title: String): String {
            if (title.length <= 40) return title
            val cut = title.take(40)
            val word = cut.lastIndexOf(' ').takeIf { it > 0 }?.let { cut.substring(0, it) } ?: cut
            return word.trim { !it.isLetterOrDigit() } + "…"
        }

        private fun changedListPart(
            before: List<EventForm.Guest>,
            after: List<EventForm.Guest>,
        ): MailPart {
            val beforeIds = before.map { it.id }.toSet()
            val afterIds = after.map { it.id }.toSet()
            val added = after.filter { it.id !in beforeIds }
            val removed = before.filter { it.id !in afterIds }
            val kept = after.filter { it.id in beforeIds }
            val lines =
                added.map { "${it.shown} gets an invitation" } + removed.map { "${it.shown} gets a cancellation" }
            val update =
                when (kept.size) {
                    0 -> emptyList()
                    1 -> listOf("${kept[0].shown} gets an update")
                    else -> listOf("${kept.size} guests get an update")
                }
            return MailPart(added.size + removed.size + kept.size, "Tell them by mail", null, lines + update)
        }

        private fun the(count: Int): String = if (count == 1) "the guest" else "the $count guests"

        private fun detail(
            guests: List<EventForm.Guest>,
            from: String?,
        ): String {
            val names = guests.joinToString(", ") { it.shown }
            return from?.let { "$names · from $it" } ?: names
        }

        internal fun time(
            clock: CalendarClock,
            minuteOfDay: Int,
        ): String = clock.wallTime(LocalTime.of((minuteOfDay / 60) % 24, minuteOfDay % 60))
    }
}

/** What a save or a delete tells the person afterwards, read from what the server reports it mailed, never from a rule repeated on the phone. */
object EventWriteMessage {
    /** Said when the person chose to mail and the server mailed nobody. */
    const val NOT_MAILED = "The guests were not mailed."
    private const val QUEUED = "Saved on this phone, waiting for a connection"
    const val GUESTS_NEED_CONNECTION = "Invitations can only be sent with a connection. Your event is kept as a draft."

    /**
     * What an added event is called in the sentence after it, the day always named: "Gym, Thu 24 Dec, 19:00", or
     * the day alone for an all-day event. The same however the event was made.
     */
    fun what(
        form: EventForm,
        clock: CalendarClock,
        today: LocalDate,
    ): String {
        val day = clock.shortDay(form.startDay, today)
        val time = if (form.allDay) day else "$day, ${EventQuestion.time(clock, form.startMinute)}"
        return "${form.trimmedTitle}, $time"
    }

    /**
     * "Added: [what]", "Added and invited 3 guests: [what]"; with mail chosen and none sent, "Added: [what]. The
     * guests were not mailed." The quick sheet and the form say an add alike.
     */
    fun added(
        event: EventInstanceOut,
        mailChosen: Boolean,
        what: String,
    ): String {
        val invited = event.mailed?.invited?.size ?: 0
        return when {
            invited > 0 -> "Added and invited ${EventQuestion.guests(invited)}: $what"
            mailChosen -> "Added: $what. $NOT_MAILED"
            else -> "Added: $what"
        }
    }

    /** An add can be taken back while nobody was mailed about it. */
    fun canUndoAdd(event: EventInstanceOut): Boolean = (event.mailed?.invited?.size ?: 0) == 0

    /** "Saved", "Moved, 3 guests told"; with mail chosen and none sent, "Moved. The guests were not mailed." */
    fun changed(
        event: EventInstanceOut,
        moved: Boolean,
        mailChosen: Boolean,
    ): String {
        val told = event.mailed?.count() ?: 0
        val verb = if (moved) "Moved" else "Saved"
        if (told > 0) return "$verb, ${EventQuestion.guests(told)} told"
        return if (mailChosen) "$verb. $NOT_MAILED" else verb
    }

    /**
     * "Dentist moved to 16:45", "… 16:45, 3 guests told"; with mail chosen and none sent, "Dentist moved to 16:45. The
     * guests were not mailed.": the drop's words, by the same rule as [changed].
     */
    fun moved(
        title: String,
        to: String,
        answer: EventInstanceOut,
        mailChosen: Boolean,
    ): String {
        val told = answer.mailed?.count() ?: 0
        if (told > 0) return "$title moved to $to, ${EventQuestion.guests(told)} told"
        return if (mailChosen) "$title moved to $to. $NOT_MAILED" else "$title moved to $to"
    }

    /**
     * "Deleted: [what]", "Deleted and told 3 guests: [what]", read from who the server says it sent a cancellation to;
     * with no answer to read, from what the person chose. A delete names its event as an add does.
     */
    fun deleted(
        mailed: EventMailOut?,
        mailChosen: Boolean,
        guests: Int,
        what: String?,
    ): String {
        val told = mailed?.cancelled?.size ?: if (mailChosen) guests else 0
        val named = what?.let { ": $it" } ?: ""
        return when {
            told > 0 -> "Deleted and told ${EventQuestion.guests(told)}$named"
            mailChosen -> "Deleted$named. $NOT_MAILED"
            else -> "Deleted$named"
        }
    }

    /** A delete that did not happen, and what the person can do about it. */
    fun notDeleted(error: ApiError): String =
        if (error is ApiError.Transport) {
            "Not deleted: the server cannot be reached. Delete again when you are online."
        } else {
            "Not deleted: ${error.userMessage}"
        }

    /** An event kept on the phone until it can be sent, named as an add names it: "Saved on this phone, waiting for a connection: [what]". */
    fun queued(what: String): String = "$QUEUED: $what"
}

/** Everyone a write mailed, of any kind. */
fun EventMailOut.count(): Int = invited.size + updated.size + cancelled.size
