package com.frederikberg.mailverdict.kit.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/**
 * A repeat rule as the event form edits it, and the RRULE it is written as: the editing half of the
 * web's `lib/recurrence.ts`; [RecurrenceSentence] is the reading half and says the rule in words. The
 * form covers every n days, weeks on chosen weekdays, months on a day of the month or an nth weekday,
 * and years, ending never, on a day or after a number of times. A stored rule using anything else has
 * no [RepeatRule]: the form shows its sentence and keeps it as stored.
 */
data class RepeatRule(
    val frequency: Frequency,
    val interval: Int = 1,
    /** Weekly only; empty means the start's own weekday. */
    val weekdays: List<DayOfWeek> = emptyList(),
    /** Monthly only; null means the start's own day of the month. */
    val monthly: Monthly? = null,
    val end: End = End.Never,
) {
    enum class Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }

    sealed interface Monthly {
        /** A day of the month; -1 for the last. */
        data class Day(
            val day: Int,
        ) : Monthly

        /** The nth weekday of the month; -1 for the last. */
        data class Weekday(
            val nth: Int,
            val weekday: DayOfWeek,
        ) : Monthly
    }

    sealed interface End {
        data object Never : End

        /** The last day an occurrence may fall on, in the event's own zone. */
        data class Until(
            val day: LocalDate,
        ) : End

        data class Count(
            val n: Int,
        ) : End
    }

    data class Preset(
        val label: String,
        val rrule: String,
    )

    /**
     * The RRULE for an event that is all-day or timed in [zone]. A timed event's end day is written
     * as the last second of that day in its zone, as the UTC instant RFC 5545 requires beside a zoned
     * start; an all-day event's as the date itself.
     */
    fun rrule(
        allDay: Boolean,
        zone: ZoneId,
    ): String {
        val parts = mutableListOf("FREQ=${frequency.name}")
        if (interval > 1) parts += "INTERVAL=$interval"
        if (frequency == Frequency.WEEKLY && weekdays.isNotEmpty()) {
            parts += "BYDAY=" + DayOfWeek.entries.filter { it in weekdays }.joinToString(",") { code(it) }
        }
        if (frequency == Frequency.MONTHLY) {
            when (val by = monthly) {
                is Monthly.Day -> parts += "BYMONTHDAY=${by.day}"
                is Monthly.Weekday -> parts += "BYDAY=${by.nth}${code(by.weekday)}"
                null -> Unit
            }
        }
        when (val e = end) {
            End.Never -> Unit
            is End.Count -> parts += "COUNT=${e.n}"
            is End.Until ->
                parts +=
                    if (allDay) {
                        String.format(Locale.ROOT, "UNTIL=%04d%02d%02d", e.day.year, e.day.monthValue, e.day.dayOfMonth)
                    } else {
                        val lastSecond =
                            CalendarTimeRules
                                .instant(
                                    LocalDateTime.of(e.day, LocalTime.of(23, 59)),
                                    zone,
                                ).plusSeconds(59)
                        "UNTIL=" + CalendarTimeRules.utcText(lastSecond).filter { it != '-' && it != ':' }
                    }
        }
        return parts.joinToString(";")
    }

    companion object {
        private val codes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        private val knownParts = setOf("FREQ", "INTERVAL", "BYDAY", "BYMONTHDAY", "UNTIL", "COUNT", "WKST")
        private val ordinalWords = mapOf(1 to "first", 2 to "second", 3 to "third", 4 to "fourth")
        private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

        internal fun code(day: DayOfWeek): String = codes[day.value - 1]

        internal fun weekday(code: String): DayOfWeek? =
            codes.indexOf(code.uppercase()).takeIf { it >= 0 }?.let {
                DayOfWeek.of(
                    it + 1,
                )
            }

        internal fun name(day: DayOfWeek): String = day.name.lowercase().replaceFirstChar { it.uppercase() }

        /** The form's reading of a stored rule, or null when the form cannot show all of it. */
        fun parse(
            rrule: String,
            zone: ZoneId,
        ): RepeatRule? {
            var body = rrule.trim()
            if (body.uppercase().startsWith("RRULE:")) body = body.drop(6)
            val parts =
                body
                    .split(";")
                    .filter { it.isNotEmpty() }
                    .mapNotNull { piece ->
                        val pair = piece.split("=", limit = 2)
                        if (pair.size == 2) pair[0].trim().uppercase() to pair[1].trim().uppercase() else null
                    }.toMap()
            val frequency = Frequency.entries.firstOrNull { it.name == parts["FREQ"] } ?: return null
            if (!parts.keys.all { it in knownParts }) return null
            var rule = RepeatRule(frequency, interval = maxOf(1, parts["INTERVAL"]?.toIntOrNull() ?: 1))

            val until = parts["UNTIL"]
            val count = parts["COUNT"]
            if (until != null) {
                rule = rule.copy(end = End.Until(untilDay(until, zone) ?: return null))
            } else if (count != null) {
                rule = rule.copy(end = End.Count(maxOf(1, count.toIntOrNull() ?: 1)))
            }

            val byDay = parts["BYDAY"]?.split(",")?.filter { it.isNotEmpty() }.orEmpty()
            val byMonthDay = parts["BYMONTHDAY"]?.split(",")?.filter { it.isNotEmpty() }.orEmpty()
            when (frequency) {
                Frequency.WEEKLY -> {
                    if (byMonthDay.isNotEmpty()) return null
                    val days = byDay.map { weekday(it) ?: return null }
                    rule = rule.copy(weekdays = DayOfWeek.entries.filter { it in days })
                }
                Frequency.MONTHLY ->
                    when {
                        byDay.size == 1 && byMonthDay.isEmpty() ->
                            rule =
                                rule.copy(monthly = nthWeekday(byDay[0]) ?: return null)
                        byMonthDay.size == 1 && byDay.isEmpty() -> {
                            val day = byMonthDay[0].toIntOrNull()
                            if (day == null || !(day == -1 || day in 1..31)) return null
                            rule = rule.copy(monthly = Monthly.Day(day))
                        }
                        byDay.isNotEmpty() || byMonthDay.isNotEmpty() -> return null
                    }
                Frequency.DAILY, Frequency.YEARLY -> if (byDay.isNotEmpty() || byMonthDay.isNotEmpty()) return null
            }
            return rule
        }

        /** "2FR", "-1MO", "+3TU": one digit, as the web's pattern allows. */
        private fun nthWeekday(value: String): Monthly.Weekday? {
            if (value.length < 3) return null
            val weekday = weekday(value.takeLast(2)) ?: return null
            val prefix = value.dropLast(2)
            if (prefix.length > 2 || prefix.lastOrNull()?.isDigit() != true) return null
            val nth = prefix.toIntOrNull() ?: return null
            if (!(nth == -1 || nth in 1..5)) return null
            return Monthly.Weekday(nth, weekday)
        }

        /** A date or a floating time names its own day; a UTC instant the day it falls on in [zone]. */
        private fun untilDay(
            value: String,
            zone: ZoneId,
        ): LocalDate? {
            if (value.length != 8 && value.length != 15 && value.length != 16) return null
            val day =
                runCatching {
                    LocalDate.of(
                        value.substring(0, 4).toInt(),
                        value.substring(4, 6).toInt(),
                        value.substring(6, 8).toInt(),
                    )
                }.getOrNull() ?: return null
            if (value.length == 8) return day
            if (value[8] != 'T') return null
            val h = value.substring(9, 11).toIntOrNull() ?: return null
            val mi = value.substring(11, 13).toIntOrNull() ?: return null
            val s = value.substring(13, 15).toIntOrNull() ?: return null
            if (value.length == 15) return day
            if (value[15] != 'Z') return null
            val instant = day.atStartOfDay(ZoneOffset.UTC).toInstant().plusSeconds((h * 3600 + mi * 60 + s).toLong())
            return instant.atZone(zone).toLocalDate()
        }

        /**
         * The common rules for an event on [day], each named for that day: "Every week on Thursday",
         * "Every month on the first Thursday".
         */
        fun presets(day: LocalDate): List<Preset> {
            val weekday = day.dayOfWeek
            val nth = (day.dayOfMonth - 1) / 7 + 1
            val presets =
                mutableListOf(
                    Preset("Every day", "FREQ=DAILY"),
                    Preset("Every weekday (Monday to Friday)", "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"),
                    Preset("Every week on ${name(weekday)}", "FREQ=WEEKLY;BYDAY=${code(weekday)}"),
                    Preset("Every 2 weeks on ${name(weekday)}", "FREQ=WEEKLY;INTERVAL=2;BYDAY=${code(weekday)}"),
                    Preset(
                        "Every month on the ${ordinalDay(day.dayOfMonth)}",
                        "FREQ=MONTHLY;BYMONTHDAY=${day.dayOfMonth}",
                    ),
                )
            if (nth <= 4) {
                presets +=
                    Preset(
                        "Every month on the ${ordinalWords.getValue(nth)} ${name(weekday)}",
                        "FREQ=MONTHLY;BYDAY=$nth${code(weekday)}",
                    )
            }
            if (day.plusDays(7).monthValue != day.monthValue) {
                presets += Preset("Every month on the last ${name(weekday)}", "FREQ=MONTHLY;BYDAY=-1${code(weekday)}")
            }
            presets += Preset("Every year on ${day.dayOfMonth} ${months[day.monthValue - 1]}", "FREQ=YEARLY")
            return presets
        }

        private fun ordinalDay(day: Int): String {
            val suffix =
                when {
                    day % 10 == 1 && day != 11 -> "st"
                    day % 10 == 2 && day != 12 -> "nd"
                    day % 10 == 3 && day != 13 -> "rd"
                    else -> "th"
                }
            return "$day$suffix"
        }
    }
}
