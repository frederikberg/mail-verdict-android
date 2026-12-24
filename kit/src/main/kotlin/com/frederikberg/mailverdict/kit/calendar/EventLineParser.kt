package com.frederikberg.mailverdict.kit.calendar

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * What the line of the quick event sheet is read against. The phone's clock style, first day of the
 * week, language and region are deliberately not part of it: one line reads the same on every phone.
 */
data class EventLineContext(
    val now: Instant,
    val zone: ZoneId,
    /** The day selected when the sheet opened; null means today. */
    val selectedDay: LocalDate?,
    val defaultDurationMinutes: Int,
    /** The writable calendars a "/name" can pick, in their own order. */
    val calendars: List<CalendarName>,
) {
    data class CalendarName(
        val id: String,
        val name: String,
    )
}

/** A part of the line that was understood, at UTF-16 offsets [start] until [end], the unit a text field's ranges use. */
data class EventLineReading(
    val kind: Kind,
    val start: Int,
    val end: Int,
) {
    enum class Kind { DAY, TIME, DURATION, PLACE, REPEAT, CALENDAR }
}

/** The event a line describes. */
data class EventLineResult(
    /** Everything not understood, in the order typed. */
    val title: String,
    val time: When,
    /** A length typed in the line; null when none was. Without a time the event stays all-day and the length waits for one. */
    val durationMinutes: Int?,
    val place: String?,
    val calendarId: String?,
    val repeatRule: RepeatRule?,
    /** No day was typed: the day is the selected one, or today. */
    val dayFromContext: Boolean,
    /** The event is today, at a time already past. */
    val earlierToday: Boolean,
    /** What was understood, in line order. */
    val readings: List<EventLineReading>,
) {
    sealed interface When {
        data class AllDay(
            val first: LocalDate,
            val last: LocalDate,
        ) : When

        data class Timed(
            val start: LocalDateTime,
            val end: LocalDateTime,
        ) : When
    }
}

/**
 * Reads one typed line ("Lunch with Lena tomorrow 12:30 at Pizzeria Roma") into an event, in English
 * and German at once. Whatever it understands is returned as a reading so it can be shown and taken
 * back; everything else is the title. Of two readings of one kind the later wins and the earlier stays
 * title text. Pure: the clock, zone and calendars come in through the context.
 */
object EventLineParser {
    /**
     * [takenBack] are texts the person took back: a reading covering exactly one of them (any case) is
     * not made, wherever it stands in the line.
     */
    fun parse(
        line: String,
        context: EventLineContext,
        takenBack: List<String> = emptyList(),
    ): EventLineResult = Scanner(line, context, takenBack).run()
}

private object Words {
    val today = setOf("today", "heute")
    val tomorrow = setOf("tomorrow", "tmr", "tmrw", "morgen")
    val dayAfterTomorrow = setOf("übermorgen", "uebermorgen")
    val timeMarkers = setOf("at", "um")
    val rangeStarts = setOf("from", "von")
    val rangeJoins = setOf("to", "bis")
    val dayMarkers = setOf("on", "am")
    val nextMarkers = setOf("next", "nächsten", "nächster", "nächste", "naechsten")
    val everyMarkers = setOf("every", "jeden", "jede", "jedes")
    val durationMarkers = setOf("for", "für")
    val placeMarkers = setOf("at", "bei")
    val noon = setOf("noon", "mittags")
    val dashes = charArrayOf('-', '–')

    /** Day words that count anywhere. */
    val weekdays =
        mapOf(
            "monday" to DayOfWeek.MONDAY,
            "tuesday" to DayOfWeek.TUESDAY,
            "tue" to DayOfWeek.TUESDAY,
            "tues" to DayOfWeek.TUESDAY,
            "wednesday" to DayOfWeek.WEDNESDAY,
            "thursday" to DayOfWeek.THURSDAY,
            "thu" to DayOfWeek.THURSDAY,
            "thur" to DayOfWeek.THURSDAY,
            "thurs" to DayOfWeek.THURSDAY,
            "friday" to DayOfWeek.FRIDAY,
            "fri" to DayOfWeek.FRIDAY,
            "saturday" to DayOfWeek.SATURDAY,
            "sunday" to DayOfWeek.SUNDAY,
            "montag" to DayOfWeek.MONDAY,
            "dienstag" to DayOfWeek.TUESDAY,
            "mittwoch" to DayOfWeek.WEDNESDAY,
            "donnerstag" to DayOfWeek.THURSDAY,
            "freitag" to DayOfWeek.FRIDAY,
            "samstag" to DayOfWeek.SATURDAY,
            "sonnabend" to DayOfWeek.SATURDAY,
            "sonntag" to DayOfWeek.SUNDAY,
        )

