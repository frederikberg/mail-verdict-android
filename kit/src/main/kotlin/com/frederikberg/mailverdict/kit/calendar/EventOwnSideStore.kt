package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.api.respondToEvent
import com.frederikberg.mailverdict.kit.api.updateEvent
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The writes of the person's own side: answering an invitation, their reminders, Busy or Free, and which of
 * their calendars an event sits in. None of these mails a guest: the server mails an update only when
 * something guests see changed, and an answer reaches the organizer only with `send_reply`.
 */
interface CalendarWriteBackend {
    suspend fun respond(
        objectId: String,
        request: RespondRequest,
    ): EventInstanceOut

    suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ): EventInstanceOut
}

class ApiCalendarWriteBackend(
    private val api: ApiClient,
) : CalendarWriteBackend {
    override suspend fun respond(
        objectId: String,
        request: RespondRequest,
    ) = api.respondToEvent(objectId, request)

    override suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ) = api.updateEvent(objectId, request)
}

/** The mail an invitation came in, as far as answering needs it: whether it is still unread, and marking it read. */
class InvitationMail(
    /** Null when the mail cannot be read: then nothing is offered for it. */
    val state: suspend (messageId: String) -> MailState?,
    /** Through the app's one path for mail actions, the way the reader marks a mail read. */
    val markRead: (MailState) -> Unit,
) {
    data class MailState(
        val messageId: String,
        val accountId: String,
        val isSeen: Boolean,
    )
}

/** The notes of a reply confirmation for one event: the one being written, and the one the last reply this phone mailed carried. */
data class ReplyNotes(
    val draft: String = "",
    val sent: String? = null,
)

/**
 * What an event's page changes on the person's own side: their answer to an invitation, their reminders,
 * Busy or Free, and which of their calendars the event sits in. Each change is one request, mails nobody but
 * the organizer of an answer the person chose to send, and is followed by the server's copy of the event, so
 * the page and the List show what the server kept.
 *
 * For a series every change but an answer to one occurrence applies to the whole series (the page says so);
 * the server's answer is then the series, not the occurrence on screen, so the occurrence is read again and
 * every month holding the series with it.
 */
