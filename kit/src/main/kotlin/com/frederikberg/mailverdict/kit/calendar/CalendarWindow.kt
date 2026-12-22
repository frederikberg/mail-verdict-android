package com.frederikberg.mailverdict.kit.calendar

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * How far the List reaches and in which pieces it is read: [REACH] months either side of [center]'s
 * month, in ranges of [RANGE] months with the centre month in the middle of the first one. An empty
 * calendar therefore costs at most eight ranges each way before the List meets its edge.
 */
data class CalendarWindow(
    val center: LocalDate,
) {
    val centerMonth: YearMonth get() = YearMonth.from(center)
    val first: YearMonth get() = centerMonth.minusMonths(REACH)
    val last: YearMonth get() = centerMonth.plusMonths(REACH)

    operator fun contains(month: YearMonth): Boolean = month in first..last

    operator fun contains(day: LocalDate): Boolean = YearMonth.from(day) in this

    /** The months read together with [month]: its range, cut at the window's edges; empty outside the window. */
    fun rangeOf(month: YearMonth): List<YearMonth> {
        if (month !in this) return emptyList()
        val offset = ChronoUnit.MONTHS.between(centerMonth, month)
        val index = Math.floorDiv(offset + 1, RANGE.toLong())
        val from = maxOf(index * RANGE - 1, -REACH)
        val through = minOf(index * RANGE + 1, REACH)
        return (from..through).map { centerMonth.plusMonths(it) }
    }

    companion object {
        const val REACH = 24L
        const val RANGE = 3
    }
}