    /**
     * English short day words that are also ordinary words ("Buy sun cream"): days only as the last
     * word, before a time or a date, after "on", "next" or "every", or in a span.
     */
    val englishShort =
        mapOf(
            "mon" to DayOfWeek.MONDAY,
            "wed" to DayOfWeek.WEDNESDAY,
            "sat" to DayOfWeek.SATURDAY,
            "sun" to DayOfWeek.SUNDAY,
        )
    val englishShortMarkers = setOf("on", "next", "every")

    /**
     * German two-letter day words ("Do laundry", "So what"): days only with a dot, before a time or a
     * date, after one of [germanMarkers], after "am" when capitalised, or in a span.
     */
    val germanShort =
        mapOf(
            "mo" to DayOfWeek.MONDAY,
            "di" to DayOfWeek.TUESDAY,
            "mi" to DayOfWeek.WEDNESDAY,
            "do" to DayOfWeek.THURSDAY,
            "fr" to DayOfWeek.FRIDAY,
            "sa" to DayOfWeek.SATURDAY,
            "so" to DayOfWeek.SUNDAY,
        )
    val germanMarkers = setOf("nächsten", "nächster", "nächste", "naechsten", "jeden", "jede", "von", "bis")

    /** German three-letter short forms count only with their dot ("Mit." yes, "mit" no). */
    val germanDotted =
        mapOf(
            "mon" to DayOfWeek.MONDAY,
            "die" to DayOfWeek.TUESDAY,
            "mit" to DayOfWeek.WEDNESDAY,
            "don" to DayOfWeek.THURSDAY,
            "fre" to DayOfWeek.FRIDAY,
            "sam" to DayOfWeek.SATURDAY,
            "son" to DayOfWeek.SUNDAY,
        )

    val months =
        mapOf(
            "jan" to 1,
            "january" to 1,
            "januar" to 1,
            "jänner" to 1,
            "feb" to 2,
            "february" to 2,
            "februar" to 2,
            "mar" to 3,
            "march" to 3,
            "mär" to 3,
            "märz" to 3,
            "maerz" to 3,
            "apr" to 4,
            "april" to 4,
            "may" to 5,
            "mai" to 5,
            "jun" to 6,
            "june" to 6,
            "juni" to 6,
            "jul" to 7,
            "july" to 7,
            "juli" to 7,
            "aug" to 8,
            "august" to 8,
            "sep" to 9,
            "sept" to 9,
            "september" to 9,
            "oct" to 10,
            "october" to 10,
            "okt" to 10,
            "oktober" to 10,
            "nov" to 11,
            "november" to 11,
            "dec" to 12,
            "december" to 12,
            "dez" to 12,
            "dezember" to 12,
        )

    val dayUnits = setOf("day", "days", "tag", "tage", "tagen")
    val weekUnits = setOf("week", "weeks", "woche", "wochen")
    val monthUnits = setOf("month", "months", "monat", "monate")
    val yearUnits = setOf("year", "years", "jahr", "jahre")
    val minuteUnits = setOf("min", "mins", "minute", "minutes", "minuten")
    val hourUnits = setOf("h", "hr", "hrs", "hour", "hours", "std", "stunde", "stunden")

    val repeatWords =
        mapOf(
            "daily" to RepeatRule.Frequency.DAILY,
            "täglich" to RepeatRule.Frequency.DAILY,
            "taeglich" to RepeatRule.Frequency.DAILY,
            "weekly" to RepeatRule.Frequency.WEEKLY,
            "wöchentlich" to RepeatRule.Frequency.WEEKLY,
            "woechentlich" to RepeatRule.Frequency.WEEKLY,
            "monthly" to RepeatRule.Frequency.MONTHLY,
            "monatlich" to RepeatRule.Frequency.MONTHLY,
            "yearly" to RepeatRule.Frequency.YEARLY,
            "annually" to RepeatRule.Frequency.YEARLY,
            "jährlich" to RepeatRule.Frequency.YEARLY,
            "jaehrlich" to RepeatRule.Frequency.YEARLY,
        )

    fun frequency(unit: String): RepeatRule.Frequency? =
        when (unit) {
            in dayUnits -> RepeatRule.Frequency.DAILY
            in weekUnits -> RepeatRule.Frequency.WEEKLY
            in monthUnits -> RepeatRule.Frequency.MONTHLY
            in yearUnits -> RepeatRule.Frequency.YEARLY
            else -> null
        }
}

private class Token(
    /** The token as typed. */
    val text: String,
    /** Lower-cased, without trailing ",;!?". */
    val word: String,
    val start: Int,
    /** End of the token without its trailing punctuation. */
    val coreEnd: Int,
)

