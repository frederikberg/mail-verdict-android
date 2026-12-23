package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.EventSearchHitOut
import com.frederikberg.mailverdict.contract.EventSearchMatchOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** "Events with Lena" on a person's page; the cases are the iPhone kit's `PersonEventsTests`. */
class PersonEventsTest {
    /** Monday 21 December 2026, 14:02 UTC. */
    private val now = Instant.ofEpochSecond(1_797_861_720)
    private val clock = CalendarClock(ZoneOffset.UTC, clock24 = true)
    private var n = 0

    private fun hit(
        summary: String,
        hoursFromNow: Double,
        minutes: Long = 60,
        place: String? = null,
        upcoming: Boolean = true,
        status: String = "confirmed",
        partstat: Partstat? = Partstat.Accepted,
        hidden: Boolean = false,
    ): EventSearchHitOut {
        val start = now.plusSeconds((hoursFromNow * 3600).toLong())
        return EventSearchHitOut(
            objectId = "e${n++}",
            calendarId = "c",
            uid = "u$n",
            summary = summary,
            dtstart = start.toString(),
            dtend = start.plusSeconds(minutes * 60).toString(),
            tz = "UTC",
            allDay = false,
            location = place,
            status = status,
            isRecurring = false,
            partstat = partstat,
            upcoming = upcoming,
            calendarHidden = hidden,
            match = EventSearchMatchOut("guest", "Lena <lena@example.com>"),
        )
    }

    @Test
    fun thePageListsTheNextEventsWithThePersonAndNothingTheyWillNotAttend() {
        val hits =
            listOf(
                hit("Lunch", 22.5, place = "Pizzeria Roma"),
                hit("Cancelled call", 23.0, status = "cancelled"),
                hit("Declined drinks", 24.0, partstat = Partstat.Declined),
                hit("In a hidden calendar", 25.0, hidden = true),
                hit("Climbing", 116.0, place = "Kletterhalle Aachen"),
                hit("Design review", 200.0),
                hit("Fourth one", 300.0),
                hit("Last week", -150.0, upcoming = false),
            )

        val rows = PersonEvents.rows(hits, emptyList(), now, clock)

        assertEquals(listOf("Lunch", "Climbing", "Design review"), rows.map { it.title })
        assertEquals("Tomorrow, 12:32 · Pizzeria Roma", rows[0].detail)
        assertEquals("Sat 26 Dec, 10:02 · Kletterhalle Aachen", rows[1].detail)
    }

    @Test
    fun anEventUnderWayAndAnAllDayEventSayWhenTheyAre() {
        assertEquals("Now, until 14:17", PersonEvents.whenText(hit("Standup", -0.25, minutes = 30), now, clock))
        val trip =
            hit("Trip", 0.0).copy(
                dtstart = "2026-12-22T00:00:00+00:00",
                dtend = "2026-12-24T00:00:00+00:00",
                tz = null,
                allDay = true,
            )
        assertEquals("Tomorrow, all day", PersonEvents.whenText(trip, now, clock))
        val underWay = trip.copy(dtstart = "2026-12-20T00:00:00+00:00")
        assertEquals("Until Wed 23 Dec", PersonEvents.whenText(underWay, now, clock))
        val nextYear = hit("Fair", 24.0 * 30)
        assertEquals("Wed 20 Jan 2027, 14:02", PersonEvents.whenText(nextYear, now, clock))
    }
}
