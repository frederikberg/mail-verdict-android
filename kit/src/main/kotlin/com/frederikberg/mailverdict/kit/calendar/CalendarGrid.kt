package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * The arithmetic of the time grids (Day, 3 Days, Week), in dp: every position is a function of the hour height,
 * which is fixed, so the whole day's height is known before anything is drawn and one vertical offset serves every
 * page.
 */
object CalendarGridGeometry {
    const val HOUR_HEIGHT = 48f

    /** Room above 00:00 and below 24:00, so the first and last hour's labels are drawn whole. */
    const val EDGE_PADDING = 10f

    const val CONTENT_HEIGHT = 2 * EDGE_PADDING + 24 * HOUR_HEIGHT

    /** Where minute [minute] of a day (0 to 1440) is drawn, from the top of the grid's content. */
    fun y(minute: Float): Float = EDGE_PADDING + minute / 60f * HOUR_HEIGHT

    /** The minute of the day at [y], not clamped. */
    fun minute(y: Float): Float = (y - EDGE_PADDING) / HOUR_HEIGHT * 60f

    /** The column under [x] of a page [width] wide holding [columns] days, 0 to `columns - 1`. */
    fun column(
        x: Float,
        width: Float,
        columns: Int,
    ): Int {
        if (width <= 0f || columns <= 0) return 0
        return (x / (width / columns)).toInt().coerceIn(0, columns - 1)
    }

    /**
     * Where a block sits across its day column [columnWidth] wide, as its left edge and width: side by side with
     * what it overlaps, reaching the right edge when nothing there overlaps it; a lifted block takes the whole column.
     */
    fun blockSpan(
        block: CalendarGridBlock,
        columnWidth: Float,
    ): Pair<Float, Float> {
        if (block.phase == CalendarGridBlock.Phase.Lifted) return 0f to columnWidth
        val share = columnWidth / maxOf(block.columns, 1)
        val x = share * block.column
        return x to if (block.expandable) columnWidth - x else share
    }

    /** The block a finger at [x] (within the column) and [minute] touches: the one drawn on top. */
    fun block(
        column: CalendarGridColumn,
        x: Float,
        minute: Float,
        columnWidth: Float,
    ): CalendarGridBlock? =
        column.blocks.lastOrNull { block ->
            val (left, width) = blockSpan(block, columnWidth)
            block.phase != CalendarGridBlock.Phase.Ghost &&
                block.startMinute <= minute &&
                minute < block.endMinute &&
                left <= x &&
                x < left + width
        }

    /** The offset a grid opens at: [minute] a third of the way down what is visible between the insets, kept inside the content. */
    fun openingOffset(
        minute: Int,
        viewportHeight: Float,
        topInset: Float,
        bottomInset: Float,
    ): Float {
        val visible = maxOf(viewportHeight - topInset - bottomInset, 0f)
        val wanted = y(minute.toFloat()) - visible / 3f - topInset
        val lowest = -topInset
        val highest = maxOf(CONTENT_HEIGHT + bottomInset - viewportHeight, lowest)
        return wanted.coerceIn(lowest, highest)
    }

    /** The minute a grid opens on: now on today, 08:00 on any other day. */
    fun openingMinute(
        showsToday: Boolean,
        now: Instant,
        clock: CalendarClock,
    ): Int = if (showsToday) minuteOfDay(now, clock) else 8 * 60

    /**
     * Where a page opens: on today with now a third down what is visible; on any other day with the hour before its
     * first timed event ([firstMinute], the earliest across its columns) at the top, 07:00 when it has none. Either
     * way it starts at a whole hour, that hour's line [EDGE_PADDING] under the edge so its label is whole, unless at
     * the end of the day that would take the minute meant a third down out of sight.
     */
    fun opening(
        showsToday: Boolean,
        nowMinute: Int,
        firstMinute: Int?,
        viewportHeight: Float,
        bottomInset: Float,
    ): Float {
        val highest = maxOf(CONTENT_HEIGHT + bottomInset - viewportHeight, 0f)
        if (!showsToday) {
            val top = firstMinute?.let { maxOf(it / 60 - 1, 0) * 60 } ?: (7 * 60)
            return (y(top.toFloat()) - EDGE_PADDING).coerceIn(0f, highest)
        }
        val wanted = openingOffset(nowMinute, viewportHeight, 0f, bottomInset).coerceAtLeast(0f)
        val hour = (minute(wanted + EDGE_PADDING) / 60f).toInt().coerceIn(0, 24)
        val atHour = (y(hour * 60f) - EDGE_PADDING).coerceIn(0f, highest)
        val visible = maxOf(viewportHeight - bottomInset, 0f)
        return if (y(nowMinute.toFloat()) - atHour <= visible) atHour else wanted
    }