private fun tokenize(line: String): List<Token> {
    val spaces = setOf(' ', '\t', '\n', '\r', '\u00A0')
    val tokens = mutableListOf<Token>()
    var index = 0
    while (index < line.length) {
        if (line[index] in spaces) {
            index++
            continue
        }
        val start = index
        while (index < line.length && line[index] !in spaces) index++
        var coreEnd = index
        while (coreEnd > start && line[coreEnd - 1] in ",;!?") coreEnd--
        tokens +=
            Token(line.substring(start, index), line.substring(start, coreEnd).lowercase(Locale.ROOT), start, coreEnd)
    }
    return tokens
}

private fun isDigits(s: CharSequence): Boolean = s.isNotEmpty() && s.all { it in '0'..'9' }

/** A dotted date's year: empty (none), four digits, or two for this century; null when it is no year. */
private fun dottedYear(s: String): Pair<Int?, Boolean> =
    when {
        s.isEmpty() -> null to true
        isDigits(s) && s.length == 4 -> s.toInt() to true
        isDigits(s) && s.length == 2 -> 2000 + s.toInt() to true
        else -> null to false
    }

/** A time as typed, before it is read as a time of day. */
private data class TimeAtom(
    val hour: Int,
    val minute: Int,
    val style: Style,
    val pm: Boolean = false,
    val leadingZero: Boolean,
    val count: Int,
) {
    enum class Style { BARE, COLON, AMPM, UHR, HOUR, NOON }

    val isBare get() = style == Style.BARE

    val isColon get() = style == Style.COLON

    /**
     * Minutes after midnight for a time standing alone or starting a range: an hour from 1 to 7, bare
     * or with a colon and without a leading zero, is the afternoon; every other time is taken as
     * written.
     */
    val minutes: Int
        get() =
            when (style) {
                Style.NOON -> 720
                Style.AMPM -> (hour % 12 + if (pm) 12 else 0) * 60 + minute
                Style.BARE, Style.COLON -> (if (!leadingZero && hour in 1..7) hour + 12 else hour) * 60 + minute
                Style.UHR, Style.HOUR -> hour * 60 + minute
            }

    /**
     * Minutes after midnight for a range's end. One that does not say its hour (1 to 12, bare or with a
     * colon, no leading zero) is the first time after the start a 12-hour dial shows as that hour; a
     * result not after the start is moved to the next day by the caller.
     */
    fun endMinutes(start: Int): Int {
        val open = (style == Style.BARE || style == Style.COLON) && !leadingZero && hour in 1..12
        if (!open) return minutes
        val written = hour * 60 + minute
        return when {
            written > start -> written
            written + 720 > start -> written + 720
            else -> written
        }
    }

    /** The atom with a following "am", "pm", "Uhr" or "h" word taken into it. */
    fun followedBy(word: String?): TimeAtom? {
        if (word == null || (style != Style.BARE && style != Style.COLON)) return null
        return when (word) {
            "am", "pm" -> if (hour in 1..12) copy(style = Style.AMPM, pm = word == "pm", count = count + 1) else null
            "uhr" -> copy(style = Style.UHR, count = count + 1)
            "h" -> if (isBare && hour in 13..23) copy(style = Style.HOUR, count = count + 1) else null
            else -> null
        }
    }

    companion object {
        /** A time written in one word: "15", "15:30", "3pm", "3:30pm", "15h", "15uhr", "15.30uhr". */
        fun parse(word: String): TimeAtom? {
            var body = word
            var suffix: Style? = null
            var pm = false
            when {
                body.endsWith("am") || body.endsWith("pm") -> {
                    suffix = Style.AMPM
                    pm = body.endsWith("pm")
                    body = body.dropLast(2)
                }
                body.endsWith("uhr") -> {
                    suffix = Style.UHR
                    body = body.dropLast(3)
                }
                body.endsWith("h") -> {
                    suffix = Style.HOUR
                    body = body.dropLast(1)
                }
            }
            val separator = if (suffix == Style.UHR && '.' in body) "." else ":"
            val pieces = body.split(separator)
            if (pieces.size > 2 || !isDigits(pieces[0]) || pieces[0].length > 2) return null
            val hour = pieces[0].toInt()
            if (hour > 23) return null
            var minute = 0
            if (pieces.size == 2) {
                if (pieces[1].length != 2 || !isDigits(pieces[1]) || pieces[1].toInt() >= 60) return null
                minute = pieces[1].toInt()
            }
            val zero = pieces[0].length == 2 && pieces[0][0] == '0'
            when (suffix) {
                Style.AMPM -> if (hour !in 1..12) return null
                Style.HOUR -> if (pieces.size != 1 || hour !in 13..23) return null
                else -> Unit
            }
            val style = suffix ?: if (pieces.size == 2) Style.COLON else Style.BARE
            return TimeAtom(hour, minute, style, pm, zero, 1)
        }
    }
}

