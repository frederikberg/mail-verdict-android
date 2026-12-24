package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.HeldChange
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Times as the phone writes them: in its [zone], with its clock style, in the screen's one language. Day
 * and month names are English whatever the phone's region.
 */
class CalendarClock(
    val zone: ZoneId,
    val clock24: Boolean,
) {
    private val timeFormat = DateTimeFormatter.ofPattern(if (clock24) "HH:mm" else "h:mm a", Locale.ENGLISH)
    private val shortDayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val weekdayDayFormat = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)

    fun time(instant: Instant): String = timeFormat.format(instant.atZone(zone))

    fun wallTime(at: LocalDateTime): String = timeFormat.format(at)

    fun wallTime(at: LocalTime): String = timeFormat.format(at)

    /** "Tue 22 Dec", with the year when it is not [today]'s. */
    fun shortDay(
        day: LocalDate,
        today: LocalDate,
    ): String = shortDayFormat.format(day).let { if (day.year == today.year) it else "$it ${day.year}" }

    /** "Thu 24": a day whose month is said after it. */
    fun weekdayDay(day: LocalDate): String = weekdayDayFormat.format(day)

    /** The same clock in another zone. */
    fun inZone(other: ZoneId) = CalendarClock(other, clock24)
}

/** Why this phone will not show an event's reminders, as the phone's own check answers it; the page only says what it is told. */
enum class ReminderObstacle {
    /** Notifications are denied for the app in the system settings. */
    NotificationsOff,

    /** The person switched reminders off on this phone. */
    OffOnThisPhone,

    /** No working push: only what the phone already knows reminds. */
    NoPush,

    /** Android without exact alarms: a reminder may come some minutes late while the phone sleeps offline. */
    LateWithoutConnection,
}

/** What an event's page is about: an event the server has, or one made on this phone and still waiting. */
sealed interface EventPageSubject {
    data class Event(
        val event: EventInstanceOut,
    ) : EventPageSubject

    data class Queued(
        val entry: QueuedCreate,
    ) : EventPageSubject
}

/** Everything a page is built from. */
data class EventPageInput(
    val subject: EventPageSubject,
    val calendar: CalendarResponse?,
    /** Every calendar the person has, to name the calendar an overlapping event is in. */
    val calendars: List<CalendarResponse> = listOfNotNull(calendar),
    /** The address the event's calendar answers invitations as, lower-cased. */
    val ownAddress: String?,
    val now: Instant,
    val clock: CalendarClock,
    val showsDeclined: Boolean = false,
    /** When the copy shown was saved, set while the server cannot be reached. */
    val offlineCopySavedAt: Instant? = null,
    val reminderObstacle: ReminderObstacle? = null,
    /** When the copy shown was saved, while a read of the event failed for another reason than the server being unreachable. */
    val refreshFailedOverCopyAt: Instant? = null,
)

/**
 * What the event's page shows: worked out once from the event, its calendar, the person's part in it and
 * the moment, so the screen only draws it. Everything the person cannot do here is left out, or listed
 * disabled in the menu, rather than drawn as if it worked. The rules and their cases are the iPhone kit's
 * (`MVEventPage`), so the two phones draw one page alike.
 */
