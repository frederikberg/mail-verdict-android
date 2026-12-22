package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventInstanceOut
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * One row of the List. [key] is the row's identity across reads, what the List holds its place by: a
 * day, an event on a day, a month.
 */
sealed interface CalendarRow {
    val key: String

    /** Where the List ends, [REACH][CalendarWindow.REACH] months from its centre. */
    data class Edge(
        val atStart: Boolean,
    ) : CalendarRow {
        override val key get() = if (atStart) "edge:start" else "edge:end"
    }

    data class MonthTitle(
        val month: YearMonth,
    ) : CalendarRow {
        override val key get() = "month:$month"
    }

    data class DayTitle(
        val day: LocalDate,
        val fromToday: Int,
    ) : CalendarRow {
        override val key get() = "day:$day"
    }

    /** A known day without events: today, or the day the person picked. */
    data class FreeDay(
        val day: LocalDate,
        val isToday: Boolean,
    ) : CalendarRow {
        override val key get() = "free:$day"
    }

    data class Event(
        val day: LocalDate,
        val entry: CalendarDayEntry,
        val event: EventInstanceOut,
        val look: EventLook,
        /** The calendar's colour, `#rrggbb`. */
        val color: String,
        val detail: EventDetail,
        val pill: EventPill?,
        /** Already over today. */
        val finished: Boolean,
        /** Set for an event created on the phone that the server has not taken. */
        val queued: QueueMark?,
    ) : CalendarRow {
        override val key get() = "event:$day:${entry.occurrence.key}"
    }

    /** The red line at the current time, between today's past and coming events. */
    data class NowLine(
        val now: Instant,
    ) : CalendarRow {
        override val key get() = "now"
    }

    /**
     * Stands for a whole month that is not known: being read, not saved on the phone, or failed. Months in
     * a row that are not saved are one row, [month] through [through], which says it once.
     */
    data class MonthUnknown(
        val month: YearMonth,
        val reason: Reason,
        val through: YearMonth = month,
    ) : CalendarRow {
        override val key get() = "unknown:$month"

        operator fun contains(day: LocalDate): Boolean = YearMonth.from(day) in month..through

        sealed interface Reason {
            data object Loading : Reason

            /** Offline, and the phone has no copy of it. */
            data object NotSaved : Reason

            data class Failed(
                val message: String,
            ) : Reason
        }
    }

    /** Placeholders under today while the calendar server's first sync runs. */
    data object Syncing : CalendarRow {
        override val key get() = "syncing"
    }
}

/** The one pill a row may carry. */
sealed interface EventPill {
    data class Running(
        val minutesLeft: Int,
    ) : EventPill

    data class Next(
        val minutesUntil: Int,
    ) : EventPill

    /** The person has not answered the invitation. */
    data object Answer : EventPill
}

/** A queued event's state. */
sealed interface QueueMark {
    data object Waiting : QueueMark

    data class Refused(
        val reason: String,
    ) : QueueMark
}

/** A row's second line: the first that applies of these. */
sealed interface EventDetail {
    data class CancelledBy(
        val name: String?,
    ) : EventDetail

    data class InvitedBy(
        val name: String,
    ) : EventDetail

    data object VideoCall : EventDetail

    data class Place(
        val text: String,
    ) : EventDetail

    /** Marked Free and nothing else to say. */
    data object Free : EventDetail

    data object None : EventDetail

    companion object {
        fun of(
            event: EventInstanceOut,
            look: EventLook,
        ): EventDetail {
            val organizer = event.organizer?.let { it.cn?.takeIf(String::isNotBlank) ?: it.email }
            // A row has one line for the place: its first; a place that is nothing but links is a call.
            val place =
                event.location
                    ?.lineSequence()
                    ?.map(String::trim)
                    ?.firstOrNull(String::isNotEmpty)
                    .orEmpty()
            val onlyLinks =
                EventLinks.split(place).all { part ->
                    part is EventLinks.Part.Url || part is EventLinks.Part.Text && part.text.isBlank()
                }
            return when {
                look.cancelled -> CancelledBy(organizer)
                look.needsAnswer && organizer != null -> InvitedBy(organizer)
                place.isNotEmpty() && (onlyLinks || EventLinks.meetingLink(listOf(place)) != null) -> VideoCall
                place.isNotEmpty() -> Place(place)
                EventLinks.meetingLink(listOf(event.description)) != null -> VideoCall
                look.free -> Free
                else -> None
            }
        }
    }
}

