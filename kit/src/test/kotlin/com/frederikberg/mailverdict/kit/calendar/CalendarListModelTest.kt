package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** What the List draws from a state: the three day states, which events at all, and how. */
class CalendarListModelTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val now = Instant.parse("2026-12-21T13:02:00Z")
    private val dec = YearMonth.of(2026, 12)

    private fun state(
        vararg events: EventInstanceOut,
        months: Map<YearMonth, MonthStatus> = mapOf(dec to MonthStatus.Loaded(0, false, false)),
        calendars: List<CalendarResponse> = listOf(calendar("cal-1")),
        online: Boolean = true,
        selected: LocalDate = today,
    ) = CalendarState(
        CalendarWindow(today),
        selectedDay = selected,
        openedOn = today,
        months = months,
        events = mapOf(dec to events.toList()),
        calendars = calendars,
        ownAddresses = setOf("alex@example.com"),
        online = online,
    )

    private fun model(state: CalendarState) = CalendarListModel.of(state, now, BERLIN, today)

    private fun eventRows(state: CalendarState) = model(state).rows.filterIsInstance<CalendarRow.Event>()

    @Test
    fun aDayIsShownWithItsEventsAsFreeOrNotAtAllButNeverFreeWhenNotKnown() {
        val state =
            state(
                event("e1", "2026-12-22T08:00:00Z", "2026-12-22T09:00:00Z"),
                selected = LocalDate.of(2026, 12, 27),
                months =
                    mapOf(
                        dec to MonthStatus.Loaded(0, false, false),
                        YearMonth.of(2027, 1) to MonthStatus.Loading,
                    ),
            )
        val rows = model(state).rows

        assertTrue(CalendarRow.FreeDay(today, isToday = true) in rows)
        assertTrue(CalendarRow.FreeDay(LocalDate.of(2026, 12, 27), isToday = false) in rows)
        assertTrue(rows.none { it is CalendarRow.FreeDay && it.day == LocalDate.of(2026, 12, 23) })
        assertTrue(CalendarRow.MonthUnknown(YearMonth.of(2027, 1), CalendarRow.MonthUnknown.Reason.Loading) in rows)
        assertTrue(model(state).isKnown(LocalDate.of(2026, 12, 23)))
        assertFalse(model(state).isKnown(LocalDate.of(2027, 1, 2)))
    }

    @Test
    fun aMonthNotKnownSaysWhyFailedOnlineAndNotSavedOffline() {
        val failed = mapOf(dec to MonthStatus.Failed("Bad gateway", 502))
        assertEquals(
            CalendarRow.MonthUnknown.Reason.Failed("Bad gateway"),
            model(
                state(months = failed),
            ).rows.filterIsInstance<CalendarRow.MonthUnknown>().first { it.month == dec }.reason,
        )
        assertEquals(
            CalendarRow.MonthUnknown.Reason.NotSaved,
            model(state(months = failed, online = false))
                .rows
                .filterIsInstance<CalendarRow.MonthUnknown>()
                .first { dec.atDay(1) in it }
                .reason,
        )
    }

    @Test
    fun offlineTheMonthsNotSavedInARowAreOneRowWhileLoadingMonthsStayApart() {
        val offline =
            model(state(online = false)).rows.filterIsInstance<CalendarRow.MonthUnknown>().map {
                it.month to it.through
            }
        assertEquals(
            listOf(YearMonth.of(2024, 12) to YearMonth.of(2026, 11), YearMonth.of(2027, 1) to YearMonth.of(2028, 12)),
            offline,
        )

        val online = model(state()).rows.filterIsInstance<CalendarRow.MonthUnknown>()
        assertEquals(48, online.size)
        assertTrue(online.all { it.month == it.through })
    }

    @Test
    fun ownCancelledOccurrencesAndDeclinedEventsAndHiddenCalendarsAreNotDrawn() {
        val state =
            state(
                event("own-cancelled", "2026-12-22T08:00:00Z", "2026-12-22T09:00:00Z", status = "cancelled"),
                event(
                    "mine-cancelled",
                    "2026-12-22T10:00:00Z",
                    "2026-12-22T11:00:00Z",
                    status = "cancelled",
                    organizer = "alex@example.com",
                ),
                event(
                    "theirs-cancelled",
                    "2026-12-22T12:00:00Z",
                    "2026-12-22T13:00:00Z",
                    status = "cancelled",
                    organizer = "olga@example.com",
                ),
                event(
                    "declined",
                    "2026-12-22T14:00:00Z",
                    "2026-12-22T15:00:00Z",
                    partstat = Partstat.Declined,
                    organizer = "olga@example.com",
                ),
                event("hidden", "2026-12-22T16:00:00Z", "2026-12-22T17:00:00Z", calendar = "cal-2"),
                calendars = listOf(calendar("cal-1"), calendar("cal-2", visible = false)),
            )

        assertEquals(listOf("theirs-cancelled"), eventRows(state).map { it.event.objectId })
        val kept =
            CalendarListModel.of(
                state,
                now,
                BERLIN,
                today,
                keepDeclined = setOf(EventKey("declined", null)),
            )
        assertTrue(kept.rows.any { it is CalendarRow.Event && it.event.objectId == "declined" && it.look.struck })
        assertEquals(
            2,
            CalendarListModel
                .of(state, now, BERLIN, today, showDeclined = true)
                .rows
                .count { it is CalendarRow.Event },
        )
    }

    @Test
    fun todaysRowsCarryTheNowLineAndOnePillEach() {
        val rows =
            model(
                state(
                    event("past", "2026-12-21T08:00:00Z", "2026-12-21T08:15:00Z"),
                    event("running", "2026-12-21T12:30:00Z", "2026-12-21T13:30:00Z"),
                    event("next", "2026-12-21T14:00:00Z", "2026-12-21T14:45:00Z"),
                    event(
                        "invite",
                        "2026-12-21T14:30:00Z",
                        "2026-12-21T15:30:00Z",
                        partstat = Partstat.NeedsAction,
                        organizer = "mira@example.com",
                    ),
                    event("later", "2026-12-21T17:00:00Z", "2026-12-21T19:00:00Z"),
                ),
            ).rows

        val order =
            rows.mapNotNull {
                (it as? CalendarRow.Event)?.event?.objectId
                    ?: (it as? CalendarRow.NowLine)?.let { "now" }
            }
        assertEquals(listOf("past", "running", "now", "next", "invite", "later"), order)
        val byId = rows.filterIsInstance<CalendarRow.Event>().associateBy { it.event.objectId }
        assertTrue(byId.getValue("past").finished)
        assertEquals(EventPill.Running(28), byId.getValue("running").pill)
        assertEquals(EventPill.Next(58), byId.getValue("next").pill)
        assertEquals(EventPill.Answer, byId.getValue("invite").pill)
        assertEquals(EventDetail.InvitedBy("Mira"), byId.getValue("invite").detail)
        assertEquals(null, byId.getValue("later").pill)
    }

    @Test
    fun theSecondLineSaysWhatMattersMost() {
        fun detail(event: EventInstanceOut) = EventDetail.of(event, EventLook.of(event))
        val base = event("e", "2026-12-22T08:00:00Z", "2026-12-22T09:00:00Z")

        assertEquals(EventDetail.VideoCall, detail(base.copy(location = "https://meet.google.com/abc-defg-hij")))
        assertEquals(EventDetail.VideoCall, detail(base.copy(description = "Join: https://acme.zoom.us/j/1")))
        assertEquals(EventDetail.Place("Room 4"), detail(base.copy(location = " Room 4 ")))
        assertEquals(EventDetail.Free, detail(base.copy(transparency = "transparent")))
        assertEquals(
            EventDetail.CancelledBy("Ada"),
            detail(
                base.copy(status = "cancelled", location = "Room 4", organizer = EventOrganizerOut("ada@x.org", "Ada")),
            ),
        )
    }

    @Test
    fun theLookFollowsTheWebsRules() {
        val base = event("e", "2026-12-22T08:00:00Z", "2026-12-22T09:00:00Z", organizer = "olga@example.com")
        assertEquals(EventLook.Presence.Hollow, EventLook.of(base.copy(partstat = Partstat.NeedsAction)).presence)
        // Without an organizer the person is the organizer: no answer is owed.
        assertEquals(
            EventLook.Presence.Solid,
            EventLook.of(base.copy(organizer = null, partstat = Partstat.NeedsAction)).presence,
        )
        assertEquals(EventLook.Presence.Hatched, EventLook.of(base.copy(partstat = Partstat.Tentative)).presence)
        assertTrue(EventLook.of(base.copy(partstat = Partstat.Declined)).struck)
        assertTrue(EventLook.of(base.copy(status = "cancelled")).struck)
        assertFalse(EventLook.of(base.copy(status = "cancelled", partstat = Partstat.NeedsAction)).needsAnswer)

        val dead = OwnReplyOut(Partstat.Accepted, "o1", "dead", updatedAt = "2026-12-20T10:00:00Z")
        assertTrue(EventLook.of(base.copy(partstat = Partstat.Accepted, ownReply = dead)).replyNotSent)
        assertFalse(EventLook.of(base.copy(partstat = Partstat.NeedsAction, ownReply = dead)).replyNotSent)
        assertFalse(
            EventLook
                .of(
                    base.copy(partstat = Partstat.Accepted, ownReply = dead.copy(outboxStatus = "sent")),
                ).replyNotSent,
        )
    }

    @Test
    fun theStripKnowsUpToThreeColoursADay() {
        val state =
            state(
                event("a", "2026-12-23T08:00:00Z", "2026-12-23T09:00:00Z", calendar = "c1"),
                event("b", "2026-12-23T10:00:00Z", "2026-12-23T11:00:00Z", calendar = "c2"),
                event("c", "2026-12-23T12:00:00Z", "2026-12-23T13:00:00Z", calendar = "c3"),
                event("d", "2026-12-23T14:00:00Z", "2026-12-23T15:00:00Z", calendar = "c4"),
                event("e", "2026-12-23T15:00:00Z", "2026-12-23T16:00:00Z", calendar = "c1"),
                event(
                    "s",
                    "2026-12-28T08:00:00Z",
                    "2026-12-28T09:00:00Z",
                    recurrenceId = "1",
                    partstat = Partstat.NeedsAction,
                    organizer = "olga@example.com",
                ),
                event(
                    "s",
                    "2027-01-04T08:00:00Z",
                    "2027-01-04T09:00:00Z",
                    recurrenceId = "2",
                    partstat = Partstat.NeedsAction,
                    organizer = "olga@example.com",
                ),
                calendars =
                    listOf(
                        calendar("c1", color = "#111111"),
                        calendar("c2", color = "#222222"),
                        calendar("c3", color = "#333333"),
                        calendar("c4", color = "#444444"),
                    ),
            )

        assertEquals(listOf("#111111", "#222222", "#333333"), model(state).dayColors[LocalDate.of(2026, 12, 23)])
    }

    @Test
    fun anEventCrossingMidnightIsListedOnEveryDayItTouchesUnderOneIdentityPerDay() {
        val rows =
            eventRows(state(event("night", "2026-12-22T21:30:00Z", "2026-12-24T01:00:00Z", summary = "Night train")))

        assertEquals(
            listOf(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 24)),
            rows.map { it.day },
        )
        assertEquals(3, rows.map { it.key }.toSet().size)
        assertEquals(CalendarDayEntry.Segment.Continues(2, 3), rows[1].entry.segment)
    }

    @Test
    fun aMonthTheServerCouldNotFinishSaysSoUnderItsNameAndItsFreeDaysAreNotCalledFree() {
        val jan = YearMonth.of(2027, 1)
        val feb = YearMonth.of(2027, 2)
        val rows =
            model(
                state(
                    event("a", "2026-12-22T08:00:00Z", "2026-12-22T09:00:00Z"),
                    months =
                        mapOf(
                            dec to MonthStatus.Loaded(0, true, false),
                            jan to MonthStatus.Loaded(0, true, false),
                            feb to MonthStatus.Loaded(0, false, false),
                        ),
                ),
            ).rows
        val keys = rows.map { it.key }

        // December has listed days: its line follows its name, before its first day.
        val december = keys.indexOf("month:2026-12")
        assertEquals("truncated:2026-12", keys[december + 1])
        assertEquals("day:2026-12-21", keys[december + 2])
        // Today is free in a month that may miss events: nothing is known, not "nothing planned".
        assertEquals(
            CalendarRow.FreeDay(today, isToday = true, unfinished = true),
            rows.first { it.key == "free:$today" },
        )
        // January lists no day at all, yet its name and its line stand where January is, before February.
        val january = keys.indexOf("month:2027-01")
        assertEquals("truncated:2027-01", keys[january + 1])
        assertTrue("January's line before anything of February", january + 1 < keys.indexOf("unknown:2027-03"))
        assertTrue(rows.none { it is CalendarRow.Truncated && it.month == feb })
        assertEquals(rows.size, keys.toSet().size)
    }

    @Test
    fun aFreeDayInAFinishedMonthIsFree() {
        val rows = model(state()).rows
        assertEquals(
            CalendarRow.FreeDay(today, isToday = true, unfinished = false),
            rows.first {
                it.key ==
                    "free:$today"
            },
        )
        assertTrue(rows.none { it is CalendarRow.Truncated })
    }

    @Test
    fun everyRowKeyIsUniqueAcrossTheWholeWindow() {
        val rows =
            model(
                state(
                    event("a", "2026-12-21T08:00:00Z", "2026-12-21T09:00:00Z"),
                    event("b", "2026-12-21T14:00:00Z", "2026-12-21T15:00:00Z"),
                    event("c", "2026-12-24T00:00:00Z", "2026-12-27T00:00:00Z", allDay = true),
                ),
            ).rows

        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        assertTrue(rows.first() == CalendarRow.Edge(atStart = true) && rows.last() == CalendarRow.Edge(atStart = false))
    }
}