data class EventPage(
    val statusLines: List<StatusLine>,
    val calendar: CalendarChip?,
    val title: String,
    val struck: Boolean,
    /** "Today · 15:30 – 16:30", "Thu 24 – Sat 26 Dec". */
    val time: String,
    val pill: Pill?,
    /** "15:00 – 15:30 in Lisbon": the event's own zone, when its clock reads differently. */
    val otherZone: String?,
    val repeatSentence: String?,
    val actions: List<Action>,
    val place: Place?,
    val reminders: Reminders?,
    /** The organizer of someone else's event, under "Invited by". */
    val invitedBy: Person?,
    /** The person themself as the organizer of their own meeting, under "Organized by", apart from the guests the count line counts. */
    val organizedBy: Person? = null,
    /** "4 guests · 2 accepted, 1 tentative, 1 no answer". */
    val guestsLine: String?,
    val guests: List<Person>,
    val notes: List<EventNotes.Part>,
    val showsAsFree: Boolean,
    val menu: List<MenuEntry>,
    val answerBar: AnswerBar?,
    /** The event as text, for sharing. */
    val shareText: String,
    /** The day the event starts on where the person is: what "Show in calendar" opens. */
    val firstDay: LocalDate,
    /** Join is the filled button while the meeting is ahead or running, a plain one once it is over. */
    val joinIsProminent: Boolean = true,
    /**
     * This event or the whole series, where the reply confirmation's "Applies to" starts: the series an
     * invitation came for, this one when the page shows an occurrence that differs from it.
     */
    val answersWholeSeriesFirst: Boolean = true,
    /** Edit in the top bar: an event the person owns or organizes, in a calendar they can write. */
    val canEdit: Boolean = false,
) {
    /** The line under the answer bar: nothing once a status card says what became of the reply, except while an answer is on its way. */
    fun barStatus(status: AnswerStatus?): AnswerStatus? {
        if (statusLines.none { it.isAnswerCard }) return status
        return status?.takeIf { it.rowNote == "sending" }
    }

    /**
     * The page with the person's own row saying what became of their reply, as the line under the answer bar
     * does: "Accepted · not sent" rather than a bare "Accepted" while the organizer has not been told.
     */
    fun withReply(status: AnswerStatus?): EventPage {
        val note = status?.rowNote ?: return this
        return copy(
            guests =
                guests.map { guest ->
                    if (!guest.isSelf || guest.answer == null || guest.answer == Person.Answer.None) {
                        guest
                    } else {
                        guest.copy(replyNote = note, replyNoteWarns = status.waits)
                    }
                },
        )
    }

    /** A line about the event's state, at the top; [kind] fixes the order lines appear in. */
    data class StatusLine(
        val kind: Kind,
        val lead: String,
        val text: String? = null,
        val tone: Tone = Tone.Plain,
        val action: StatusAction? = null,
        val actionTitle: String? = null,
        /** A second action after the first, as its own link. */
        val secondAction: StatusAction? = null,
        val secondActionTitle: String? = null,
        /** The words of [lead] set in bold, where the lead is a sentence rather than a heading: the names of the events an invitation overlaps. */
        val emphasized: List<String> = emptyList(),
        /** The one card that speaks for the person's answer: the line under the bar then says nothing more about the reply. */
        val isAnswerCard: Boolean = false,
    ) {
        /** In the order of the design's catalogue. */
        enum class Kind {
            Offline,
            Cancelled,

            /** The organizer changed or cancelled this by mail, and the person has not confirmed it yet. */
            HeldByMail,
            OnThisPhoneOnly,
            CouldNotBeSaved,
            ChangeNotKept,
            AnswerNotSent,

            /** An invitation in a calendar no address is linked to: nothing here can answer it. */
            CannotAnswer,
            Overlap,
            Declined,
            Exception,
            ReadOnly,
        }

        enum class Tone { Plain, Warning, Failure }
    }

    sealed interface StatusAction {
        /** Let a refused event made on this phone go. */
        data class DiscardQueued(
            val uid: String,
        ) : StatusAction

        /** Open a refused event made on this phone in the form, as it was entered, to pick another calendar. */
        data class EditQueued(
            val uid: String,
        ) : StatusAction

        data object ShowDeclined : StatusAction

        data object HideDeclined : StatusAction

        /** The reply to the organizer once more, through its confirmation. */
        data object SendAgain : StatusAction

        /** The invitations list, with what the organizer's mail holds for this event in view. */
        data class OpenInvitations(
            val objectId: String,
        ) : StatusAction
    }

    data class CalendarChip(
        val name: String,
        val color: String,
        val readOnly: Boolean,
    )

    data class Pill(
        val text: String,
        val tone: Tone,
    ) {
        /** [Now] running, red; [Soon] later today, blue; [Plain] how far off or how long ago it ended. */
        enum class Tone { Now, Soon, Plain }
    }

    /** A button that hands the event to something else: a meeting, the maps app, the composer, the mail it came from, its own link. */
    sealed interface Action {
        val title: String

        data class Join(
            val url: String,
            override val title: String,
        ) : Action

        data class Directions(
            val mapsUri: String,
        ) : Action {
            override val title get() = "Directions"
        }

        data class MailGuests(
            val addresses: List<String>,
            val subject: String,
        ) : Action {
            override val title get() = "Mail guests"
        }

        data class SourceMail(
            val messageId: String,
            override val title: String,
        ) : Action

        data class OpenLink(
            val url: String,
            override val title: String,
        ) : Action
    }

    data class Place(
        val title: String,
        val detail: String?,
        /** A `geo:` address the phone's maps app opens on the place's text. */
        val mapsUri: String,
        /**
         * The place reads as somewhere to go: a second line, a house number such as "12" or "2a", or a part
         * after a comma that names no room ("Haus Overbach, Jülich"). Only then is there Directions, and does
         * the row open the maps app; a room alone ("Room Oslo") has nowhere to route to.
         */
        val routes: Boolean = false,
    )

    /** The reminders, one line each, and what keeps them from showing on this phone. */
    data class Reminders(
        val lines: List<String>,
        /** Under the lines: "You choose one when you answer", "From the invitation". */
        val note: String?,
        val obstacle: ObstacleLine?,
        /** "Change", or "Add" while there is none: the one button for the group, on an event the person may write; null where nothing can be changed. */
        val changeTitle: String? = null,
        /** A series' reminders are changed for the whole series, and the list says so. */
        val changesWholeSeries: Boolean = false,
    )

    data class ObstacleLine(
        val lead: String,
        val text: String?,
        /** Amber when something is wrong, grey for a choice the person made. */
        val isWarning: Boolean,
        /** What its link does; null where there is nothing the person can do there (late alarms). */
        val turnOn: TurnOn?,
    )

    /** What a reminder line's Turn on does. */
    enum class TurnOn {
        /** The system's notification settings for the app. */
        SystemSettings,

        /** This phone's Event reminders switch (asking for the system's permission where it was never asked). */
        ThisPhone,

        /** "Reminders from this calendar", on the server, for every device. */
        Calendar,

        /** This phone's notification settings in the app, which say why the server cannot reach it ("Details"). */
        PushSettings,
    }

    data class Person(
        val name: String,
        val subtitle: String?,
        val email: String,
        /** Null for the organizer, who attends by definition. */
        val answer: Answer?,
        /** The person reading the page. */
        val isSelf: Boolean = false,
        /** Beside the person's own answer: what became of their reply ("not sent", "sending"). */
        val replyNote: String? = null,
        /** The note waits for the person: amber. */
        val replyNoteWarns: Boolean = false,
    ) {
        /** What the avatar's initials come from: the address where the row says "You" for a name. */
        val avatarName: String get() = if (isSelf && name == YOU) email else name

        companion object {
            const val YOU = "You"
        }

        enum class Answer(
            val title: String,
        ) {
            Accepted("Accepted"),
            Tentative("Tentative"),
            Declined("Declined"),
            None("No answer"),
        }

        /** The name the person's page is opened with; none when only the address is known. */
        val shownName: String? get() = name.takeIf { it != email }
    }

    data class MenuEntry(
        val kind: Kind,
        val title: String,
        val isDestructive: Boolean = false,
        /** An entry whose action is not on the phone yet is listed, disabled. */
        val isEnabled: Boolean,
    ) {
        enum class Kind {
            Duplicate,
            ShowInCalendar,
            ShareAsText,
            Delete,
            MoveToCalendar,
            ShowAsFree,
            ShowAsBusy,
            RemoveFromCalendar,
        }
    }

    data class AnswerBar(
        /** Whom the answer goes out as. */
        val address: String,
        /** The answer given so far; null while none is. */
        val current: Partstat?,
        /** Who the answer tells: the organizer's name, else their address. */
        val organizer: String? = null,
    ) {
        /**
         * "Answer Mira Klein as sam@example.com": whom a tap tells, and as whom. Once an answer is on record,
         * "Change your answer to Mira Klein". Which events an answer is for is chosen in the confirmation, so the
         * bar never claims what an answer given covered.
         */
        val header: String
            get() =
                if (current != null) {
                    organizer?.let { "Change your answer to $it" } ?: "Change your answer as $address"
                } else {
                    organizer?.let { "Answer $it as $address" } ?: "Answer as $address"
                }
    }

    companion object {
        private const val NO_TITLE = "(no title)"

        fun build(input: EventPageInput): EventPage =
            when (val subject = input.subject) {
                is EventPageSubject.Event -> build(subject.event, input)
                is EventPageSubject.Queued -> build(subject.entry, input)
            }

        // An event the server has

        private fun build(
            event: EventInstanceOut,
            input: EventPageInput,
        ): EventPage {
            val look = EventLook.of(event)
            val clock = input.clock
            val writable = !event.readOnly && input.calendar?.readOnly != true
            val address = input.ownAddress
            val organizedBySelf = event.organizer?.let { address != null && it.email.lowercase() == address } ?: true
            val title = title(event.summary)
            val start = MailFormat.parseInstant(event.dtstart) ?: input.now
            val end = MailFormat.parseInstant(event.dtend) ?: start

            val lines = mutableListOf<StatusLine>()
            input.offlineCopySavedAt?.let { lines += offlineLine(it, input) }
            input.refreshFailedOverCopyAt?.let { lines += refreshFailedLine(it, input) }
            if (look.cancelled) {
                val by = event.organizer?.let { "Cancelled by ${name(it.cn, it.email)}." } ?: "Cancelled."
                val rest =
                    if (writable) {
                        "It stays in your calendar, crossed out, until you remove it."
                    } else {
                        "It stays in this read-only calendar, crossed out."
                    }
                lines += StatusLine(StatusLine.Kind.Cancelled, by, rest, StatusLine.Tone.Failure)
            }
            heldLine(event, look.cancelled)?.let { lines += it }
            val bar = answerBar(event, organizedBySelf, writable, address)
            // "Not told" and "not kept" about one answer are said as one card; alone, each keeps its own place.
            val answerCard = answerCard(event, look, bar != null, input)
            answerCard?.let { lines += it }
            if (event.syncError != null && answerCard == null) {
                lines +=
                    StatusLine(
                        StatusLine.Kind.ChangeNotKept,
                        "Your last change was not kept.",
                        "The calendar server kept another version, shown here; the change itself is not kept anywhere.",
                        StatusLine.Tone.Failure,
                    )
            }
            // Under an answer bar, the line beneath it says that the reply was not sent, with Send again.
            val answered = event.partstat?.let(::answerWord)
            if (look.replyNotSent && bar == null && answered != null) {
                lines +=
                    StatusLine(
                        StatusLine.Kind.AnswerNotSent,
                        "Your answer was not sent to the organizer.",
                        "It is recorded here as $answered.",
                        StatusLine.Tone.Warning,
                    )
            }
            // Someone else's invitation the server holds an answer state for, in a calendar no address answers
            // for: the bar cannot be offered, and the page says why instead of leaving it out.
            if (bar == null &&
                address == null &&
                writable &&
                !look.cancelled &&
                event.partstat != null &&
                event.organizer != null
            ) {
                lines +=
                    StatusLine(
                        StatusLine.Kind.CannotAnswer,
                        "No address is linked to this calendar:",
                        "invitations in it cannot be answered here. Links are set on the web, in Settings, Calendar.",
                    )
            }
            if (!look.cancelled) {
                OverlapSentence.text(event.overlaps.orEmpty(), input.calendars, input.now, clock)?.let {
                    lines +=
                        StatusLine(
                            StatusLine.Kind.Overlap,
                            it,
                            tone = StatusLine.Tone.Warning,
                            emphasized = event.overlaps.orEmpty().map { overlap -> title(overlap.summary) },
                        )
                }
            }
            if (look.presence == EventLook.Presence.Declined) lines += declinedLine(input.showsDeclined)
            // The phone cannot say how one occurrence differs; for a guest that is the organizer's business, so
            // only the person's own series says it.
            if (event.isException && organizedBySelf) {
                lines += StatusLine(StatusLine.Kind.Exception, "This one differs from the rest of the series.")
            }
            // A cancelled event's card already says the calendar is read-only, and the chip has the lock.
            if (!writable && !look.cancelled) {
                lines +=
                    StatusLine(
                        StatusLine.Kind.ReadOnly,
                        "This calendar is read-only: nothing in it can be changed from here.",
                    )
            }

            val meeting =
                if (look.cancelled) {
                    null
                } else {
                    EventLinks.meetingLink(listOf(event.location, event.description, event.url))
                        ?: callLink(event.location)
                }
            val place = place(event.location)
            val actions = mutableListOf<Action>()
            meeting?.let { actions += Action.Join(it.url, it.label) }
            if (place != null && place.routes && !look.cancelled) actions += Action.Directions(place.mapsUri)
            val others = event.attendees.map { it.email }.filter { it.lowercase() != address }
            if (organizedBySelf && others.isNotEmpty()) actions += Action.MailGuests(others, title)
            event.sourceMessageId?.let {
                actions += Action.SourceMail(it, if (organizedBySelf) "Original mail" else "Invitation mail")
            }
            openLink(event.url)?.let { actions += it }

            val (organizer, guests) = people(event, address, organizedBySelf)
            // Waiting for the person's answer, which the bar can give.
            val isInvitation = bar != null && event.partstat == Partstat.NeedsAction
            val time = time(start, end, event.allDay, input.now, clock)
            return EventPage(
                statusLines = lines.sortedBy { it.kind },
                calendar = input.calendar?.let { CalendarChip(it.displayName, CalendarColor.resolve(it), !writable) },
                title = title,
                struck = look.struck,
                time = time,
                pill = if (look.struck) null else pill(start, end, event.allDay, input.now, clock),
                otherZone = otherZone(event, start, end, clock),
                repeatSentence =
                    if (event.isRecurring) {
                        RecurrenceSentence.describe(
                            event.rrule,
                            start,
                            clock.zone,
                        )
                    } else {
                        null
                    },
                actions = actions,
                place = place,
                reminders = reminders(event, isInvitation, writable, input),
                invitedBy = organizer.takeIf { !organizedBySelf },
                organizedBy = organizer.takeIf { organizedBySelf },
                guestsLine = guestsLine(guests),
                guests = guests,
                notes = EventNotes.parts(event.description),
                showsAsFree = look.free,
                menu = menu(organizedBySelf, writable, look.free, look.cancelled),
                answerBar = bar,
                shareText = shareText(title, time, event.location, event.url),
                firstDay = firstDay(start, event.allDay, clock.zone),
                joinIsProminent = end > input.now,
                answersWholeSeriesFirst = !event.isException,
                canEdit = organizedBySelf && writable,
            )
        }

        // An event made on this phone

        private fun build(
            entry: QueuedCreate,
            input: EventPageInput,
        ): EventPage {
            val clock = input.clock
            val request = entry.request
            val title = title(request.summary)
            val line =
                if (entry.isWaiting) {
                    StatusLine(
                        StatusLine.Kind.OnThisPhoneOnly,
                        "On this phone only.",
                        "It is sent as soon as there is a connection.",
                    )
                } else {
                    // The server's reason as its own sentence: it may start with a calendar's name, which must keep
                    // its capital.
                    StatusLine(
                        StatusLine.Kind.CouldNotBeSaved,
                        "Could not be saved.",
                        "${sentence(
                            entry.refusal.orEmpty(),
                        )} It stays on this phone, as you entered it. Edit it to pick another calendar, or discard it.",
                        StatusLine.Tone.Failure,
                        StatusAction.EditQueued(entry.uid),
                        "Edit",
                        StatusAction.DiscardQueued(entry.uid),
                        "Discard",
                    )
                }
            val place = place(request.location)
            val today = input.now.atZone(clock.zone).toLocalDate()
            val reminderLines =
                request.reminders
                    .orEmpty()
                    .sortedByDescending { it.offsetMinutes ?: 0 }
                    .map { reminderText(it, clock, today, request.allDay) }
            val time = time(entry.start, entry.end, request.allDay, input.now, clock)
            return EventPage(
                statusLines = listOf(line),
                calendar = input.calendar?.let { CalendarChip(it.displayName, CalendarColor.resolve(it), it.readOnly) },
                title = title,
                struck = false,
                time = time,
                pill = pill(entry.start, entry.end, request.allDay, input.now, clock),
                otherZone = null,
                repeatSentence = RecurrenceSentence.describe(request.rrule, entry.start, clock.zone),
                actions = listOfNotNull(place?.takeIf { it.routes }?.let { Action.Directions(it.mapsUri) }),
                place = place,
                reminders = if (reminderLines.isEmpty()) null else Reminders(reminderLines, null, null),
                invitedBy = null,
                guestsLine = null,
                guests = emptyList(),
                notes = EventNotes.parts(request.description),
                showsAsFree = request.transparency == "transparent",
                menu =
                    listOf(
                        MenuEntry(MenuEntry.Kind.ShowInCalendar, "Show in calendar", isEnabled = true),
                        MenuEntry(MenuEntry.Kind.ShareAsText, "Share as text", isEnabled = true),
                    ),
                answerBar = null,
                shareText = shareText(title, time, request.location, null),
                firstDay = firstDay(entry.start, request.allDay, clock.zone),
            )
        }

        // Parts

        fun title(summary: String): String = summary.trim().ifEmpty { NO_TITLE }

        /** "This calendar is read-only." from the server's words, with or without their full stop. */
        private fun sentence(text: String): String = text.trim().let { if (it.endsWith(".")) it else "$it." }

        /** When a copy was saved, as the List's capsule says it: the time today, the day and time before. */
        private fun savedAt(
            saved: Instant,
            input: EventPageInput,
        ): String {
            val clock = input.clock
            val savedDay = saved.atZone(clock.zone).toLocalDate()
            val today = input.now.atZone(clock.zone).toLocalDate()
            return if (savedDay ==
                today
            ) {
                clock.time(saved)
            } else {
                "${clock.shortDay(savedDay, today)} ${clock.time(saved)}"
            }
        }

        /** The List's words for the same state: "Offline · saved 13:48". */
        private fun offlineLine(
            saved: Instant,
            input: EventPageInput,
        ) = StatusLine(StatusLine.Kind.Offline, "Offline · saved ${savedAt(saved, input)}")

        /** The List's words for a read that failed over a saved copy: "Could not refresh · copy from 13:48". */
        private fun refreshFailedLine(
            saved: Instant,
            input: EventPageInput,
        ) = StatusLine(StatusLine.Kind.Offline, "Could not refresh · copy from ${savedAt(saved, input)}")

        /**
         * The organizer's change or cancellation that waits in a mail for the person to confirm: the event shows as
         * it was, and a held cancellation does not remind. Said until the event is cancelled itself.
         */
        private fun heldLine(
            event: EventInstanceOut,
            cancelled: Boolean,
        ): StatusLine? {
            if (cancelled) return null
            val who = event.organizer?.let { name(it.cn, it.email) } ?: "The organizer"
            val text =
                when (event.heldChange) {
                    HeldChange.Change -> "The change is not applied yet; this is the event as it was."
                    HeldChange.Cancellation -> "The cancellation is not applied yet, and the event does not remind."
                    else -> return null
                }
            val verb = if (event.heldChange == HeldChange.Change) "changed" else "cancelled"
            return StatusLine(
                StatusLine.Kind.HeldByMail,
                "$who $verb this by mail.",
                text,
                StatusLine.Tone.Warning,
                action = StatusAction.OpenInvitations(event.objectId),
                actionTitle = "Invitations",
            )
        }

        /** "You declined." with where declined events are drawn, and the way to change that. */
        private fun declinedLine(showsDeclined: Boolean) =
            StatusLine(
                StatusLine.Kind.Declined,
                "You declined.",
                if (showsDeclined) {
                    "Declined events are shown in the calendar."
                } else {
                    "Declined events are hidden in the calendar."
                },
                action = if (showsDeclined) StatusAction.HideDeclined else StatusAction.ShowDeclined,
                actionTitle = if (showsDeclined) "Hide declined events" else "Show declined events",
            )

        /**
         * "You declined, but Ben Fischer has not been told.": the person's answer in one card when the reply was not
         * sent and the server did not keep a later change either; null otherwise, and each then has its own line.
         * Whether declined events are shown is information, not something that waits, so it keeps its own grey line.
         */
        private fun answerCard(
            event: EventInstanceOut,
            look: EventLook,
            hasBar: Boolean,
            input: EventPageInput,
        ): StatusLine? {
            val partstat = event.partstat
            if (!hasBar || partstat == null || partstat == Partstat.NeedsAction) return null
            if (!look.replyNotSent || event.syncError == null) return null
            val offline = input.offlineCopySavedAt != null
            val answered =
                when (partstat) {
                    Partstat.Declined -> "You declined"
                    Partstat.Accepted -> "You accepted"
                    else -> "You answered Tentative"
                }
            val organizer = event.organizer?.let(EventReplyConfirmation::name) ?: "the organizer"
            val sentences = mutableListOf<String>()
            if (offline) sentences += "Send it again once you are online."
            // The server says only that it kept another version, never which field: the sentence names what the
            // person can know, their last change, as the card without an answer does.
            sentences += "Your last change was not kept either: the calendar server kept another version, shown here."
            return StatusLine(
                StatusLine.Kind.AnswerNotSent,
                "$answered, but $organizer has not been told.",
                // One short line each, under the headline.
                sentences.joinToString("\n"),
                StatusLine.Tone.Warning,
                action = StatusAction.SendAgain.takeIf { !offline },
                actionTitle = "Send again".takeIf { !offline },
                isAnswerCard = true,
            )
        }

        fun firstDay(
            start: Instant,
            allDay: Boolean,
            zone: ZoneId,
        ): LocalDate =
            if (allDay) {
                CalendarTimeRules
                    .allDayDays(
                        start,
                        start,
                    ).first
            } else {
                start.atZone(zone).toLocalDate()
            }

        /**
         * "Today · 15:30 – 16:30", "Wed 23 Dec · 08:12 – 10:47", "Fri 25 Dec · 22:30 – Sat 26 Dec · 06:00",
         * "Thu 24 Dec · all-day", "Thu 24 – Sat 26 Dec".
         */
        fun time(
            start: Instant,
            end: Instant,
            allDay: Boolean,
            now: Instant,
            clock: CalendarClock,
        ): String {
            val today = now.atZone(clock.zone).toLocalDate()

            fun dayText(day: LocalDate) = if (day == today) "Today" else clock.shortDay(day, today)
            if (allDay) {
                val (first, last) = CalendarTimeRules.allDayDays(start, end)
                if (first == last) return "${dayText(first)} · all-day"
                val lastText = clock.shortDay(last, today)
                if (first.year == last.year && first.month == last.month && first != today) {
                    return "${clock.weekdayDay(first)} – $lastText"
                }
                return "${dayText(first)} – $lastText"
            }
            val from = start.atZone(clock.zone).toLocalDate()
            val lastInstant = if (end > start) end.minusMillis(1) else start
            if (lastInstant.atZone(clock.zone).toLocalDate() == from) {
                return "${dayText(from)} · ${clock.time(start)} – ${clock.time(end)}"
            }
            val to = end.atZone(clock.zone).toLocalDate()
            return "${dayText(from)} · ${clock.time(start)} – ${dayText(to)} · ${clock.time(end)}"
        }

        /**
         * Running: red, with the time left. Later today: blue, with the time until it starts. Ended today:
         * grey, how long ago. Another day: grey, how many days off. None on an all-day event today.
         */
        fun pill(
            start: Instant,
            end: Instant,
            allDay: Boolean,
            now: Instant,
            clock: CalendarClock,
        ): Pill? {
            val today = now.atZone(clock.zone).toLocalDate()
            val first = firstDay(start, allDay, clock.zone)

            // Rounded up, so a pill never says less is left than is.
            fun minutesUp(
                from: Instant,
                to: Instant,
            ) = ((to.toEpochMilli() - from.toEpochMilli() + 59_999L) / 60_000L).toInt()
            if (!allDay && start <= now && now < end) {
                CalendarRelativeText
                    .pill(
                        TodayMarks.Mark.Running(minutesUp(now, end)),
                    )?.let { return Pill(it, Pill.Tone.Now) }
            }
            if (first == today) {
                if (allDay) return null
                if (start > now) {
                    CalendarRelativeText
                        .pill(
                            TodayMarks.Mark.Next(minutesUp(now, start)),
                        )?.let { return Pill(it, Pill.Tone.Soon) }
                }
                val ago = maxOf(1, ((now.toEpochMilli() - end.toEpochMilli()) / 60_000L).toInt())
                return Pill("ended ${CalendarRelativeText.duration(ago)} ago", Pill.Tone.Plain)
            }
            if (allDay && end > now && start <= now) return null
            return Pill(CalendarRelativeText.dayHeader(ChronoUnit.DAYS.between(today, first).toInt()), Pill.Tone.Plain)
        }

        /**
         * Whether an event's zone names a place someone is in. UTC (and its aliases) is how many calendar clients store
         * a time, not where the event happens, so it is never said as one.
         */
        fun zoneNamesAPlace(identifier: String): Boolean =
            identifier.uppercase().removePrefix("ETC/") !in
                setOf("UTC", "UCT", "GMT", "GMT0", "GMT+0", "GMT-0", "Z", "ZULU", "UNIVERSAL", "GREENWICH")

        private fun otherZone(
            event: EventInstanceOut,
            start: Instant,
            end: Instant,
            clock: CalendarClock,
        ): String? {
            if (event.allDay) return null
            val id = event.tz?.takeIf(::zoneNamesAPlace) ?: return null
            val zone = runCatching { ZoneId.of(id) }.getOrNull() ?: return null
            val differs =
                zone.rules.getOffset(start) != clock.zone.rules.getOffset(start) ||
                    zone.rules.getOffset(end) != clock.zone.rules.getOffset(end)
            if (!differs) return null
            val there = clock.inZone(zone)
            val city = id.substringAfterLast('/').replace('_', ' ')
            return "${there.time(start)} – ${there.time(end)} in $city"
        }

        /** The first line is the place's name, the rest its address. A place that is only a link is a meeting, not somewhere to go. */
        fun place(location: String?): Place? {
            val lines =
                location
                    .orEmpty()
                    .lines()
                    .map(String::trim)
                    .filter(String::isNotEmpty)
            val first = lines.firstOrNull() ?: return null
            val onlyLinks =
                EventLinks.split(lines.joinToString(" ")).all { part ->
                    part is EventLinks.Part.Url || part is EventLinks.Part.Text && part.text.isBlank()
                }
            if (onlyLinks) return null
            val query = lines.joinToString(", ")
            val rest = lines.drop(1).joinToString(", ")
            return Place(
                first,
                rest.ifEmpty { null },
                "geo:0,0?q=" + URLEncoder.encode(query, "UTF-8").replace("+", "%20"),
                routes = lines.size > 1 || readsAsSomewhereToGo(first),
            )
        }

        /** Words that make a part of a place a spot inside a building rather than somewhere to go. */
        private val roomWords =
            Regex(
                """\b(room|rooms|floor|level|suite|wing|building|desk|raum|etage|stock|stockwerk|geb(ä|ae)ude|og|eg|ug)\b""",
                RegexOption.IGNORE_CASE,
            )

        private val houseNumber = Regex("""\b\d+[A-Za-z]?\b""")

        /**
         * One line of a place: a house number outside a room name ("Theaterstr. 12"), or a part after a comma
         * that names no room ("Haus Overbach, Jülich"). "Room 4", "Room Oslo" and "Room Kopenhagen, 3rd floor"
         * are rooms.
         */
        fun readsAsSomewhereToGo(line: String): Boolean {
            val parts = line.split(',').map(String::trim).filter(String::isNotEmpty)
            val head = parts.firstOrNull() ?: return false
            if (!roomWords.containsMatchIn(head) && houseNumber.containsMatchIn(head)) return true
            return parts.drop(1).any { !roomWords.containsMatchIn(it) }
        }

        /**
         * A place that is nothing but a link of a meeting service the phone does not name: the List calls it a
         * video call, so the page joins it rather than leaving the link unreachable.
         */
        private fun callLink(location: String?): EventLinks.MeetingLink? {
            if (location.isNullOrBlank() || place(location) != null) return null
            val url =
                EventLinks
                    .split(location)
                    .filterIsInstance<EventLinks.Part.Url>()
                    .firstOrNull()
                    ?.url ?: return null
            return EventLinks.MeetingLink(url, "Join video call")
        }

        /** "Open in ns.nl"; only an http or https link. */
        fun openLink(url: String?): Action.OpenLink? {
            if (url == null) return null
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return Action.OpenLink(url, "Open in ${host.removePrefix("www.")}")
        }

        /** One line each; on an event the person may write, one Change for the group (Add while there is none). */
        private fun reminders(
            event: EventInstanceOut,
            isInvitation: Boolean,
            writable: Boolean,
            input: EventPageInput,
        ): Reminders? {
            val today = input.now.atZone(input.clock.zone).toLocalDate()
            // An invitation not answered yet gets its reminder in the reply confirmation, which is where the page
            // says it is chosen: no Add or Change beside that sentence.
            val changeable = writable && event.status != "cancelled" && !isInvitation
            if (event.reminders.isEmpty()) {
                if (isInvitation) {
                    return Reminders(
                        listOf("No reminder yet"),
                        "You choose one when you answer",
                        null,
                        changesWholeSeries = event.isRecurring,
                    )
                }
                // A declined event reminds of nothing: an Add there offers what cannot happen.
                if (!changeable || event.partstat == Partstat.Declined) return null
                return Reminders(listOf("No reminder"), null, null, "Add", event.isRecurring)
            }
            val lines = event.reminders.map { reminderText(it, input.clock, today, event.allDay) }
            return Reminders(
                lines,
                if (isInvitation) "From the invitation" else null,
                obstacle(event, lines.size, input),
                if (changeable) "Change" else null,
                event.isRecurring,
            )
        }

        /** "15 min before", "1 day before", "At the start", "10 min after the start", "At 20 Dec, 18:00"; on an all-day event a day and a time, "On the day at 09:00". */
        fun reminderText(
            reminder: EventReminder,
            clock: CalendarClock,
            today: LocalDate,
            allDay: Boolean = false,
        ): String = ReminderPresets.text(reminder, allDay, clock, today)

        /** A reminder before the start in words; null for one after it. */
        fun offsetText(offsetMinutes: Int): String? {
            if (offsetMinutes > 0) return null
            val before = -offsetMinutes
            return when {
                before == 0 -> "At the start"
                before % (7 * 1440) == 0 ->
                    (before / (7 * 1440)).let {
                        if (it ==
                            1
                        ) {
                            "1 week before"
                        } else {
                            "$it weeks before"
                        }
                    }
                before % 1440 == 0 -> (before / 1440).let { if (it == 1) "1 day before" else "$it days before" }
                else -> "${CalendarRelativeText.duration(before)} before"
            }
        }

        /** What the phone's own check says first, else the calendar's switch; nothing for an occurrence that would not remind anyway. */
        private fun obstacle(
            event: EventInstanceOut,
            count: Int,
            input: EventPageInput,
        ): ObstacleLine? {
            if (event.status == "cancelled" || event.partstat == Partstat.Declined) return null
            return reminderLine(input.reminderObstacle, input.calendar, count)
        }

        /**
         * Why [count] reminders of an event in [calendar] will not ring on this phone, as the line every place that
         * lists a reminder shows under it (the event's page, the reply confirmation, the form, the quick sheet); null
         * when nothing keeps them from ringing. [inSheet]: the quick sheet and the reply confirmation, where a late
         * reminder can be done nothing about and the line would take the room of what is being entered, leave it out.
         */
        fun reminderLine(
            obstacle: ReminderObstacle?,
            calendar: CalendarResponse?,
            count: Int,
            inSheet: Boolean = false,
        ): ObstacleLine? {
            if (inSheet && obstacle == ReminderObstacle.NoPush) return null
            val them = if (count == 1) "the reminder" else "these reminders"
            return when (obstacle) {
                ReminderObstacle.NotificationsOff ->
                    ObstacleLine(
                        "This phone will not show $them:",
                        "notifications are off for MailVerdict in the phone's settings.",
                        isWarning = true,
                        turnOn = TurnOn.SystemSettings,
                    )
                ReminderObstacle.OffOnThisPhone ->
                    ObstacleLine(
                        "Reminders are off on this phone.",
                        null,
                        isWarning = false,
                        turnOn = TurnOn.ThisPhone,
                    )
                ReminderObstacle.NoPush ->
                    ObstacleLine(
                        "Reminders may come late on this phone:",
                        "the server cannot reach it.",
                        isWarning = true,
                        turnOn = TurnOn.PushSettings,
                    )
                ReminderObstacle.LateWithoutConnection ->
                    calendarOff(calendar) ?: ObstacleLine(
                        "Reminders may be some minutes late without a connection.",
                        null,
                        isWarning = false,
                        turnOn = null,
                    )
                null -> calendarOff(calendar)
            }
        }

        /** The calendar's own switch, said where the phone has nothing to say first. */
        private fun calendarOff(calendar: CalendarResponse?): ObstacleLine? {
            if (calendar == null || calendar.notifyReminders != false) return null
            return ObstacleLine(
                "Reminders are off for the ${calendar.displayName} calendar.",
                null,
                isWarning = false,
                turnOn = TurnOn.Calendar,
            )
        }

        private fun answerWord(partstat: Partstat): String? =
            when (partstat) {
                Partstat.Accepted -> "Accepted"
                Partstat.Tentative -> "Tentative"
                Partstat.Declined -> "Declined"
                else -> null
            }

        fun answer(partstat: Partstat): Person.Answer =
            when (partstat) {
                Partstat.Accepted -> Person.Answer.Accepted
                Partstat.Tentative -> Person.Answer.Tentative
                Partstat.Declined -> Person.Answer.Declined
                else -> Person.Answer.None
            }

        private fun name(
            cn: String?,
            email: String,
        ): String = cn?.trim()?.takeIf { it.isNotEmpty() } ?: email

        /**
         * The organizer, apart from everyone else as guests: under "Invited by" on someone else's event, under
         * "Organized by" on the person's own meeting, so the count over the guests counts every row it heads.
         */
        private fun people(
            event: EventInstanceOut,
            address: String?,
            organizedBySelf: Boolean,
        ): Pair<Person?, List<Person>> {
            val answers = mutableMapOf<String, Partstat>()
            for (attendee in event.attendees) answers.putIfAbsent(attendee.email.lowercase(), attendee.partstat)

            // The organizer attends by definition: their row carries no answer, so the first answer on an
            // invitation is never theirs, and they are not counted among the guests.
            fun person(
                email: String,
                cn: String?,
                isOrganizer: Boolean,
            ): Person {
                val isSelf = email.lowercase() == address
                var shown = name(cn, email)
                // The organizer stands under a heading of their own ("Invited by", "Organized by"), which says the role.
                val subtitle = mutableListOf<String>()
                if (isSelf && shown == email) {
                    // No name on the invitation: "You" over the address, never the address twice.
                    shown = Person.YOU
                    if (!isOrganizer) subtitle += email
                } else if (isSelf) {
                    subtitle += Person.YOU
                    if (!isOrganizer) subtitle += email
                } else if (shown != email) {
                    subtitle += email
                }
                return Person(
                    shown,
                    subtitle.joinToString(" · ").ifEmpty { null },
                    email,
                    if (isOrganizer) null else answers[email.lowercase()]?.let(::answer),
                    isSelf = isSelf,
                )
            }
            val organizerEmail = event.organizer?.email?.lowercase()
            val organizer = event.organizer?.let { person(it.email, it.cn, isOrganizer = true) }
            // The person themself first among the guests, where they look for their own answer.
            val invited = event.attendees.filter { it.email.lowercase() != organizerEmail }
            val others =
                (
                    invited.filter {
                        it.email.lowercase() == address
                    } + invited.filter { it.email.lowercase() != address }
                ).map { person(it.email, it.cn, isOrganizer = false) }
            if (event.attendees.isEmpty() && organizedBySelf) return null to emptyList()
            return organizer to others
        }

        /** Counts exactly the rows it heads that carry an answer. */
        fun guestsLine(guests: List<Person>): String? {
            val answered = guests.mapNotNull { it.answer }
            if (answered.isEmpty()) return null
            val parts =
                Person.Answer.entries.mapNotNull { kind ->
                    val count = answered.count { it == kind }
                    if (count == 0) null else "$count ${kind.title.lowercase()}"
                }
            val noun = if (answered.size == 1) "1 guest" else "${answered.size} guests"
            return "$noun · ${parts.joinToString(", ")}"
        }

        /** What the menu can do on this phone; Remove waits for its own write. */
        private val available =
            setOf(
                MenuEntry.Kind.Duplicate,
                MenuEntry.Kind.Delete,
                MenuEntry.Kind.ShowInCalendar,
                MenuEntry.Kind.ShareAsText,
                MenuEntry.Kind.MoveToCalendar,
                MenuEntry.Kind.ShowAsFree,
                MenuEntry.Kind.ShowAsBusy,
            )

        private fun menu(
            organizedBySelf: Boolean,
            writable: Boolean,
            free: Boolean,
            cancelled: Boolean,
        ): List<MenuEntry> {
            fun entry(
                kind: MenuEntry.Kind,
                title: String,
                destructive: Boolean = false,
            ) = MenuEntry(
                kind,
                title,
                destructive,
                isEnabled = kind in available,
            )
            val common =
                listOf(
                    entry(MenuEntry.Kind.ShowInCalendar, "Show in calendar"),
                    entry(MenuEntry.Kind.ShareAsText, "Share as text"),
                )
            if (!writable) return common
            if (organizedBySelf) {
                return listOf(entry(MenuEntry.Kind.Duplicate, "Duplicate")) + common +
                    entry(MenuEntry.Kind.Delete, "Delete event", destructive = true)
            }
            val entries =
                mutableListOf(
                    entry(MenuEntry.Kind.MoveToCalendar, "Move to another calendar"),
                    if (free) {
                        entry(
                            MenuEntry.Kind.ShowAsBusy,
                            "Show as Busy",
                        )
                    } else {
                        entry(MenuEntry.Kind.ShowAsFree, "Show as Free")
                    },
                )
            entries += common
            if (cancelled) {
                entries +=
                    entry(MenuEntry.Kind.RemoveFromCalendar, "Remove from calendar", destructive = true)
            }
            // An action not on the phone yet is left out rather than shown greyed without a word.
            return entries.filter { it.isEnabled }
        }

        private fun answerBar(
            event: EventInstanceOut,
            organizedBySelf: Boolean,
            writable: Boolean,
            address: String?,
        ): AnswerBar? {
            val partstat = event.partstat ?: return null
            if (organizedBySelf || !writable || event.status == "cancelled" || address == null) return null
            return AnswerBar(
                address,
                partstat.takeIf { it != Partstat.NeedsAction },
                event.organizer?.let { name(it.cn, it.email) },
            )
        }

        fun shareText(
            title: String,
            time: String,
            place: String?,
            link: String?,
        ): String {
            val placeText =
                place
                    ?.lines()
                    ?.map(String::trim)
                    ?.filter(String::isNotEmpty)
                    ?.joinToString(", ")
            return listOfNotNull(title, time, placeText, link).filter(String::isNotEmpty).joinToString("\n")
        }
    }
}

