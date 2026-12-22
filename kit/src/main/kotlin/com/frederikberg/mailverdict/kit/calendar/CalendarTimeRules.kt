package com.frederikberg.mailverdict.kit.calendar

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * How event times travel to the server. A new timed event is sent as the wall-clock time the person
 * chose plus the zone's name, and the server binds it to that zone, so a weekly 09:00 stays 09:00
 * across a daylight-saving change. An edit is sent as instants: the server keeps the zone the event
 * already has and writes the instants against it. An all-day event has no zone at all; its days are
 * UTC midnights with an exclusive end, on create and edit alike.
 */
object CalendarTimeRules {
    data class WireTimes(
        val dtstart: String,
        val dtend: String,
        /** The zone name a create sends beside a timed event; null for every other write. */
        val tz: String?,
    )

    /**
     * The instant [wall] names in [zone]. A time the clocks skip is moved later by the length of the
     * gap, and a time that happens twice is the first of the two: what the server's zone handling
     * (Python's `zoneinfo` with `fold=0`) does too.
     */
    fun instant(
        wall: LocalDateTime,
        zone: ZoneId,
    ): Instant = ZonedDateTime.ofLocal(wall, zone, null).toInstant()

    /** What a clock in [zone] shows at [instant], seconds dropped. */
    fun wallClock(
        instant: Instant,
        zone: ZoneId,
    ): LocalDateTime = LocalDateTime.ofInstant(instant, zone).truncatedTo(ChronoUnit.MINUTES)

    fun createTimed(
        start: LocalDateTime,
        end: LocalDateTime,
        zone: ZoneId,
    ): WireTimes = WireTimes(localText(start), localText(end), zone.id)

    fun editTimed(
        start: LocalDateTime,
        end: LocalDateTime,
        zone: ZoneId,
    ): WireTimes = WireTimes(utcText(instant(start, zone)), utcText(instant(end, zone)), null)

    /** [first] and [last] inclusive, as both create and edit send them. */
    fun allDay(
        first: LocalDate,
        last: LocalDate,
    ): WireTimes = WireTimes(utcText(utcMidnight(first)), utcText(utcMidnight(last.plusDays(1))), null)

    /**
     * The first and the inclusive last day of an all-day event as the server sends it, read in UTC.
     * A [dtend] not after [dtstart] still names one day.
     */
    fun allDayDays(
        dtstart: Instant,
        dtend: Instant,
    ): Pair<LocalDate, LocalDate> {
        val first = LocalDate.ofInstant(dtstart, ZoneOffset.UTC)
        val endDay = LocalDate.ofInstant(dtend, ZoneOffset.UTC)
        return first to (if (endDay > first) endDay.minusDays(1) else first)
    }

    internal fun utcMidnight(day: LocalDate): Instant = day.atStartOfDay(ZoneOffset.UTC).toInstant()

    private fun localText(wall: LocalDateTime): String =
        String.format(
            Locale.ROOT,
            "%04d-%02d-%02dT%02d:%02d:00",
            wall.year,
            wall.monthValue,
            wall.dayOfMonth,
            wall.hour,
            wall.minute,
        )

    internal fun utcText(instant: Instant): String {
        val t = LocalDateTime.ofInstant(instant, ZoneOffset.UTC)
        return String.format(
            Locale.ROOT,
            "%04d-%02d-%02dT%02d:%02d:%02dZ",
            t.year,
            t.monthValue,
            t.dayOfMonth,
            t.hour,
            t.minute,
            t.second,
        )
    }
}
