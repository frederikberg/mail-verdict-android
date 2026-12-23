package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/**
 * The reminders a person picks from, and the words for one. A timed event offers the web's ten offsets
 * before its start. An all-day event has no time of its own, so its reminders are a time on a day: on the
 * day at 09:00, the day before at 18:00, two days or a week before at 09:00. An offset counts from the
 * event's start, which for an all-day event is midnight of its day, so "the day before at 18:00" is six
 * hours before.
 */
object ReminderPresets {
    /** Minutes before the start, as the web offers them. */
    private val timedMinutesBefore = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)

    /** Offsets from an all-day event's midnight: 09:00 on the day, 18:00 the day before, 09:00 two days and a week before. */
    private val allDayOffsets = listOf(9 * 60, -6 * 60, -2 * 1440 + 9 * 60, -7 * 1440 + 9 * 60)

    /** The offsets (negative = before) a person picks from for an event of this kind, nearest first. */
    fun offsets(allDay: Boolean): List<Int> = if (allDay) allDayOffsets else timedMinutesBefore.map { -it }

    fun reminders(allDay: Boolean): List<EventReminder> = offsets(allDay).map { EventReminder(offsetMinutes = it) }

    /** The units a custom reminder counts in, as minutes: minutes, hours, days, weeks before. */
    val customUnits = listOf(1, 60, 1440, 10080)

    /** A custom reminder of a timed event: [amount] [unitMinutes] before the start. */
    fun custom(
        amount: Int,
        unitMinutes: Int,
    ): EventReminder = EventReminder(offsetMinutes = -abs(amount) * unitMinutes)

    /** A custom reminder of an all-day event: [daysBefore] days before, at [minute] of that day. */
    fun customAllDay(
        daysBefore: Int,
        minute: Int,
    ): EventReminder = EventReminder(offsetMinutes = -abs(daysBefore) * 1440 + minute)

    /**
     * "15 min before", "1 day before", "At the start", "10 min after the start"; for an all-day event "On the
     * day at 09:00", "The day before at 18:00", "2 days before at 09:00", "1 week before at 09:00"; a reminder
     * at a moment "At 20 Dec, 18:00".
     */
    fun text(
        reminder: EventReminder,
        allDay: Boolean,
        clock: CalendarClock,
        today: LocalDate,
    ): String {
        MailFormat.parseInstant(reminder.at)?.let { at ->
            val day = at.atZone(clock.zone).toLocalDate()
            return "At ${clock.shortDay(day, today).substringAfter(' ')}, ${clock.time(at)}"
        }
        val offset = reminder.offsetMinutes ?: 0
        if (allDay) return allDayText(offset, clock)
        return EventPage.offsetText(offset) ?: "${CalendarRelativeText.duration(offset)} after the start"
    }

    /** An offset from an all-day event's midnight as a day and a time on it. */
    private fun allDayText(
        offset: Int,
        clock: CalendarClock,
    ): String {
        val daysBefore = if (offset >= 0) -(offset / 1440) else (-offset + 1439) / 1440
        val minute = offset + daysBefore * 1440
        val time = clock.wallTime(LocalTime.of(minute / 60, minute % 60))
        return when {
            daysBefore < 0 -> "${-daysBefore} ${if (daysBefore == -1) "day" else "days"} after, at $time"
            daysBefore == 0 -> "On the day at $time"
            daysBefore == 1 -> "The day before at $time"
            daysBefore == 7 -> "1 week before at $time"
            else -> "$daysBefore days before at $time"
        }
    }
}
