package com.frederikberg.mailverdict.kit.calendar

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Where events sit in the time grids and the month view: the phone's port of the web's
 * `components/calendar/layout.ts` (`packColumns`, `assignLanes`), with ties broken by key so both
 * phones place equal events alike.
 */
object CalendarGridLayout {
    data class TimedItem(
        val key: EventKey,
        /** Wall-clock minutes from the column's midnight, 0 to 1440. */
        val startMinute: Int,
        val endMinute: Int,
    ) {
        constructor(entry: CalendarDayEntry) : this(entry.occurrence.key, entry.startMinute, entry.endMinute)
    }

    data class Placement(
        /** The column within its group of overlapping events; the width is `1 / columns`. */
        val column: Int,
        val columns: Int,
        /** Nothing in a column to its right overlaps it, so it may widen into that space. */
        val expandable: Boolean,
    )

    /**
     * Side-by-side columns for one day's timed events. Events that only touch do not overlap; an event
     * shorter than [minimumMinutes] is drawn that long and overlaps what it then covers.
     */
    fun columns(
        items: List<TimedItem>,
        minimumMinutes: Int = 0,
    ): Map<EventKey, Placement> {
        data class Span(
            val key: EventKey,
            val start: Int,
            val end: Int,
        )
        val sorted =
            items
                .map { Span(it.key, it.startMinute, maxOf(it.endMinute, it.startMinute + minimumMinutes)) }
                .sortedWith(compareBy<Span>({ it.start }, { it.end }, { it.key }))

        val clusters = mutableListOf<MutableList<Span>>()
        var clusterEnd = Int.MIN_VALUE
        for (span in sorted) {
            if (clusters.isNotEmpty() && span.start < clusterEnd) {
                clusters.last() += span
                clusterEnd = maxOf(clusterEnd, span.end)
            } else {
                clusters += mutableListOf(span)
                clusterEnd = span.end
            }
        }

        val placements = mutableMapOf<EventKey, Placement>()
        for (cluster in clusters) {
            val openUntil = mutableListOf<Int>()
            val assigned = mutableListOf<Pair<Span, Int>>()
            for (span in cluster) {
                val free = openUntil.indexOfFirst { it <= span.start }
                if (free >= 0) {
                    openUntil[free] = span.end
                    assigned += span to free
                } else {
                    openUntil += span.end
                    assigned += span to openUntil.size - 1
                }
            }
            for ((span, column) in assigned) {
                val blocked =
                    assigned.any { (other, otherColumn) ->
                        otherColumn > column &&
                            other.start < span.end &&
                            span.start < other.end
                    }
                placements[span.key] = Placement(column, openUntil.size, !blocked)
            }
        }
        return placements
    }

    data class SpanItem(
        val key: EventKey,
        val firstDay: LocalDate,
        val lastDay: LocalDate,
        val allDay: Boolean,
        /** Minutes from the first day's midnight; orders timed events of one day. */
        val startMinute: Int,
        /**
         * Orders items that start on the same day with the same length, lower first: the caller's own order (the
         * grids' all-day area: by calendar and title). Equal by default.
         */
        val rank: Int = 0,
    )

    data class Lanes(
        /** The row of each event that is drawn. */
        val lanes: Map<EventKey, Int>,
        /** Events whose row is `maxRows` or beyond. */
        val hidden: Set<EventKey>,
        /** Per day, how many events are not drawn there: the "+3". */
        val hiddenPerDay: Map<LocalDate, Int>,
    )

    /**
     * Rows for events over the days [from] to [through] (a week of the month view, the all-day row
     * above a grid). Each event takes the lowest row free on every visible day it covers, placed by its
     * visible part; earlier starts first, then longer spans, all-day before timed, then rank, start time
     * and key.
     */
    fun lanes(
        items: List<SpanItem>,
        from: LocalDate,
        through: LocalDate,
        maxRows: Int,
    ): Lanes {
        data class Visible(
            val item: SpanItem,
            val startColumn: Int,
            val endColumn: Int,
        )
        val visible =
            items
                .filter { it.lastDay >= from && it.firstDay <= through }
                .map {
                    Visible(
                        it,
                        ChronoUnit.DAYS.between(from, maxOf(it.firstDay, from)).toInt(),
                        ChronoUnit.DAYS.between(from, minOf(it.lastDay, through)).toInt(),
                    )
                }.sortedWith(
                    compareBy<Visible>(
                        { it.startColumn },
                        { -(it.endColumn - it.startColumn) },
                        { if (it.item.allDay) 0 else 1 },
                        { it.item.rank },
                        { it.item.startMinute },
                        { it.item.key },
                    ),
                )

        val laneEnd = mutableListOf<Int>()
        val lanes = mutableMapOf<EventKey, Int>()
        val hidden = mutableSetOf<EventKey>()
        val hiddenPerDay = mutableMapOf<LocalDate, Int>()
        for (span in visible) {
            var lane = laneEnd.indexOfFirst { it < span.startColumn }
            if (lane >= 0) {
                laneEnd[lane] = span.endColumn
            } else {
                lane = laneEnd.size
                laneEnd += span.endColumn
            }
            if (lane < maxRows) {
                lanes[span.item.key] = lane
            } else {
                hidden += span.item.key
                for (column in span.startColumn..span.endColumn) {
                    hiddenPerDay.merge(from.plusDays(column.toLong()), 1, Int::plus)
                }
            }
        }
        return Lanes(lanes, hidden, hiddenPerDay)
    }
}
