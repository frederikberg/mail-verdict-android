package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventRevertRequest
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.api.revertOccurrence
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * The one server call moving an event takes beyond the calendar store's own writes: dropping the change stored for
 * one occurrence, which is how Undo puts an occurrence back on its series.
 */
interface CalendarMoveBackend {
    suspend fun revert(
        objectId: String,
        recurrenceId: String,
        notify: Boolean,
    ): EventInstanceOut
}

class ApiCalendarMoveBackend(
    private val api: ApiClient,
) : CalendarMoveBackend {
    override suspend fun revert(
        objectId: String,
        recurrenceId: String,
        notify: Boolean,
    ) = api.revertOccurrence(objectId, recurrenceId, EventRevertRequest(notify))
}

/**
 * Whether a long press on an event in a time grid lifts it, and if not, the sentence that says why. An event of a
 * series, or one the person organizes with guests, lifts; the drop then asks the one question
 * ([CalendarMoveStore.question]). A timed event shorter than a day lifts from either of its parts when it runs past
 * midnight, so whatever was dragged there can be dragged back.
 */
sealed interface CalendarLift {
    data object Lift : CalendarLift

    data class Refuse(
        val reason: String,
    ) : CalendarLift

    companion object {
        const val NEEDS_CONNECTION = "Moving needs a connection"

        /** A long press on an all-day pill: those are not dragged, they are moved on the event's page. */
        const val ALL_DAY = "All-day events are moved from their page"

        /** The event is gone from the calendar: at the lift, or taken away by a live change while it was held. */
        const val GONE = "This event is no longer here"

        fun decide(
            entry: CalendarDayEntry,
            event: EventInstanceOut?,
            isQueued: Boolean,
            isSaving: Boolean,
            organizedBySelf: Boolean,
            online: Boolean,
        ): CalendarLift {
            if (isQueued) return Refuse("It can be moved once it is saved")
            if (event == null) return Refuse(GONE)
            if (isSaving) return Refuse("${event.summary} is still being saved")
            if (event.readOnly) return Refuse("This calendar is read-only")
            if (!organizedBySelf) return Refuse("Only the organizer can move this")
            val length = Duration.between(entry.occurrence.start, entry.occurrence.end)
            if (event.allDay || (entry.firstDay != entry.lastDay && length >= Duration.ofDays(1))) {
                return Refuse(
                    "Events over a whole day or several days cannot be moved by dragging. Open one to change its time.",
                )
            }
            // Refused at the lift, not after the drag: the drop could not be saved.
            if (!online) return Refuse(NEEDS_CONNECTION)
            return Lift
        }
    }
}

/**
 * Where the hours stand after a move was made, so the moved event is clear of what stands at the grid's bottom (the
 * create button, the sentence with its Undo): unmoved when it already is; otherwise only as far as its end needs, and
 * never so far that its start leaves the top. Lengths in one unit, measured from the top of the hours; [offset] is
 * how far they are scrolled, [height] how much of them shows, [keepClear] the room at the bottom, [most] the largest
 * offset.
 */
object CalendarDropScroll {
    fun offsetAfter(
        offset: Float,
        top: Float,
        bottom: Float,
        height: Float,
        keepClear: Float,
        most: Float,
    ): Float {
        val wanted = bottom - (height - keepClear)
        if (wanted <= offset) return offset
        return maxOf(offset, minOf(wanted, top)).coerceIn(0f, maxOf(most, 0f))
    }
}

/**
 * When the hours scroll under a lifted event held near the top or bottom of the grid: only once the finger has
 * rested in that edge [zone] for [dwellMs], moving no further than [slop] from where it came to rest, so a finger
 * that passes through the zone or aims a drop there moves nothing; then each frame by up to [most], more the deeper
 * the finger is in the zone. Once the hours scroll they go on while the finger stays in the zone; leaving it, or a
 * new lift, starts the rest again. Lengths are in one unit the caller chooses; [step] is asked once per frame.
 */
