package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Which months a `calendar.object` change can touch, the web's rule: every month the object was seen in
 * (so a month it moved out of is read again too) and every month its new times fall into, in the
 * phone's zone. A series, a payload without times or with unreadable or absurdly wide ones names
 * [Everything]: any occurrence may have moved, and reading every loaded month again is always safe.
 */
sealed interface CalendarLiveTargets {
    data object Everything : CalendarLiveTargets

    data class Months(
        val months: Set<YearMonth>,
    ) : CalendarLiveTargets

    companion object {
        /** A span wider than this is not worth walking; everything is read again instead. */
        private const val MAX_SPAN_MONTHS = 60L

        fun of(
            change: LiveInvalidation.CalendarObjectChanged,
            monthsHoldingObject: Set<YearMonth>,
            zone: ZoneId,
        ): CalendarLiveTargets {
            if (change.isRecurring != false) return Everything
            val start = change.dtstart?.let(MailFormat::parseInstant) ?: return Everything
            val end = change.dtend?.let(MailFormat::parseInstant) ?: return Everything
            val first = YearMonth.from(start.atZone(zone))
            val last = YearMonth.from(maxOf(start, end).atZone(zone))
            if (ChronoUnit.MONTHS.between(first, last) > MAX_SPAN_MONTHS) return Everything
            val months = generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.toSet()
            return Months(monthsHoldingObject + months)
        }
    }
}
