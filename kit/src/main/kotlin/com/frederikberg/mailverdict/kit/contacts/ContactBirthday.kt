package com.frederikberg.mailverdict.kit.contacts

import java.time.DateTimeException
import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit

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
