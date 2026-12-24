package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * One event instance's identity: the object plus, for an occurrence of a series, its recurrence id.
 * The object id alone is shared by every occurrence of a series, and a month listing returns an event
 * that crosses a month edge in both months, so this pair is what tells two rows apart and what makes
 * the same row from two months one.
 */
data class EventKey(
    val objectId: String,
    val recurrenceId: String?,
) : Comparable<EventKey> {
    override fun compareTo(
        other: EventKey,
    ): Int = compareValuesBy(this, other, { it.objectId }, { it.recurrenceId.orEmpty() })

    override fun toString(): String = recurrenceId?.let { "$objectId|$it" } ?: objectId

    companion object {
        fun of(event: EventInstanceOut): EventKey = EventKey(event.objectId.lowercase(), event.recurrenceId)
    }
}

/** What the day logic needs of an event instance. */
data class CalendarOccurrence(
    val key: EventKey,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean,
) {
    companion object {
        /** Null when the server's times cannot be read. */
        fun of(event: EventInstanceOut): CalendarOccurrence? {
            val start = MailFormat.parseInstant(event.dtstart) ?: return null
            val end = MailFormat.parseInstant(event.dtend) ?: return null
            return CalendarOccurrence(EventKey.of(event), start, end, event.allDay)
        }
    }
}

/** An event's part on one day. */
data class CalendarDayEntry(
    val occurrence: CalendarOccurrence,
    val day: LocalDate,
    val segment: Segment,
    /** The first and last day the event touches. */
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    /**
     * Where this day's part starts and ends, in wall-clock minutes from this day's midnight (0 to
     * 1440): what a time grid draws.
     */
    val startMinute: Int,
    val endMinute: Int,
) {
    sealed interface Segment {
        /** Drawn with the all-day rows: above a grid, at the top of a day in the List. */
        val isAllDayRow: Boolean

        /** Starts and ends this day. */
        data object Timed : Segment {
            override val isAllDayRow = false
        }

        /** A timed event's first day; it runs past midnight. */
        data object Starts : Segment {
            override val isAllDayRow = false
        }

        /** A whole day between a timed event's first and last day: day [index] of [count]. */
        data class Continues(
            val index: Int,
            val count: Int,
        ) : Segment {
            override val isAllDayRow = true
        }

        /** A timed event's last day. */
        data object Ends : Segment {
            override val isAllDayRow = false
        }

        /** Day [index] of an all-day event's [count] days. */
        data class AllDay(
            val index: Int,
            val count: Int,
        ) : Segment {
            override val isAllDayRow = true
        }
    }
}

/**
 * The rows of the List view: a month name where the month changes, each day with its events, a free
 * day only when it is today or the selected day, and one row for a month that is not loaded. A day of
 * a month not loaded is never listed, not even today: not known is not free.
 */
sealed interface CalendarListItem {
    data class Month(
        val month: YearMonth,
    ) : CalendarListItem

    data class Day(
        val day: LocalDate,
        val fromToday: Int,
        val isEmpty: Boolean,
    ) : CalendarListItem

    data class Entry(
        val entry: CalendarDayEntry,
    ) : CalendarListItem

    data class NotLoaded(
        val month: YearMonth,
    ) : CalendarListItem
}

/**
 * The marks on today's rows: finished rows dimmed, the running one's time left, the next one's time
 * until it starts, and where the now line goes.
 */
data class TodayMarks(
    val marks: Map<EventKey, Mark>,
    /** The index among today's entries the now line is drawn before. */
    val nowLineIndex: Int,
) {
    sealed interface Mark {
        data object Finished : Mark

        data class Running(
            val minutesLeft: Int,
        ) : Mark

        data class Next(
            val minutesUntil: Int,
        ) : Mark
    }
}