class CalendarAutoScroll(
    private val zone: Float,
    private val most: Float,
    private val slop: Float,
    private val dwellMs: Long,
) {
    private var restY = Float.NaN
    private var restSince = 0L
    private var scrolling = false

    /** The scroll for the frame at [nowMs] with the finger at [y] of a grid [height] high: negative up, 0 for none. */
    fun step(
        y: Float,
        height: Float,
        nowMs: Long,
    ): Float {
        val depth =
            when {
                y < zone -> -(zone - y) / zone
                y > height - zone -> (y - height + zone) / zone
                else -> 0f
            }
        if (depth == 0f) {
            reset()
            return 0f
        }
        if (!scrolling) {
            if (restY.isNaN() || kotlin.math.abs(y - restY) > slop) {
                restY = y
                restSince = nowMs
            }
            if (nowMs - restSince < dwellMs) return 0f
            scrolling = true
        }
        val strength = kotlin.math.abs(depth).coerceIn(MIN_STRENGTH, 1f)
        return if (depth < 0) -most * strength else most * strength
    }

    /** The finger left the zone or let go. */
    fun reset() {
        restY = Float.NaN
        scrolling = false
    }

    private companion object {
        /** The least speed in the zone, a quarter of the most, so a finger at its inner edge still sees it move. */
        const val MIN_STRENGTH = 0.25f
    }
}

/**
 * Where a lifted event lands while the finger moves: its start snaps to the quarter hour under the finger, keeping
 * the event's length, and the finger keeps holding the event where it took it, so a press near the bottom of a long
 * block does not make the block jump up under the finger. An event that fitted in one day keeps fitting in the day
 * under the finger (it can start no later than its length before midnight), so a drop never makes it one that runs
 * into the next day; one that already ran past midnight may start up to 23:45 and stays touching that day.
 */
class CalendarDrag(
    val key: EventKey,
    val start: Instant,
    val end: Instant,
    /** The column's day the finger pressed. */
    day: LocalDate,
    /** The minute of [day] the finger pressed. */
    minute: Float,
    private val zone: ZoneId,
) {
    private val originalStart: LocalDateTime = CalendarTimeRules.wallClock(start, zone)
    private val originalDay: LocalDate = originalStart.toLocalDate()
    private val originalMinute = originalStart.hour * 60 + originalStart.minute

    /** Minutes from the event's start to where the finger took it. */
    private val grabMinutes =
        ChronoUnit.DAYS.between(originalDay, day).toInt() * 1440 + minute.roundToInt() - originalMinute
    private val lengthMinutes = maxOf(Duration.between(start, end).toMinutes().toInt(), 0)
    private val crossesMidnight = originalMinute + lengthMinutes > 1440

    data class Proposal(
        val start: Instant,
        val end: Instant,
        /** Changes once per quarter hour the event moves: one haptic tick per change. */
        val step: Long,
        /** Lands where it started: dropping it changes nothing. */
        val unchanged: Boolean,
    )

    /**
     * The finger over [minute] of [day]'s column. A finger that has not moved a whole step leaves the event where it
     * was, also when its start is not on a quarter hour.
     */
    fun proposal(
        day: LocalDate,
        minute: Float,
    ): Proposal {
        val dayStart = ChronoUnit.DAYS.between(originalDay, day).toInt() * 1440
        val wanted = dayStart + minute - grabMinutes
        val snapped = (wanted / STEP).roundToInt() * STEP
        val originalStep = (originalMinute.toFloat() / STEP).roundToInt()
        val base = originalDay.toEpochDay() * 96
        if (snapped / STEP == originalStep) return Proposal(start, end, base + originalStep, unchanged = true)
        val latest = if (crossesMidnight) 1440 - STEP else maxOf((1440 - lengthMinutes) / STEP * STEP, 0)
        val earliest = if (crossesMidnight) minOf(-((lengthMinutes + STEP - 1) / STEP - 1) * STEP, 0) else 0
        val clamped = (snapped - dayStart).coerceIn(earliest, latest) + dayStart
        val unchanged = clamped / STEP == originalStep
        val newStart =
            CalendarTimeRules.instant(originalDay.atStartOfDay().plusMinutes(clamped.toLong()), zone)
        return Proposal(
            if (unchanged) start else newStart,
            if (unchanged) end else newStart.plus(Duration.between(start, end)),
            base + clamped / STEP,
            unchanged,
        )
    }

    companion object {
        const val STEP = 15
    }
}