    /**
     * The block a finger at [x] and [minute] touches, or where it touches none, the nearest block of that column
     * within [slopMinutes] above or below: a short event is a thin target, and a press that just misses it should
     * not start a new event instead.
     */
    fun blockNear(
        column: CalendarGridColumn,
        x: Float,
        minute: Float,
        columnWidth: Float,
        slopMinutes: Float,
    ): CalendarGridBlock? =
        block(column, x, minute, columnWidth)
            ?: column.blocks
                .filter { block ->
                    val (left, width) = blockSpan(block, columnWidth)
                    block.phase != CalendarGridBlock.Phase.Ghost && left <= x && x < left + width
                }.map { block ->
                    block to
                        when {
                            minute < block.startMinute -> block.startMinute - minute
                            else -> minute - block.endMinute
                        }
                }.filter { (_, distance) -> distance <= slopMinutes }
                .minByOrNull { it.second }
                ?.first

    internal fun minuteOfDay(
        at: Instant,
        clock: CalendarClock,
    ): Int = CalendarTimeRules.wallClock(at, clock.zone).let { it.hour * 60 + it.minute }
}

/** How a block, a pill or a chip is drawn: the looks of the design's marks. */
enum class CalendarBlockStyle {
    /** Tinted with a strong left edge: yours, or accepted. */
    Solid,

    /** Not answered. */
    Outlined,

    /** Tentative. */
    Striped,

    /** Marked Free: pale, without the strong edge; it does not block time. */
    Free,
    ;

    companion object {
        /** An event waiting on the phone has no answer to show: yours, or Free. */
        fun of(
            look: EventLook,
            queued: Boolean = false,
        ): CalendarBlockStyle =
            when (if (queued) EventLook.Presence.Solid else look.presence) {
                EventLook.Presence.Hollow -> Outlined
                EventLook.Presence.Hatched -> Striped
                EventLook.Presence.Solid, EventLook.Presence.Declined -> if (look.free) Free else Solid
            }
    }
}

/** One event's block in a day column. */
data class CalendarGridBlock(
    val key: EventKey,
    val day: LocalDate,
    /** The part drawn in this day's column, in minutes from its midnight; never shorter than [MINIMUM_MINUTES]. */
    val startMinute: Int,
    val endMinute: Int,
    /** Side by side with what it overlaps: the column within its group and how many there are. */
    val column: Int,
    val columns: Int,
    /** Nothing to its right overlaps it, so it reaches the column's right edge. */
    val expandable: Boolean,
    val title: String,
    /** The second line, said as the List says it; null for a new block being placed. */
    val detail: EventDetail?,
    /** "16:45 – 17:30": a lifted block's new times, said in place of the detail. */
    val movingTimes: String?,
    val color: String,
    val style: CalendarBlockStyle,
    val struck: Boolean,
    /** Over already today: its words are drawn dimmed, its ground kept. */
    val dimmed: Boolean,
    /** Made on this phone and not on the server yet. */
    val queued: QueueMark?,
    val phase: Phase,
    /** "Dentist, 15:00 to 15:45, Personal". */
    val spoken: String,
) {
    enum class Phase {
        Normal,

        /** Drawn faded where it was while it is being moved. */
        Ghost,

        /** Being moved: drawn where it would land, with its new times. */
        Lifted,
    }

    /** The lifted block and its ghost are one event drawn twice. */
    val id: String get() = if (phase == Phase.Lifted) "$key lifted" else key.toString()

    companion object {
        const val MINIMUM_MINUTES = 20
    }
}

/** What is known of a grid column's day: never drawn as free unless its month was read. */
enum class CalendarDayKnown { Known, Loading, NotSaved, Failed }

/** One day column of a grid page. */
data class CalendarGridColumn(
    val day: LocalDate,
    val isToday: Boolean,
    val isSelected: Boolean,
    val known: CalendarDayKnown,
    val blocks: List<CalendarGridBlock>,
    /** The now line's minute, on today's column only. */
    val nowMinute: Int?,
    /**
     * The day's birthdays from the phone's Birthdays calendar, by title, where they stand as a cake beside the day's
     * number above the grid instead of in the all-day area (see [CalendarGridBuilder.page]).
     */
    val birthdays: List<BirthdayEntry> = emptyList(),
)

/**
 * An all-day event, or a timed event's whole days between its first and last, in the all-day area above the grid:
 * one pill across the days it covers on the page, in its lane.
 */