object CalendarDays {
    /**
     * Every event's part on every day it touches, each day's parts in List order. A timed event is
     * placed by [zone]; an all-day event by its UTC days, whatever the zone. An event ending at
     * midnight does not touch the next day; one with no length sits on the day it starts. Of two
     * instances with one key, the later in [occurrences] is kept.
     */
    fun bucket(
        occurrences: List<CalendarOccurrence>,
        zone: ZoneId,
    ): Map<LocalDate, List<CalendarDayEntry>> =
        occurrences
            .associateBy { it.key }
            .values
            .flatMap { entries(it, zone) }
            .groupBy { it.day }
            .mapValues { (_, entries) -> entries.sortedWith(listOrder) }

    private fun entries(
        occurrence: CalendarOccurrence,
        zone: ZoneId,
    ): List<CalendarDayEntry> {
        if (occurrence.allDay) {
            val (first, last) = CalendarTimeRules.allDayDays(occurrence.start, occurrence.end)
            val count = ChronoUnit.DAYS.between(first, last).toInt() + 1
            return (0 until count).map { offset ->
                CalendarDayEntry(
                    occurrence,
                    first.plusDays(offset.toLong()),
                    CalendarDayEntry.Segment.AllDay(offset + 1, count),
                    first,
                    last,
                    0,
                    1440,
                )
            }
        }
        val start = CalendarTimeRules.wallClock(occurrence.start, zone)
        val hasLength = occurrence.end > occurrence.start
        val endLocal = occurrence.end.atZone(zone).toLocalDateTime()
        val endsAtMidnight = hasLength && endLocal.toLocalTime() == java.time.LocalTime.MIDNIGHT
        val end = CalendarTimeRules.wallClock(occurrence.end, zone)
        val first = start.toLocalDate()
        val last =
            if (!hasLength) {
                first
            } else if (endsAtMidnight) {
                end.toLocalDate().minusDays(1)
            } else {
                end.toLocalDate()
            }
        val count = ChronoUnit.DAYS.between(first, maxOf(first, last)).toInt() + 1
        val startMinute = start.hour * 60 + start.minute
        val endMinute = if (endsAtMidnight) 1440 else end.hour * 60 + end.minute
        if (count == 1) {
            val minuteEnd = if (hasLength) endMinute else startMinute
            return listOf(
                CalendarDayEntry(
                    occurrence,
                    first,
                    CalendarDayEntry.Segment.Timed,
                    first,
                    first,
                    startMinute,
                    maxOf(minuteEnd, startMinute),
                ),
            )
        }
        return (0 until count).map { offset ->
            val segment =
                when (offset) {
                    0 -> CalendarDayEntry.Segment.Starts
                    count - 1 -> CalendarDayEntry.Segment.Ends
                    else -> CalendarDayEntry.Segment.Continues(offset + 1, count)
                }
            CalendarDayEntry(
                occurrence,
                first.plusDays(offset.toLong()),
                segment,
                first,
                last,
                if (offset == 0) startMinute else 0,
                if (offset == count - 1) endMinute else 1440,
            )
        }
    }

    /** All-day rows first, the earlier-started and then the longer span first; then the rest by start, end and key. */
    private val listOrder =
        Comparator<CalendarDayEntry> { a, b ->
            when {
                a.segment.isAllDayRow != b.segment.isAllDayRow -> if (a.segment.isAllDayRow) -1 else 1
                a.segment.isAllDayRow ->
                    compareValuesBy(
                        a,
                        b,
                        { it.firstDay },
                        { it.lastDay.toEpochDay().unaryMinus() },
                        { it.occurrence.key },
                    )
                else -> compareValuesBy(a, b, { it.startMinute }, { it.endMinute }, { it.occurrence.key })
            }
        }

