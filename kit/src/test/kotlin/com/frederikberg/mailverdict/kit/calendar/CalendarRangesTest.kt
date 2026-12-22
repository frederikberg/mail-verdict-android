package com.frederikberg.mailverdict.kit.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class CalendarRangesTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun runsTileTheMonthsAndNoneSpansMoreDaysThanTheServerTakes() {
        val start = YearMonth.of(2026, 11)
        for (count in 1..14) {
            val months = (0 until count).map { start.plusMonths(it.toLong()) }
            val runs = CalendarRanges.runs(months)
            assertEquals("$count months", months, runs.flatten())
            for (run in runs) {
                val (from, to) = CalendarRanges.span(run)
                assertTrue(
                    "$run is ${ChronoUnit.DAYS.between(from, to)} days",
                    ChronoUnit.DAYS.between(from, to) <= 100,
                )
            }
        }
        // The store's three-month range is one request.
        assertEquals(
            1,
            CalendarRanges.runs(listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1), YearMonth.of(2027, 2))).size,
        )
    }

    @Test
    fun aGapBetweenMonthsIsTwoRequests() {
        assertEquals(
            listOf(listOf(YearMonth.of(2026, 1)), listOf(YearMonth.of(2026, 3))),
            CalendarRanges.runs(listOf(YearMonth.of(2026, 3), YearMonth.of(2026, 1))),
        )
    }

    /** The months an answer is split into are the List's: by the phone's zone for a timed event, by UTC days for an all-day one. */
    @Test
    fun anAnswerGoesBackToEveryMonthItsEventsTouch() {
        val dec = YearMonth.of(2026, 12)
        val jan = YearMonth.of(2027, 1)
        val night = event("night", "2026-12-31T21:00:00Z", "2027-01-01T03:00:00Z")
        // 23:30 UTC on 31 December is already New Year in Berlin.
        val newYear = event("ny", "2026-12-31T23:30:00Z", "2027-01-01T00:30:00Z")
        val allDay = event("ad", "2027-01-01T00:00:00Z", "2027-01-02T00:00:00Z", allDay = true)

        val split = CalendarRanges.split(listOf(night, newYear, allDay), listOf(dec, jan), berlin)

        assertEquals(listOf("night"), split.getValue(dec).map { it.objectId })
        assertEquals(listOf("night", "ny", "ad"), split.getValue(jan).map { it.objectId })
    }
}