data class CalendarAllDayItem(
    val key: EventKey,
    val startColumn: Int,
    val endColumn: Int,
    val lane: Int,
    val title: String,
    val color: String,
    val style: CalendarBlockStyle,
    val struck: Boolean,
    /** Part of a series: drawn with the repeat mark where the pill has room for it. */
    val repeats: Boolean,
    /** It runs on before the page's first day or after its last: that end is drawn square. */
    val continuesBefore: Boolean,
    val continuesAfter: Boolean,
    val queued: Boolean,
    val spoken: String,
) {
    /** Where a pill is drawn, in dp from the area's top left. */
    data class Frame(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
    )

    /**
     * Where the pill is drawn on a page whose columns are [columnWidth] wide, its lane [rowHeight] high with [gap]
     * under each pill: exactly across the columns it covers, less a dp at either end, never wider whatever its title.
     * The pill's view takes this frame as given and fits its words into it.
     */
    fun frame(
        columnWidth: Float,
        rowHeight: Float,
        gap: Float,
    ): Frame {
        val columns = (endColumn - startColumn + 1).toFloat()
        val inset = minOf(1f, columnWidth * columns / 4f)
        return Frame(
            columnWidth * startColumn + inset,
            rowHeight * lane,
            maxOf(columnWidth * columns - 2 * inset, 0f),
            maxOf(rowHeight - gap, 0f),
        )
    }
}

/** Days of a page whose month is not known, next to each other and for the same reason: said once across them. */
data class CalendarUnknownRun(
    val startColumn: Int,
    val endColumn: Int,
    val known: CalendarDayKnown,
    val month: YearMonth,
    /** The server's words, when the month's read failed. */
    val failure: String?,
)

/** One page of a time grid: its day columns, the all-day area above them, and the now line. */
data class CalendarGridPage(
    val firstDay: LocalDate,
    val columns: List<CalendarGridColumn>,
    /** Every all-day item of the page, each in its lane; none is left out. How many lanes show at once is [CalendarAllDayArea]'s. */
    val allDay: List<CalendarAllDayItem>,
    /** The lanes the page's all-day items take. */
    val allDayLanes: Int,
    val unknownRuns: List<CalendarUnknownRun>,
    /** The now line's minute while today is on the page. */
    val nowMinute: Int?,
) {
    val days: List<LocalDate> get() = columns.map { it.day }
}

/**
 * How many lanes of pills the all-day area above a time grid shows at once, in rows; the area is that many measured
 * rows high and scrolls the rest.
 *
 * As tall as the page needs, up to three rows; a page needing more shows three and a half, the half row saying there
 * is more to scroll to. Nothing above the grid changes height under the reader: the height follows the page only
 * when the person turns to another one (or a day is chosen elsewhere), and a change arriving while they read only
 * ever grows it, once, when it needs a row the area does not show. While an event is being moved, a page turned by
 * holding it at an edge counts as such a change, so the grid never shifts under the finger.
 */
data class CalendarAllDayArea(
    /** The rows shown, 0 when the page has no all-day item. */
    val rows: Float = 0f,
) {
    /** The person turned to a page with [lanes] lanes: the area takes its height. */
    fun pageTurned(lanes: Int): CalendarAllDayArea = CalendarAllDayArea(rows(lanes))

    /** The page in view changed while being read: the area grows when the page now needs more, and never shrinks. */
    fun contentChanged(lanes: Int): CalendarAllDayArea = CalendarAllDayArea(maxOf(rows, rows(lanes)))

    companion object {
        /** Rows shown whole before the area scrolls. */
        const val WHOLE_ROWS = 3

        /** The rows a page with [lanes] lanes would show on its own. */
        fun rows(lanes: Int): Float = if (lanes > WHOLE_ROWS) WHOLE_ROWS + 0.5f else maxOf(lanes, 0).toFloat()
    }
}

/** A lifted event being dragged, or a new block being placed: where it would land now. */
data class CalendarDragPreview(
    val key: EventKey,
    val start: Instant,
    val end: Instant,
    /** A new block placed on empty time, not an event yet: drawn with this title. */
    val newTitle: String? = null,
)