/** An event's notes cut into plain runs and the parts a person can tap: web links, mail addresses and phone numbers. */
object EventNotes {
    sealed interface Part {
        data class Text(
            val text: String,
        ) : Part

        /** [url] is what opens: the link itself, `mailto:` or `tel:`. */
        data class Link(
            val text: String,
            val url: String,
        ) : Part
    }

    private val mail = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    /** Starts with + or 0, so dates and times never read as a number to call. */
    private val phone = Regex("""(?<![\w+])(?:\+|0)[0-9][0-9 ()/\-]{5,}[0-9]""")

    fun parts(text: String?): List<Part> {
        if (text.isNullOrBlank()) return emptyList()
        return EventLinks.split(text).flatMap { part ->
            when (part) {
                is EventLinks.Part.Url -> listOf(Part.Link(part.url, part.url))
                is EventLinks.Part.Text -> detect(part.text)
            }
        }
    }

    private fun detect(text: String): List<Part> {
        val found = mutableListOf<Pair<IntRange, String>>()
        for (match in mail.findAll(text)) found += match.range to "mailto:${match.value}"
        for (match in phone.findAll(text)) {
            if (found.any { it.first.first <= match.range.last && match.range.first <= it.first.last }) continue
            val digits = match.value.filter(Char::isDigit)
            if (digits.length < 7) continue
            found += match.range to "tel:${if (match.value.startsWith("+")) "+" else ""}$digits"
        }
        val parts = mutableListOf<Part>()
        var last = 0
        for ((range, url) in found.sortedBy { it.first.first }) {
            if (range.first > last) parts += Part.Text(text.substring(last, range.first))
            parts += Part.Link(text.substring(range.first, range.last + 1), url)
            last = range.last + 1
        }
        if (last < text.length) parts += Part.Text(text.substring(last))
        return parts
    }
}
