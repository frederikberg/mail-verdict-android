package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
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
)

/**
 * What the event's page shows: worked out once from the event, its calendar, the person's part in it and
 * the moment, so the screen only draws it. Everything the person cannot do here is left out, or listed
 * disabled in the menu, rather than drawn as if it worked.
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
) {
    /** A line about the event's state, at the top; [kind] fixes the order lines appear in. */
    data class StatusLine(
        val kind: Kind,
        val lead: String,
        val text: String? = null,
        val tone: Tone = Tone.Plain,
        val action: StatusAction? = null,
        val actionTitle: String? = null,
    ) {
        /** In the order of the design's catalogue. */
        enum class Kind {
            Offline,
            Cancelled,
            OnThisPhoneOnly,
            CouldNotBeSaved,
            ChangeNotKept,
            AnswerNotSent,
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

        data object ShowDeclined : StatusAction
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
    )

    /** The reminders, one line each, and what keeps them from showing on this phone. */
    data class Reminders(
        val lines: List<String>,
        /** Under the lines: "You choose one when you answer", "From the invitation". */
        val note: String?,
        val obstacle: ObstacleLine?,
    )

    data class ObstacleLine(
        val lead: String,
        val text: String?,
        /** Amber when something is wrong, grey for a choice the person made. */
        val isWarning: Boolean,
        /** Its Turn on opens the system's settings for the app. */
        val opensSystemSettings: Boolean,
    )

    data class Person(
        val name: String,
        val subtitle: String?,
        val email: String,
        /** Null for an organizer the guest list does not name. */
        val answer: Answer?,
    ) {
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
        /** An occurrence of a series: answer this event or the whole series. */
        val offersSeriesChoice: Boolean,
    )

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
            if (event.syncError != null) {
                lines +=
                    StatusLine(
                        StatusLine.Kind.ChangeNotKept,
                        "Your last change was not kept.",
                        "The calendar server stored a different version, shown here.",
                        StatusLine.Tone.Failure,
                    )
            }
            val answered = event.partstat?.let(::answerWord)
            if (look.replyNotSent && answered != null) {
                lines +=
                    StatusLine(
                        StatusLine.Kind.AnswerNotSent,
                        "Your answer was not sent to the organizer.",
                        "It is recorded here as $answered.",
                        StatusLine.Tone.Warning,
                    )
            }
            overlapLine(event, start, input)?.let { lines += it }
            if (look.presence == EventLook.Presence.Declined) {
                lines +=
                    if (input.showsDeclined) {
                        StatusLine(StatusLine.Kind.Declined, "You declined.")
                    } else {
                        StatusLine(
                            StatusLine.Kind.Declined,
                            "You declined.",
                            "Declined events are hidden in the calendar.",
                            action = StatusAction.ShowDeclined,
                            actionTitle = "Show declined events",
                        )
                    }
            }
            if (event.isException) {
                lines += StatusLine(StatusLine.Kind.Exception, "This one differs from the rest of the series.")
            }
            if (!writable) {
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
            if (place != null && !look.cancelled) actions += Action.Directions(place.mapsUri)
            val others = event.attendees.map { it.email }.filter { it.lowercase() != address }
            if (organizedBySelf && others.isNotEmpty()) actions += Action.MailGuests(others, title)
            event.sourceMessageId?.let {
                actions += Action.SourceMail(it, if (organizedBySelf) "Original mail" else "Invitation mail")
            }
            openLink(event.url)?.let { actions += it }

            val (invitedBy, guests) = people(event, address, organizedBySelf)
            val isInvitation = !organizedBySelf && event.partstat == Partstat.NeedsAction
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
                reminders = reminders(event, isInvitation, input),
                invitedBy = invitedBy,
                guestsLine = guestsLine(guests),
                guests = guests,
                notes = EventNotes.parts(event.description),
                showsAsFree = look.free,
                menu = menu(organizedBySelf, writable, look.free, look.cancelled),
                answerBar = answerBar(event, organizedBySelf, writable, address),
                shareText = shareText(title, time, event.location, event.url),
                firstDay = firstDay(start, event.allDay, clock.zone),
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
                    StatusLine(
                        StatusLine.Kind.CouldNotBeSaved,
                        "Could not be saved: ${midSentence(entry.refusal.orEmpty().trimEnd('.'))}.",
                        "What you entered is kept on this phone.",
                        StatusLine.Tone.Failure,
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
                    .map { reminderText(it, clock, today) }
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
                actions = listOfNotNull(place?.let { Action.Directions(it.mapsUri) }),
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

        /** The server's own sentence, read on after a colon: "This calendar is read-only" without its capital, an acronym kept. */
        private fun midSentence(text: String): String =
            if (text.getOrNull(1)?.isLowerCase() == true) text.replaceFirstChar { it.lowercaseChar() } else text

        private fun offlineLine(
            saved: Instant,
            input: EventPageInput,
        ): StatusLine {
            val clock = input.clock
            val savedDay = saved.atZone(clock.zone).toLocalDate()
            val today = input.now.atZone(clock.zone).toLocalDate()
            val at =
                if (savedDay ==
                    today
                ) {
                    clock.time(saved)
                } else {
                    "${clock.shortDay(savedDay, today)}, ${clock.time(saved)}"
                }
            return StatusLine(StatusLine.Kind.Offline, "Offline.", "Showing the copy saved at $at.")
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

        private fun otherZone(
            event: EventInstanceOut,
            start: Instant,
            end: Instant,
            clock: CalendarClock,
        ): String? {
            if (event.allDay) return null
            val id = event.tz ?: return null
            val zone = runCatching { ZoneId.of(id) }.getOrNull() ?: return null
            val differs =
                zone.rules.getOffset(start) != clock.zone.rules.getOffset(start) ||
                    zone.rules.getOffset(end) != clock.zone.rules.getOffset(end)
            if (!differs) return null
            val there = clock.inZone(zone)
            val city = id.substringAfterLast('/').replace('_', ' ')
            return "${there.time(start)} – ${there.time(end)} in $city"
        }

        /**
         * "Overlaps Dentist, 15:00 – 15:45 in Personal.": what the server found this undecided invitation
         * overlaps, the first by name and the others after it. Nothing on a cancelled event.
         */
        private fun overlapLine(
            event: EventInstanceOut,
            eventStart: Instant,
            input: EventPageInput,
        ): StatusLine? {
            val overlaps = event.overlaps.orEmpty()
            if (overlaps.isEmpty() || event.status == "cancelled") return null
            val clock = input.clock
            val today = input.now.atZone(clock.zone).toLocalDate()
            val eventDay = eventStart.atZone(clock.zone).toLocalDate()
            val texts =
                overlaps.map { overlap ->
                    val start = MailFormat.parseInstant(overlap.start)
                    val end = MailFormat.parseInstant(overlap.end) ?: start
                    val day = start?.atZone(clock.zone)?.toLocalDate()
                    val times =
                        if (start == null || end == null) {
                            null
                        } else if (day == eventDay) {
                            "${clock.time(start)} – ${clock.time(end)}"
                        } else {
                            "${clock.shortDay(day!!, today)} · ${clock.time(start)} – ${clock.time(end)}"
                        }
                    val calendar = input.calendars.firstOrNull { it.id == overlap.calendarId }?.displayName
                    title(overlap.summary) to listOfNotNull(times, calendar?.let { "in $it" }).joinToString(" ")
                }
            val (firstTitle, firstWhere) = texts.first()
            val rest =
                texts.drop(1).joinToString("") { (title, where) ->
                    "; and $title" +
                        if (where.isEmpty()) "" else ", $where"
                }
            return StatusLine(
                StatusLine.Kind.Overlap,
                "Overlaps $firstTitle" + if (firstWhere.isEmpty()) "" else ",",
                "$firstWhere$rest.".trimStart(),
                StatusLine.Tone.Warning,
            )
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
            )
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

        private fun reminders(
            event: EventInstanceOut,
            isInvitation: Boolean,
            input: EventPageInput,
        ): Reminders? {
            val today = input.now.atZone(input.clock.zone).toLocalDate()
            if (event.reminders.isEmpty()) {
                if (!isInvitation || event.status == "cancelled") return null
                return Reminders(listOf("No reminder yet"), "You choose one when you answer", null)
            }
            val lines = event.reminders.map { reminderText(it, input.clock, today) }
            return Reminders(
                lines,
                if (isInvitation) "From the invitation" else null,
                obstacle(event, lines.size, input),
            )
        }

        /** "15 min before", "1 day before", "At the start", "10 min after the start", "At 20 Dec, 18:00". */
        fun reminderText(
            reminder: EventReminder,
            clock: CalendarClock,
            today: LocalDate,
        ): String {
            MailFormat.parseInstant(reminder.at)?.let { at ->
                val day = at.atZone(clock.zone).toLocalDate()
                val date = clock.shortDay(day, today).substringAfter(' ')
                return "At $date, ${clock.time(at)}"
            }
            val offset = reminder.offsetMinutes ?: 0
            return offsetText(offset) ?: "${CalendarRelativeText.duration(offset)} after the start"
        }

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
            val them = if (count == 1) "the reminder" else "these reminders"
            return when (input.reminderObstacle) {
                ReminderObstacle.NotificationsOff ->
                    ObstacleLine(
                        "This phone will not show $them:",
                        "notifications are off for MailVerdict in the phone's settings.",
                        isWarning = true,
                        opensSystemSettings = true,
                    )
                ReminderObstacle.OffOnThisPhone ->
                    ObstacleLine(
                        "Reminders are off on this phone.",
                        null,
                        isWarning = false,
                        opensSystemSettings = false,
                    )
                ReminderObstacle.NoPush ->
                    ObstacleLine(
                        "Only reminders this phone already knows will show;",
                        "changes made elsewhere may arrive late.",
                        isWarning = true,
                        opensSystemSettings = false,
                    )
                null -> {
                    val calendar = input.calendar ?: return null
                    if (calendar.notifyReminders != false) return null
                    ObstacleLine(
                        "Reminders are off for the ${calendar.displayName} calendar.",
                        null,
                        isWarning = false,
                        opensSystemSettings = false,
                    )
                }
            }
        }

        private fun answerWord(partstat: Partstat): String? =
            when (partstat) {
                Partstat.Accepted -> "Accepted"
                Partstat.Tentative -> "Tentative"
                Partstat.Declined -> "Declined"
                else -> null
            }

        private fun answer(partstat: Partstat): Person.Answer =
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

        /** The organizer of someone else's event under "Invited by"; everyone else as guests. On the person's own event the organizer heads the guests. */
        private fun people(
            event: EventInstanceOut,
            address: String?,
            organizedBySelf: Boolean,
        ): Pair<Person?, List<Person>> {
            val answers = mutableMapOf<String, Partstat>()
            for (attendee in event.attendees) answers.putIfAbsent(attendee.email.lowercase(), attendee.partstat)

            fun person(
                email: String,
                cn: String?,
                isOrganizer: Boolean,
            ): Person {
                val isSelf = email.lowercase() == address
                val shown = name(cn, email)
                val subtitle = mutableListOf<String>()
                if (isOrganizer) subtitle += "Organizer"
                if (isSelf) {
                    subtitle += if (isOrganizer) "you" else "You"
                    if (!isOrganizer) subtitle += email
                } else if (shown != email) {
                    subtitle += email
                }
                return Person(
                    shown,
                    subtitle.joinToString(" · ").ifEmpty { null },
                    email,
                    answers[email.lowercase()]?.let(::answer),
                )
            }
            val organizerEmail = event.organizer?.email?.lowercase()
            val organizer = event.organizer?.let { person(it.email, it.cn, isOrganizer = true) }
            val others =
                event.attendees
                    .filter { it.email.lowercase() != organizerEmail }
                    .map { person(it.email, it.cn, isOrganizer = false) }
            if (event.attendees.isEmpty() && organizedBySelf) return null to emptyList()
            if (organizedBySelf) return null to (listOfNotNull(organizer) + others)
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
                isEnabled = kind == MenuEntry.Kind.ShowInCalendar || kind == MenuEntry.Kind.ShareAsText,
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
            return entries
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
                event.isRecurring && event.recurrenceId != null,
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
