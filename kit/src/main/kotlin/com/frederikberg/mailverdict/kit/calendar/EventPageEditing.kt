package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** What the event page's Edit, Duplicate and Delete start from. The iPhone kit's `MVEventPageEditing`. */
class EventPageEditing(
    private val page: EventPageStore,
    private val calendar: CalendarStore,
    private val now: () -> Instant,
    private val clock: () -> CalendarClock,
) {
    /** The event the page shows, when it is one the server has. */
    private val event: EventInstanceOut? get() = page.event()

    private fun otherGuests(event: EventInstanceOut): List<EventForm.Guest> =
        EventForm.guests(event, calendar.state.value.answerAddress(event.calendarId))

    /** Duplicate: a new event filled with this one, its guests left out (a copy invites nobody the person did not pick again), in its calendar when that can be written, else the default. */
    val duplicatePrefill: EventForm?
        get() {
            val event = event ?: return null
            val form = EventForm.of(event, clock().zone).copy(guests = emptyList())
            val writable =
                calendar.state.value.writableCalendars
                    .any { it.id == form.calendarId }
            return if (writable) form else form.copy(calendarId = null)
        }

    /**
     * Edit on an event made on this phone that the server refused: a new event filled with what was entered, in
     * its calendar only when that one can still be written, so the form asks for another. Saving it replaces the
     * refused one.
     */
    fun refusedQueuedPrefill(uid: String): EventForm? {
        val queued = calendar.state.value.queued(uid) ?: return null
        val request = queued.request
        val zone = clock().zone
        val start = CalendarTimeRules.wallClock(queued.start, zone)
        val end = CalendarTimeRules.wallClock(maxOf(queued.start, queued.end), zone)
        var form =
            EventForm(
                title = request.summary,
                allDay = request.allDay,
                startDay = start.toLocalDate(),
                startMinute = start.hour * 60 + start.minute,
                endDay = end.toLocalDate(),
                endMinute = end.hour * 60 + end.minute,
                rrule = request.rrule,
                calendarId = request.calendarId,
                place = request.location.orEmpty(),
                reminders = request.reminders.orEmpty(),
                free = request.transparency == "transparent",
                notes = request.description.orEmpty(),
            )
        if (request.allDay) {
            val (first, last) = CalendarTimeRules.allDayDays(queued.start, queued.end)
            form = form.copy(startDay = first, endDay = last, startMinute = 9 * 60, endMinute = 10 * 60)
        }
        val writable =
            calendar.state.value.writableCalendars
                .any { it.id == request.calendarId }
        return if (writable) form else form.copy(calendarId = null)
    }

    /** The question Delete asks, which [deletesWithUndo] skips. */
    val deleteQuestion: EventQuestion?
        get() {
            val event = event ?: return null
            return EventQuestion.forDelete(
                event,
                otherGuests(event),
                calendar.organizedBySelf(event),
                calendar.state.value.answerAddress(event.calendarId),
                clock(),
                now(),
            )
        }

    /** Delete goes at once with Undo: an event outside a series that mails nobody, where the question would have nothing to ask. */
    val deletesWithUndo: Boolean get() = deleteQuestion?.asksNothing == true

    /**
     * Takes the event off every view at once and sends the delete once [window] has passed, on [scope], unless the
     * answer's [HeldDelete.undo] comes first. A delete the server refuses brings the event back and says why through
     * [failed]. Null where Delete asks first.
     */
    fun deleteWithUndo(
        window: Duration,
        scope: CoroutineScope,
        failed: (String) -> Unit,
    ): HeldDelete? {
        if (!deletesWithUndo) return null
        val event = event ?: return null
        calendar.holdDelete(event.objectId)
        val held = HeldDelete(event.objectId, calendar)
        held.sending =
            scope.launch {
                delay(window.toMillis())
                if (!held.begin()) return@launch
                val result = delete(mail = false, wholeSeries = false)
                calendar.releaseDelete(event.objectId)
                if (result is DeleteResult.Failed) failed(result.message)
            }
        return held
    }

    /** A delete that waits out its Undo. Undo before the time is over sends nothing and draws the event again; the app ending meanwhile sends nothing either, so the event stays. */
    class HeldDelete internal constructor(
        private val objectId: String,
        private val calendar: CalendarStore,
    ) {
        var isUndone = false
            private set

        /** The delete went out: Undo comes too late for it and does nothing. */
        private var started = false

        internal var sending: Job? = null

        /** The send itself, for whoever must wait for it. */
        val sent: Job? get() = sending

        @Synchronized
        internal fun begin(): Boolean {
            if (isUndone) return false
            started = true
            return true
        }

        @Synchronized
        fun undo() {
            if (isUndone || started) return
            isUndone = true
            sending?.cancel()
            calendar.releaseDelete(objectId)
        }
    }

    sealed interface DeleteResult {
        /** Gone; the message to show. */
        data class Deleted(
            val message: String,
        ) : DeleteResult

        /** Not deleted, and why. */
        data class Failed(
            val message: String,
        ) : DeleteResult
    }

    /** Deletes the event (or this occurrence) as the question was answered; the message says who the server reports it sent a cancellation to. */
    suspend fun delete(
        mail: Boolean,
        wholeSeries: Boolean,
    ): DeleteResult {
        val event = event
        val question = deleteQuestion
        if (event == null || question == null) return DeleteResult.Failed("This event cannot be deleted here.")
        val occurrence = question.scope != null && !wholeSeries
        val mails = question.notify(mail)
        val request =
            EventDeleteRequest(
                scope =
                    if (question.scope ==
                        null
                    ) {
                        null
                    } else if (occurrence) {
                        RecurrenceScope.This
                    } else {
                        RecurrenceScope.All
                    },
                recurrenceId = event.recurrenceId.takeIf { occurrence },
                notify = mails,
            )
        val guests = otherGuests(event).size
        return try {
            val mailed = calendar.delete(page.key, request)
            DeleteResult.Deleted(EventWriteMessage.deleted(mailed, mails, guests))
        } catch (e: ApiError) {
            if (e is ApiError.Transport) {
                DeleteResult.Failed("Not deleted: the server cannot be reached. Delete again when you are online.")
            } else {
                DeleteResult.Failed("Not deleted: ${e.userMessage}")
            }
        }
    }

    /** The title of the event the page shows, for the words after it was deleted. */
    val title: String? get() = event?.let { EventPage.title(it.summary) }

    /** The day the event shown starts on where the person is. */
    val firstDay get() =
        event?.let { e ->
            MailFormat.parseInstant(e.dtstart)?.let { EventPage.firstDay(it, e.allDay, clock().zone) }
        }
}
