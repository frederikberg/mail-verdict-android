package com.frederikberg.mailverdict.calendar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Dates and times in the screen's one language, English, laid out as the phone's region has them: its
 * clock style and its first day of the week (from [region]), with the year only when it is not the
 * current one.
 */
class CalendarFormat(
    region: Locale,
    private val zone: ZoneId,
    clock24: Boolean,
    private val today: LocalDate,
) {
    private val locale = Locale.ENGLISH

    /** Times as this phone writes them; the event page's words are built with it in the kit. */
    val clock = CalendarClock(zone, clock24)
    private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", locale)
    private val dayYearFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale)
    private val savedFormat = DateTimeFormatter.ofPattern("d MMM", locale)
    private val shortDayFormat = DateTimeFormatter.ofPattern("EEE d MMM", locale)
    private val shortDayYearFormat = DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)

    private val weeks = WeekFields.of(region)

    val firstDayOfWeek: DayOfWeek = weeks.firstDayOfWeek

    /**
     * The number of the week starting on [weekStart], as the phone's region counts weeks: ISO where weeks
     * start on Monday, so the number holds for every day of the row, also where they start on Sunday.
     */
    fun weekNumber(weekStart: LocalDate): Int = weekStart.get(weeks.weekOfWeekBasedYear())

    fun time(instant: Instant): String = clock.time(instant)

    /** "Tue 02:00": the end of an event that runs into another day. */
    fun weekdayTime(instant: Instant): String {
        val at = instant.atZone(zone)
        return at.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) + " " + clock.wallTime(at.toLocalDateTime())
    }

    /** A wall-clock time as [time] writes it; the width of the List's time column is measured from these. */
    fun wallTime(at: LocalDateTime): String = clock.wallTime(at)

    /** A weekday and time as [weekdayTime] writes it. */
    fun wallWeekdayTime(
        weekday: DayOfWeek,
        at: LocalTime,
    ): String = weekday.getDisplayName(TextStyle.SHORT, locale) + " " + clock.wallTime(at)

    /** "March to June 2027", "November 2027 to February 2028". */
    fun monthSpan(
        from: YearMonth,
        through: YearMonth,
    ): String =
        if (from.year == through.year) {
            "${monthName(from)} to ${monthName(through)} ${through.year}"
        } else {
            "${monthName(from)} ${from.year} to ${monthName(through)} ${through.year}"
        }

    /** "Monday 21 December", with the year when it is not this one. */
    fun dayTitle(day: LocalDate): String = (if (day.year == today.year) dayFormat else dayYearFormat).format(day)

    /** "Thu 24 Dec", with the year when it is not this one. */
    fun shortDayTitle(day: LocalDate): String =
        (if (day.year == today.year) shortDayFormat else shortDayYearFormat).format(day)

    /** When a copy was saved: the time today, the day and time before. */
    fun savedAt(ms: Long): String {
        val at = Instant.ofEpochMilli(ms).atZone(zone)
        return if (at.toLocalDate() ==
            today
        ) {
            clock.wallTime(at.toLocalDateTime())
        } else {
            savedFormat.format(at) + " " + clock.wallTime(at.toLocalDateTime())
        }
    }

    fun monthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)

    fun shortMonthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale)

    /** A day's number in a month grid, "1 Jan" on the first of a month, so a month beginning mid-screen is named. */
    fun monthDayNumber(day: java.time.LocalDate): String =
        if (day.dayOfMonth ==
            1
        ) {
            "1 ${day.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale)}"
        } else {
            "${day.dayOfMonth}"
        }

    fun monthWithYear(
        month: YearMonth,
        alwaysYear: Boolean = false,
    ): String = if (!alwaysYear && month.year == today.year) monthName(month) else "${monthName(month)} ${month.year}"

    /** One letter per weekday, in the order the phone's week runs. */
    fun weekdayLetters(): List<Pair<DayOfWeek, String>> =
        (0L until 7L)
            .map {
                firstDayOfWeek.plus(
                    it,
                )
            }.map { it to it.getDisplayName(TextStyle.NARROW_STANDALONE, locale) }

    fun weekStart(day: LocalDate): LocalDate {
        val back = (day.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
        return day.minusDays(back.toLong())
    }
}

@Composable
fun rememberCalendarFormat(
    zone: ZoneId,
    today: LocalDate,
): CalendarFormat {
    val context = LocalContext.current
    val region = LocalConfiguration.current.locales[0]
    val clock24 =
        android.text.format.DateFormat
            .is24HourFormat(context)
    return remember(region, zone, clock24, today) { CalendarFormat(region, zone, clock24, today) }
}

/**
 * The few colours with one meaning each: red is now (the running event, the time, today), blue is later
 * today, amber is something that waits for the person, green a guest's Accepted. Fixed hues, tuned for
 * the light or dark surface.
 */
data class CalendarColors(
    val now: Color,
    val nowContainer: Color,
    val next: Color,
    val nextContainer: Color,
    val waits: Color,
    val waitsContainer: Color,
    val accepted: Color,
) {
    /** The thin outline round everything amber that waits for the person: amber at 40 %. */
    val waitsOutline: Color get() = waits.copy(alpha = 0.4f)
}

@Composable
fun rememberCalendarColors(): CalendarColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(dark) {
        if (dark) {
            CalendarColors(
                now = Color(0xFFFF6B5E),
                nowContainer = Color(0xFF4A1B17),
                next = Color(0xFF8AB4F8),
                nextContainer = Color(0xFF1B2B45),
                waits = Color(0xFFF5B54A),
                waitsContainer = Color(0xFF3D2C10),
                accepted = Color(0xFF6CCB8A),
            )
        } else {
            CalendarColors(
                now = Color(0xFFC62828),
                nowContainer = Color(0xFFFBE3E1),
                next = Color(0xFF1D4ED8),
                nextContainer = Color(0xFFDDE7F7),
                waits = Color(0xFF9A5B00),
                waitsContainer = Color(0xFFF6E7D2),
                accepted = Color(0xFF15803D),
            )
        }
    }
}

/** A time ("15:30", "3:45 PM") or a range of two ("15:00 – 15:45", "3:00 – 3:45 PM"), as one unit of text. */
private val TIME_RANGE =
    Regex("""\d{1,2}[:.]\d{2}(?:\s?[AaPp]\.?[Mm]\.?)?(?:\s?[–-]\s?\d{1,2}[:.]\d{2}(?:\s?[AaPp]\.?[Mm]\.?)?)?""")

/**
 * [text] with every time and time range held together by no-break spaces: a line wraps before the whole range,
 * never after its dash or between a time and its "PM". Each space is replaced in place, so positions in the text
 * stay where they were.
 */
fun unbreakableTimes(text: String): String =
    TIME_RANGE.replace(text) { match -> match.value.replace(' ', '\u00A0') }