class EventOwnSideStore(
    private val page: EventPageStore,
    private val calendar: CalendarStore,
    private val backend: CalendarWriteBackend,
    private val mail: InvitationMail?,
    private val now: () -> java.time.Instant,
    private val clock: () -> CalendarClock,
) {
    /** A confirmation on screen, while the person decides. */
    data class Asking(
        val confirmation: EventReplyConfirmation,
        /** "Applies to": the whole series, or only the occurrence on the page; the one place this is chosen. */
        val wholeSeries: Boolean,
    )

    /** The reminders' Change list while it is open: the reminders as the person left them, and why the last Done was not taken. */
    data class RemindersEdit(
        val reminders: List<EventReminder>,
        val failure: String? = null,
    )

    data class State(
        /** The reply confirmation on screen. It stays until the server took the answer, so a refusal is read where the answer was given. */
        val asking: Asking? = null,
        /** Why the last Send reply was not taken, over its button. */
        val failure: String? = null,
        /** An answer is on its way from this phone. */
        val answering: Boolean = false,
        /** A change of the person's own side is on its way. */
        val saving: Boolean = false,
        /** The last answer given here told nobody. */
        val answeredSilently: Boolean = false,
        /** The invitation's mail, once read: whether it is still unread. */
        val mail: InvitationMail.MailState? = null,
        /** The reminders' Change list on screen. It stays until the server took the list, so a refusal is read where the change was made. */
        val reminders: RemindersEdit? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** The event on the page, when it is one the server has. */
    val event: EventInstanceOut? get() = page.event()

    /** The server cannot be reached: answering waits, and nothing offers to send now. */
    val isOffline: Boolean get() = page.isOffline

    private fun address(event: EventInstanceOut) = calendar.state.value.answerAddress(event.calendarId)

    private fun identity(event: EventInstanceOut) =
        calendar.state.value
            .calendar(event.calendarId)
            ?.identityId

    /** Everything an answer needs is known: the event, the address its calendar answers as and the identity behind it. */
    val canAnswer: Boolean get() = event?.let { address(it) != null && identity(it) != null } == true

    /** The note in the confirmation: kept for the event through Cancel, a refusal and leaving the page, cleared once the reply carrying it was taken. */
    var note: String
        get() = event?.let { calendar.replyNotes(it.objectId).draft }.orEmpty()
        set(value) {
            val objectId = event?.objectId ?: return
            calendar.setReplyNotes(objectId, calendar.replyNotes(objectId).copy(draft = value))
        }

    /** The line under the answer bar. */
    fun status(): AnswerStatus? {
        val event = event ?: return null
        val state = _state.value
        return AnswerStatus.make(
            event,
            sending = state.answering,
            silent = state.answeredSilently,
            offline = isOffline,
            ownAddress = address(event),
            now = now(),
            clock = clock(),
        )
    }

    /** Reads whether the invitation's mail is still unread, for the confirmation's switch. */
    suspend fun readMailState() {
        if (_state.value.mail != null) return
        val messageId = event?.sourceMessageId ?: return
        val read = mail?.state?.invoke(messageId) ?: return
        _state.update { it.copy(mail = read) }
    }

    // Answering

    /**
     * Accept, Tentative or Decline on the answer bar: opens the reply confirmation, or, for an event without an
     * organizer, answers at once. Returns the server's refusal, if any.
     */
    suspend fun answer(
        reply: Reply,
        wholeSeries: Boolean,
    ): String? {
        val event = event ?: return null
        if (!canAnswer) return null
        if (event.organizer == null) {
            return try {
                send(reply, wholeSeries, note = "", reminder = null, sendReply = false, markRead = false)
                null
            } catch (e: ApiError) {
                e.userMessage
            }
        }
        open(reply, wholeSeries, EventReplyConfirmation.Purpose.Answer)
        return null
    }

    /**
     * "Send again" under the bar: the answer on record, in the confirmation once more, with the note the reply
     * carried when this phone sent it, so what reaches the organizer is what was written.
     */
    fun sendAgain() {
        val objectId = event?.objectId ?: return
        val notes = calendar.replyNotes(objectId)
        if (notes.draft.isEmpty() &&
            notes.sent != null
        ) {
            calendar.setReplyNotes(objectId, notes.copy(draft = notes.sent))
        }
        openRecord(EventReplyConfirmation.Purpose.SendAgain)
    }

    /** "Send one" under the bar, where no reply was mailed for the answer on record: the confirmation for mailing it now. */
    fun sendLate() = openRecord(EventReplyConfirmation.Purpose.SendLate)

    /** The answer on record, for the events it is for: a changed occurrence was answered on its own, anything else as its series. */
    private fun openRecord(purpose: EventReplyConfirmation.Purpose) {
        val event = event ?: return
        if (!canAnswer) return
        val reply = EventReplyConfirmation.reply(event.partstat) ?: return
        open(reply, !event.isException, purpose)
    }

    private fun open(
        reply: Reply,
        wholeSeries: Boolean,
        purpose: EventReplyConfirmation.Purpose,
    ) {
        val event = event ?: return
        val address = address(event) ?: return
        val state = calendar.state.value
        val confirmation =
            EventReplyConfirmation.make(
                event,
                state.calendar(event.calendarId),
                state.calendars.orEmpty(),
                address,
                reply,
                mailUnread = _state.value.mail?.isSeen == false,
                now = now(),
                clock = clock(),
                purpose = purpose,
                wholeSeries = wholeSeries,
            )
        _state.update { it.copy(asking = Asking(confirmation, wholeSeries), failure = null) }
    }

    /** The confirmation's own "Applies to" switch. */
    fun setWholeSeries(wholeSeries: Boolean) {
        _state.update { state -> state.copy(asking = state.asking?.copy(wholeSeries = wholeSeries)) }
    }

    /** Cancel, or the sheet swiped away: nothing is sent, and the note stays for the next time. */
    fun cancel() {
        if (_state.value.answering) return
        _state.update { it.copy(asking = null, failure = null) }
    }

    /**
     * The confirmation's Send reply, or its "without telling the organizer". The confirmation closes only
     * once the server took the answer; a refusal, or no connection, leaves it open with the answer, the
     * reminder and the note as they were, and says why over the button. Returns whether it was taken.
     */
    suspend fun confirm(
        reminder: EventReplyConfirmation.ReminderChoice?,
        sendReply: Boolean,
        markRead: Boolean,
    ): Boolean {
        val asking = _state.value.asking ?: return false
        if (_state.value.answering) return false
        if (isOffline) {
            _state.update { it.copy(failure = EventReplyConfirmation.NEEDS_CONNECTION) }
            return false
        }
        _state.update { it.copy(failure = null) }
        val note = note
        try {
            send(asking.confirmation.reply, asking.wholeSeries, note, reminder, sendReply, markRead)
        } catch (e: ApiError) {
            _state.update { it.copy(failure = EventReplyConfirmation.failureText(e)) }
            return false
        }
        val objectId = asking.confirmation.objectId
        val trimmed = note.trim()
        // A silent answer carried no note: what Send again offers stays the last one mailed.
        val sent = if (sendReply) trimmed.ifEmpty { null } else calendar.replyNotes(objectId).sent
        calendar.setReplyNotes(objectId, ReplyNotes("", sent))
        _state.update { if (it.asking == asking) it.copy(asking = null) else it }
        return true
    }

    private suspend fun send(
        reply: Reply,
        wholeSeries: Boolean,
        note: String,
        reminder: EventReplyConfirmation.ReminderChoice?,
        sendReply: Boolean,
        markRead: Boolean,
    ) {
        val event = event ?: return
        if (_state.value.answering) return
        val address = address(event) ?: return
        val identity = identity(event) ?: return
        val state = calendar.state.value
        val request =
            EventReplyConfirmation
                .make(
                    event,
                    state.calendar(event.calendarId),
                    state.calendars.orEmpty(),
                    address,
                    reply,
                    mailUnread = false,
                    now = now(),
                    clock = clock(),
                ).request(identity, note, reminder, sendReply, wholeSeries)
        _state.update { it.copy(answering = true) }
        try {
            val answered = backend.respond(event.objectId, request)
            _state.update { it.copy(answeredSilently = !sendReply) }
            if (reply == Reply.Declined) calendar.keepDeclined(event.objectId)
            val mailState = _state.value.mail
            if (markRead && mailState != null && !mailState.isSeen && mail != null) {
                mail.markRead(mailState)
                _state.update { it.copy(mail = mailState.copy(isSeen = true)) }
            }
            follow(event, answered, onlyThisOne = request.recurrenceId != null)
            calendar.refreshInvitations()
        } finally {
            _state.update { it.copy(answering = false) }
        }
    }

    // Reminders, Busy or Free, the calendar

    /**
     * What a change of the person's own side is sent as: the whole series for a series, else the event itself.
     * Only the fields named change, none a guest sees, so nobody is mailed.
     */
    fun ownSideRequest(
        reminders: List<EventReminder>? = null,
        transparency: String? = null,
        calendarId: String? = null,
    ): EventUpdateRequest? {
        val event = event ?: return null
        return EventUpdateRequest(
            calendarId = calendarId,
            scope = if (event.isRecurring) RecurrenceScope.All else null,
            reminders = reminders,
            transparency = transparency,
        )
    }

    /** Opens the reminders' Change list on the event's reminders. */
    fun editReminders() {
        val event = event ?: return
        _state.update { it.copy(reminders = RemindersEdit(event.reminders)) }
    }

    /** A reminder removed, replaced or added in the open list. */
    fun changeReminders(reminders: List<EventReminder>) {
        _state.update { state -> state.copy(reminders = state.reminders?.copy(reminders = reminders)) }
    }

    /** The list closed without Done: nothing is sent. Held back while the list is on its way. */
    fun closeReminders() {
        if (_state.value.saving) return
        _state.update { it.copy(reminders = null) }
    }

    /**
     * Done on the open list: it closes once the server took the reminders; a refusal leaves it open with the
     * person's list as it was and the server's words in it. Returns whether it was taken.
     */
    suspend fun saveReminders(): Boolean {
        val edit = _state.value.reminders ?: return false
        if (_state.value.saving) return false
        _state.update { it.copy(reminders = edit.copy(failure = null)) }
        val refusal = setReminders(edit.reminders)
        _state.update { state ->
            val open = state.reminders ?: return@update state
            state.copy(reminders = if (refusal == null) null else open.copy(failure = remindersNotSaved(refusal)))
        }
        return refusal == null
    }

    /** "Not saved. This calendar is read-only. Your reminders are still here.": the server's reason as its own sentence. */
    private fun remindersNotSaved(reason: String): String {
        val sentence = reason.trim().let { if (it.endsWith(".")) it else "$it." }
        return "Not saved. $sentence Your reminders are still here."
    }

    /** The reminders' Change list as it stands when the person is done; an empty list removes every reminder. An unchanged list sends nothing. */
    suspend fun setReminders(reminders: List<EventReminder>): String? {
        val event = event ?: return null
        val wanted = reminders.map { EventReminder(offsetMinutes = it.offsetMinutes, at = it.at) }
        val had = event.reminders.map { EventReminder(offsetMinutes = it.offsetMinutes, at = it.at) }
        if (wanted == had) return null
        return save(ownSideRequest(reminders = wanted))
    }

    /** Show as Free or as Busy. */
    suspend fun setFree(
        free: Boolean,
    ): String? = save(ownSideRequest(transparency = if (free) "transparent" else "opaque"))

    /** Moves the event to another of the person's calendars. */
    suspend fun move(calendarId: String): String? {
        if (event?.calendarId == calendarId) return null
        return save(ownSideRequest(calendarId = calendarId))
    }

    /** The calendars an event can move to: writable, holding events, offered and of the event's own calendar account, the current one included so the picker can tick it. */
    val moveTargets: List<CalendarResponse>
        get() =
            calendar.state.value.calendars
                .orEmpty()
                .filter { !it.readOnly && it.holdsEvents && it.isEnabled }
                .ofAccountOf(event?.calendarId?.let { calendar.state.value.calendar(it) })

    private suspend fun save(request: EventUpdateRequest?): String? {
        val event = event ?: return null
        if (request == null || _state.value.saving) return null
        _state.update { it.copy(saving = true) }
        return try {
            val saved = backend.update(event.objectId, request)
            follow(event, saved, onlyThisOne = request.scope == null)
            null
        } catch (e: ApiError) {
            // A transport's own words name a socket, not what happened.
            if (e is ApiError.Transport) "The server cannot be reached." else e.userMessage
        } finally {
            _state.update { it.copy(saving = false) }
        }
    }

    /**
     * The server's copy after a write. An answer about the occurrence on the page replaces it in place; a change
     * of a series reads the occurrence again and every month holding the series, as its live event would.
     */
    private suspend fun follow(
        event: EventInstanceOut,
        answered: EventInstanceOut,
        onlyThisOne: Boolean,
    ) {
        if (!event.isRecurring || (onlyThisOne && EventKey.of(answered) == EventKey.of(event))) {
            calendar.take(answered)
            return
        }
        calendar.reread(event.objectId)
        page.refresh()
    }
}
