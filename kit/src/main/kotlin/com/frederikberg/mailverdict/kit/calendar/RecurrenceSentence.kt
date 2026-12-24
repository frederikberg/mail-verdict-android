package com.frederikberg.mailverdict.kit.calendar

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * A stored repeat rule (RFC 5545 RRULE) as a sentence, the same words the web uses. Parts the
 * sentence cannot state are flagged with "(with further conditions)" rather than dropped silently.
 */
object RecurrenceSentence {
    private enum class Freq(
        val unit: String,
    ) {
        DAILY("day"),
        WEEKLY("week"),
        MONTHLY("month"),
        YEARLY("year"),
    }

    private sealed interface End {
        data object Never : End

        /** The last day an occurrence may fall on, in the reader's zone. */
        data class Until(
            val day: LocalDate,
        ) : End

        data class Count(
            val n: Int,
        ) : End
    }

    private sealed interface MonthlyBy {
        data class MonthDay(
            val day: Int,
        ) : MonthlyBy

        data class Weekday(
            val nth: Int,
            val code: String,
        ) : MonthlyBy
    }

    private class Rule(
        val freq: Freq,
    ) {
        var interval = 1
        var weekdays: List<String> = emptyList()
        var monthly: MonthlyBy? = null
        var end: End = End.Never
        var complete = true
    }

    private val weekdayCodes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    private val weekdayNames =
        mapOf(
            "MO" to "Monday",
            "TU" to "Tuesday",
            "WE" to "Wednesday",
            "TH" to "Thursday",
            "FR" to "Friday",
            "SA" to "Saturday",
            "SU" to "Sunday",
        )
    private val ordinalWords =
        mapOf(
            1 to "first",
            2 to "second",
            3 to "third",
            4 to "fourth",
            5 to "fifth",
            -1 to "last",
        )
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val knownParts = setOf("FREQ", "INTERVAL", "BYDAY", "BYMONTHDAY", "UNTIL", "COUNT", "WKST")

    /**
     * How often [rrule] repeats, in the fewest words, for a line that names a series beside other things (a search
     * hit): "repeats daily", "weekly", "monthly", "yearly", "repeats every 2 weeks"; "repeats" for a rule it cannot
     * read; null when it does not repeat. Weekdays, ends and further conditions are left to the event's page.
     */
    fun short(rrule: String?): String? {
        if (rrule.isNullOrEmpty()) return null
        val rule = parse(rrule, ZoneOffset.UTC) ?: return "repeats"
        if (rule.interval > 1) return "repeats every ${rule.interval} ${rule.freq.unit}s"
        return "repeats " +
            when (rule.freq) {
                Freq.DAILY -> "daily"
                Freq.WEEKLY -> "weekly"
                Freq.MONTHLY -> "monthly"
                Freq.YEARLY -> "yearly"
            }
    }

    /** A sentence for [rrule] read against the event's [start], or null when it does not repeat. */
    fun describe(
        rrule: String?,
        start: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        if (rrule.isNullOrEmpty()) return null
        val rule = parse(rrule, zone) ?: return "Repeats ($rrule)"
        return sentence(rule, start.atZone(zone).toLocalDate())
    }

    private fun parse(
        rrule: String,
        zone: ZoneId,
    ): Rule? {
        val body = if (rrule.uppercase().startsWith("RRULE:")) rrule.drop(6) else rrule
        val parts =
            body
                .split(";")
                .mapNotNull { piece ->
                    val pair = piece.split("=", limit = 2)
                    if (pair.size != 2 ||
                        pair[0].isEmpty()
                    ) {
                        null
                    } else {
                        pair[0].trim().uppercase() to pair[1].trim().uppercase()
                    }
                }.toMap()
        val freq = parts["FREQ"]?.let { value -> Freq.entries.firstOrNull { it.name == value } } ?: return null
        val rule = Rule(freq)
        rule.complete = parts.keys.all { it in knownParts }
        rule.interval = maxOf(1, parts["INTERVAL"]?.toIntOrNull() ?: 1)

        val until = parts["UNTIL"]
        val count = parts["COUNT"]
        if (until != null) {
            val day = untilDay(until, zone)
            if (day != null) rule.end = End.Until(day) else rule.complete = false
        } else if (count != null) {
            rule.end = End.Count(maxOf(1, count.toIntOrNull() ?: 1))
        }

        val byDay = parts["BYDAY"]?.split(",").orEmpty()
        val byMonthDay = parts["BYMONTHDAY"]?.split(",").orEmpty()
        when (freq) {
            Freq.WEEKLY -> {
                if (byMonthDay.isNotEmpty()) rule.complete = false
                if (byDay.any { it !in weekdayCodes }) rule.complete = false
                rule.weekdays = weekdayCodes.filter { it in byDay }
            }
            Freq.MONTHLY ->
                when {
                    byDay.size == 1 && byMonthDay.isEmpty() ->
                        nthWeekday(byDay[0])?.let { rule.monthly = it } ?: run { rule.complete = false }
                    byMonthDay.size == 1 && byDay.isEmpty() -> {
                        val day = byMonthDay[0].toIntOrNull()
                        if (day != null && (day == -1 || day in 1..31)) {
                            rule.monthly = MonthlyBy.MonthDay(day)
                        } else {
                            rule.complete = false
                        }
                    }
                    byDay.isNotEmpty() || byMonthDay.isNotEmpty() -> rule.complete = false
                }
            Freq.DAILY, Freq.YEARLY -> if (byDay.isNotEmpty() || byMonthDay.isNotEmpty()) rule.complete = false
        }
        return rule
    }

