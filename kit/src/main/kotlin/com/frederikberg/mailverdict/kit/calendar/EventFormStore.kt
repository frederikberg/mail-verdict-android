package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventAttendeeIn
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The full event form: a new event or an edit, its draft kept while it is typed, the one question before a save
 * that would mail anyone or touch several events, and what a save or a refusal leaves on screen. Nothing typed is
 * lost: the draft is written shortly after every change and at once when the app leaves the screen, and removed
 * only after the server accepted the save (or the create was queued) or the person confirmed Discard. The rules
 * and their cases are the iPhone kit's (`MVEventFormStore`).
 */
class EventFormStore(
    val mode: Mode,
    private val calendar: CalendarStore,
    private val drafts: EventDraftStorage,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    private val clock: () -> CalendarClock,
    private val draftDelayMs: Long = 400,
    newUid: () -> String = { UUID.randomUUID().toString() },
    /**
     * The same form brought back after the system ended the app's process: its own draft is what the person last
     * saw, so it comes back whole over the prefill it was first opened with, never offered as an earlier draft.
     */
    private val resumed: Boolean = false,
) {
    sealed interface Mode {
        /** A new event, opened with what the caller already knows (the quick sheet's line, a copy of another event, a day). */
        data class New(
            val prefill: EventForm,
            /** The mail the event is made from, sent with it as its source. */
            val sourceMessageId: String? = null,
            /** A refused event made on this phone that this one replaces: it goes once this one is saved. */
            val replacesQueued: String? = null,
        ) : Mode

        data class Edit(
            val key: EventKey,
        ) : Mode
    }

    /** How a save ended, for the message after the form closes. */
    sealed interface Outcome {
        val message: String

        /** A new event nobody was mailed about, which the message offers to take back ([undoAdded]). */
        val canUndo: Boolean

        data class Saved(
            val key: EventKey,
            override val message: String,
            override val canUndo: Boolean = false,
        ) : Outcome

        /** Made on this phone without a connection; sent when there is one. */
        data class Queued(
            val uid: String,
            override val message: String,
        ) : Outcome {
            override val canUndo: Boolean get() = true
        }
    }

    /** A reminder or a guest taken out of the form and where it stood; the restored draft discarded; or the reminders swapped for all-day ones. */
    data class Removal(
        val item: Item,
        val index: Int,
        /** "Reminder removed", "Ben Fischer removed". */
        val message: String,
    ) {
        sealed interface Item {
            data class Reminder(
                val reminder: EventReminder,
            ) : Item

            data class Guest(
                val guest: EventForm.Guest,
            ) : Item

            /** The restored draft, discarded: the form as it was and the line that said so. */
            data class RestoredDraft(
                val form: EventForm,
                val line: String,
            ) : Item

            /** The reminders before switching to all-day, which a timed reminder does not fit. */
            data class Reminders(
                val reminders: List<EventReminder>,
            ) : Item
        }
    }

    data class State(
        val form: EventForm,
        /** The form as it opened: what "changed" is measured from. */
        val base: EventForm,
        val restoredLine: String? = null,
        val isOpen: Boolean = false,
        val isSaving: Boolean = false,
        /** Why the last save did not happen; the form stays as typed. */
        val saveFailure: String? = null,
        /** The event an edit opened on cannot be found. */
        val openFailure: String? = null,
        /** Asked before the save goes out. */
        val question: EventQuestion? = null,
        /** The event being edited, as it was read when the form opened. */
        val event: EventInstanceOut? = null,
        /** A line just taken out of the form, which Undo puts back where it was. */
        val removal: Removal? = null,
        /** A draft of a new event that waited when the form opened with something else to show: "Earlier draft: …, Use". */
        val earlierDraft: EventDraft? = null,
        /** The earlier draft just put away with its x, which Undo brings back. */
        val dismissedEarlier: EventDraft? = null,
        /** Counts the times the form's text was replaced here rather than typed, so the fields read it in. */
        val revision: Int = 0,
        /**
         * How the save ended, once the server took it (or the event was queued): the screen that shows the form when
         * it lands closes it, whichever screen started the save.
         */
        val outcome: Outcome? = null,
    ) {
        val isDirty: Boolean get() = form.differs(base)

        /** The earlier draft's title, for its line: "Earlier draft: Book club". */
        val earlierDraftTitle: String?
            get() = earlierDraft?.form?.let { it.trimmedTitle.ifEmpty { "an event without a title" } }
    }

    private val _state: MutableStateFlow<State>
    val state: StateFlow<State>
    private var uid = newUid()
    private var draftJob: Job? = null
    private var draftStartedFingerprint: String? = null

    /** Saved or discarded: a late write (the screen going away) must not bring the draft back. */
    private var finished = false

    init {
        val empty = EventForm(startDay = now().atZone(clock().zone).toLocalDate())
        val start = (mode as? Mode.New)?.prefill ?: empty
        _state = MutableStateFlow(State(start, start))
        state = _state.asStateFlow()
    }

    val isNew: Boolean get() = mode is Mode.New

    val title: String get() = if (isNew) "New event" else "Edit event"

    private val draftKey: EventDraftKey
        get() =
            when (val mode = mode) {
                is Mode.New -> EventDraftKey.New
                is Mode.Edit -> EventDraftKey.Edit(mode.key)
            }

    private val zone: ZoneId get() = clock().zone

    private val form: EventForm get() = _state.value.form

    // Opening

    /** Fills the form: the prefill, or the event as the phone holds it now (read from the server when the phone has no copy), then any draft laid over it. */
    suspend fun open() {
        when (val mode = mode) {
            is Mode.New -> openNew()
            is Mode.Edit -> {
                val event =
                    currentEvent(mode.key) ?: run {
                        _state.update { it.copy(isOpen = true) }
                        return
                    }
                val base = EventForm.of(event, zone, ownAddress(event.calendarId))
                var form = base
                var restored: String? = null
                val draft = drafts.load(EventDraftKey.Edit(mode.key))
                val changes = draft?.changes
                if (draft != null && changes != null && !changes.isEmpty) {
                    form = base.applying(changes)
                    draftStartedFingerprint = draft.fingerprint
                    restored =
                        restoredText(
                            draft.savedAtMs,
                            draft.fingerprint != base.fingerprint,
                            form.changedFields(base),
                        )
                }
                _state.update { it.copy(event = event, base = base, form = form, restoredLine = restored) }
            }
        }
        _state.update { it.copy(isOpen = true, revision = it.revision + 1) }
    }

    private suspend fun openNew() {
        if (form.calendarId == null || calendar(form.calendarId) == null) {
            val id = newDefaults.calendar?.id
            _state.update { it.copy(form = it.form.copy(calendarId = id), base = it.base.copy(calendarId = id)) }
        }
        _state.update { it.copy(earlierDraft = drafts.loadSetAside().firstOrNull()) }
        val draft = drafts.load(EventDraftKey.New) ?: return
        var saved = draft.form ?: return
        if (calendar(saved.calendarId) == null) saved = saved.copy(calendarId = form.calendarId)
        when {
            // Already what the form shows.
            !saved.differs(form) -> Unit
            // Nothing new to show, or this very form brought back: what the person typed last time comes back.
            form.trimmedTitle.isEmpty() || resumed -> {
                draft.uid?.let { uid = it }
                _state.update {
                    it.copy(form = saved, restoredLine = restoredText(draft.savedAtMs, changedSince = false))
                }
            }
            // Opened with something just typed (the quick sheet's line, a copy): that is shown, and the older
            // draft is set aside and offered, never overwritten.
            else -> {
                drafts.saveSetAside(listOf(draft) + drafts.loadSetAside())
                drafts.remove(EventDraftKey.New)
                _state.update { it.copy(earlierDraft = draft) }
            }
        }
    }

    private suspend fun currentEvent(key: EventKey): EventInstanceOut? {
        calendar.state.value
            .event(key)
            ?.let { return it }
        return try {
            calendar.fetch(key)
        } catch (e: ApiError) {
            val failure =
                when {
                    e.statusCode == 404 -> {
                        drafts.eventRemoved(key, null, now().toEpochMilli())
                        "This event no longer exists."
                    }
                    e is ApiError.Transport -> "This event is not on this phone, and the server cannot be reached."
                    else -> e.userMessage
                }
            _state.update { it.copy(openFailure = failure) }
            null
        }
    }

    /**
     * "Restored what you had typed at 13:52." or "… on Tue 15 Dec, 13:52."; for an edit, which fields: "Restored
     * your changes to the notes and the reminders from 13:52."; with "The event changed since; your changes are
     * laid over it." when it did.
     */
    private fun restoredText(
        savedAtMs: Long,
        changedSince: Boolean,
        fields: Set<EventForm.Field> = emptySet(),
    ): String {
        val clock = clock()
        val saved = Instant.ofEpochMilli(savedAtMs)
        val savedDay = saved.atZone(zone).toLocalDate()
        val today = now().atZone(zone).toLocalDate()
        val time = clock.time(saved)
        val day = if (savedDay == today) "" else "${clock.shortDay(savedDay, today)}, "
        val line =
            if (fields.isEmpty()) {
                "Restored what you had typed ${if (day.isEmpty()) "at" else "on"} $day$time."
            } else {
                val names =
                    EventForm.Field.entries
                        .filter { it in fields }
                        .map { it.spoken }
                "Restored your changes to ${spokenList(names)} from $day$time."
            }
        return if (changedSince) "$line The event changed since; your changes are laid over it." else line
    }

    /** "Use" on the earlier draft: it comes into the form, and what the form held takes its place among the drafts set aside when it holds anything. */
    suspend fun useEarlierDraft() {
        val aside = drafts.loadSetAside().toMutableList()
        if (aside.isEmpty()) return
        val chosen = aside.removeAt(0)
        var saved = chosen.form ?: return
        draftJob?.cancel()
        if (form.differs(_state.value.base) || form.trimmedTitle.isNotEmpty()) {
            aside.add(0, EventDraft.new(form, uid, now().toEpochMilli()))
        }
        drafts.saveSetAside(aside)
        if (calendar(saved.calendarId) == null) saved = saved.copy(calendarId = form.calendarId)
        chosen.uid?.let { uid = it }
        _state.update {
            it.copy(
                form = saved,
                earlierDraft = aside.firstOrNull(),
                dismissedEarlier = null,
                restoredLine = null,
                removal = null,
                saveFailure = null,
                revision = it.revision + 1,
            )
        }
        writeDraft()
    }

    /** The x on the earlier draft: put away, with Undo in its place until the next one. */
    suspend fun dismissEarlierDraft() {
        val aside = drafts.loadSetAside()
        if (aside.isEmpty()) return
        drafts.saveSetAside(aside.drop(1))
        _state.update { it.copy(dismissedEarlier = aside.first(), earlierDraft = aside.drop(1).firstOrNull()) }
    }

    suspend fun undoDismissEarlier() {
        val dismissed = _state.value.dismissedEarlier ?: return
        val aside = listOf(dismissed) + drafts.loadSetAside()
        drafts.saveSetAside(aside)
        _state.update { it.copy(dismissedEarlier = null, earlierDraft = aside.first()) }
    }

    // Typing

    /** The title as typed. A line break is Return, which confirms the title instead of starting a second line: it is left out, and true says the keyboard can go. */
    fun setTitle(text: String): Boolean {
        val line = text.replace("\n", "")
        update { it.copy(title = line) }
        return line != text
    }

    /** The place as typed; a line break is Return, as in the title. */
    fun setPlace(text: String): Boolean {
        val line = text.replace("\n", "")
        update { it.copy(place = line) }
        return line != text
    }

    /** Changes the form; the draft follows shortly after. */
    fun update(change: (EventForm) -> EventForm) {
        val next = change(form)
        if (next == form) return
        _state.update { it.copy(form = next, saveFailure = null, removal = null) }
        scheduleDraft()
    }

    /** Takes a reminder line out; Undo puts it back. */
    fun removeReminder(index: Int) {
        val reminder = form.reminders.getOrNull(index) ?: return
        update { it.copy(reminders = it.reminders.filterIndexed { i, _ -> i != index }) }
        _state.update { it.copy(removal = Removal(Removal.Item.Reminder(reminder), index, "Reminder removed")) }
    }

    /** Takes a guest out; Undo puts them back. */
    fun removeGuest(guest: EventForm.Guest) {
        val index = form.guests.indexOfFirst { it.id == guest.id }.takeIf { it >= 0 } ?: return
        update { it.copy(guests = it.guests.filterIndexed { i, _ -> i != index }) }
        _state.update { it.copy(removal = Removal(Removal.Item.Guest(guest), index, "${guest.shown} removed")) }
    }

    /** Puts the last removed line back where it stood; other changes made since stay. */
    fun undoRemoval() {
        val removal = _state.value.removal ?: return
        when (val item = removal.item) {
            is Removal.Item.RestoredDraft -> {
                update { item.form }
                _state.update { it.copy(restoredLine = item.line, removal = null, revision = it.revision + 1) }
                return
            }
            is Removal.Item.Reminder ->
                update {
                    it.copy(
                        reminders =
                            it.reminders.toMutableList().apply {
                                add(
                                    minOf(removal.index, size),
                                    item.reminder,
                                )
                            },
                    )
                }
            is Removal.Item.Guest ->
                update { form ->
                    if (form.guests.any { it.id == item.guest.id }) {
                        form
                    } else {
                        form.copy(
                            guests = form.guests.toMutableList().apply { add(minOf(removal.index, size), item.guest) },
                        )
                    }
                }
            is Removal.Item.Reminders -> update { it.copy(reminders = item.reminders) }
        }
        _state.update { it.copy(removal = null) }
    }

    /** Moves to another calendar; a new event takes that calendar's default reminder when the person has not picked one. */
    fun setCalendar(id: String) {
        update { form ->
            val before = calendar(form.calendarId)
            val reminders =
                if (isNew && form.reminders == newDefaults.reminders(before, form.allDay)) {
                    newDefaults.reminders(calendar(id), form.allDay)
                } else {
                    form.reminders
                }
            form.copy(calendarId = id, reminders = reminders)
        }
    }

    /**
     * Switches all-day; a new event's untouched default reminder follows (none for all-day). A reminder some
     * minutes or hours before a timed start would ring the evening before an all-day event, so each becomes "On
     * the day at 09:00", said in the bottom line with Undo.
     */
    fun setAllDay(on: Boolean) {
        val before = form.reminders
        var swapped = false
        update { form ->
            val calendar = calendar(form.calendarId)
            val wasDefault = form.reminders == newDefaults.reminders(calendar, form.allDay)
            val switched = form.withAllDay(on)
            when {
                isNew && wasDefault -> switched.copy(reminders = newDefaults.reminders(calendar, on))
                on -> {
                    val fitted = allDayReminders(switched.reminders)
                    swapped = fitted != switched.reminders
                    switched.copy(reminders = fitted)
                }
                else -> switched
            }
        }
        if (swapped) {
            _state.update {
                it.copy(removal = Removal(Removal.Item.Reminders(before), 0, "Reminders set to fit an all-day event"))
            }
        }
    }

    private fun scheduleDraft() {
        draftJob?.cancel()
        draftJob =
            scope.launch {
                delay(draftDelayMs)
                writeDraft()
            }
    }

    /** Writes the draft now: the app is leaving the screen, or a save is about to be sent. */
    suspend fun flushDraft() {
        draftJob?.cancel()
        draftJob = null
        writeDraft()
    }

    private suspend fun writeDraft() {
        val state = _state.value
        if (!state.isOpen || state.openFailure != null || finished) return
        if (!state.isDirty) {
            // A discarded draft stays on disk while its Undo shows: the form has not closed.
            if (state.removal?.item is Removal.Item.RestoredDraft) return
            drafts.remove(draftKey)
            return
        }
        when (val mode = mode) {
            is Mode.New -> drafts.save(EventDraft.new(state.form, uid, now().toEpochMilli()))
            is Mode.Edit -> {
                val fingerprint = draftStartedFingerprint ?: state.base.fingerprint
                draftStartedFingerprint = fingerprint
                drafts.save(
                    EventDraft.edit(mode.key, state.form.changes(state.base), fingerprint, now().toEpochMilli()),
                )
            }
        }
    }

    /** "Discard" on the restored line: the form goes back to the event (or the prefill). The bottom line offers Undo, and the draft is kept until the form closes, so a slip costs nothing. */
    fun discardRestored() {
        val line = _state.value.restoredLine ?: return
        val restored = form
        update { _state.value.base }
        _state.update {
            it.copy(
                restoredLine = null,
                removal = Removal(Removal.Item.RestoredDraft(restored, line), 0, "Restored changes discarded"),
                revision = it.revision + 1,
            )
        }
    }

    /** The person confirmed Discard when closing: nothing of this form is kept. */
    suspend fun discard() {
        finished = true
        draftJob?.cancel()
        draftJob = null
        drafts.remove(draftKey)
    }

    // What the fields offer

    private val newDefaults: NewEventDefaults get() = calendar.state.value.newEventDefaults

    /**
     * The calendars the event can be in: the writable ones, plus an edited event's own when it is not among them (so
     * the row never shows nothing). An event that exists stays with its calendar account: the server refuses a move
     * to another one's calendar.
     */
    val calendarChoices: List<CalendarResponse>
        get() {
            val choices = calendar.state.value.writableCalendars
            val own = _state.value.event?.let { calendar.state.value.calendar(it.calendarId) }
            val kept = choices.ofAccountOf(own)
            return if (own != null && kept.none { it.id == own.id }) listOf(own) + kept else kept
        }

    fun calendar(id: String?): CalendarResponse? = id?.let { calendar.state.value.calendar(it) }

    private fun ownAddress(calendarId: String?): String? = calendarId?.let { calendar.state.value.answerAddress(it) }

    /** The address invitations go from: the one linked to the chosen calendar. */
    val invitationsFrom: String? get() = ownAddress(form.calendarId)

    /** Why guests cannot be added here, said in place of the field; null when they can. */
    val guestsBlockReason: String?
        get() = if (invitationsFrom == null) "This calendar has no address to send invitations from." else null

    /** What Starts and Ends say, each a day and a time the person taps to change: "Mon 21 Dec" and "11:00"; no time for an all-day event, whose Ends is its last day. */
    data class WhenText(
        val startDay: String,
        val startTime: String?,
        val endDay: String,
        val endTime: String?,
    )

    fun whenText(form: EventForm = this.form): WhenText {
        val clock = clock()
        val today = now().atZone(zone).toLocalDate()
        return WhenText(
            clock.shortDay(form.startDay, today),
            if (form.allDay) null else EventQuestion.time(clock, form.startMinute),
            clock.shortDay(form.endDay, today),
            if (form.allDay) null else EventQuestion.time(clock, form.endMinute),
        )
    }

    /** The reminder choices for the event as it is now: the presets that fit timed or all-day. */
    val reminderPresets: List<Int> get() = ReminderPresets.offsets(form.allDay)

    /** The event's own zone when it differs from the phone's: "Lisbon". Times are shown and saved in the phone's zone; the server keeps the event in its own. */
    val otherZoneName: String?
        get() {
            val event = _state.value.event ?: return null
            if (event.allDay) return null
            val id = event.tz?.takeIf { EventPage.zoneNamesAPlace(it) } ?: return null
            val other = runCatching { ZoneId.of(id) }.getOrNull() ?: return null
            val start =
                com.frederikberg.mailverdict.kit.format.MailFormat
                    .parseInstant(event.dtstart) ?: return null
            if (other.rules.getOffset(start) == zone.rules.getOffset(start)) return null
            return id.substringAfterLast('/').replace('_', ' ')
        }

    // Saving

    /** Why Save cannot be pressed, said beside it; null when it can. */
    val saveBlockReason: String?
        get() {
            val state = _state.value
            if (!state.isOpen || state.openFailure != null) return null
            return state.form.saveBlockReason(calendar(state.form.calendarId))
        }

    /** An edit with nothing changed has nothing to save. */
    val canSave: Boolean
        get() {
            val state = _state.value
            return state.isOpen &&
                state.openFailure == null &&
                saveBlockReason == null &&
                !state.isSaving &&
                state.question == null &&
                (isNew || state.isDirty)
        }

    /**
     * Save was pressed: asks the one question when the save would mail someone or could apply to several events,
     * else saves. Returns how the save ended, or null while a question is open or the save did not happen
     * ([State.saveFailure] says why).
     */
    suspend fun save(): Outcome? {
        if (!canSave) return null
        if (isNew) {
            EventQuestion.forNew(form.guests, invitationsFrom)?.let { asked ->
                _state.update { it.copy(question = asked) }
                return null
            }
            return commit(notify = false, wholeSeries = false)
        }
        val state = _state.value
        val event = state.event ?: return null
        if (state.form.changedFields(state.base).isEmpty()) {
            discard()
            return Outcome.Saved(EventKey.of(event), "Nothing changed").also { done ->
                _state.update { it.copy(outcome = done) }
            }
        }
        EventQuestion
            .forChange(
                event,
                state.form,
                state.base,
                calendar.organizedBySelf(event),
                invitationsFrom,
                clock(),
                now(),
            )?.let { asked ->
                _state.update { it.copy(question = asked) }
                return null
            }
        // Nothing was asked, so nobody is mailed: the phone never leaves that to the server's default, which mails
        // whenever its own copy has guests.
        return commit(notify = false, wholeSeries = false)
    }

    /** Takes back the new event of [outcome] (offered while [Outcome.canUndo]): nobody was mailed, so nobody is told. */
    suspend fun undoAdded(outcome: Outcome) {
        if (!outcome.canUndo) return
        when (outcome) {
            is Outcome.Saved -> calendar.delete(outcome.key, EventDeleteRequest(notify = false))
            is Outcome.Queued -> calendar.discard(outcome.uid)
        }
    }

    /** The question's answer: [mail] the guests or not, for this occurrence or the whole series. Mail goes only where the question offered the switch. */
    suspend fun answer(
        mail: Boolean,
        wholeSeries: Boolean,
    ): Outcome? {
        val question = _state.value.question ?: return null
        _state.update { it.copy(question = null) }
        return commit(question.notify(mail), question.forcesWholeSeries || wholeSeries)
    }

    /** Cancel on the question: back to the form, nothing sent. */
    fun cancelQuestion() {
        _state.update { it.copy(question = null) }
    }

    private suspend fun commit(
        notify: Boolean,
        wholeSeries: Boolean,
    ): Outcome? {
        _state.update { it.copy(isSaving = true, saveFailure = null) }
        try {
            flushDraft()
            val state = _state.value
            val outcome: Outcome =
                when (val mode = mode) {
                    is Mode.New -> {
                        val request =
                            state.form.createRequest(zone, uid, notify, mode.sourceMessageId) ?: return null
                        val outcome =
                            try {
                                val created = calendar.create(request)
                                calendar.reveal(EventKey.of(created), state.form.startDay)
                                Outcome.Saved(
                                    EventKey.of(created),
                                    EventWriteMessage.added(
                                        created,
                                        notify,
                                        EventWriteMessage.what(state.form, clock(), now().atZone(zone).toLocalDate()),
                                    ),
                                    canUndo = EventWriteMessage.canUndoAdd(created),
                                )
                            } catch (e: ApiError.Transport) {
                                if (state.form.guests.isNotEmpty()) {
                                    _state.update { it.copy(saveFailure = EventWriteMessage.GUESTS_NEED_CONNECTION) }
                                    return null
                                }
                                val entry = calendar.enqueue(request)
                                calendar.reveal(entry.key, state.form.startDay)
                                Outcome.Queued(
                                    entry.uid,
                                    EventWriteMessage.queued(
                                        EventWriteMessage.what(state.form, clock(), now().atZone(zone).toLocalDate()),
                                    ),
                                )
                            }
                        state.form.calendarId?.let { calendar.calendarPicked(it) }
                        mode.replacesQueued?.let { calendar.discard(it) }
                        outcome
                    }
                    is Mode.Edit -> {
                        val event = state.event ?: return null
                        val updated = calendar.update(event.objectId, updateRequest(event, notify, wholeSeries))
                        Outcome.Saved(
                            EventKey.of(updated),
                            EventWriteMessage.changed(
                                updated,
                                moved = EventForm.Field.When in state.form.changedFields(state.base),
                                mailChosen = notify,
                            ),
                        )
                    }
                }
            finished = true
            draftJob?.cancel()
            drafts.remove(draftKey)
            _state.update { it.copy(base = it.form, restoredLine = null, removal = null, outcome = outcome) }
            return outcome
        } catch (e: ApiError) {
            val gone = mode is Mode.Edit && e.statusCode == 404
            // An event deleted elsewhere leaves the List too, as its page does on the same answer.
            if (gone) _state.value.event?.let { calendar.forget(EventKey.of(it)) }
            _state.update { it.copy(saveFailure = if (gone) EVENT_GONE else failureText(e)) }
            return null
        } finally {
            _state.update { it.copy(isSaving = false) }
        }
    }

    /**
     * Only what the person changed, so a field changed on another device while the form was open is not written
     * back. A field is cleared with "" or an empty list, which the server reads as "clear"; null leaves a field as
     * stored.
     */
    internal suspend fun updateRequest(
        event: EventInstanceOut,
        notify: Boolean,
        wholeSeries: Boolean,
    ): EventUpdateRequest {
        val state = _state.value
        val form = state.form
        val fields = form.changedFields(state.base)
        val isOccurrence = event.isRecurring && event.recurrenceId != null
        val whole = !isOccurrence || wholeSeries || fields.any { it in EventForm.wholeSeriesFields }
        val times =
            if (EventForm.Field.When !in fields) {
                null
            } else if (isOccurrence && whole) {
                seriesTimes(event)
            } else {
                form.editTimes(zone)
            }
        return EventUpdateRequest(
            calendarId = form.calendarId.takeIf { EventForm.Field.Calendar in fields },
            summary = form.trimmedTitle.takeIf { EventForm.Field.Title in fields },
            dtstart = times?.dtstart,
            dtend = times?.dtend,
            allDay = form.allDay.takeIf { EventForm.Field.When in fields },
            location = form.place.trim().takeIf { EventForm.Field.Place in fields },
            description = form.notes.takeIf { EventForm.Field.Notes in fields },
            rrule = form.rrule.orEmpty().takeIf { EventForm.Field.RepeatRule in fields },
            scope = if (isOccurrence) (if (whole) RecurrenceScope.All else RecurrenceScope.This) else null,
            recurrenceId = event.recurrenceId.takeIf { isOccurrence && !whole },
            reminders = form.reminders.takeIf { EventForm.Field.Reminders in fields },
            transparency = (if (form.free) "transparent" else "opaque").takeIf { EventForm.Field.ShowAs in fields },
            notify = notify,
            attendees =
                form.guests
                    .map {
                        EventAttendeeIn(
                            it.email,
                            it.name,
                        )
                    }.takeIf { EventForm.Field.Guests in fields },
        )
    }

    /**
     * A time changed on one occurrence and applied to the whole series moves the series by the same amount: the
     * series' own start (its first occurrence) shifted by how far this one moved, with the length the form shows.
     */
    private suspend fun seriesTimes(event: EventInstanceOut): CalendarTimeRules.WireTimes {
        val form = form
        val master = calendar.fetch(EventKey(event.objectId, null))
        val occurrence = EventForm.of(event, zone)
        val shifted = EventForm.of(master, zone).copy(allDay = form.allDay)
        val days = ChronoUnit.DAYS.between(occurrence.startDay, form.startDay)
        if (form.allDay) {
            val first = shifted.startDay.plusDays(days)
            return CalendarTimeRules.allDay(first, first.plusDays(ChronoUnit.DAYS.between(form.startDay, form.endDay)))
        }
        val minutes =
            days * 1440 + form.startMinute - (if (occurrence.allDay) shifted.startMinute else occurrence.startMinute)
        val start = EventForm.wall(shifted.startDay, shifted.startMinute).plusMinutes(minutes)
        val end = start.plusMinutes(form.lengthMinutes.toLong())
        return CalendarTimeRules.editTimed(start, end, zone)
    }

    companion object {
        /** A reminder less than a day before a timed start, as on the day at 09:00; the rest kept. */
        fun allDayReminders(reminders: List<EventReminder>): List<EventReminder> {
            val result = mutableListOf<EventReminder>()
            for (reminder in reminders) {
                val offset = reminder.offsetMinutes
                val fitted =
                    if (offset != null &&
                        offset <= 0 &&
                        offset > -1440
                    ) {
                        EventReminder(offsetMinutes = 9 * 60)
                    } else {
                        reminder
                    }
                if (fitted !in result) result += fitted
            }
            return result
        }

        /**
         * The server's reason for refusing a write, as words: its own sentence where it gave one; where it answered
         * with a bare status ("Not Found"), what that means for an event's write.
         */
        fun reason(error: ApiError): String {
            val words = (error as? ApiError.Http)?.reason ?: error.userMessage
            val bare = error is ApiError.Http || words in STATUS_PHRASES
            return when {
                bare && error.statusCode == 404 -> "the calendar was not found on the server; pick another one"
                bare -> "the server refused it (${error.statusCode} $words)"
                else -> words
            }
        }

        /** An edit refused because the event is no longer there: what that means, and where the typed words are. */
        const val EVENT_GONE =
            "Not saved: this event is no longer on the server. What you typed stays in the form until you close it."

        /** What a server says when it says nothing more than its status. */
        private val STATUS_PHRASES =
            setOf("Not Found", "Forbidden", "Bad Request", "Internal Server Error", "Conflict", "Unprocessable Entity")

        /** What the line under the form says: what happened to the input, and no guessed cause. */
        fun failureText(error: ApiError): String {
            if (error is ApiError.Transport) {
                return "Not saved: the server cannot be reached. What you entered is kept on this phone; " +
                    "save again when you are online."
            }
            val reason = reason(error)
            // The phone's copy said the calendar can be written; the next step is another calendar.
            if (reason.lowercase().contains(
                    "read-only",
                )
            ) {
                return "Not saved: ${reason.trimEnd('.')}. Pick another calendar."
            }
            return "Not saved: $reason"
        }
    }
}
