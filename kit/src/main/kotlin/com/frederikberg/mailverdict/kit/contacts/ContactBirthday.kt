package com.frederikberg.mailverdict.kit.contacts

import java.time.DateTimeException
import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * A contact's birthday as the server stores it: `1992-03-12`, `19920312`, or without a year, `--03-12`
 * (`--0312`). Apple's vCard 3.0 cards write an unknown year as 1604, which is read as unknown too. 29
 * February falls on the 28th in a year without one.
 */
data class ContactBirthday(
    val monthDay: MonthDay,
    val year: Int?,
) {
    /** The next birthday on or after [today]. */
    fun next(today: LocalDate): LocalDate {
        val thisYear = monthDay.atYear(today.year)
        return if (thisYear.isBefore(today)) monthDay.atYear(today.year + 1) else thisYear
    }

    fun daysUntil(today: LocalDate): Int = ChronoUnit.DAYS.between(today, next(today)).toInt()

    /** The age the next birthday turns, when the year is known. */
    fun turns(today: LocalDate): Int? = year?.let { next(today).year - it }

    /** How a list row marks it: [BirthdayMark.Today], [BirthdayMark.Soon] for the next seven days, else nothing. */
    fun mark(today: LocalDate): BirthdayMark? {
        val days = daysUntil(today)
        return when {
            days == 0 -> BirthdayMark.Today
            days <= SOON_DAYS -> BirthdayMark.Soon(next(today))
            else -> null
        }
    }

    companion object {
        /** Days ahead a birthday is marked as coming up. */
        const val SOON_DAYS = 7

        /** The year Apple's cards put in a birthday whose year is not known. */
        private const val APPLE_UNKNOWN_YEAR = 1604

        /** How many years back a birthday that never had a year starts when "Year unknown" is switched off. */
        private const val YEARS_BACK_WITHOUT_ONE = 30

        /** A birthday as the form writes it: `1992-03-12`, or `--03-12` without a year; 29 February is the 28th in a year without one. */
        fun text(
            day: MonthDay,
            year: Int?,
        ): String =
            if (year == null) {
                "--%02d-%02d".format(Locale.ROOT, day.monthValue, day.dayOfMonth)
            } else {
                "%04d-%02d-%02d".format(Locale.ROOT, year, day.monthValue, day.atYear(year).dayOfMonth)
            }

        /**
         * "Year unknown" switched off again on [raw], a birthday without its year: the year comes back from
         * [before], the birthday as it was when the switch went on (kept while the form is open), written the
         * way [before] wrote it when the day is still the same, so the stored text is unchanged. Only a birthday
         * that had no year while the form was open gets one [YEARS_BACK_WITHOUT_ONE] years before [today].
         */
        fun withYearAgain(
            raw: String,
            before: String?,
            today: LocalDate,
        ): String {
            val now = parse(raw) ?: return raw
            val then = parse(before)
            if (then?.year != null && then.monthDay == now.monthDay) return before.orEmpty()
            return text(now.monthDay, then?.year ?: (today.year - YEARS_BACK_WITHOUT_ONE))
        }

        fun parse(raw: String?): ContactBirthday? {
            val text = raw?.trim()?.substringBefore('T') ?: return null
            val digits = text.filter { it.isDigit() }
            return try {
                when {
                    text.startsWith("--") && digits.length == 4 ->
                        ContactBirthday(MonthDay.of(digits.take(2).toInt(), digits.takeLast(2).toInt()), null)
                    digits.length == 8 ->
                        ContactBirthday(
                            MonthDay.of(digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt()),
                            digits.take(4).toInt().takeIf { it != APPLE_UNKNOWN_YEAR },
                        )
                    else -> null
                }
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}

sealed interface BirthdayMark {
    data object Today : BirthdayMark

    data class Soon(
        val day: LocalDate,
    ) : BirthdayMark
}