/** Everything a grid page or a month row is drawn from: the calendar as the store holds it, moves under way, the drag. */
data class CalendarGridInput(
    val days: Map<LocalDate, List<CalendarDayEntry>>,
    val events: Map<EventKey, EventInstanceOut>,
    val queued: Map<EventKey, QueuedCreate>,
    val calendars: Map<String, CalendarResponse>,
    /** The calendars in the server's order, the order of the calendars sheet: a day's all-day events stand in it. */
    val calendarOrder: List<String>,
    val knownMonths: Set<YearMonth>,
    val months: Map<YearMonth, MonthStatus>,
    val online: Boolean,
    val selectedDay: LocalDate,
    val now: Instant,
    val clock: CalendarClock,
    /** Events dropped and not answered yet, drawn where they were dropped. */
    val placed: Map<EventKey, CalendarOccurrence> = emptyMap(),
    val drag: CalendarDragPreview? = null,
    /** Week and Month show week numbers: this phone's choice. */
    val showsWeekNumbers: Boolean = true,
    /** The phone's Birthdays drawn, by their key. */
    val birthdays: Map<EventKey, BirthdayEntry> = emptyMap(),
) {
    /** [day]'s birthdays, by title. */
    fun birthdaysOn(day: LocalDate): List<BirthdayEntry> =
        birthdays.values.filter { it.day == day }.sortedWith(compareBy({ it.title }, { it.key.objectId }))

    val today: LocalDate get() = now.atZone(clock.zone).toLocalDate()

    /** Whether a day's entry under [key] has something to draw from. Nothing else takes a lane or a column. */
    fun draws(key: EventKey): Boolean = key in events || key in queued

    companion object {
        /** The calendar store's [state] as the List draws it, by [EventDrawRules], with the queue's events among them. */
        fun of(
            state: CalendarState,
            now: Instant,
            clock: CalendarClock,
            placed: Map<EventKey, CalendarOccurrence> = emptyMap(),
            drag: CalendarDragPreview? = null,
        ): CalendarGridInput {
            val calendars = state.calendars.orEmpty().associateBy { it.id }
            val known = state.loadedMonths
            val listed =
                known.sorted().flatMap { state.events[it].orEmpty() }.filter {
                    EventDrawRules.drawn(
                        it,
                        calendars,
                        state.ownAddresses,
                        state.showDeclined,
                        state.keptDeclined,
                        state.heldDeletes,
                    )
                } + state.drawnBirthdays.map { it.event }
            val drawn = listed + state.queue.map { it.instance() }
            return CalendarGridInput(
                days = CalendarDays.bucket(drawn.mapNotNull { CalendarOccurrence.of(it) }, clock.zone),
                events = listed.associateBy { EventKey.of(it) },
                queued = state.queue.associateBy { it.key },
                calendars = calendars,
                calendarOrder = state.calendars.orEmpty().map { it.id },
                knownMonths = known,
                months = state.months,
                online = state.online,
                selectedDay = state.selectedDay,
                now = now,
                clock = clock,
                placed = placed,
                drag = drag,
                showsWeekNumbers = state.showsWeekNumbers,
                birthdays = state.drawnBirthdays.associateBy { it.key },
            )
        }
    }
}

/** Builds the grid's pages: what each day column draws, worked out here so the view only places it. */
object CalendarGridBuilder {
    /**
     * The page of [count] days from [firstDay]. With [birthdaysInHeaders] a birthday stands as a cake beside its day's
     * number above the grid and leaves the all-day area, where it would be the last row and the first a full day
     * hides: 3 Days and Week always (their day headers), Day while the week strip heads it. Day on a short window has
     * neither and keeps the row.
     */
    fun page(
        firstDay: LocalDate,
        count: Int,
        input: CalendarGridInput,
        birthdaysInHeaders: Boolean = count > 1,
    ): CalendarGridPage {
        val pageDays = (0 until count).map { firstDay.plusDays(it.toLong()) }
        val (days, landing) = placedDays(pageDays, input)
        val today = input.today
        val nowMinute = CalendarGridGeometry.minuteOfDay(input.now, input.clock)
        val marks = CalendarDays.todayMarks(input.days[today].orEmpty(), input.now)
        val columns =
            pageDays.map { day ->
                val entries = days[day].orEmpty().filter { !it.segment.isAllDayRow && input.draws(it.occurrence.key) }
                val known = knownState(day, input)
                CalendarGridColumn(
                    day = day,
                    isToday = day == today,
                    isSelected = day == input.selectedDay,
                    known = known,
                    blocks =
                        if (known == CalendarDayKnown.Known) {
                            blocks(entries, landing[day].orEmpty(), input, if (day == today) marks else null)
                        } else {
                            emptyList()
                        },
                    nowMinute = nowMinute.takeIf { day == today },
                    birthdays = if (birthdaysInHeaders) input.birthdaysOn(day) else emptyList(),
                )
            }
        val allDay = allDayRow(pageDays, days, input, birthdaysInArea = !birthdaysInHeaders)
        return CalendarGridPage(
            firstDay = firstDay,
            columns = columns,
            allDay = allDay,
            allDayLanes = (allDay.maxOfOrNull { it.lane } ?: -1) + 1,
            unknownRuns = unknownRuns(columns, input),
            nowMinute = nowMinute.takeIf { today in pageDays },
        )
    }

    /** Neighbouring columns not known for the same reason, as one run each. */
    private fun unknownRuns(
        columns: List<CalendarGridColumn>,
        input: CalendarGridInput,
    ): List<CalendarUnknownRun> {
        val runs = mutableListOf<CalendarUnknownRun>()
        for ((index, column) in columns.withIndex()) {
            if (column.known == CalendarDayKnown.Known) continue
            val month = YearMonth.from(column.day)
            val last = runs.lastOrNull()
            if (last != null && last.endColumn == index - 1 && last.known == column.known && last.month == month) {
                runs[runs.lastIndex] = last.copy(endColumn = index)
            } else {
                val failure = (input.months[month] as? MonthStatus.Failed)?.message
                runs += CalendarUnknownRun(index, index, column.known, month, failure)
            }
        }
        return runs
    }

