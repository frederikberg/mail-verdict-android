package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.api.MAX_RANGE_DAYS
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** How months the store wants become event-list requests over spans of days, and how an answer goes back to its months. */
object CalendarRanges {
    /**
     * [months] as runs of consecutive months, each run one request: a gap starts a new run, and so does a
     * month that would take a run past the server's longest span.
     */
    fun runs(months: Collection<YearMonth>): List<List<YearMonth>> {
        val runs = mutableListOf<MutableList<YearMonth>>()
        for (month in months.distinct().sorted()) {
            val run = runs.lastOrNull()
            val fits =
                run != null &&
                    run.last().plusMonths(1) == month &&
                    ChronoUnit.DAYS.between(run.first().atDay(1), month.plusMonths(1).atDay(1)) <= MAX_RANGE_DAYS
            if (fits) run!! += month else runs += mutableListOf(month)
        }
        return runs
    }

    /** The first day of [run] and the day after its last: the span one request asks for. */
    fun span(run: List<YearMonth>): Pair<LocalDate, LocalDate> =
        run.first().atDay(1) to run.last().plusMonths(1).atDay(1)

    /**
     * Each of [months] with the [events] that touch one of its days, as the List places them: a timed event
     * by [zone], an all-day one by its UTC days. An event crossing a month edge is in both months.
     */
    fun split(
        events: List<EventInstanceOut>,
        months: Collection<YearMonth>,
        zone: ZoneId,
    ): Map<YearMonth, List<EventInstanceOut>> {
        val byMonth = months.associateWith { mutableListOf<EventInstanceOut>() }
        for (event in events) {
            val occurrence = CalendarOccurrence.of(event) ?: continue
            val touched =
                CalendarDays
                    .bucket(listOf(occurrence), zone)
                    .keys
                    .map { YearMonth.from(it) }
                    .toSet()
            for (month in touched) byMonth[month]?.add(event)
        }
        return byMonth
    }
}