/**
 * How a move is put back. An occurrence that was not changed on its own before the move follows its series again
 * (the server drops the change the move stored); anything else gets its previous times back, so an earlier change of
 * that occurrence (a new title, an earlier move) survives the Undo. A move of a whole series puts the series' own
 * times back. None mails anyone.
 */
sealed interface CalendarUndo {
    data class Revert(
        val objectId: String,
        val recurrenceId: String,
    ) : CalendarUndo

    data class Patch(
        val objectId: String,
        val request: EventUpdateRequest,
    ) : CalendarUndo

    companion object {
        fun before(
            event: EventInstanceOut,
            zone: ZoneId,
        ): CalendarUndo {
            val recurrenceId = event.recurrenceId
            if (recurrenceId != null && !event.isException) return Revert(event.objectId, recurrenceId)
            val (start, end) = times(event)
            return Patch(event.objectId, CalendarMovePlan.request(event, start, end, zone, notify = false))
        }

        internal fun times(event: EventInstanceOut): Pair<Instant, Instant> {
            val start = MailFormat.parseInstant(event.dtstart) ?: Instant.EPOCH
            return start to (MailFormat.parseInstant(event.dtend) ?: start)
        }
    }
}

/** The write a drop sends, and how to take it back. */
data class CalendarMovePlan(
    val objectId: String,
    val request: EventUpdateRequest,
    val undo: CalendarUndo,
) {
    companion object {
        /** [notify]: the answer to the one question when it was asked, else false: a move nobody was asked about mails nobody. */
        fun of(
            event: EventInstanceOut,
            start: Instant,
            end: Instant,
            zone: ZoneId,
            notify: Boolean = false,
        ) = CalendarMovePlan(event.objectId, request(event, start, end, zone, notify), CalendarUndo.before(event, zone))

        /**
         * The whole series moved by as much as this occurrence was: the series' own start (from [master], the series
         * read as a whole) shifted by the same wall-clock time, its length kept.
         */
        fun series(
            event: EventInstanceOut,
            master: EventInstanceOut,
            start: Instant,
            zone: ZoneId,
            notify: Boolean,
        ): CalendarMovePlan {
            val from = CalendarTimeRules.wallClock(CalendarUndo.times(event).first, zone)
            val to = CalendarTimeRules.wallClock(start, zone)
            val minutes = Duration.between(from, to).toMinutes()
            val (masterStart, masterEnd) = CalendarUndo.times(master)
            val first = CalendarTimeRules.wallClock(masterStart, zone)
            val last = CalendarTimeRules.wallClock(masterEnd, zone)
            val moved = CalendarTimeRules.editTimed(first.plusMinutes(minutes), last.plusMinutes(minutes), zone)
            val back = CalendarTimeRules.editTimed(first, last, zone)
            return CalendarMovePlan(
                event.objectId,
                EventUpdateRequest(
                    dtstart = moved.dtstart,
                    dtend = moved.dtend,
                    scope = RecurrenceScope.All,
                    notify = notify,
                ),
                CalendarUndo.Patch(
                    event.objectId,
                    EventUpdateRequest(
                        dtstart = back.dtstart,
                        dtend = back.dtend,
                        scope = RecurrenceScope.All,
                        notify = false,
                    ),
                ),
            )
        }

        /** New times only, as instants (an edit keeps the event's own zone), for this occurrence alone when it is one. */
        internal fun request(
            event: EventInstanceOut,
            start: Instant,
            end: Instant,
            zone: ZoneId,
            notify: Boolean,
        ): EventUpdateRequest {
            val times =
                CalendarTimeRules.editTimed(
                    CalendarTimeRules.wallClock(start, zone),
                    CalendarTimeRules.wallClock(end, zone),
                    zone,
                )
            return EventUpdateRequest(
                dtstart = times.dtstart,
                dtend = times.dtend,
                scope = if (event.recurrenceId == null) null else RecurrenceScope.This,
                recurrenceId = event.recurrenceId,
                notify = notify,
            )
        }
    }
}