    /** The List's rows for the months [from] to [through], from what [bucket] gave for them. */
    fun listItems(
        days: Map<LocalDate, List<CalendarDayEntry>>,
        loadedMonths: Set<YearMonth>,
        from: YearMonth,
        through: YearMonth,
        today: LocalDate,
        selectedDay: LocalDate?,
    ): List<CalendarListItem> {
        val byMonth = (days.keys + listOfNotNull(today, selectedDay)).groupBy { YearMonth.from(it) }
        val items = mutableListOf<CalendarListItem>()
        var month = from
        while (month <= through) {
            if (month !in loadedMonths) {
                items += CalendarListItem.NotLoaded(month)
            } else {
                val listed = byMonth[month].orEmpty().toSortedSet()
                if (listed.isNotEmpty()) {
                    items += CalendarListItem.Month(month)
                    for (day in listed) {
                        val entries = days[day].orEmpty()
                        items +=
                            CalendarListItem.Day(day, ChronoUnit.DAYS.between(today, day).toInt(), entries.isEmpty())
                        entries.mapTo(items) { CalendarListItem.Entry(it) }
                    }
                }
            }
            month = month.plusMonths(1)
        }
        return items
    }

    /**
     * The marks on today's entries (in List order) at [now]. Only rows with times are marked, by the
     * event's real start and end, so an event from yesterday still running counts its time left; every
     * event at the earliest start still to come is next. Minutes are rounded up, so a pill never says
     * less is left than is.
     */
    fun todayMarks(
        entries: List<CalendarDayEntry>,
        now: Instant,
    ): TodayMarks {
        fun minutes(
            from: Instant,
            to: Instant,
        ): Int = (-Math.floorDiv(from.toEpochMilli() - to.toEpochMilli(), 60_000L)).toInt()
        val timed = entries.filter { !it.segment.isAllDayRow }.map { it.occurrence }
        val nextStart = timed.map { it.start }.filter { it > now }.minOrNull()
        val marks = mutableMapOf<EventKey, TodayMarks.Mark>()
        for (occurrence in timed) {
            marks[occurrence.key] =
                when {
                    occurrence.end <= now -> TodayMarks.Mark.Finished
                    occurrence.start <= now -> TodayMarks.Mark.Running(minutes(now, occurrence.end))
                    occurrence.start == nextStart -> TodayMarks.Mark.Next(minutes(now, occurrence.start))
                    else -> continue
                }
        }
        val nowLine = entries.indexOfFirst { !it.segment.isAllDayRow && it.occurrence.start > now }
        return TodayMarks(marks, if (nowLine < 0) entries.size else nowLine)
    }
}

/** The relative words of the calendar's pills and day headers. */
object CalendarRelativeText {
    /** "58 min", "1 h", "2 h 30 min". */
    fun duration(minutes: Int): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0 -> "$rest min"
            rest == 0 -> "$hours h"
            else -> "$hours h $rest min"
        }
    }

    /** "Now · 28 min left", "in 58 min"; null for a finished event, which is dimmed instead. */
    fun pill(mark: TodayMarks.Mark): String? =
        when (mark) {
            TodayMarks.Mark.Finished -> null
            is TodayMarks.Mark.Running -> "Now · ${duration(mark.minutesLeft)} left"
            is TodayMarks.Mark.Next -> "in ${duration(mark.minutesUntil)}"
        }

    /**
     * "Today", "Tomorrow", "Yesterday", "in 3 days", "3 days ago"; from 14 days away whole weeks
     * ("in 2 weeks", rounded down) up to 69 days, from 70 days 30-day months rounded to the nearest
     * ("in 2 months"), so a distance of nearly two months never reads "1 month".
     */
    fun dayHeader(fromToday: Int): String =
        when (fromToday) {
            0 -> "Today"
            1 -> "Tomorrow"
            -1 -> "Yesterday"
            else -> {
                val away = abs(fromToday)
                val distance =
                    when {
                        away < 14 -> "$away days"
                        away < 70 -> "${away / 7} weeks"
                        else -> "${(away + 15) / 30} months"
                    }
                if (fromToday > 0) "in $distance" else "$distance ago"
            }
        }
}
