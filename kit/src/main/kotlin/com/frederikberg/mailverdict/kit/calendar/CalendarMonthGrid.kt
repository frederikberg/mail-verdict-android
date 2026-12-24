package com.frederikberg.mailverdict.kit.calendar

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * The month view's rows: one per week, every row the same height, over a fixed range of weeks two hundred years wide
 * around the week the view was opened in. Nothing is ever inserted above the reader, and a week's position is its
 * index times the row height.
 */
data class CalendarMonthIndex(
    val firstDayOfWeek: DayOfWeek,
    /** The first day of week 0. */
    val firstWeekStart: LocalDate,
) {
    val weekCount: Int get() = 2 * WEEKS_EACH_WAY + 1

    /** The row holding [day], kept inside the range. */
    fun week(day: LocalDate): Int =
        (ChronoUnit.DAYS.between(firstWeekStart, weekStart(day, firstDayOfWeek)) / 7).toInt().coerceIn(0, weekCount - 1)

    fun weekStart(week: Int): LocalDate = firstWeekStart.plusWeeks(week.toLong())

    companion object {
        /** Weeks either way of the anchor week. */
        const val WEEKS_EACH_WAY = 5200

        fun around(
            day: LocalDate,
            firstDayOfWeek: DayOfWeek,
        ) = CalendarMonthIndex(firstDayOfWeek, weekStart(day, firstDayOfWeek).minusWeeks(WEEKS_EACH_WAY.toLong()))

        fun weekStart(
            day: LocalDate,
            firstDayOfWeek: DayOfWeek,
        ): LocalDate = day.minusDays(((day.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())
    }
}

data class CalendarMonthDay(
    val day: LocalDate,
    val isToday: Boolean,
    val isSelected: Boolean,
    /** Outside the month in view: drawn grey. */
    val isOtherMonth: Boolean,
    /** Its month is not known yet: never drawn as a free day. */
    val isNotKnown: Boolean,
    /** "+3": events of this day that do not fit the row. */
    val more: Int,
    /** How many events the day holds, as its spoken label counts them. */
    val count: Int,
)

/**
 * An event in a week row: a filled bar across its days for an event over more than one day; a tinted chip with its
 * title for one that stays on one day, an all-day event of a single day included (drawn as the grids draw it), or a
 * timed event shorter than a day, on the day it starts.
 */
data class CalendarMonthItem(
    val key: EventKey,
    val startColumn: Int,
    val endColumn: Int,
    val lane: Int,
    val title: String,
    val color: String,
    val filled: Boolean,
    val style: CalendarBlockStyle,
    val struck: Boolean,
    /** The event continues before this week or after it. */
    val continuesBefore: Boolean,
    val continuesAfter: Boolean,
)

data class CalendarMonthWeek(
    val index: Int,
    val start: LocalDate,
    val days: List<CalendarMonthDay>,
    val items: List<CalendarMonthItem>,
) {
    companion object {
        const val LANES = 4
    }
}

object CalendarMonthBuilder {
    /**
     * The week [index], with [focus] the month in view (its days in ink, the rest grey), its events in up to [lanes]
     * lanes and the rest counted per day.
     */
    fun week(
        index: Int,
        monthIndex: CalendarMonthIndex,
        focus: YearMonth,
        input: CalendarGridInput,
        lanes: Int = CalendarMonthWeek.LANES,
    ): CalendarMonthWeek {
        val start = monthIndex.weekStart(index)
        val weekDays = (0L until 7L).map { start.plusDays(it) }
        val today = input.today
        val spans = LinkedHashMap<EventKey, CalendarGridLayout.SpanItem>()
        val countPerDay = mutableMapOf<LocalDate, Int>()
        for (day in weekDays) {
            if (YearMonth.from(day) !in input.knownMonths) continue
            for (entry in input.days[day].orEmpty()) {
                val key = entry.occurrence.key
                if (!input.draws(key)) continue
                // A timed event shorter than a day is a chip on the day it starts, also when it runs past midnight:
                // a bar across two days would read as two days taken.
                val short =
                    !entry.occurrence.allDay &&
                        Duration.between(entry.occurrence.start, entry.occurrence.end) < Duration.ofDays(1)
                val lastDay = if (short) entry.firstDay else entry.lastDay
                if (day > lastDay) continue
                countPerDay.merge(day, 1, Int::plus)
                if (key in spans) continue
                spans[key] =
                    CalendarGridLayout.SpanItem(
                        key,
                        entry.firstDay,
                        lastDay,
                        entry.occurrence.allDay,
                        if (entry.firstDay == day) entry.startMinute else 0,
                    )
            }
        }
        val placed = CalendarGridLayout.lanes(spans.values.toList(), start, start.plusDays(6), lanes)
        val items =
            spans.values
                .mapNotNull { span -> placed.lanes[span.key]?.let { item(span, it, start, input) } }
                .sortedWith(compareBy({ it.lane }, { it.startColumn }, { it.key }))
        val days =
            weekDays.map { day ->
                CalendarMonthDay(
                    day = day,
                    isToday = day == today,
                    isSelected = day == input.selectedDay,
                    isOtherMonth = YearMonth.from(day) != focus,
                    isNotKnown = YearMonth.from(day) !in input.knownMonths,
                    more = placed.hiddenPerDay[day] ?: 0,
                    count = countPerDay[day] ?: 0,
                )
            }
        return CalendarMonthWeek(index, start, days, items)
    }

    private fun item(
        span: CalendarGridLayout.SpanItem,
        lane: Int,
        weekStart: LocalDate,
        input: CalendarGridInput,
    ): CalendarMonthItem? {
        val weekEnd = weekStart.plusDays(6)
        val queued = span.key in input.queued
        val instance = input.events[span.key] ?: input.queued[span.key]?.instance() ?: return null
        val look = EventLook.of(instance)
        return CalendarMonthItem(
            key = span.key,
            startColumn = ChronoUnit.DAYS.between(weekStart, maxOf(span.firstDay, weekStart)).toInt(),
            endColumn = ChronoUnit.DAYS.between(weekStart, minOf(span.lastDay, weekEnd)).toInt(),
            lane = lane,
            title = instance.summary,
            color =
                input.calendars[instance.calendarId]?.let(CalendarColor::resolve)
                    ?: CalendarColor.paletteColor(instance.calendarId),
            filled = span.firstDay != span.lastDay,
            style = CalendarBlockStyle.of(look, queued),
            struck = !queued && look.struck,
            continuesBefore = span.firstDay < weekStart,
            continuesAfter = span.lastDay > weekEnd,
        )
    }

    /** The months a run of week rows touches: what the month view asks the store to read. */
    fun months(
        weeks: IntRange,
        monthIndex: CalendarMonthIndex,
    ): Set<YearMonth> {
        val end = monthIndex.weekStart(weeks.last).plusDays(6)
        return generateSequence(YearMonth.from(monthIndex.weekStart(weeks.first))) { it.plusMonths(1) }
            .takeWhile { it <= YearMonth.from(end) }
            .toSet()
    }

    /** The month a row stands for: the month that holds most of its seven days, which is the month of its fourth. */
    fun monthOfWeek(
        week: Int,
        monthIndex: CalendarMonthIndex,
    ): YearMonth = YearMonth.from(monthIndex.weekStart(week).plusDays(3))

    /**
     * The month the view names and greys the rest against. On opening and after a jump that is the month of the day
     * opened ([held]), so the day just opened is never drawn as another month's; once the reader's own finger moves the
     * view, the month of the row a third down what is visible.
     */
    fun monthInView(
        firstVisibleWeek: Int,
        visibleRows: Int,
        held: YearMonth?,
        monthIndex: CalendarMonthIndex,
    ): YearMonth {
        if (held != null) return held
        val middle = (maxOf(firstVisibleWeek, 0) + maxOf(visibleRows / 3, 1)).coerceAtMost(monthIndex.weekCount - 1)
        return monthOfWeek(middle, monthIndex)
    }
}