    /**
     * The page's days with the dropped events where they were dropped; and apart from them, where the dragged event
     * would land (its own parts stay among the days, as ghosts).
     */
    private fun placedDays(
        pageDays: List<LocalDate>,
        input: CalendarGridInput,
    ): Pair<Map<LocalDate, List<CalendarDayEntry>>, Map<LocalDate, List<CalendarDayEntry>>> {
        val moved = input.placed.keys
        val days =
            pageDays
                .associateWith { day -> input.days[day].orEmpty().filter { it.occurrence.key !in moved } }
                .toMutableMap()
        for ((day, entries) in CalendarDays.bucket(input.placed.values.toList(), input.clock.zone)) {
            val listed = days[day] ?: continue
            days[day] = listed + entries
        }
        val landing = mutableMapOf<LocalDate, List<CalendarDayEntry>>()
        input.drag?.let { drag ->
            val occurrence = CalendarOccurrence(drag.key, drag.start, drag.end, allDay = false)
            for ((day, entries) in CalendarDays.bucket(listOf(occurrence), input.clock.zone)) {
                if (day in days) landing[day] = entries
            }
        }
        return days to landing
    }

    private fun knownState(
        day: LocalDate,
        input: CalendarGridInput,
    ): CalendarDayKnown {
        val month = YearMonth.from(day)
        return when {
            month in input.knownMonths -> CalendarDayKnown.Known
            !input.online -> CalendarDayKnown.NotSaved
            input.months[month] is MonthStatus.Failed -> CalendarDayKnown.Failed
            else -> CalendarDayKnown.Loading
        }
    }

    /** Timed parts of one day: side by side where they overlap, the lifted one on top of the rest and as wide as the column. */
    private fun blocks(
        entries: List<CalendarDayEntry>,
        landing: List<CalendarDayEntry>,
        input: CalendarGridInput,
        marks: TodayMarks?,
    ): List<CalendarGridBlock> {
        val dragged = input.drag?.key
        val placements =
            CalendarGridLayout.columns(
                entries.map { CalendarGridLayout.TimedItem(it) },
                CalendarGridBlock.MINIMUM_MINUTES,
            )
        val blocks =
            entries.mapNotNull { entry ->
                val phase =
                    if (entry.occurrence.key == dragged) {
                        CalendarGridBlock.Phase.Ghost
                    } else {
                        CalendarGridBlock.Phase.Normal
                    }
                block(entry, placements[entry.occurrence.key], phase, input, marks?.marks?.get(entry.occurrence.key))
            }
        val lifted =
            landing
                .filter { !it.segment.isAllDayRow }
                .mapNotNull { block(it, null, CalendarGridBlock.Phase.Lifted, input, null) }
        return blocks + lifted
    }

    private fun block(
        entry: CalendarDayEntry,
        placement: CalendarGridLayout.Placement?,
        phase: CalendarGridBlock.Phase,
        input: CalendarGridInput,
        mark: TodayMarks.Mark?,
    ): CalendarGridBlock? {
        val key = entry.occurrence.key
        val clock = input.clock
        val start = entry.startMinute
        val end = maxOf(entry.endMinute, start + CalendarGridBlock.MINIMUM_MINUTES).coerceAtMost(1440)
        val times = "${minuteText(clock, entry.startMinute)} to ${minuteText(clock, entry.endMinute)}"
        val moving =
            if (phase == CalendarGridBlock.Phase.Lifted) {
                "${clock.time(entry.occurrence.start)} – ${clock.time(entry.occurrence.end)}"
            } else {
                null
            }
        val queued = input.queued[key]
        val event = input.events[key]
        if (queued == null && event == null) {
            val title = input.drag?.newTitle?.takeIf { phase == CalendarGridBlock.Phase.Lifted } ?: return null
            return CalendarGridBlock(
                key,
                entry.day,
                start,
                end,
                0,
                1,
                true,
                title,
                null,
                moving,
                CalendarColor.palette.first(),
                CalendarBlockStyle.Solid,
                struck = false,
                dimmed = false,
                queued = null,
                phase = phase,
                spoken = listOfNotNull(title, moving?.replace(" – ", " to ")).joinToString(", "),
            )
        }
        val instance = event ?: queued!!.instance()
        val look = EventLook.of(instance)
        val calendar = input.calendars[instance.calendarId]
        val title = instance.summary.ifBlank { "" }
        val queueMark = queued?.let { if (it.isWaiting) QueueMark.Waiting else QueueMark.Refused(it.refusal!!) }
        val state =
            when {
                queueMark is QueueMark.Refused -> "not saved"
                queueMark == QueueMark.Waiting -> "not sent yet"
                look.cancelled -> "cancelled"
                look.presence == EventLook.Presence.Hollow -> "not answered"
                look.presence == EventLook.Presence.Hatched -> "tentative"
                look.presence == EventLook.Presence.Declined -> "declined"
                look.free -> "free"
                else -> null
            }
        return CalendarGridBlock(
            key = key,
            day = entry.day,
            startMinute = start,
            endMinute = end,
            column = placement?.column ?: 0,
            columns = placement?.columns ?: 1,
            expandable = placement?.expandable ?: true,
            title = title,
            detail = EventDetail.of(instance, look),
            movingTimes = moving,
            color = calendar?.let(CalendarColor::resolve) ?: CalendarColor.paletteColor(instance.calendarId),
            style = CalendarBlockStyle.of(look, queued != null),
            struck = queued == null && look.struck,
            // Waiting to be saved is not "over": an event on this phone only is drawn at full strength.
            dimmed = mark == TodayMarks.Mark.Finished && phase == CalendarGridBlock.Phase.Normal && queued == null,
            queued = queueMark,
            phase = phase,
            spoken =
                listOfNotNull(title, moving?.replace(" – ", " to ") ?: times, calendar?.displayName, state)
                    .joinToString(", "),
        )
    }

