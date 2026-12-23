package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventSearchHitOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.api.listCalendars
import com.frederikberg.mailverdict.kit.api.searchEvents
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.net.ApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

/** One line of the "Events with Lena" section: its calendar's colour, the title, and when and where it is. */
data class PersonEventRow(
    val objectId: String,
    val recurrenceId: String?,
    val title: String,
    /** "Tomorrow, 12:30 · Pizzeria Roma". */
    val detail: String,
    /** `#rrggbb`. */
    val color: String,
)

/** What the events section shows: nothing yet, the server's failure, or the rows (empty: the section is left out). */
sealed interface PersonEvents {
    data object Loading : PersonEvents

    data object Failed : PersonEvents

    data class Loaded(
        val rows: List<PersonEventRow>,
    ) : PersonEvents

    companion object {
        const val SHOWN = 3

        /** Enough hits that three remain once cancelled, declined and hidden ones are left out. */
        const val SEARCH_LIMIT = 25

        /**
         * The next events where any of [addresses] is a guest or the organizer, read with the calendars for
         * their colours; a person without an address has none.
         */
        suspend fun load(
            api: ApiClient,
            addresses: List<String>,
            now: Instant,
            clock: CalendarClock,
        ): Loaded {
            val distinct = addresses.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
            if (distinct.isEmpty()) return Loaded(emptyList())
            return coroutineScope {
                val hits = async { api.searchEvents(distinct, clock.zone, SEARCH_LIMIT).hits }
                val calendars = async { api.listCalendars() }
                Loaded(rows(hits.await(), calendars.await(), now, clock))
            }
        }

        /**
         * The next events: not over, not cancelled, not declined, in a calendar on show, in the server's order
         * (nearest first), at most [SHOWN].
         */
        fun rows(
            hits: List<EventSearchHitOut>,
            calendars: List<CalendarResponse>,
            now: Instant,
            clock: CalendarClock,
        ): List<PersonEventRow> {
            val colors = calendars.associate { it.id to CalendarColor.resolve(it) }
            return hits
                .filter {
                    it.upcoming && it.status != "cancelled" && it.partstat != Partstat.Declined && !it.calendarHidden
                }.take(SHOWN)
                .map { hit ->
                    val place = hit.location?.trim().orEmpty()
                    val time = whenText(hit, now, clock)
                    PersonEventRow(
                        objectId = hit.objectId.lowercase(),
                        recurrenceId = hit.recurrenceId,
                        title = hit.summary.trim().ifEmpty { "(no title)" },
                        detail = if (place.isEmpty()) time else "$time · $place",
                        color = colors[hit.calendarId] ?: CalendarColor.paletteColor(hit.calendarId),
                    )
                }
        }

        /**
         * "Now, until 15:30" for an event under way; "Today, 12:30", "Tomorrow, 12:30", "Sat 26 Dec, 10:00" (the
         * year added when it is not this one); an all-day event its day alone, read as the UTC day it is stored as.
         */
        fun whenText(
            hit: EventSearchHitOut,
            now: Instant,
            clock: CalendarClock,
        ): String {
            val today = now.atZone(clock.zone).toLocalDate()
            val start = instant(hit.dtstart)
            val end = instant(hit.dtend)
            if (hit.allDay) {
                val day = start.atZone(ZoneOffset.UTC).toLocalDate()
                val lastDay = end.minusSeconds(1).atZone(ZoneOffset.UTC).toLocalDate()
                if (day > today) return "${dayWord(day, today, clock)}, all day"
                return if (lastDay > today) "Until ${dayWord(lastDay, today, clock)}" else "Today, all day"
            }
            if (start <= now && now < end) {
                val endDay = end.atZone(clock.zone).toLocalDate()
                val endText =
                    if (endDay == today) clock.time(end) else "${dayWord(endDay, today, clock)}, ${clock.time(end)}"
                return "Now, until $endText"
            }
            return "${dayWord(start.atZone(clock.zone).toLocalDate(), today, clock)}, ${clock.time(start)}"
        }

        private fun dayWord(
            day: LocalDate,
            today: LocalDate,
            clock: CalendarClock,
        ): String =
            when (day) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> clock.shortDay(day, today)
            }

        private fun instant(text: String): Instant =
            try {
                OffsetDateTime.parse(text).toInstant()
            } catch (_: DateTimeParseException) {
                Instant.parse(text)
            }
    }
}
