package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * One event's page. It shows at once what the calendar store already holds (the List read the whole
 * event), then asks the server for the event alone: a newer copy replaces the one in the calendar store,
 * so the List shows it too, and a 404 means the event was deleted while the page was open, which takes it
 * out of the List as well. An event made on this phone and still waiting is shown from the queue, and
 * followed to the server's copy once it is accepted.
 */
class EventPageStore(
    val key: EventKey,
    private val calendar: CalendarStore,
    private val backend: CalendarBackend,
    private val scope: CoroutineScope,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    sealed interface Phase {
        /** Nothing about the event is on the phone yet; the server is being asked. */
        data object Loading : Phase

        /** What the page is built from, but for the moment, the clock and the phone's reminder check, which the screen adds. */
        data class Shown(
            val subject: EventPageSubject,
            val calendar: CalendarResponse?,
            val calendars: List<CalendarResponse>,
            val ownAddress: String?,
            val showsDeclined: Boolean,
            val offlineCopySavedAt: Instant?,
            /** When the copy shown was saved, while the last read of the event failed for another reason than the server being unreachable. */
            val refreshFailedOverCopyAt: Instant? = null,
        ) : Phase {
            fun input(
                now: Instant,
                clock: CalendarClock,
                reminderObstacle: ReminderObstacle? = null,
            ) = EventPageInput(
                subject,
                calendar,
                calendars,
                ownAddress,
                now,
                clock,
                showsDeclined,
                offlineCopySavedAt,
                reminderObstacle,
                refreshFailedOverCopyAt,
            )
        }

        data object Deleted : Phase

        /** Nothing on the phone and the server could not answer. */
        data class Unavailable(
            val failure: Failure,
        ) : Phase
    }

    sealed interface Failure {
        data object Unreachable : Failure

        data class Failed(
            val message: String,
        ) : Failure
    }

    private data class Own(
        val fetched: EventInstanceOut? = null,
        val fetchedAtMs: Long? = null,
        val deleted: Boolean = false,
        val failure: Failure? = null,
        val asking: Boolean = false,
        val asked: Boolean = false,
    )

    private val own = MutableStateFlow(Own())
    private val refreshLock = Mutex()

    /** The uid of a queued event, from its key. */
    private val queuedUid: String? =
        key.objectId.takeIf { it.startsWith(QueuedCreate.LOCAL_PREFIX) }?.removePrefix(QueuedCreate.LOCAL_PREFIX)

    /** The page's phase. */
    val phase: Flow<Phase> =
        combine(calendar.state, own) { state, own -> phase(state, own) }.distinctUntilChanged()

    private fun phase(
        state: CalendarState,
        own: Own,
    ): Phase {
        if (own.deleted) return Phase.Deleted
        val subject = subject(state, own)
        if (subject != null) {
            val calendarId =
                when (subject) {
                    is EventPageSubject.Event -> subject.event.calendarId
                    is EventPageSubject.Queued -> subject.entry.request.calendarId
                }
            return Phase.Shown(
                subject = subject,
                calendar = state.calendar(calendarId),
                calendars = state.calendars.orEmpty(),
                ownAddress = state.answerAddress(calendarId),
                showsDeclined = state.showDeclined,
                offlineCopySavedAt = offlineCopySavedAt(state, own, subject),
                refreshFailedOverCopyAt =
                    if (own.failure is Failure.Failed) {
                        savedAt(state, own, subject)
                    } else {
                        null
                    },
            )
        }
        // A queued event that left the queue without reaching the List was discarded.
        if (queuedUid != null) return Phase.Deleted
        val failure = own.failure
        if (own.asked && !own.asking && failure != null) return Phase.Unavailable(failure)
        return Phase.Loading
    }

    /** The queue's entry, else the calendar store's copy (the server's copy of a queued event once it was accepted), else what the server answered here. */
    private fun subject(
        state: CalendarState,
        own: Own,
    ): EventPageSubject? {
        val uid = queuedUid
        if (uid != null) {
            state.queue.firstOrNull { it.uid.lowercase() == uid }?.let { return EventPageSubject.Queued(it) }
            return state.events.values
                .firstNotNullOfOrNull { month -> month.firstOrNull { it.uid.lowercase() == uid } }
                ?.let(EventPageSubject::Event)
        }
        return (state.event(key) ?: own.fetched)?.let(EventPageSubject::Event)
    }

    /** While the server cannot be reached, when the copy on screen was saved: the month it was read with, or this page's own read. */
    private fun offlineCopySavedAt(
        state: CalendarState,
        own: Own,
        subject: EventPageSubject,
    ): Instant? {
        if (own.failure != Failure.Unreachable) return null
        return savedAt(state, own, subject)
    }

    /** When the copy on screen was saved: the month it was read with, or this page's own read. */
    private fun savedAt(
        state: CalendarState,
        own: Own,
        subject: EventPageSubject,
    ): Instant? {
        if (subject !is EventPageSubject.Event) return null
        if (state.event(key) != null) {
            val start = MailFormat.parseInstant(subject.event.dtstart)
            if (start != null) {
                val month = YearMonth.from(EventPage.firstDay(start, subject.event.allDay, zone()))
                (state.status(month) as? MonthStatus.Loaded)?.let { return Instant.ofEpochMilli(it.savedAtMs) }
            }
        }
        return own.fetchedAtMs?.let(Instant::ofEpochMilli)
    }

    /** Asks the server for the event, one request at a time; returns once it has answered. */
    suspend fun refresh() {
        if (queuedUid != null) return
        if (refreshLock.isLocked) return refreshLock.withLock { }
        refreshLock.withLock {
            own.update { it.copy(asking = true, asked = true) }
            try {
                val event = backend.event(key, zone())
                own.update { it.copy(fetched = event, fetchedAtMs = clockMs(), failure = null, asking = false) }
                calendar.take(event)
            } catch (e: ApiError) {
                if (e.statusCode == 404) {
                    own.update { it.copy(deleted = true, asking = false) }
                    calendar.forget(key)
                } else {
                    val failure = if (e is ApiError.Transport) Failure.Unreachable else Failure.Failed(e.userMessage)
                    own.update { it.copy(failure = failure, asking = false) }
                }
            }
        }
    }

    /**
     * Reads the event when the page opens, and again whenever the calendar store stops holding it (a
     * removal from another device, or a month read again without it): the server says whether it is gone
     * or only moved.
     */
    fun follow() {
        scope.launch { refresh() }
        if (queuedUid != null) return
        scope.launch {
            calendar.state
                .map { it.event(key) != null }
                .distinctUntilChanged()
                .drop(1)
                .filter { held -> !held && !own.value.deleted }
                .collect { refresh() }
        }
    }

    /** The event on the page, when it is one the server has: the calendar store's copy, else this page's own read. */
    fun event(): EventInstanceOut? {
        if (queuedUid != null) return null
        return calendar.state.value.event(key) ?: own.value.fetched
    }

    /** The last read of the event did not reach the server. */
    val isOffline: Boolean get() = own.value.failure == Failure.Unreachable

    /** Lets a refused event made on this phone go. */
    suspend fun discardQueued(uid: String) = calendar.discard(uid)

    fun showDeclined(shown: Boolean = true) = calendar.showDeclined(shown)
}