    private fun minuteText(
        clock: CalendarClock,
        minute: Int,
    ): String = clock.wallTime(LocalTime.of((minute / 60) % 24, minute % 60))

    /**
     * The all-day area: every all-day item of the page in a lane, none folded away. An item over several days is one
     * pill across them and takes its lane before the single days it starts with, so its lane lines up across the days
     * it covers; items starting on the same day with the same length stand by [allDayRank]. Birthdays are in it only
     * with [birthdaysInArea].
     */
    private fun allDayRow(
        pageDays: List<LocalDate>,
        days: Map<LocalDate, List<CalendarDayEntry>>,
        input: CalendarGridInput,
        birthdaysInArea: Boolean,
    ): List<CalendarAllDayItem> {
        val first = pageDays.firstOrNull() ?: return emptyList()
        val last = pageDays.last()
        val spans = LinkedHashMap<EventKey, CalendarGridLayout.SpanItem>()
        for (day in pageDays) {
            for (entry in days[day].orEmpty()) {
                val key = entry.occurrence.key
                if (!entry.segment.isAllDayRow || !input.draws(key) || key in spans) continue
                if (!birthdaysInArea && key in input.birthdays) continue
                // A timed event's all-day part covers only its whole days in between.
                val allDay = entry.occurrence.allDay
                spans[key] =
                    CalendarGridLayout.SpanItem(
                        key,
                        if (allDay) entry.firstDay else entry.firstDay.plusDays(1),
                        if (allDay) entry.lastDay else entry.lastDay.minusDays(1),
                        allDay,
                        0,
                    )
            }
        }
        val ranks = allDayRank(spans.values.toList(), input)
        val items = spans.values.map { it.copy(rank = ranks[it.key] ?: 0) }
        val lanes = CalendarGridLayout.lanes(items, first, last, Int.MAX_VALUE)
        return items
            .mapNotNull { span ->
                val lane = lanes.lanes[span.key] ?: return@mapNotNull null
                val instance = input.events[span.key] ?: input.queued[span.key]?.instance() ?: return@mapNotNull null
                val queued = span.key in input.queued
                val look = EventLook.of(instance)
                val calendar = input.calendars[instance.calendarId]
                val dayCount = ChronoUnit.DAYS.between(span.firstDay, span.lastDay) + 1
                val range =
                    if (dayCount > 1) {
                        "all-day, ${input.clock.shortDay(span.firstDay, input.today)} to " +
                            input.clock.shortDay(span.lastDay, input.today)
                    } else {
                        "all-day"
                    }
                CalendarAllDayItem(
                    key = span.key,
                    startColumn = ChronoUnit.DAYS.between(first, maxOf(span.firstDay, first)).toInt(),
                    endColumn = ChronoUnit.DAYS.between(first, minOf(span.lastDay, last)).toInt(),
                    lane = lane,
                    title = instance.summary,
                    color = calendar?.let(CalendarColor::resolve) ?: CalendarColor.paletteColor(instance.calendarId),
                    style = CalendarBlockStyle.of(look, queued),
                    struck = !queued && look.struck,
                    repeats = look.recurring && !look.cancelled,
                    continuesBefore = span.firstDay < first,
                    continuesAfter = span.lastDay > last,
                    queued = queued,
                    spoken =
                        listOfNotNull(
                            instance.summary,
                            range,
                            calendar?.displayName,
                            if (queued) "not sent yet" else null,
                            if (look.recurring) "repeats" else null,
                        ).joinToString(", "),
                )
            }.sortedWith(compareBy({ it.lane }, { it.startColumn }, { it.key }))
    }

