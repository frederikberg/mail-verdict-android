package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventSearchHitOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.Instant

/** Text with the searched words marked: pieces in order, each marked or not. */
data class MarkedText(
    val pieces: List<Piece>,
) {
    data class Piece(
        val text: String,
        val marked: Boolean,
    )

    val plain: String get() = pieces.joinToString("") { it.text }

    operator fun plus(tail: String) = MarkedText(pieces + Piece(tail, false))

    companion object {
        /** [text] with every occurrence of [query] marked, ignoring case and accents. */
        fun marking(
            query: String,
            text: String,
        ): MarkedText {
            val needle = EventSearchStore.fold(query.trim())
            if (needle.isEmpty()) return MarkedText(listOf(Piece(text, false)))
            val folded = EventSearchStore.fold(text)
            val pieces = mutableListOf<Piece>()
            var from = 0
            while (true) {
                val at = folded.indexOf(needle, from)
                if (at < 0) break
                if (at > from) pieces += Piece(text.substring(from, at), false)
                pieces += Piece(text.substring(at, at + needle.length), true)
                from = at + needle.length
            }
            if (from < text.length) pieces += Piece(text.substring(from), false)
            return MarkedText(pieces)
        }
    }
}

/** One hit as the result list draws it: the date column, the calendar's bar, the marked title, and the lines under it. */
data class EventSearchRow(
    val key: EventKey,
    /** "Today", "Tomorrow", "Thu 17 Jun": the weekday is half of "when was it". */
    val dayText: String,
    /** The time, "all-day", or the year when it is not this one. */
    val secondText: String,
    val color: String,
    val title: MarkedText,
    val details: List<Detail>,
    /** "in 58 min", "Now · 28 min left": only for an event today. */
    val pill: EventPage.Pill?,
    /** Over: drawn dimmed. */
    val isPast: Boolean,
    /** Cancelled, or declined by the person: struck through. */
    val isStruck: Boolean,
    /** In a calendar hidden from the List: the row says so. */
    val inHiddenCalendar: Boolean,
    /** The calendar's name, which the row names when it is hidden. */
    val calendarName: String? = null,
) {
    enum class Symbol { Repeat, Notes, Person, Place, Calendar }

    data class Detail(
        val symbol: Symbol,
        val text: MarkedText,
    )
}

data class EventSearchSections(
    val upcoming: List<EventSearchRow> = emptyList(),
    val past: List<EventSearchRow> = emptyList(),
)

/** The search results' rows and words: the iPhone kit's `MVEventSearchList`. */
object EventSearchList {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun sections(
        hits: List<EventSearchHitOut>,
        query: String,
        calendars: List<CalendarResponse>,
        now: Instant,
        clock: CalendarClock,
    ): EventSearchSections {
        val colors =
            calendars.associate { it.id to CalendarColor.resolve(it) } + (BirthdayCalendar.ID to BirthdayCalendar.COLOR)
        val names = calendars.associate { it.id to it.displayName } + (BirthdayCalendar.ID to BirthdayCalendar.NAME)
        val rows =
            hits.map { hit ->
                hit to row(hit, query, colors[hit.calendarId], now, clock).copy(calendarName = names[hit.calendarId])
            }
        return EventSearchSections(
            rows
                .filter {
                    it.first.upcoming
                }.map { it.second },
            rows.filterNot { it.first.upcoming }.map { it.second },
        )
    }

    /** "Upcoming · 2"; the number only once every hit is read ([EventSearchStore.State.isComplete]). */
    fun header(
        title: String,
        count: Int,
        complete: Boolean,
    ) = if (complete) "$title · $count" else title

    fun row(
        hit: EventSearchHitOut,
        query: String,
        color: String?,
        now: Instant,
        clock: CalendarClock,
    ): EventSearchRow {
        val start = MailFormat.parseInstant(hit.dtstart) ?: now
        val end = MailFormat.parseInstant(hit.dtend) ?: start
        val today = now.atZone(clock.zone).toLocalDate()
        val day = EventPage.firstDay(start, hit.allDay, clock.zone)
        val otherYear = day.year != today.year
        val dayText =
            when (day) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                today.minusDays(1) -> "Yesterday"
                else -> "${weekdays[day.dayOfWeek.value - 1]} ${day.dayOfMonth} ${months[day.monthValue - 1]}"
            }
        val time = if (hit.allDay) "all-day" else clock.time(start)
        val details = mutableListOf<EventSearchRow.Detail>()
        // A series says how often in a few words, on one short line: the whole sentence (weekdays, its end) is on the
        // event's page.
        if (hit.isRecurring) {
            RecurrenceSentence.short(hit.rrule)?.let {
                details += EventSearchRow.Detail(EventSearchRow.Symbol.Repeat, MarkedText.marking("", it))
            }
        }
        when (hit.match.field) {
            "notes" ->
                details +=
                    EventSearchRow.Detail(EventSearchRow.Symbol.Notes, MarkedText.marking(query, hit.match.text))
            "guest" ->
                details +=
                    EventSearchRow.Detail(
                        EventSearchRow.Symbol.Person,
                        MarkedText.marking(query, "guest: ${hit.match.text}"),
                    )
            "organizer" ->
                details +=
                    EventSearchRow.Detail(
                        EventSearchRow.Symbol.Person,
                        MarkedText.marking(query, "organizer: ${hit.match.text}"),
                    )
            else ->
                hit.location
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { place ->
                        details +=
                            EventSearchRow.Detail(
                                EventSearchRow.Symbol.Place,
                                MarkedText.marking(query, place.lines().first()),
                            )
                    }
        }
        // Away from this year the date column's second line carries the year; the time then ends the first detail
        // line, or is the line, under the calendar's symbol: a clock would read as a reminder.
        if (otherYear && !hit.allDay) {
            if (details.isNotEmpty()) {
                details[0] = details[0].copy(text = details[0].text + " · $time")
            } else {
                details += EventSearchRow.Detail(EventSearchRow.Symbol.Calendar, MarkedText.marking("", time))
            }
        }
        val pill =
            if (day == today && !hit.allDay) {
                EventPage.pill(start, end, false, now, clock)?.takeIf { it.tone != EventPage.Pill.Tone.Plain }
            } else {
                null
            }
        return EventSearchRow(
            key = EventKey(hit.objectId.lowercase(), hit.recurrenceId),
            dayText = dayText,
            secondText = if (otherYear) "${day.year}" else time,
            color = color ?: CalendarColor.palette[0],
            title = MarkedText.marking(query, EventPage.title(hit.summary)),
            details = details,
            pill = pill,
            isPast = !hit.upcoming,
            isStruck = hit.status.equals("cancelled", ignoreCase = true) || hit.partstat == Partstat.Declined,
            inHiddenCalendar = hit.calendarHidden,
        )
    }
}