/** What the calendar screen shows, worked out from the store's state at one moment. */
data class CalendarListModel(
    val rows: List<CalendarRow>,
    /** Each known day that has events, with up to three distinct calendar colours in the calendars' order. */
    val dayColors: Map<LocalDate, List<String>>,
    val knownMonths: Set<YearMonth>,
    /** Known months the server could not finish. */
    val truncatedMonths: Set<YearMonth>,
    /** A calendar server is still on its first sync: events arrive as it goes. */
    val firstSync: Boolean,
    /** Events created on the phone that wait for a connection; a refused one does not wait. */
    val waiting: Int,
    /**
     * Events waiting for the person's answer, from now on, among the known months: one per event, a
     * series once. The server's own list of open invitations replaces this count where it has one.
     */
    val openInvitations: Int,
) {
    /** Whether [day]'s events are known, as a strip draws it. */
    fun isKnown(day: LocalDate): Boolean = YearMonth.from(day) in knownMonths

    companion object {
        /**
         * The List and its strip for [state] at [now]. Events are drawn by [EventDrawRules]; queued
         * events join them on their days.
         */
        fun of(
            state: CalendarState,
            now: Instant,
            zone: ZoneId,
            today: LocalDate,
            showDeclined: Boolean = false,
            keepDeclined: Set<EventKey> = emptySet(),
        ): CalendarListModel {
            val calendars = state.calendars.orEmpty().associateBy { it.id }
            val known = state.loadedMonths
            val queued = state.queue.associateBy { it.key }
            val drawn =
                known.sorted().flatMap { state.events[it].orEmpty() }.filter {
                    EventDrawRules.drawn(it, calendars, state.ownAddresses, showDeclined, keepDeclined)
                } + state.queue.map { it.instance() }
            val events = drawn.associateBy { EventKey.of(it) }
            val days = CalendarDays.bucket(drawn.mapNotNull { CalendarOccurrence.of(it) }, zone)
            val color = { event: EventInstanceOut ->
                calendars[event.calendarId]?.let(CalendarColor::resolve) ?: CalendarColor.paletteColor(event.calendarId)
            }
            val firstSync =
                state.calendars.orEmpty().any { it.isEnabled && it.holdsEvents && !it.initialSyncDone }

            fun eventRow(
                entry: CalendarDayEntry,
                mark: TodayMarks.Mark?,
            ): CalendarRow.Event {
                val event = events.getValue(entry.occurrence.key)
                val look = EventLook.of(event)
                val pill =
                    when {
                        mark is TodayMarks.Mark.Running -> EventPill.Running(mark.minutesLeft)
                        look.needsAnswer -> EventPill.Answer
                        mark is TodayMarks.Mark.Next -> EventPill.Next(mark.minutesUntil)
                        else -> null
                    }
                val queue =
                    queued[entry.occurrence.key]?.let {
                        if (it.isWaiting) {
                            QueueMark.Waiting
                        } else {
                            QueueMark.Refused(
                                it.refusal!!,
                            )
                        }
                    }
                return CalendarRow.Event(
                    entry.day,
                    entry,
                    event,
                    look,
                    color(event),
                    EventDetail.of(event, look),
                    pill,
                    mark == TodayMarks.Mark.Finished,
                    queue,
                )
            }

            val rows = mutableListOf<CalendarRow>(CalendarRow.Edge(atStart = true))
            val items =
                CalendarDays.listItems(days, known, state.window.first, state.window.last, today, state.selectedDay)
            for (item in items) {
                when (item) {
                    is CalendarListItem.Month -> rows += CalendarRow.MonthTitle(item.month)
                    is CalendarListItem.NotLoaded -> {
                        val reason = unknownReason(state.status(item.month), state.online)
                        val before = rows.last()
                        if (reason == CalendarRow.MonthUnknown.Reason.NotSaved &&
                            before is CalendarRow.MonthUnknown &&
                            before.reason == reason &&
                            before.through.plusMonths(1) == item.month
                        ) {
                            rows[rows.lastIndex] = before.copy(through = item.month)
                        } else {
                            rows += CalendarRow.MonthUnknown(item.month, reason)
                        }
                    }
                    is CalendarListItem.Entry -> Unit
                    is CalendarListItem.Day -> {
                        rows += CalendarRow.DayTitle(item.day, item.fromToday)
                        val entries = days[item.day].orEmpty()
                        if (entries.isEmpty()) {
                            rows += CalendarRow.FreeDay(item.day, item.day == today)
                        } else if (item.day != today) {
                            entries.mapTo(rows) { eventRow(it, null) }
                        } else {
                            val marks = CalendarDays.todayMarks(entries, now)
                            entries.forEachIndexed { index, entry ->
                                if (index == marks.nowLineIndex) rows += CalendarRow.NowLine(now)
                                rows += eventRow(entry, marks.marks[entry.occurrence.key])
                            }
                            if (marks.nowLineIndex >= entries.size) rows += CalendarRow.NowLine(now)
                        }
                        if (item.day == today && firstSync) rows += CalendarRow.Syncing
                    }
                }
            }
            rows += CalendarRow.Edge(atStart = false)

            // A day's dots follow the order of the calendars, so a calendar's dot keeps its place from day to day.
            val calendarOrder =
                state.calendars
                    .orEmpty()
                    .withIndex()
                    .associate { (index, it) -> it.id to index }
            val dayColors =
                days
                    .mapValues { (_, entries) ->
                        entries
                            .map { events.getValue(it.occurrence.key) }
                            .sortedBy { calendarOrder[it.calendarId] ?: Int.MAX_VALUE }
                            .map(color)
                            .distinct()
                            .take(3)
                    }.filterValues { it.isNotEmpty() }
            val openInvitations =
                drawn
                    .filter { EventLook.of(it).needsAnswer }
                    .filter { event -> CalendarOccurrence.of(event)?.let { it.end > now } ?: false }
                    .map { it.objectId.lowercase() }
                    .toSet()
                    .size
            return CalendarListModel(
                rows = rows,
                dayColors = dayColors,
                knownMonths = known,
                truncatedMonths =
                    state.months
                        .filterValues { it is MonthStatus.Loaded && it.truncated }
                        .keys,
                firstSync = firstSync,
                waiting = state.queue.count { it.isWaiting },
                openInvitations = openInvitations,
            )
        }

        private fun unknownReason(
            status: MonthStatus?,
            online: Boolean,
        ): CalendarRow.MonthUnknown.Reason =
            when {
                !online -> CalendarRow.MonthUnknown.Reason.NotSaved
                status is MonthStatus.Failed -> CalendarRow.MonthUnknown.Reason.Failed(status.message)
                else -> CalendarRow.MonthUnknown.Reason.Loading
            }
    }
}
