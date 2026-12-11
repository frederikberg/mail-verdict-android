package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderListItem
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * `YYYY-MM-DD` day strings, the form the server sends event and timeline days in. Compared as text,
 * which sorts the same as the days it names, and parsed only to display.
 */
object OrderDay {
    /** The calendar day it is now on this phone. */
    fun today(clock: Clock = Clock.systemDefaultZone()): String = LocalDate.now(clock).toString()

    fun parse(day: String?): LocalDate? =
        try {
            day?.let(LocalDate::parse)
        } catch (_: DateTimeParseException) {
            null
        }

    /** "Sat 31 Oct", with the year only when it is not [today]'s; text that is not a day is shown as it came. */
    fun label(
        day: String,
        today: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val date = parse(day) ?: return day
        val sameYear = date.year == parse(today)?.year
        return DateTimeFormatter.ofPattern(if (sameYear) "EEE d MMM" else "EEE d MMM yyyy", locale).format(date)
    }

    /** "Sat 31 Oct – Mon 2 Nov", one day when both ends are the same, nothing without a start. */
    fun range(
        start: String?,
        end: String?,
        today: String,
        locale: Locale = Locale.getDefault(),
    ): String? {
        start ?: return null
        val first = label(start, today, locale)
        return if (end == null || end == start) first else "$first – ${label(end, today, locale)}"
    }
}

/** The day an entry sits on in the timeline: the server's choice, else its event start. */
val OrderListItem.timelineDay: String? get() = timelineDate ?: eventStart

/** One row of the ticket timeline. */
sealed interface OrderTimelineEntry {
    val key: String

    data object Today : OrderTimelineEntry {
        override val key: String = "timeline-today"
    }

    data class Order(
        val item: OrderListItem,
    ) : OrderTimelineEntry {
        override val key: String get() = item.id
    }
}

/**
 * Tickets by the day they are for, latest first, with a Today marker between what is still ahead and
 * what has passed: later days and today's own tickets above it, past ones below.
 */
data class OrderTimeline(
    val entries: List<OrderTimelineEntry>,
    /** Where the marker sits in [entries]; also how many entries are today or later. */
    val todayIndex: Int,
) {
    companion object {
        /** An entry without a day sorts below everything dated; entries of one day keep the server's order. */
        fun build(
            items: List<OrderListItem>,
            today: String,
        ): OrderTimeline {
            val ordered =
                items
                    .withIndex()
                    .sortedWith(
                        compareBy<IndexedValue<OrderListItem>> { it.value.timelineDay == null }
                            .thenByDescending { it.value.timelineDay.orEmpty() }
                            .thenBy { it.index },
                    ).map { it.value }
            val ahead = ordered.takeWhile { (it.timelineDay ?: "") >= today }
            val entries =
                ahead.map { OrderTimelineEntry.Order(it) } +
                    OrderTimelineEntry.Today +
                    ordered.drop(ahead.size).map { OrderTimelineEntry.Order(it) }
            return OrderTimeline(entries, ahead.size)
        }

        /**
         * The first visible entry and its pixel offset that put the middle of the marker in the middle of
         * the viewport. Exact because every entry above the marker is one [rowPx] tall.
         */
        fun centredOnToday(
            todayIndex: Int,
            rowPx: Int,
            markerPx: Int,
            viewportPx: Int,
        ): Pair<Int, Int> {
            val wanted = todayIndex * rowPx + markerPx / 2 - viewportPx / 2
            if (wanted <= 0 || rowPx <= 0) return 0 to 0
            val first = wanted / rowPx
            return if (first >= todayIndex) todayIndex to (wanted - todayIndex * rowPx) else first to (wanted % rowPx)
        }
    }
}