    /** "2FR", "-1MO", "+3TU": a one-digit ordinal, as the web's pattern allows. */
    private fun nthWeekday(value: String): MonthlyBy.Weekday? {
        if (value.length < 3) return null
        val code = value.takeLast(2)
        val prefix = value.dropLast(2)
        val nth = prefix.toIntOrNull() ?: return null
        if (code !in weekdayCodes || prefix.length > 2 || !(nth == -1 || nth in 1..5)) return null
        return MonthlyBy.Weekday(nth, code)
    }

    /** A date-only or floating UNTIL names its own day; a UTC instant names the day it falls on in [zone]. */
    private fun untilDay(
        value: String,
        zone: ZoneId,
    ): LocalDate? {
        if (value.length != 8 && value.length != 15 && value.length != 16) return null
        val date =
            runCatching {
                LocalDate.of(
                    value.substring(0, 4).toInt(),
                    value.substring(4, 6).toInt(),
                    value.substring(6, 8).toInt(),
                )
            }.getOrNull() ?: return null
        if (value.length == 8) return date
        if (value[8] != 'T') return null
        if (!value.endsWith("Z")) return date
        val time =
            runCatching {
                LocalDateTime.of(
                    date.year,
                    date.month,
                    date.dayOfMonth,
                    value.substring(9, 11).toInt(),
                    value.substring(11, 13).toInt(),
                    value.substring(13, 15).toInt(),
                )
            }.getOrNull() ?: return null
        return time.atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDate()
    }

    private fun sentence(
        rule: Rule,
        start: LocalDate,
    ): String {
        val every = if (rule.interval == 1) "Every ${rule.freq.unit}" else "Every ${rule.interval} ${rule.freq.unit}s"
        var text =
            when (rule.freq) {
                Freq.DAILY -> every
                Freq.WEEKLY -> {
                    val days = rule.weekdays.ifEmpty { listOf(code(start.dayOfWeek)) }
                    val weekdaysOnly = days.size == 5 && "SA" !in days && "SU" !in days
                    if (weekdaysOnly && rule.interval == 1) {
                        "Every weekday"
                    } else {
                        "$every on ${listWords(days.map { weekdayNames.getValue(it) })}"
                    }
                }
                Freq.MONTHLY ->
                    when (val by = rule.monthly ?: MonthlyBy.MonthDay(start.dayOfMonth)) {
                        is MonthlyBy.MonthDay -> "$every on the ${ordinalDay(by.day)}"
                        is MonthlyBy.Weekday ->
                            "$every on the ${ordinalWords.getValue(by.nth)} ${weekdayNames.getValue(by.code)}"
                    }
                Freq.YEARLY -> "$every on ${start.dayOfMonth} ${months[start.monthValue - 1]}"
            }
        when (val end = rule.end) {
            End.Never -> Unit
            is End.Until -> text += ", until ${end.day.dayOfMonth} ${months[end.day.monthValue - 1]} ${end.day.year}"
            is End.Count -> text += ", ${end.n} time${if (end.n == 1) "" else "s"}"
        }
        if (!rule.complete) text += " (with further conditions)"
        return text
    }

    private fun code(day: DayOfWeek): String = weekdayCodes[day.value - 1]

    private fun ordinalDay(day: Int): String {
        if (day == -1) return "last day"
        val suffix =
            when {
                day % 10 == 1 && day != 11 -> "st"
                day % 10 == 2 && day != 12 -> "nd"
                day % 10 == 3 && day != 13 -> "rd"
                else -> "th"
            }
        return "$day$suffix"
    }

    private fun listWords(words: List<String>): String =
        if (words.size <= 1) words.joinToString("") else words.dropLast(1).joinToString(", ") + " and " + words.last()
}