    /**
     * The order of all-day items that start on one day and cover as much of the page: longer ones before shorter (so
     * in Day, too, a vacation stands above the day's own events), then by their calendar's place in the calendars
     * sheet and by title. A day's plans and holidays come first; the phone's own Birthdays calendar, in no place of
     * the sheet, sorts after every calendar's events.
     */
    internal fun allDayRank(
        spans: List<CalendarGridLayout.SpanItem>,
        input: CalendarGridInput,
    ): Map<EventKey, Int> {
        val place = input.calendarOrder.withIndex().associate { (index, id) -> id to index }
        val order =
            compareBy<CalendarGridLayout.SpanItem>(
                { -ChronoUnit.DAYS.between(it.firstDay, it.lastDay) },
                { span ->
                    (input.events[span.key]?.calendarId ?: input.queued[span.key]?.request?.calendarId)
                        ?.let { place[it] } ?: Int.MAX_VALUE
                },
                { span ->
                    (input.events[span.key]?.summary ?: input.queued[span.key]?.request?.summary).orEmpty().lowercase()
                },
                { it.key },
            )
        return spans.sortedWith(order).withIndex().associate { (index, span) -> span.key to index }
    }
}

/**
 * One label of a grid's hour column: an hour at its line, the time now in red, or, while an event is moved or a new
 * one placed, where it would start and end, at the block's edges and outside the finger.
 */
data class CalendarGutterLabel(
    val text: String,
    val minute: Int,
    val kind: Kind,
) {
    enum class Kind { Hour, Now, Moving }
}

object CalendarGutter {
    /**
     * The hour column's labels. An hour label too close to the time now or to a moving edge is left out, and the
     * time now gives way to a moving edge, so no two labels overlap. A moving event's end is labelled only when it is
     * at least half an hour after its start.
     */
    fun labels(
        clock: CalendarClock,
        now: Instant,
        showsNow: Boolean,
        moving: CalendarDragPreview?,
    ): List<CalendarGutterLabel> {
        val gap = 15
        val moved = mutableListOf<CalendarGutterLabel>()
        if (moving != null) {
            val start = CalendarTimeRules.wallClock(moving.start, clock.zone)
            val end = CalendarTimeRules.wallClock(moving.end, clock.zone)
            val startMinute = start.hour * 60 + start.minute
            val endMinute = if (end.toLocalDate() > start.toLocalDate()) 1440 else end.hour * 60 + end.minute
            moved += CalendarGutterLabel(clock.wallTime(start), startMinute, CalendarGutterLabel.Kind.Moving)
            if (endMinute - startMinute >= 30) {
                moved += CalendarGutterLabel(clock.wallTime(end), endMinute, CalendarGutterLabel.Kind.Moving)
            }
        }
        val taken = moved.map { it.minute }.toMutableList()
        val labels = mutableListOf<CalendarGutterLabel>()
        if (showsNow) {
            val minute = CalendarGridGeometry.minuteOfDay(now, clock)
            if (taken.none { kotlin.math.abs(it - minute) <= gap }) {
                labels += CalendarGutterLabel(clock.time(now), minute, CalendarGutterLabel.Kind.Now)
                taken += minute
            }
        }
        for (hour in 0..24) {
            if (taken.any { kotlin.math.abs(it - hour * 60) <= gap }) continue
            labels += CalendarGutterLabel(hourLabel(clock, hour), hour * 60, CalendarGutterLabel.Kind.Hour)
        }
        return labels + moved
    }

    /** An hour in a grid's hour column: "08:00", or "8 AM" on a 12-hour phone ("Noon" at 12). */
    fun hourLabel(
        clock: CalendarClock,
        hour: Int,
    ): String {
        if (clock.clock24) return "%02d:00".format(java.util.Locale.ROOT, hour % 24)
        if (hour % 24 == 12) return "Noon"
        val shown = if (hour % 12 == 0) 12 else hour % 12
        return "$shown ${if (hour % 24 < 12) "AM" else "PM"}"
    }
}

/**
 * How a title is set in a timed block of Day, 3 Days and Week, line by line, in the lines the block holds whole
 * ([linesThatFit]): a line partly below the block's bottom is not drawn.
 *
 * - The title is split at spaces into words, and the lines are filled by ordinary word wrapping: a word joins the
 *   line when it fits whole with its space, else it starts the next line ("Team / lunch").
 * - A word wider than a line is cut at the last whole letter that fits, and its rest is not shown; the next word
 *   starts the next line ("Desig / revie / navig").
 * - A title of one word runs on over the lines the block has, each line filled as far as it goes, and a last piece of
 *   one letter takes one more letter from the line above ("Hairc / ut", "Bould / ering").
 * - The block's last line takes the words that fit whole, then the next word cut at the last whole letter that fits;
 *   a cut shorter than two letters is left out ("Quart / plann").
 * - No hyphen anywhere. A block whose text is [ELLIPSIS_WIDTH] wide or more ends a cut on its last line in "…"; a
 *   narrower one cuts without a mark, since a mark would take one of its few letters.
 * - A block one letter wide shows the title's first letter alone: a cut of one letter is left out, and the box would
 *   otherwise say nothing.
 *
 * The cases are `calendar-cases/block-titles.json`, shared with the iPhone app.
 */
object CalendarBlockTitle {
    /** From this width of text on, in dp, a cut on the block's last line ends in "…". */
    const val ELLIPSIS_WIDTH = 96f

