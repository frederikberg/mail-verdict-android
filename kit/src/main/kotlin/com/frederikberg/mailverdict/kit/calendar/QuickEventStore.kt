package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.contacts.NewEventRequest
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The quick sheet: one typed line read into an event, every value it understood shown before saving with a way
 * to take it back, chips for what the line did not say, Return to add and stay for the next one. The line is
 * kept as a draft through everything (the sheet closed, the app killed, no connection, a refusal) and emptied
 * only once the server accepted the event or it was queued on the phone. The rules and their cases are the
 * iPhone kit's (`MVQuickEventStore`).
 */
class QuickEventStore(
    context: Context,
    private val calendar: CalendarStore,
    private val drafts: EventDraftStorage,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    private val clock: () -> CalendarClock,
    private val draftDelayMs: Long = 300,
    private val newUid: () -> String = { UUID.randomUUID().toString() },
) {
    /** Where the sheet was opened from, which fills what the line does not say. */
    data class Context(
        /** The day selected in the calendar (or pressed); null for today. */
        val day: LocalDate? = null,
        /** A time pressed in a grid. */
        val minute: Int? = null,
        /** "New event with Lena": her name in the line, no invitation unless asked for. */
        val person: EventForm.Guest? = null,
        /** The line it opens with, from outside the calendar: a mail's subject. */
        val title: String? = null,
        /** The mail the event is made from, sent with it as its source. */
        val sourceMessageId: String? = null,
    ) {
        /** Opened by + alone: a kept draft comes back into the line. */
        val isPlain: Boolean get() = minute == null && person == null && title == null && sourceMessageId == null

        companion object {
            /** What the sheet opens with from a person's page or a mail. A person without an address is named in the line and cannot be invited. */
            fun of(request: NewEventRequest): Context {
                val person = request.personEmail?.let { EventForm.Guest(it, request.personName) }
                val named =
                    request.personName
                        ?.takeIf { person == null }
                        ?.trim()
                        ?.split(' ')
                        ?.firstOrNull()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { "with $it" }
                return Context(
                    person = person,
                    title = request.title ?: named,
                    sourceMessageId = request.sourceMessageId,
                )
            }
        }
    }

    enum class Chip { Day, Time, Length, Calendar, Reminder, Repeat, Guests, More }

    data class ChipState(
        val chip: Chip,
        val text: String,
        /** Tinted: the value was typed or picked, not a default. */
        val isSet: Boolean,
        /** The length of an event without a time: it waits for one. */
        val isDimmed: Boolean = false,
        /** The day came from the calendar and is not today: worth a second look. */
        val isAmber: Boolean = false,
        val color: String? = null,
    )

    /** A piece of the preview; one read from the line carries the text the x takes back. */
    data class PreviewPart(
        val text: String,
        val takeBack: String? = null,
        val isQuiet: Boolean = false,
        val kind: Kind = Kind.When,
        /** A calendar's own colour, for its part. */
        val color: String? = null,
    ) {
        /** Decides the part's symbol: a pin for a place, the repeat symbol for a rule, the calendar's own colour for a calendar. */
        enum class Kind { When, Place, Repeat, Calendar }
    }

    data class Preview(
        val title: String,
        val color: String?,
        val time: List<PreviewPart>,
        val extra: List<PreviewPart>,
        /** "Lena Hofmann is not a guest", with Invite beside it. */
        val uninvited: String?,
        val guests: String?,
    )

    /** The confirmation after a Return, with Undo for as long as it stands in the sheet. */
    data class Added(
        val message: String,
        val key: EventKey?,
        val queuedUid: String?,
        /** Nothing that mailed someone can be undone. */
        val canUndo: Boolean,
        /** Everything the event was made from, which Undo puts back. */
        val draft: QuickEventDraft,
        /** When the server took it (or it was queued): an Undo said after the sheet closed counts from here. */
        val at: Instant,
        /** What an add kept on this phone says once the queue has sent it: "Added: Lunch, Fri 25 Dec, 12:30". */
        val deliveredMessage: String? = null,
    )

    data class State(
        val line: String = "",
        val takenBack: List<String> = emptyList(),
        val choices: QuickEventChoices = QuickEventChoices(),
        val context: Context = Context(),
        val readAtMs: Long = 0,
        val activeChip: Chip? = null,
        /** Return was pressed with no title: the placeholder says so. */
        val titleMissing: Boolean = false,
        /** What happened to the input when it was not added. */
        val notice: String? = null,
        val added: Added? = null,
        val question: EventQuestion? = null,
        val isAdding: Boolean = false,
        val isOpen: Boolean = false,
        val earlier: List<QuickEventDraft> = emptyList(),
        /** The earlier draft just put away with its x, which Undo brings back. */
        val dismissedEarlier: QuickEventDraft? = null,
        /** Counts the changes of the line made here rather than typed, so the field reads them in. */
        val lineRevision: Int = 0,
    ) {
        /** A draft set aside when the sheet opened with another context: "Earlier draft: …, Use". */
        val earlierDraft: QuickEventDraft? get() = earlier.firstOrNull()
    }

    private val _state = MutableStateFlow(State(context = context, readAtMs = now().toEpochMilli()))
    val state: StateFlow<State> = _state.asStateFlow()
    private var draftJob: Job? = null

    private val zone get() = clock().zone
    private val today: LocalDate get() = now().atZone(zone).toLocalDate()

    // Opening

    /** Fills the sheet: a kept draft back in the line when opened plainly; with a context, the context's values, and a kept draft offered in one line instead of thrown away. */
    suspend fun open() {
        val stored = drafts.loadQuick()
        var earlier = stored.earlier
        val current = stored.current
        if (current != null) {
            if (_state.value.context.isPlain) {
                restore(current)
            } else {
                earlier = listOf(current) + earlier
                drafts.saveQuick(QuickEventDrafts(null, earlier))
            }
        }
        _state.update { it.copy(earlier = earlier) }
        if (_state.value.line.isEmpty()) applyContext()
        _state.update { it.copy(isOpen = true) }
        // Opened from a mail or a person before the calendar was ever shown: its chips and Add need the calendars.
        scope.launch { calendar.knowCalendars() }
    }

    /**
     * An add kept on this phone says so only while it waits: once the queue has sent it, the confirmation says it was
     * added, as an add online does, and its Undo takes back the server's copy. Followed until then, or until the
     * confirmation is gone.
     */
    private fun followQueue(added: Added) {
        val uid = added.queuedUid ?: return
        scope.launch {
            val both = combine(_state, calendar.state) { state, calendarState -> state to calendarState }
            both.first { (state, calendarState) ->
                if (state.added != added) return@first true
                if (calendarState.queued(uid) != null) return@first false
                val delivered =
                    calendarState.events.values
                        .asSequence()
                        .flatten()
                        .firstOrNull { it.uid.equals(uid, ignoreCase = true) } ?: return@first false
                _state.update { current ->
                    if (current.added != added) {
                        current
                    } else {
                        current.copy(
                            added =
                                added.copy(
                                    message = added.deliveredMessage ?: added.message,
                                    key = EventKey.of(delivered),
                                    queuedUid = null,
                                ),
                        )
                    }
                }
                true
            }
        }
    }

    private fun applyContext() {
        _state.update { state ->
            val context = state.context
            var line = state.line
            var choices = state.choices
            context.minute?.let { choices = choices.copy(minute = it) }
            context.person?.let { line = "with ${firstName(it)}" }
            context.title?.let { line = if (line.isEmpty()) it else "$it $line" }
            state.copy(line = line, choices = choices, lineRevision = state.lineRevision + 1)
        }
    }

    private fun firstName(person: EventForm.Guest) =
        person.shown
            .trim()
            .split(' ')
            .firstOrNull()
            ?.ifEmpty { null } ?: person.shown

    private fun restore(draft: QuickEventDraft) {
        _state.update {
            it.copy(
                line = draft.line,
                takenBack = draft.takenBack,
                choices = draft.choices,
                context = it.context.copy(day = draft.contextDay),
                readAtMs = draft.readAtMs,
                lineRevision = it.lineRevision + 1,
            )
        }
    }

    /** "Use" on the earlier draft: it comes into the line, and what the line held takes its place. */
    fun useEarlierDraft() {
        val earlier = _state.value.earlier
        if (earlier.isEmpty()) return
        val chosen = earlier.first()
        val rest = earlier.drop(1)
        val current = currentDraft()
        restore(chosen)
        _state.update {
            it.copy(
                earlier = listOfNotNull(current) + rest,
                notice = null,
                titleMissing = false,
                dismissedEarlier = null,
            )
        }
        scheduleDraft()
    }

    /** The x on the earlier draft: put away, with Undo in its place until the next one. */
    fun dismissEarlierDraft() {
        val earlier = _state.value.earlier
        if (earlier.isEmpty()) return
        _state.update { it.copy(earlier = earlier.drop(1), dismissedEarlier = earlier.first()) }
        scheduleDraft()
    }

    fun undoDismissEarlier() {
        val dismissed = _state.value.dismissedEarlier ?: return
        _state.update { it.copy(earlier = listOf(dismissed) + it.earlier, dismissedEarlier = null) }
        scheduleDraft()
    }

    // Typing

    fun setLine(text: String) {
        val before = _state.value
        if (text == before.line) return
        val lower = text.lowercase()
        // A text leaves the taken-back list once the line no longer holds it: typing the word again asks again.
        val takenBack = if (text.isBlank()) emptyList() else before.takenBack.filter { lower.contains(it.lowercase()) }
        _state.update {
            it.copy(
                line = text,
                takenBack = takenBack,
                readAtMs = if (before.line.isEmpty()) now().toEpochMilli() else it.readAtMs,
                titleMissing = false,
                notice = null,
            )
        }
        // A reading typed after a chip was picked is the newer of the two and wins.
        val kinds = result().readings.map { it.kind }.toSet()
        _state.update { state ->
            var choices = state.choices
            if (EventLineReading.Kind.DAY in kinds) choices = choices.copy(day = null)
            if (EventLineReading.Kind.TIME in kinds) choices = choices.copy(minute = null, allDay = false)
            if (EventLineReading.Kind.DURATION in kinds) choices = choices.copy(lengthMinutes = null)
            if (EventLineReading.Kind.CALENDAR in kinds) choices = choices.copy(calendarId = null)
            if (EventLineReading.Kind.REPEAT in kinds) choices = choices.copy(repeatPicked = false)
            state.copy(choices = choices)
        }
        scheduleDraft()
    }

    /** The x beside a value in the preview: the words go back to being title text. */
    fun takeBack(text: String) {
        if (_state.value.takenBack.any { it.equals(text, ignoreCase = true) }) return
        _state.update { it.copy(takenBack = it.takenBack + text) }
        scheduleDraft()
    }

    /** What the parser is told "now" is: words like "tomorrow" in a kept draft are read on the day the line began. */
    private fun readingNow(state: State): Instant {
        val readAt = Instant.ofEpochMilli(state.readAtMs)
        return if (readAt.atZone(zone).toLocalDate() == today) now() else readAt
    }

    private val defaults: NewEventDefaults get() = calendar.state.value.newEventDefaults

    /** The line read now. */
    fun result(state: State = _state.value): EventLineResult =
        EventLineParser.parse(
            state.line,
            EventLineContext(
                readingNow(state),
                zone,
                state.choices.day ?: state.context.day,
                defaults.lengthMinutes,
                calendar.state.value.writableCalendars
                    .map { EventLineContext.CalendarName(it.id, it.displayName) },
            ),
            state.takenBack,
        )

    /** The text of the line a reading covers. */
    fun text(
        reading: EventLineReading,
        line: String = _state.value.line,
    ): String = if (reading.start >= 0 && reading.end <= line.length) line.substring(reading.start, reading.end) else ""

    // Chips

    /**
     * A chip pressed: its picker shows, or hides when it already did. The time picker opened on an all-day event
     * shows 09:00, and what it shows is the time: the event is timed from that moment, and "All day" in the
     * picker is the way back.
     */
    fun toggleChip(chip: Chip) {
        if (_state.value.activeChip == chip) {
            _state.update { it.copy(activeChip = null) }
            return
        }
        _state.update { it.copy(activeChip = chip) }
        if (chip == Chip.Time && form().allDay) pickTime(timeWheelMinute)
    }

    fun closeChip() {
        _state.update { it.copy(activeChip = null) }
    }

    /** Where the time picker stands: the event's start, or 09:00 for an all-day event. */
    val timeWheelMinute: Int get() = form().let { if (it.allDay) 9 * 60 else it.startMinute }

    /** A chip's choice replaces what the line said for that kind: the words are taken out of the line, so the line and the preview never disagree. */
    private fun removeReadings(kinds: Set<EventLineReading.Kind>) {
        val state = _state.value
        val ranges = result(state).readings.filter { it.kind in kinds }.sortedByDescending { it.start }
        if (ranges.isEmpty()) return
        val builder = StringBuilder(state.line)
        for (reading in ranges) if (reading.end <= builder.length) builder.delete(reading.start, reading.end)
        val line = builder.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        _state.update { it.copy(line = line, lineRevision = it.lineRevision + 1) }
    }

    private fun choose(
        kinds: Set<EventLineReading.Kind>,
        change: (QuickEventChoices) -> QuickEventChoices,
    ) {
        removeReadings(kinds)
        _state.update { it.copy(choices = change(it.choices)) }
        changedByChip()
    }

    fun pickDay(day: LocalDate) = choose(setOf(EventLineReading.Kind.DAY)) { it.copy(day = day) }

    fun pickTime(minute: Int) = choose(setOf(EventLineReading.Kind.TIME)) { it.copy(minute = minute, allDay = false) }

    fun pickAllDay() = choose(setOf(EventLineReading.Kind.TIME)) { it.copy(minute = null, allDay = true) }

    fun pickLength(minutes: Int) = choose(setOf(EventLineReading.Kind.DURATION)) { it.copy(lengthMinutes = minutes) }

    fun pickCalendar(id: String) = choose(setOf(EventLineReading.Kind.CALENDAR)) { it.copy(calendarId = id) }

    fun pickReminders(reminders: List<EventReminder>) = choose(emptySet()) { it.copy(reminders = reminders) }

    fun pickRepeat(rrule: String?) =
        choose(setOf(EventLineReading.Kind.REPEAT)) {
            it.copy(repeatPicked = true, rrule = rrule)
        }

    fun setGuests(guests: List<EventForm.Guest>) = choose(emptySet()) { it.copy(guests = guests) }

    /** "Invite" beside "Lena Hofmann is not a guest": only this makes her a guest. */
    fun invitePerson() {
        val person = _state.value.context.person ?: return
        if (_state.value.choices.guests
                .any { it.id == person.id }
        ) {
            return
        }
        setGuests(_state.value.choices.guests + person)
    }

    private fun changedByChip() {
        _state.update {
            it.copy(
                notice = null,
                titleMissing = false,
                readAtMs = if (it.line.isEmpty()) now().toEpochMilli() else it.readAtMs,
            )
        }
        scheduleDraft()
    }

    // The event that will be saved

    /** Everything merged: the line's readings, the chips' choices, the context and the defaults. */
    fun form(state: State = _state.value): EventForm {
        val result = result(state)
        val choices = state.choices
        val defaults = defaults
        var allDay: Boolean
        val first: LocalDate
        var last: LocalDate
        var start = EventForm.wall(today, 9 * 60)
        var length = defaults.lengthMinutes
        when (val time = result.time) {
            is EventLineResult.When.AllDay -> {
                allDay = true
                first = time.first
                last = time.last
            }
            is EventLineResult.When.Timed -> {
                allDay = false
                first = time.start.toLocalDate()
                last = time.end.toLocalDate()
                start = time.start
                length = ChronoUnit.MINUTES.between(time.start, time.end).toInt()
            }
        }
        if (choices.allDay && !allDay) {
            allDay = true
            last = first
        }
        choices.minute?.let { minute ->
            if (allDay) length = choices.lengthMinutes ?: result.durationMinutes ?: defaults.lengthMinutes
            allDay = false
            start = EventForm.wall(first, minute)
        }
        if (!allDay) choices.lengthMinutes?.let { length = it }
        val calendar = calendar(state, result)
        var form =
            EventForm(
                title = result.title,
                allDay = allDay,
                startDay = first,
                startMinute = if (allDay) 9 * 60 else start.hour * 60 + start.minute,
                endDay = last,
                endMinute = 10 * 60,
                calendarId = calendar?.id,
                place = result.place.orEmpty(),
                guests = choices.guests,
            )
        if (!allDay) {
            val end = start.plusMinutes(maxOf(length, 0).toLong())
            form = form.withEnd(end.toLocalDate(), end.hour * 60 + end.minute)
        }
        return form.copy(
            rrule = if (choices.repeatPicked) choices.rrule else result.repeatRule?.rrule(allDay, zone),
            reminders = choices.reminders ?: defaults.reminders(calendar, allDay),
        )
    }

    /** A length typed or picked while the event has no time: kept for the moment one is set. */
    private fun waitingLength(
        state: State,
        form: EventForm,
        result: EventLineResult,
    ): Int? {
        if (!form.allDay || (state.choices.allDay && state.choices.lengthMinutes == null)) return null
        return state.choices.lengthMinutes ?: result.durationMinutes
    }

    private fun calendar(
        state: State,
        result: EventLineResult,
    ): CalendarResponse? =
        defaults.calendar(state.choices.calendarId) ?: defaults.calendar(result.calendarId) ?: defaults.calendar

    /** The day the sheet adds to when nothing else is said: the day selected when it opened. */
    val defaultDay: LocalDate get() = _state.value.context.day ?: today

    /** "New event", "New event on Tue 22 Dec", "Give it a title". */
    val placeholder: String
        get() {
            if (_state.value.titleMissing) return "Give it a title"
            val day = defaultDay
            return if (day == today) "New event" else "New event on ${clock().shortDay(day, today)}"
        }

    fun chips(state: State = _state.value): List<ChipState> {
        val result = result(state)
        val form = form(state)
        val clock = clock()
        val kinds = result.readings.map { it.kind }.toSet()
        val dayIsSet = EventLineReading.Kind.DAY in kinds || state.choices.day != null
        val lengthText =
            if (form.allDay) {
                waitingLength(state, form, result)?.let(CalendarRelativeText::duration) ?: "Length"
            } else {
                CalendarRelativeText.duration(form.lengthMinutes)
            }
        val calendar = calendar(state, result)
        return listOf(
            ChipState(
                Chip.Day,
                clock.shortDay(form.startDay, today),
                isSet = dayIsSet,
                isAmber = !dayIsSet && form.startDay != today,
            ),
            ChipState(
                Chip.Time,
                if (form.allDay) "All day" else EventQuestion.time(clock, form.startMinute),
                isSet = EventLineReading.Kind.TIME in kinds || state.choices.minute != null || state.choices.allDay,
            ),
            ChipState(
                Chip.Length,
                lengthText,
                isSet = EventLineReading.Kind.DURATION in kinds || state.choices.lengthMinutes != null,
                isDimmed = form.allDay,
            ),
            ChipState(
                Chip.Calendar,
                calendar?.displayName ?: "Calendar",
                isSet = EventLineReading.Kind.CALENDAR in kinds || state.choices.calendarId != null,
                color = calendar?.let(CalendarColor::resolve),
            ),
            ChipState(Chip.Reminder, reminderChipText(form), isSet = state.choices.reminders != null),
            ChipState(
                Chip.Repeat,
                if (form.rrule == null) "Repeat" else form.repeatText(zone),
                isSet = form.rrule != null,
            ),
            ChipState(
                Chip.Guests,
                when (form.guests.size) {
                    0 -> "Guests"
                    1 -> form.guests[0].shown
                    else -> "${form.guests.size} guests"
                },
                isSet = form.guests.isNotEmpty(),
            ),
            ChipState(Chip.More, "More", isSet = false),
        )
    }

    private fun reminderChipText(form: EventForm): String {
        val first = form.reminders.firstOrNull() ?: return "No reminder"
        val text = ReminderPresets.text(first, form.allDay, clock(), today)
        return if (form.reminders.size > 1) "$text +${form.reminders.size - 1}" else text
    }

    /** The event that will be saved, as the preview shows it before anything is saved. */
    fun preview(state: State = _state.value): Preview? {
        if (state.line.isBlank() && state.choices.guests.isEmpty()) return null
        val result = result(state)
        val form = form(state)
        val clock = clock()
        val readings = result.readings.associate { it.kind to text(it, state.line) }
        val day = clock.shortDay(form.startDay, today)
        val dayText =
            when (form.startDay) {
                today -> "Today, $day"
                today.plusDays(1) -> "Tomorrow, $day"
                else -> day
            }
        val time = mutableListOf(PreviewPart(dayText, takeBack = readings[EventLineReading.Kind.DAY]))
        if (form.allDay) {
            if (form.endDay > form.startDay) time += PreviewPart("to ${clock.shortDay(form.endDay, today)}")
            val waiting = waitingLength(state, form, result)
            time +=
                if (waiting != null) {
                    PreviewPart(
                        "all-day · ${CalendarRelativeText.duration(waiting)} once a time is set",
                        takeBack = readings[EventLineReading.Kind.DURATION],
                    )
                } else {
                    PreviewPart("all-day")
                }
        } else {
            // The range already says the length; it gets a part of its own only while it waits for a time (above).
            val range = "${EventQuestion.time(clock, form.startMinute)} – ${EventQuestion.time(clock, form.endMinute)}"
            time += PreviewPart(range, takeBack = readings[EventLineReading.Kind.TIME])
            if (result.earlierToday &&
                state.choices.minute == null
            ) {
                time += PreviewPart("earlier today", isQuiet = true)
            }
        }
        val extra = mutableListOf<PreviewPart>()
        if (form.place.isNotEmpty()) {
            extra += PreviewPart(form.place, readings[EventLineReading.Kind.PLACE], kind = PreviewPart.Kind.Place)
        }
        if (form.rrule != null) {
            extra +=
                PreviewPart(
                    form.repeatText(zone),
                    readings[EventLineReading.Kind.REPEAT],
                    kind = PreviewPart.Kind.Repeat,
                )
        }
        val calendar = calendar(state, result)
        val typedCalendar = readings[EventLineReading.Kind.CALENDAR]
        if (typedCalendar != null && calendar != null) {
            extra +=
                PreviewPart(
                    calendar.displayName,
                    typedCalendar,
                    kind = PreviewPart.Kind.Calendar,
                    color = CalendarColor.resolve(calendar),
                )
        }
        val person = state.context.person
        val uninvited = person?.takeIf { p -> form.guests.none { it.id == p.id } }?.let { "${it.shown} is not a guest" }
        return Preview(
            title = result.title.ifEmpty { placeholder },
            color = calendar?.let(CalendarColor::resolve),
            time = time,
            extra = extra,
            uninvited = uninvited,
            guests = form.guests.takeIf { it.isNotEmpty() }?.let { "Invites ${spokenList(it.map { g -> g.shown })}" },
        )
    }

    /** Everything so far, for "More": the full form opens with it. */
    val prefill: EventForm get() = form()

    /** The Add button beside the line: off while there is no title or an add is on its way. */
    val canAdd: Boolean
        get() = _state.value.let { !it.isAdding && it.question == null } && form().trimmedTitle.isNotEmpty()

    /** The address invitations would go from: the one linked to the chosen calendar. */
    val invitationsFrom: String? get() = form().calendarId?.let { calendar.state.value.answerAddress(it) }

    val writableCalendars: List<CalendarResponse> get() = calendar.state.value.writableCalendars

    // Adding

    /** Return: adds the event and stays for the next one. An empty title adds nothing; guests ask first whether to send the invitations. */
    suspend fun add() {
        val state = _state.value
        if (state.isAdding || state.question != null) return
        var form = form(state)
        if (form.trimmedTitle.isEmpty()) {
            _state.update { it.copy(titleMissing = true) }
            return
        }
        if (form.calendarId == null) {
            calendar.knowCalendars()
            form = form(_state.value)
        }
        if (form.calendarId == null) {
            val notice =
                if (calendar.state.value.calendars == null) {
                    "The calendars could not be read: the server cannot be reached. What you typed is kept."
                } else {
                    "There is no calendar this phone can add to."
                }
            _state.update { it.copy(notice = notice) }
            return
        }
        EventQuestion.forNew(form.guests, invitationsFrom)?.let { asked ->
            _state.update { it.copy(question = asked) }
            return
        }
        commit(form, notify = false)
    }

    suspend fun answer(mail: Boolean) {
        val question = _state.value.question ?: return
        _state.update { it.copy(question = null) }
        commit(form(), question.notify(mail))
    }

    fun cancelQuestion() {
        _state.update { it.copy(question = null) }
    }

    private suspend fun commit(
        form: EventForm,
        notify: Boolean,
    ) {
        _state.update { it.copy(isAdding = true) }
        try {
            val state = _state.value
            val uid = newUid()
            val request = form.createRequest(zone, uid, notify, state.context.sourceMessageId) ?: return
            // What the event is made of, as it was when Return was pressed: the person may type on while the add is on its way.
            val sent =
                QuickEventDraft(
                    state.line,
                    state.takenBack,
                    state.choices,
                    state.context.day,
                    state.readAtMs,
                    now().toEpochMilli(),
                )
            val what = EventWriteMessage.what(form, clock(), today)
            val added =
                try {
                    val created = calendar.create(request)
                    val message = EventWriteMessage.added(created, notify, what)
                    val key = EventKey.of(created)
                    calendar.reveal(key, form.startDay)
                    Added(message, key, null, canUndo = EventWriteMessage.canUndoAdd(created), draft = sent, at = now())
                } catch (e: ApiError) {
                    if (e !is ApiError.Transport) {
                        _state.update {
                            it.copy(
                                notice = "Not added: ${EventFormStore.reason(e).trimEnd('.')}. What you typed is kept.",
                            )
                        }
                        writeDraft()
                        return
                    }
                    if (form.guests.isNotEmpty()) {
                        _state.update { it.copy(notice = EventWriteMessage.GUESTS_NEED_CONNECTION) }
                        writeDraft()
                        return
                    }
                    val entry = calendar.enqueue(request)
                    calendar.reveal(entry.key, form.startDay)
                    Added(
                        EventWriteMessage.queued(what),
                        null,
                        entry.uid,
                        canUndo = true,
                        draft = sent,
                        at = now(),
                        deliveredMessage = "Added: $what",
                    )
                }
            form.calendarId?.let { calendar.calendarPicked(it) }
            // The next line starts on the day just used: three things for tomorrow name the day once.
            _state.update { it.copy(added = added, context = it.context.copy(day = form.startDay)) }
            followQueue(added)
            clearLine(sent.line, sent.choices)
            writeDraft()
        } finally {
            _state.update { it.copy(isAdding = false) }
        }
    }

    /**
     * The line empties for the next event; the day of the last add is its default. Anything typed after
     * [sent] was taken (while the add was on its way) stays in the line: what followed the sent words when they
     * still begin the line, else the whole line.
     */
    private fun clearLine(
        sent: String? = null,
        sentChoices: QuickEventChoices? = null,
    ) {
        _state.update { state ->
            if (sent != null && state.line != sent) {
                val line = if (state.line.startsWith(sent)) state.line.drop(sent.length).trim() else state.line
                state.copy(
                    line = line,
                    takenBack = state.takenBack.filter { line.lowercase().contains(it.lowercase()) },
                    choices = if (state.choices == sentChoices) QuickEventChoices() else state.choices,
                    titleMissing = false,
                    notice = null,
                    question = null,
                    readAtMs = now().toEpochMilli(),
                    lineRevision = state.lineRevision + 1,
                )
            } else {
                state.copy(
                    line = "",
                    takenBack = emptyList(),
                    choices = QuickEventChoices(),
                    titleMissing = false,
                    notice = null,
                    question = null,
                    readAtMs = now().toEpochMilli(),
                    lineRevision = state.lineRevision + 1,
                )
            }
        }
    }

    /** The full form saved or discarded what "More" carried over: the line's work is done. */
    suspend fun formFinished() {
        clearLine()
        writeDraft()
    }

    /** Whether the confirmation in the sheet offers Undo: as long as it stands, unless the add mailed someone. */
    val canUndo: Boolean get() = _state.value.added?.canUndo == true

    /**
     * Takes the last added event back: removes it (no one was mailed, so no one is told) and puts back what it
     * was made of: in the line when the line is empty, else as the earlier draft offered above it.
     */
    suspend fun undo() {
        val added = _state.value.added?.takeIf { it.canUndo } ?: return
        _state.update { it.copy(added = null) }
        try {
            val uid = added.queuedUid
            val key = added.key
            if (uid != null) {
                calendar.discard(uid)
            } else if (key != null) {
                calendar.delete(key, EventDeleteRequest(notify = false))
            }
            val state = _state.value
            if (state.line.isEmpty() && state.choices == QuickEventChoices()) {
                restore(added.draft)
            } else {
                _state.update { it.copy(earlier = listOf(added.draft) + it.earlier) }
            }
            scheduleDraft()
        } catch (e: ApiError) {
            _state.update { it.copy(notice = "Could not undo: ${e.userMessage}. The event stays in the calendar.") }
        }
    }

    /** The confirmation's time is over. */
    fun dismissAdded() {
        _state.update { it.copy(added = null) }
    }

    // The draft

    private fun currentDraft(state: State = _state.value): QuickEventDraft? {
        // Without words there is nothing to come back to: a time or day the sheet was opened at (a pressed slot)
        // is that opening's, never the next one's.
        if (state.line.isBlank()) return null
        // A sheet opened for a person holds only her name until something is typed.
        val person = state.context.person
        if (person != null &&
            state.choices == QuickEventChoices() &&
            state.line == "with ${firstName(person)}"
        ) {
            return null
        }
        return QuickEventDraft(
            state.line,
            state.takenBack,
            state.choices,
            state.context.day,
            state.readAtMs,
            now().toEpochMilli(),
        )
    }

    private fun scheduleDraft() {
        draftJob?.cancel()
        draftJob =
            scope.launch {
                delay(draftDelayMs)
                writeDraft()
            }
    }

    /** Writes the draft now: the sheet is closing or the app leaving the screen. */
    suspend fun flushDraft() {
        draftJob?.cancel()
        draftJob = null
        writeDraft()
    }

    private suspend fun writeDraft() {
        val state = _state.value
        if (!state.isOpen) return
        drafts.saveQuick(QuickEventDrafts(currentDraft(state), state.earlier))
    }
}