/** What a drop or an Undo said: the words, the move its Undo takes back (null: no Undo), and whether it failed. */
data class CalendarMoveOutcome(
    val message: String,
    val undo: CalendarMoveStore.Record? = null,
    val failed: Boolean,
)

/**
 * Moving events by dragging them in a time grid. A dropped event is drawn at once where it was dropped ([placed]),
 * also while the one question is open, and saved through the calendar store, whose answer then takes its place, so
 * the block draws once. A refused or failed save puts it back where it was and says so. Each move's message undoes
 * that move, as long as nothing was mailed (the server's `mailed` says whether anything was) and the event was not
 * moved again since.
 */
class CalendarMoveStore(
    private val calendar: CalendarStore,
    private val backend: CalendarMoveBackend,
    private val clock: () -> CalendarClock,
    private val now: () -> Instant,
) {
    data class Record(
        val key: EventKey,
        val title: String,
        val undo: CalendarUndo,
        /** Where the event was before the move, for the words after an Undo. */
        val previousStart: Instant,
        val movedStart: Instant,
    )

    private val _placed = MutableStateFlow<Map<EventKey, CalendarOccurrence>>(emptyMap())

    /** Events dropped and not yet answered, drawn where they were dropped. */
    val placed: StateFlow<Map<EventKey, CalendarOccurrence>> = _placed.asStateFlow()

    private val _undoable = MutableStateFlow<Map<EventKey, Record>>(emptyMap())

    /** Each event's last move, while its message can still take it back. */
    val undoable: StateFlow<Map<EventKey, Record>> = _undoable.asStateFlow()

    fun isSaving(key: EventKey): Boolean = key in _placed.value

    /**
     * The one question a drop of [event] at [start] asks before saving, by the rule every change of an event follows:
     * which events of a series, whether the guests are told; null when nothing needs asking. The event is drawn where
     * it was dropped while it is open.
     */
    fun question(
        event: EventInstanceOut,
        start: Instant,
        end: Instant,
    ): EventQuestion? {
        val clock = clock()
        val own = calendar.state.value.answerAddress(event.calendarId)
        val base = EventForm.of(event, clock.zone, own)
        val wall = CalendarTimeRules.wallClock(start, clock.zone)
        val form = base.withStart(wall.toLocalDate(), wall.hour * 60 + wall.minute)
        // The question after a drop names what the hand just moved.
        val asked =
            EventQuestion
                .forChange(event, form, base, calendar.organizedBySelf(event), own, clock, now())
                ?.copy(title = "Move ${event.summary}?")
        if (asked != null) place(EventKey.of(event), start, end)
        return asked
    }

    /** Cancel on the question: the event goes back where it was, nothing is sent. */
    fun withdraw(key: EventKey) {
        _placed.update { it - key }
    }

    /**
     * The drop's question answered: the guests are mailed only when the question showed its mail switch and it was on
     * (a question about the series alone mails nobody), and every event moves when the change reaches them all.
     */
    suspend fun move(
        event: EventInstanceOut,
        start: Instant,
        end: Instant,
        question: EventQuestion,
        mail: Boolean,
        wholeSeries: Boolean,
    ): CalendarMoveOutcome = move(event, start, end, question.notify(mail), question.forcesWholeSeries || wholeSeries)

    /**
     * Saves [event] at its new times; it is drawn there until the answer arrives. [mail] and [wholeSeries] are the
     * question's answer; without a question a move mails nobody and moves the one event.
     */
    suspend fun move(
        event: EventInstanceOut,
        start: Instant,
        end: Instant,
        mail: Boolean = false,
        wholeSeries: Boolean = false,
    ): CalendarMoveOutcome {
        val key = EventKey.of(event)
        val clock = clock()
        val title = event.summary
        val (before, _) = CalendarUndo.times(event)
        place(key, start, end)
        _undoable.update { it - key }
        return try {
            val plan =
                if (wholeSeries && event.isRecurring && event.recurrenceId != null) {
                    val master = calendar.fetch(EventKey(event.objectId, null))
                    CalendarMovePlan.series(event, master, start, clock.zone, mail)
                } else {
                    CalendarMovePlan.of(event, start, end, clock.zone, mail)
                }
            val answer = calendar.update(plan.objectId, plan.request)
            _placed.update { it - key }
            val message = EventWriteMessage.moved(title, `when`(start, before, clock), answer, mail)
            if ((answer.mailed?.count() ?: 0) > 0) return CalendarMoveOutcome(message, failed = false)
            val record = Record(key, title, plan.undo, before, start)
            _undoable.update { it + (key to record) }
            CalendarMoveOutcome(message, record, failed = false)
        } catch (e: ApiError) {
            _placed.update { it - key }
            CalendarMoveOutcome(
                "$title was not moved: ${reason(e)} It stays at ${`when`(before, before, clock)}.",
                failed = true,
            )
        }
    }

    /**
     * Puts [record]'s move back: through the server's revert for an occurrence that followed its series, else by
     * writing its previous times. A move that is no longer the event's last (it was moved again since) is not undone,
     * and the words say so.
     */
    suspend fun undo(record: Record): CalendarMoveOutcome {
        if (_undoable.value[record.key] != record) {
            return CalendarMoveOutcome(
                "${record.title} was moved again since. Open it to change its time.",
                failed = true,
            )
        }
        _undoable.update { it - record.key }
        val clock = clock()
        return try {
            when (val undo = record.undo) {
                is CalendarUndo.Revert ->
                    calendar.take(backend.revert(undo.objectId, undo.recurrenceId, notify = false))
                is CalendarUndo.Patch -> calendar.update(undo.objectId, undo.request)
            }
            CalendarMoveOutcome(
                "${record.title} is back at ${`when`(record.previousStart, record.movedStart, clock)}",
                failed = false,
            )
        } catch (e: ApiError) {
            CalendarMoveOutcome(
                "${record.title} was not moved back: ${reason(e)} It stays at " +
                    "${`when`(record.movedStart, record.movedStart, clock)}.",
                failed = true,
            )
        }
    }

    private fun place(
        key: EventKey,
        start: Instant,
        end: Instant,
    ) {
        _placed.update { it + (key to CalendarOccurrence(key, start, end, allDay = false)) }
    }

    companion object {
        /** "16:45", or "Wed 23 Dec, 16:45" when the day is not the one it is compared with. */
        internal fun `when`(
            at: Instant,
            other: Instant,
            clock: CalendarClock,
        ): String {
            val day = at.atZone(clock.zone).toLocalDate()
            val time = clock.time(at)
            if (day == other.atZone(clock.zone).toLocalDate()) return time
            return "${clock.shortDay(day, day)}, $time"
        }

        /** The reason as a sentence of its own, ending in a full stop. */
        internal fun reason(error: ApiError): String {
            if (error is ApiError.Transport) return "there is no connection."
            val message = error.userMessage.trim()
            return if (message.endsWith(".")) message else "$message."
        }
    }
}