    /** The room above a block's first line, in dp, where the block is tall enough for it. */
    const val TOP_ROOM = 2f

    /** The lines a title is set in, and whether every one of its words is drawn whole. */
    data class Setting(
        val lines: List<String>,
        val isWhole: Boolean,
    )

    /** How many letters of an average width fit [width]. */
    fun lettersPerLine(
        width: Float,
        letterWidth: Float,
    ): Int = if (letterWidth <= 0f || width <= 0f) 0 else (width / letterWidth).toInt()

    /** The title's lines, at most [room], each [lettersPerLine] letters at most, without an ellipsis. */
    fun lines(
        title: String,
        lettersPerLine: Int,
        room: Int,
    ): List<String> = setting(title, lettersPerLine, room, ellipsis = false).lines

    /** The title set by the rule above in a block of [room] lines; [ellipsis] where its text is [ELLIPSIS_WIDTH] wide or more. */
    fun setting(
        title: String,
        lettersPerLine: Int,
        room: Int,
        ellipsis: Boolean,
    ): Setting {
        val words = title.split(' ', '\t', '\n').filter(String::isNotEmpty)
        val first = words.firstOrNull()
        if (lettersPerLine <= 0 || room <= 0 || first == null) return Setting(emptyList(), words.isEmpty())
        if (lettersPerLine == 1) return Setting(listOf(first.take(1)), words == listOf(first.take(1)))
        if (words.size == 1) return runOn(first, lettersPerLine, room, ellipsis)
        val lines = mutableListOf<String>()
        var line = ""
        var isWhole = true
        var lastLineCut = false
        var index = 0
        while (index < words.size && lines.size < room) {
            val word = words[index]
            val isLastLine = lines.size == room - 1
            if (line.isEmpty()) {
                if (word.length <= lettersPerLine) {
                    line = word
                } else {
                    // Cut at the last whole letter; the rest is not shown and the next word starts the next line.
                    lines += word.take(lettersPerLine)
                    isWhole = false
                    lastLineCut = isLastLine
                }
                index++
                continue
            }
            if (line.length + 1 + word.length <= lettersPerLine) {
                line += " $word"
                index++
                continue
            }
            if (isLastLine) {
                // The last line ends with as much of the next word as fits, two letters at least.
                val left = lettersPerLine - line.length - 1
                if (left >= 2) line += " " + word.take(left)
                isWhole = false
                lastLineCut = true
                index = words.size
                break
            }
            lines += line
            line = ""
        }
        if (line.isNotEmpty() && lines.size < room) lines += line
        if (index < words.size) isWhole = false
        if (!isWhole && lines.size == room && ellipsis && (lastLineCut || index < words.size)) {
            lines[lines.lastIndex] = withEllipsis(lines.last(), lettersPerLine)
        }
        return Setting(lines, isWhole)
    }

    /** One word over the lines the block has, each filled as far as it goes; a last piece of one letter takes one more from the line above. */
    private fun runOn(
        word: String,
        lettersPerLine: Int,
        room: Int,
        ellipsis: Boolean,
    ): Setting {
        val pieces = word.chunked(lettersPerLine).take(room).toMutableList()
        val isWhole = pieces.sumOf { it.length } == word.length
        if (isWhole && pieces.size > 1 && pieces.last().length == 1) {
            val above = pieces[pieces.lastIndex - 1]
            pieces[pieces.lastIndex - 1] = above.dropLast(1)
            pieces[pieces.lastIndex] = above.last() + pieces.last()
        }
        if (!isWhole && ellipsis) pieces[pieces.lastIndex] = withEllipsis(pieces.last(), lettersPerLine)
        return Setting(pieces, isWhole)
    }

    /** The line with "…" at its end, in place of its last letter when the line is full. */
    private fun withEllipsis(
        line: String,
        lettersPerLine: Int,
    ): String = (if (line.length >= lettersPerLine) line.dropLast(1) else line) + "…"

    /**
     * How many lines of [lineHeight] a block [blockHeight] high draws: those whose whole height lies inside it under
     * its top room; a block too short for one line and its room still draws that one line, centred, when the line
     * itself fits.
     */
    fun linesThatFit(
        blockHeight: Float,
        lineHeight: Float,
    ): Int {
        if (lineHeight <= 0f) return 0
        val under = ((blockHeight - TOP_ROOM) / lineHeight + EPSILON).toInt()
        return if (under > 0) {
            under
        } else if (lineHeight <= blockHeight + EPSILON) {
            1
        } else {
            0
        }
    }

    /** The room above the first line: [TOP_ROOM], less in a block too short for a line and its room, which centres it. */
    fun topPadding(
        blockHeight: Float,
        lineHeight: Float,
    ): Float = if (blockHeight - TOP_ROOM >= lineHeight) TOP_ROOM else maxOf((blockHeight - lineHeight) / 2f, 0f)

    private const val EPSILON = 0.001f
}