private sealed interface Value {
    val kind: EventLineReading.Kind

    data class Day(
        val first: LocalDate,
        val last: LocalDate,
        /** A weekday alone naming today's weekday: today instead of [first] when a typed time is still ahead. */
        val todayIfLater: Boolean = false,
    ) : Value {
        override val kind get() = EventLineReading.Kind.DAY
    }

    data class Time(
        val start: Int,
        val end: Int?,
    ) : Value {
        override val kind get() = EventLineReading.Kind.TIME
    }

    data class Duration(
        val minutes: Int,
    ) : Value {
        override val kind get() = EventLineReading.Kind.DURATION
    }

    data class Repeat(
        val rule: RepeatRule,
    ) : Value {
        override val kind get() = EventLineReading.Kind.REPEAT
    }

    data class Calendar(
        val id: String,
    ) : Value {
        override val kind get() = EventLineReading.Kind.CALENDAR
    }

    data class Place(
        val text: String,
    ) : Value {
        override val kind get() = EventLineReading.Kind.PLACE
    }
}

private data class Match(
    val first: Int,
    val count: Int,
    val value: Value,
) {
    val tokens get() = first until first + count
}

private class Scanner(
    private val line: String,
    private val context: EventLineContext,
    takenBack: List<String>,
) {
    private val tokens = tokenize(line)
    private val takenBack = takenBack.map { it.lowercase(Locale.ROOT) }.toSet()
    private val now = CalendarTimeRules.wallClock(context.now, context.zone)
    private val today: LocalDate = now.toLocalDate()
    private val nowMinute = now.hour * 60 + now.minute

    fun word(index: Int): String? = tokens.getOrNull(index)?.word

    /** The word with one trailing dot removed, and whether it had one. */
    fun bareWord(index: Int): Pair<String, Boolean>? {
        val w = word(index) ?: return null
        return if (w.endsWith(".") && w.length > 1) w.dropLast(1) to true else w to false
    }

    fun text(
        first: Int,
        count: Int,
    ): String = line.substring(tokens[first].start, tokens[first + count - 1].coreEnd)

    /** A reading over these tokens may be made: its text was not taken back. */
    fun allowed(
        first: Int,
        count: Int,
    ): Boolean = takenBack.isEmpty() || text(first, count).lowercase(Locale.ROOT) !in takenBack

    fun allowed(match: Match): Match? = match.takeIf { allowed(it.first, it.count) }

    // Time

    fun atom(index: Int): TimeAtom? {
        val w = word(index) ?: return null
        if (w in Words.noon) return TimeAtom(12, 0, TimeAtom.Style.NOON, leadingZero = false, count = 1)
        TimeAtom.parse(w)?.let { return it.followedBy(word(index + 1)) ?: it }
        // "15.30 Uhr": a dot is a time only with Uhr.
        val pieces = w.split(".")
        if (pieces.size == 2 && word(index + 1) == "uhr") {
            TimeAtom.parse("${pieces[0]}:${pieces[1]}")?.let { return it.copy(style = TimeAtom.Style.UHR, count = 2) }
        }
        return null
    }

    /**
     * The minutes of a range. "Uhr" after the end holds for both ends. Before an end with am or pm, a
     * bare start is the latest time a 12-hour dial shows as that hour before the end ("10-2pm",
     * "2-4am"; likewise "2:30-4pm"); when none is, it is read as any bare start ("5-4am").
     */
    fun range(
        a: TimeAtom,
        b: TimeAtom,
    ): Pair<Int, Int> {
        var start = a
        if (b.style == TimeAtom.Style.UHR && (start.isBare || start.isColon)) {
            start = start.copy(style = TimeAtom.Style.UHR)
        }
        if (b.style == TimeAtom.Style.AMPM &&
            (start.isBare || start.isColon) &&
            !start.leadingZero &&
            start.hour in 1..12
        ) {
            val end = b.minutes
            val written = start.hour % 12 * 60 + start.minute
            listOf(written + 720, written).firstOrNull { it < end }?.let { return it to end }
        }
        val minutes = start.minutes
        return minutes to b.endMinutes(minutes)
    }

    /** "15:30", "at 9", "from 9 to 10", "9-10:30", "von 9 bis 10 Uhr". */
    fun time(i: Int): Match? {
        var best: Match? = null

        fun offer(
            count: Int,
            start: Int,
            end: Int?,
        ) {
            if (count > (best?.count ?: 0) && allowed(i, count)) best = Match(i, count, Value.Time(start, end))
        }
        val w = word(i) ?: return null
        val marked = w in Words.timeMarkers || w in Words.rangeStarts
        val k = if (marked) i + 1 else i

        // A range in words: [from|at] A to B
        val a = atom(k)
        if (a != null) {
            val b = atom(k + a.count + 1)
            if (word(k + a.count) in Words.rangeJoins && b != null && (marked || !(a.isBare && b.isBare))) {
                val (start, end) = range(a, b)
                offer(k + a.count + 1 + b.count - i, start, end)
            }
        }
        // A range in one word: [at] 9-10:30 [Uhr|pm]
        word(k)?.let { rangeWord ->
            val sides = rangeWord.split(*Words.dashes)
            if (sides.size == 2) {
                val left = TimeAtom.parse(sides[0])
                val parsed = TimeAtom.parse(sides[1])
                if (left != null && parsed != null) {
                    val right = parsed.followedBy(word(k + 1)) ?: parsed
                    if (marked || !(left.isBare && right.isBare)) {
                        val (start, end) = range(left, right)
                        offer(k + right.count - i, start, end)
                    }
                }
            }
        }
        // A single time: at|um A, or a time that says its hour.
        val following = atom(i + 1)
        if (w in Words.timeMarkers && following != null) {
            offer(1 + following.count, following.minutes, null)
        } else if (!marked) {
            val single = atom(i)
            if (single != null && !single.isBare) offer(single.count, single.minutes, null)
        }
        return best
    }

    // Day

    fun startsWithCapital(index: Int): Boolean =
        tokens[index].text.let {
            it.isNotEmpty() &&
                Character.isUpperCase(it.codePointAt(0))
        }

    /** The weekday at [index], given the word before it that announces a day (if any) and whether it stands in a span. */
    fun weekday(
        index: Int,
        marker: String?,
        inSpan: Boolean = false,
    ): DayOfWeek? {
        val (w, dotted) = bareWord(index) ?: return null
        Words.weekdays[w]?.let { return it }
        if (dotted) Words.germanDotted[w]?.let { return it }
        val followed = { time(index + 1) != null || date(index + 1) != null }
        Words.englishShort[w]?.let { day ->
            if (!dotted &&
                (inSpan || index == tokens.size - 1 || marker in Words.englishShortMarkers || followed())
            ) {
                return day
            }
        }
        Words.germanShort[w]?.let { day ->
            if (dotted ||
                inSpan ||
                marker in Words.germanMarkers ||
                followed() ||
                (marker == "am" && startsWithCapital(index))
            ) {
                return day
            }
        }
        return null
    }

    fun dayNumber(index: Int): Int? {
        var w = word(index) ?: return null
        for (suffix in listOf(".", "st", "nd", "rd", "th")) {
            if (w.endsWith(suffix)) {
                w = w.dropLast(suffix.length)
                break
            }
        }
        if (!isDigits(w) || w.length > 2) return null
        return w.toInt().takeIf { it in 1..31 }
    }

    fun month(index: Int): Int? = bareWord(index)?.let { Words.months[it.first] }

    fun year(index: Int): Int? = word(index)?.takeIf { it.length == 4 && isDigits(it) }?.toInt()

    private fun dayOf(
        y: Int,
        m: Int,
        d: Int,
    ): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()

    /** The day of (day, month, year); without a year the next such day from today on. */
    fun resolve(
        d: Int,
        m: Int,
        y: Int?,
    ): LocalDate? {
        if (y != null) return dayOf(y, m, d)
        for (year in today.year..today.year + 8) {
            val day = dayOf(year, m, d)
            if (day != null && day >= today) return day
        }
        return null
    }

    /** The last day of a span written without its year: in the first day's year, or the next. */
    fun resolveEnd(
        d: Int,
        m: Int,
        y: Int?,
        first: LocalDate,
    ): LocalDate? {
        if (y != null) return resolve(d, m, y)?.takeIf { it >= first }
        for (year in listOf(first.year, first.year + 1)) {
            val day = dayOf(year, m, d)
            if (day != null && day >= first) return day
        }
        return null
    }

    /** "24.12.", "24.12.2027", "24.12.27", "2027-12-24", "24 dec [2027]", "24. Dez", "dec 24 [2027]". */
    fun date(i: Int): Pair<LocalDate, Int>? {
        val w = word(i) ?: return null
        val dotted = w.split(".")
        if (dotted.size == 3 &&
            isDigits(dotted[0]) &&
            isDigits(dotted[1]) &&
            dotted[0].length <= 2 &&
            dotted[1].length <= 2
        ) {
            val (y, isYear) = dottedYear(dotted[2])
            if (isYear) return resolve(dotted[0].toInt(), dotted[1].toInt(), y)?.let { it to 1 }
        }
        val dashed = w.split("-")
        if (dashed.size == 3 &&
            dashed[0].length == 4 &&
            dashed[1].length == 2 &&
            dashed[2].length == 2 &&
            dashed.all { isDigits(it) }
        ) {
            return resolve(dashed[2].toInt(), dashed[1].toInt(), dashed[0].toInt())?.let { it to 1 }
        }
        val d1 = dayNumber(i)
        val m1 = month(i + 1)
        if (d1 != null && m1 != null) {
            val y = year(i + 2)
            return resolve(d1, m1, y)?.let { it to if (y == null) 2 else 3 }
        }
        val m2 = month(i)
        val d2 = dayNumber(i + 1)
        if (m2 != null && d2 != null) {
            val y = year(i + 2)
            return resolve(d2, m2, y)?.let { it to if (y == null) 2 else 3 }
        }
        return null
    }

    private fun next(
        from: LocalDate,
        weekday: DayOfWeek,
        includingToday: Boolean,
    ): LocalDate =
        from.with(
            if (includingToday) TemporalAdjusters.nextOrSame(weekday) else TemporalAdjusters.next(weekday),
        )

    fun day(i: Int): Match? {
        var best: Match? = null

        fun offer(
            count: Int,
            first: LocalDate,
            last: LocalDate = first,
            todayIfLater: Boolean = false,
        ) {
            if (count > (best?.count ?: 0) && allowed(i, count)) {
                best = Match(i, count, Value.Day(first, last, todayIfLater))
            }
        }
        val (w, _) = bareWord(i) ?: return null

        if (w in Words.today) offer(1, today)
        if (w in Words.tomorrow) offer(1, today.plusDays(1))
        if (w in Words.dayAfterTomorrow) offer(1, today.plusDays(2))

        // in 3 days, in 2 Wochen
        if (w == "in") {
            val n = word(i + 1)?.takeIf { isDigits(it) }?.toIntOrNull()
            val unit = bareWord(i + 2)?.first
            if (n != null && n >= 1 && unit != null) {
                if (unit in Words.dayUnits) offer(3, today.plusDays(n.toLong()))
                if (unit in Words.weekUnits) offer(3, today.plusDays(7L * n))
            }
        }

        // [on|am] fri, [on|am] 24.12., fri 24.12.
        val marked = w in Words.dayMarkers
        val k = if (marked) i + 1 else i
        weekday(k, if (marked) w else null)?.let { weekday ->
            val dated = date(k + 1)
            if (dated !=
                null
            ) {
                offer(k + 1 + dated.second - i, dated.first)
            } else {
                offer(k + 1 - i, next(today, weekday, false), todayIfLater = weekday == today.dayOfWeek)
            }
        }
        date(k)?.let { (date, count) -> offer(k + count - i, date) }

        // next fri: that weekday in the week after the one holding today, weeks running Monday to Sunday.
        if (w in Words.nextMarkers) {
            weekday(i + 1, w)?.let { weekday ->
                val weekStart = today.minusDays((today.dayOfWeek.value - 1).toLong())
                offer(2, weekStart.plusDays(7L + weekday.value - 1))
            }
        }

        // Spans: mon to wed, von Mo bis Mi, 24-26 dec, 24.-26.12., 24 dec to 2 jan
        val s = if (w in Words.rangeStarts) i + 1 else i
        if (word(s + 1) in Words.rangeJoins) {
            val fromDay = weekday(s, null, inSpan = true)
            val toDay = weekday(s + 2, null, inSpan = true)
            if (fromDay != null && toDay != null) {
                val first = next(today, fromDay, false)
                offer(s + 3 - i, first, next(first, toDay, true))
            }
        }
        date(s)?.let { (first, count) ->
            val last = date(s + count + 1)
            if (word(s + count) in Words.rangeJoins && last != null && last.first >= first) {
                offer(s + count + 1 + last.second - i, first, last.first)
            }
        }
        spanInOneWord(i, word(i)!!)?.let { (count, first, last) -> offer(count, first, last) }
        return best
    }

    /** "24-26 dec [2027]", "24.-26.12.[2027]". */
    private fun spanInOneWord(
        i: Int,
        w: String,
    ): Triple<Int, LocalDate, LocalDate>? {
        val sides = w.split(*Words.dashes)
        if (sides.size != 2) return null
        val left = sides[0].removeSuffix(".")
        if (!isDigits(left) || left.length > 2) return null
        val d1 = left.toInt()
        val right = sides[1].split(".")
        if (right.size == 3 &&
            isDigits(right[0]) &&
            isDigits(right[1]) &&
            right[0].length <= 2 &&
            right[1].length <= 2
        ) {
            val (y, isYear) = dottedYear(right[2])
            if (!isYear) return null
            val m = right[1].toInt()
            val first = resolve(d1, m, y) ?: return null
            val last = resolveEnd(right[0].toInt(), m, y, first) ?: return null
            return Triple(1, first, last)
        }
        if (!isDigits(sides[1]) || sides[1].length > 2) return null
        val m = month(i + 1) ?: return null
        val y = year(i + 2)
        val first = resolve(d1, m, y) ?: return null
        val last = resolveEnd(sides[1].toInt(), m, y, first) ?: return null
        return Triple(if (y == null) 2 else 3, first, last)
    }

    // Length, repeat, calendar

    fun duration(i: Int): Match? {
        val w = word(i) ?: return null
        val marked = w in Words.durationMarkers
        val k = if (marked) i + 1 else i
        val first = word(k) ?: return null

        fun amount(s: String): Double? {
            if (s.isEmpty() ||
                !s.all { it in '0'..'9' || it == '.' || it == ',' } ||
                !s.first().isDigit() ||
                !s.last().isDigit() ||
                s.count { it == '.' || it == ',' } > 1
            ) {
                return null
            }
            return s.replace(',', '.').toDoubleOrNull()
        }

        // A whole number from 13 to 23 with "h" is an hour, a length only directly after "for".
        fun minutes(
            number: String,
            rawUnit: String,
        ): Int? {
            val value = amount(number) ?: return null
            val unit = rawUnit.removeSuffix(".")
            val result =
                when (unit) {
                    in Words.minuteUnits -> value
                    in Words.hourUnits ->
                        if (unit == "h" &&
                            !marked &&
                            isDigits(number) &&
                            number.toInt() in 13..23
                        ) {
                            return null
                        } else {
                            value * 60
                        }
                    else -> return null
                }
            return Math.round(result).toInt().takeIf { it > 0 }
        }

        // "45min", "1.5h"
        val split = first.indexOfFirst { !(it in '0'..'9' || it == '.' || it == ',') }
        if (split >= 0) {
            minutes(first.substring(0, split), first.substring(split))?.let {
                return allowed(Match(i, k + 1 - i, Value.Duration(it)))
            }
        }
        // "45 min", "2 hours"
        val unit = word(k + 1) ?: return null
        return minutes(first, unit)?.let { allowed(Match(i, k + 2 - i, Value.Duration(it))) }
    }

    fun repetition(i: Int): Match? {
        val (w, _) = bareWord(i) ?: return null
        Words.repeatWords[w]?.let { return allowed(Match(i, 1, Value.Repeat(RepeatRule(it)))) }
        if (w in Words.everyMarkers) {
            bareWord(
                i + 1,
            )?.first?.let(Words::frequency)?.let { return allowed(Match(i, 2, Value.Repeat(RepeatRule(it)))) }
            weekday(i + 1, w)?.let {
                return allowed(
                    Match(i, 2, Value.Repeat(RepeatRule(RepeatRule.Frequency.WEEKLY, weekdays = listOf(it)))),
                )
            }
        }
        if (w in Words.everyMarkers || w == "alle") {
            val n = word(i + 1)?.takeIf { isDigits(it) }?.toIntOrNull()
            val frequency = bareWord(i + 2)?.first?.let(Words::frequency)
            if (n != null &&
                n >= 1 &&
                frequency != null
            ) {
                return allowed(Match(i, 3, Value.Repeat(RepeatRule(frequency, interval = n))))
            }
        }
        return null
    }

    fun calendar(i: Int): Match? {
        val w = word(i) ?: return null
        if (!w.startsWith("/") || w.length < 2) return null
        val typed = w.drop(1)
        val found =
            context.calendars.firstOrNull { it.name.lowercase(Locale.ROOT) == typed }
                ?: context.calendars.firstOrNull { it.name.lowercase(Locale.ROOT).startsWith(typed) }
                ?: return null
        return allowed(Match(i, 1, Value.Calendar(found.id)))
    }

    // Place

    /** Where a place begins at [i]: the first token of the place, and whether that token starts with "@". */
    fun placeStart(
        i: Int,
        free: (Int) -> Boolean,
    ): Pair<Int, Boolean>? {
        if (!free(i)) return null
        val w = word(i) ?: return null
        if (w in Words.placeMarkers && free(i + 1) && time(i) == null) {
            val first = tokens[i + 1].text.codePointAt(0)
            if (Character.isUpperCase(first) || first in '0'.code..'9'.code) return i + 1 to false
        }
        if (w == "@" && free(i + 1)) return i + 1 to false
        if (w.startsWith("@") && w.length > 1) return i to true
        return null
    }

    // Run

    fun run(): EventLineResult {
        val found = mutableListOf<Match>()
        var i = 0
        while (i < tokens.size) {
            // The first listed kind wins a tie.
            val winner =
                listOfNotNull(
                    day(i),
                    time(i),
                    duration(i),
                    repetition(i),
                    calendar(i),
                ).maxByOrNull { it.count }
            if (winner != null) {
                found += winner
                i += winner.count
            } else {
                i++
            }
        }

        // The later of two readings of one kind wins; a time range fixes the end, so a typed length beside one stays text.
        val kept = mutableMapOf<EventLineReading.Kind, Match>()
        for (match in found) kept[match.value.kind] = match
        if ((kept[EventLineReading.Kind.TIME]?.value as? Value.Time)?.end !=
            null
        ) {
            kept.remove(EventLineReading.Kind.DURATION)
        }

        val used = mutableSetOf<Int>()
        kept.values.forEach { used += it.tokens }
        val free = { index: Int -> index in tokens.indices && index !in used }

        var place: Match? = null
        var j = 0
        while (j < tokens.size) {
            val startAt = placeStart(j, free)
            if (startAt == null) {
                j++
                continue
            }
            val (start, at) = startAt
            var end = start + 1
            while (free(end) && placeStart(end, free) == null) end++
            if (allowed(j, end - j)) {
                place =
                    Match(
                        j,
                        end - j,
                        Value.Place(line.substring(tokens[start].start + if (at) 1 else 0, tokens[end - 1].coreEnd)),
                    )
            }
            j = end
        }
        place?.let { used += it.tokens }

        val readings = (kept.values + listOfNotNull(place)).map { reading(it) }.sortedBy { it.start }

        val title =
            tokens.indices
                .filter { it !in used }
                .joinToString(" ") { tokens[it].text }
                .trim(' ', ',', ';', ':', '-', '–')

        val repeatRule = (kept[EventLineReading.Kind.REPEAT]?.value as? Value.Repeat)?.rule
        val contextDay = context.selectedDay ?: today
        var first = contextDay
        var last = contextDay
        var dayFromContext = true
        val typedDay = kept[EventLineReading.Kind.DAY]?.value as? Value.Day
        val typedTime = kept[EventLineReading.Kind.TIME]?.value as? Value.Time
        if (typedDay != null) {
            // A weekday alone is its next start still ahead of now: today for a time later than now.
            val ahead = typedDay.todayIfLater && typedTime != null && typedTime.start > nowMinute
            first = if (ahead) today else typedDay.first
            last = if (ahead) today else typedDay.last
            dayFromContext = false
        } else if (repeatRule != null && repeatRule.weekdays.size == 1) {
            first = next(today, repeatRule.weekdays[0], true)
            last = first
            dayFromContext = false
        }

        val durationMinutes = (kept[EventLineReading.Kind.DURATION]?.value as? Value.Duration)?.minutes
        var earlierToday = false
        val time =
            if (typedTime != null) {
                val start = first.atStartOfDay().plusMinutes(typedTime.start.toLong())
                val endMinute = typedTime.end
                val end =
                    if (endMinute != null) {
                        last.atStartOfDay().plusMinutes(
                            (
                                if (endMinute >
                                    typedTime.start
                                ) {
                                    endMinute
                                } else {
                                    endMinute + 1440
                                }
                            ).toLong(),
                        )
                    } else {
                        last.atStartOfDay().plusMinutes(
                            (
                                typedTime.start +
                                    (durationMinutes ?: context.defaultDurationMinutes)
                            ).toLong(),
                        )
                    }
                earlierToday = first == today && typedTime.start < nowMinute
                EventLineResult.When.Timed(start, end)
            } else {
                EventLineResult.When.AllDay(first, last)
            }

        return EventLineResult(
            title = title,
            time = time,
            durationMinutes = durationMinutes,
            place = (place?.value as? Value.Place)?.text,
            calendarId = (kept[EventLineReading.Kind.CALENDAR]?.value as? Value.Calendar)?.id,
            repeatRule = repeatRule,
            dayFromContext = dayFromContext,
            earlierToday = earlierToday,
            readings = readings,
        )
    }

    private fun reading(match: Match): EventLineReading =
        EventLineReading(match.value.kind, tokens[match.first].start, tokens[match.first + match.count - 1].coreEnd)
}
