package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the store knows of one month. A month it was never asked for has no status. */
sealed interface MonthStatus {
    /** Read for the first time; nothing of it is known yet. */
    data object Loading : MonthStatus

    /**
     * Known: read at [savedAtMs]. [fromCopy] while it is the phone's saved copy and has not been read
     * again since the store started; [refreshing] while a read of it is under way; [truncated] when the
     * server ran out of time and events may be missing; [refreshFailed] when the last read of it failed,
     * so what shows is the copy of [savedAtMs].
     */
    data class Loaded(
        val savedAtMs: Long,
        val truncated: Boolean,
        val fromCopy: Boolean,
        val refreshing: Boolean = false,
        val refreshFailed: Boolean = false,
    ) : MonthStatus

    /** Never known: the read failed. [status] is the HTTP status when the server answered. */
    data class Failed(
        val message: String,
        val status: Int?,
    ) : MonthStatus
}

/** Where the List was left: the row at the top of the viewport and how far into it. */
data class CalendarViewport(
    val rowKey: String,
    val offsetPx: Int,
)

data class CalendarState(
    val window: CalendarWindow,
    val selectedDay: LocalDate,
    /** The day the screen was last opened on: a new day opens on today again. */
    val openedOn: LocalDate,
    val months: Map<YearMonth, MonthStatus> = emptyMap(),
    /** Each known month's events, as the server answered for it. An event crossing a month edge is in both. */
    val events: Map<YearMonth, List<EventInstanceOut>> = emptyMap(),
    /** Null until read once, from the server or the copy. */
    val calendars: List<CalendarResponse>? = null,
    val ownAddresses: Set<String> = emptySet(),
    /** Each of the person's mail identities by id, its address lower-cased. */
    val identityAddresses: Map<String, String> = emptyMap(),
    val queue: List<QueuedCreate> = emptyList(),
    val viewport: CalendarViewport? = null,
    val online: Boolean = true,
    /** How many things wait for the person, as the server counts them; null until it has answered. */
    val invitations: Int? = null,
    /** Declined events are drawn too, struck through, for as long as this store lives. */
    val showDeclined: Boolean = false,
    /** Events (by object id, lower-cased) the person declined here: drawn struck through until they leave the calendar. */
    val keptDeclined: Set<String> = emptySet(),
    /** Events (by object id, lower-cased) deleted while their Undo is still offered: drawn nowhere, not yet sent. */
    val heldDeletes: Set<String> = emptySet(),
    /** The address of the identity each calendar is linked to, by calendar id, lower-cased. */
    val calendarAddresses: Map<String, String> = emptyMap(),
    /** What a new event starts from; null until read once. */
    val settings: NewEventSettings? = null,
    val lastCalendar: LastCalendar? = null,
    /** An event to bring into view in the List, on the selected day: one just added, or shown from elsewhere. */
    val reveal: Reveal? = null,
    /** The phone's own Birthdays, from the contacts on the phone, for the years around the List. */
    val birthdays: List<BirthdayEntry> = emptyList(),
    /** The Birthdays calendar is drawn; chosen on this phone. */
    val showsBirthdays: Boolean = true,
    /** The strips, Week and Month show week numbers; chosen on this phone. */
    val showsWeekNumbers: Boolean = true,
) {
    /** An event to show in the List: its key, the day it starts on, and a number so the same event asked twice moves twice. */
    data class Reveal(
        val key: EventKey,
        val day: LocalDate,
        val sequence: Long,
    )

    val loadedMonths: Set<YearMonth> get() = months.filterValues { it is MonthStatus.Loaded }.keys

    fun status(month: YearMonth): MonthStatus? = months[month]

    /** The event under [key] in the known months, as the server last answered it. */
    fun event(key: EventKey): EventInstanceOut? =
        events.values.firstNotNullOfOrNull { month -> month.firstOrNull { EventKey.of(it) == key } }

    fun calendar(id: String): CalendarResponse? = calendars?.firstOrNull { it.id == id }

    /** The address [calendarId] answers invitations as: its identity's, else the identity it is linked to; null when none is. */
    fun answerAddress(calendarId: String): String? =
        calendar(calendarId)?.identityId?.let(identityAddresses::get) ?: calendarAddresses[calendarId]

    /** The calendars a new event can go to. */
    val writableCalendars: List<CalendarResponse>
        get() = calendars.orEmpty().filter { !it.readOnly && it.isEnabled && it.holdsEvents }

    val newEventDefaults: NewEventDefaults get() = NewEventDefaults(writableCalendars, lastCalendar, settings)

    /** The Birthdays drawn: none while the calendar is hidden, and only on the days of known months. */
    val drawnBirthdays: List<BirthdayEntry>
        get() = if (showsBirthdays) birthdays.filter { YearMonth.from(it.day) in loadedMonths } else emptyList()

    /** A queued event by its uid. */
    fun queued(uid: String): QueuedCreate? = queue.firstOrNull { it.uid.equals(uid, ignoreCase = true) }
}

/**
 * The calendar kept on the phone for one sign-in. Months are read in ranges around the reader and kept,
 * with the calendars and the queue of events created offline, in [copy]; a cold start shows that copy
 * at once and reads again quietly. Each day is in one of three states: a known month's day with its
 * events, a known month's free day, or a day of a month not known (loading, failed, offline), which is
 * never shown as free.
 *
 * Live changes read again only the months they can touch; a reconnect or resync asks the changes feed,
 * or reads every known month again where the server has none. Events created on the phone wait in a
 * queue with a uid of their own until the server takes them; one it refuses stays, with the reason.
 */
class CalendarStore(
    private val backend: CalendarBackend,
    private val copy: CalendarCopy,
    private val scope: CoroutineScope,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val today: () -> LocalDate = { LocalDate.now(zone()) },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val newUid: () -> String = { UUID.randomUUID().toString() },
) {
    private val _state =
        today().let { day -> MutableStateFlow(CalendarState(CalendarWindow(day), selectedDay = day, openedOn = day)) }
    val state: StateFlow<CalendarState> = _state.asStateFlow()

    private val restoreLock = Mutex()
    private var restored = false
    private val drainLock = Mutex()

    /** Numbers every read; per month, the number of the last read asked for it. Only that read's answer is applied. */
    private val reads = AtomicLong()
    private val lastRead = ConcurrentHashMap<YearMonth, Long>()

    /** The first read of the invitations count, while no count is known: a month read landing meanwhile waits for it. */
    @Volatile
    private var firstCount: Job? = null

    /** For an event this phone put into its months (made here, or taken from the server alone), the read count then. */
    private val heldSince = ConcurrentHashMap<EventKey, Long>()

    /**
     * For an event this phone took out of its months (deleted here, or found gone), the read count then: an
     * occurrence by its key, a whole object by its id with no recurrence id.
     */
    private val goneSince = ConcurrentHashMap<EventKey, Long>()

    /** This phone put the event under [key] into its months: kept from older reads, and no longer gone. */
    private fun held(key: EventKey) {
        heldSince[key] = reads.get()
        goneSince.remove(key)
    }

    /**
     * Shows the saved copy, then reads the calendars and the range around the selected day again, and
     * sends what waits in the queue. Calling it again reads again.
     */
    suspend fun open() {
        restore()
        // Asked first, beside the calendars: the List's line comes with its first rows, never over them.
        val count = scope.launch { readInvitations() }
        if (_state.value.invitations == null) firstCount = count
        readDirectory()
        count.join()
        val around = state.value.window.rangeOf(YearMonth.from(state.value.selectedDay))
        read(around, force = true)
        // Offline, the current month and the two after it are always on the phone.
        val current = YearMonth.from(today())
        read((0L..2L).map { current.plusMonths(it) }.filter { it in state.value.window && it !in around }, force = true)
        drain()
    }

    /**
     * The calendars as the saved copy or the server knows them, read now when neither was read yet in this
     * process: what a new event needs before it can say there is no calendar to add it to.
     */
    suspend fun knowCalendars() {
        restore()
        if (_state.value.calendars == null) readDirectory()
    }

    /**
     * Coming back to the calendar: on a new day it opens on today, with a fresh window and no place to
     * restore; on the same day it stays where it was left.
     */
    fun arrive() {
        val day = today()
        if (_state.value.openedOn == day) return
        _state.update { it.copy(window = CalendarWindow(day), selectedDay = day, openedOn = day, viewport = null) }
    }

    /**
     * Midnight passed while the calendar was on screen: a calendar on today goes along, and with it the day a new event
     * starts on; one on a day the person chose stays there.
     */
    fun dayTurned() {
        if (_state.value.selectedDay == _state.value.openedOn) arrive()
    }

    /** Follows the server's live changes and whether it can be reached; once per store. */
    fun follow(
        live: Flow<List<LiveEvent>>,
        reachability: Flow<Reachability>,
    ) {
        scope.launch { live.collect { batch -> onLive(batch.map { it.invalidation }) } }
        scope.launch {
            var wasOnline = true
            reachability.map { it.acceptsChanges }.distinctUntilChanged().collect { online ->
                _state.update { it.copy(online = online) }
                if (online && !wasOnline) catchUp()
                wasOnline = online
            }
        }
    }

    /** The reader came near [month]: its range is read unless it is known, being read or failed. */
    fun need(month: YearMonth) {
        val range = _state.value.window.rangeOf(month)
        if (range.all { _state.value.status(it) != null }) return
        scope.launch { read(range.filter { _state.value.status(it) == null }, force = false) }
    }

    /**
     * The views without an edge (the time grids, the month view) show [months]: each that is not known, being read
     * or failed is read, wherever it lies, inside the List's window or not.
     */
    fun show(months: Collection<YearMonth>) {
        val wanted = months.filter { _state.value.status(it) == null }
        if (wanted.isNotEmpty()) scope.launch { read(wanted, force = false) }
    }

    /** Reads [month]'s range again, failed months included: Try again. */
    fun retry(month: YearMonth) {
        scope.launch { read(_state.value.window.rangeOf(month), force = true) }
    }

    /** Reads one month again: Load again on a month the server could not finish. */
    fun reload(month: YearMonth) {
        scope.launch { read(listOf(month), force = true) }
    }

    /** Refresh: the calendars and every known month. */
    fun refresh() {
        scope.launch {
            readDirectory()
            readInvitations()
            read(_state.value.loadedMonths.toList(), force = true)
            drain()
        }
    }

    /**
     * Whether a day was chosen in this process (by the person, Today, a reveal or another screen): a day kept from a
     * process that ended comes back only into a store without a choice of its own.
     */
    @Volatile
    var hasChosenDay: Boolean = false
        private set

    /** The person chose [day]. A day beyond the List's edge re-centres the List on it. */
    fun select(day: LocalDate) {
        hasChosenDay = true
        _state.update { state ->
            if (day in state.window) {
                state.copy(selectedDay = day)
            } else {
                state.copy(selectedDay = day, window = CalendarWindow(day), viewport = null)
            }
        }
    }

    fun saveViewport(viewport: CalendarViewport?) {
        _state.update { it.copy(viewport = viewport) }
    }

    /** Draws declined events too, struck through, from now on; or hides them again. */
    fun showDeclined(shown: Boolean = true) {
        _state.update { it.copy(showDeclined = shown) }
    }

    /** An event the person just declined stays in the List, struck through, until they leave the calendar. */
    fun keepDeclined(objectId: String) {
        _state.update { it.copy(keptDeclined = it.keptDeclined + objectId.lowercase()) }
    }

    // Deletes held for their Undo: by object id, lower-cased, guarded by [heldLock].
    private val heldLock = Any()
    private val heldEntries = LinkedHashMap<String, HeldDelete>()

    /** The Undo time running in this process for each held delete; a held delete without one waits for a send. */
    private val heldTimers = HashMap<String, Job>()

    /** Held deletes whose request is out: Undo comes too late for them. */
    private val heldSending = HashSet<String>()
    private val heldSaves = Mutex()
    private val refusals = Channel<String>(Channel.UNLIMITED)

    /** Why a held delete was not made, each said once by the calendar screen that shows next; the event is back. */
    val deleteRefusals: Flow<String> = refusals.receiveAsFlow()

    /**
     * Takes the event under [key] off every view and sends [request] once [windowMs] has passed, unless [undoDelete]
     * comes first. The delete is kept with the copy at once, so an app that ends meanwhile sends it at its next start
     * ([start]) instead of the event coming back; [sendHeldDeletes] sends it earlier, when the app leaves the front.
     */
    fun holdDelete(
        key: EventKey,
        request: EventDeleteRequest,
        windowMs: Long,
    ) {
        val id = key.objectId.lowercase()
        synchronized(heldLock) {
            heldEntries[id] = HeldDelete(key.objectId, key.recurrenceId, request)
            heldTimers.remove(id)?.cancel()
            heldTimers[id] =
                scope.launch {
                    delay(windowMs)
                    synchronized(heldLock) { heldTimers.remove(id) }
                    sendHeld(id, inFront = true)
                }
        }
        _state.update { it.copy(heldDeletes = it.heldDeletes + id) }
        scope.launch { saveHeld() }
    }

    /** Whether Undo can still take back the held delete of [objectId]: held, and not on its way. */
    fun canUndoDelete(objectId: String): Boolean =
        objectId.lowercase().let { id -> synchronized(heldLock) { id in heldEntries && id !in heldSending } }

    /** Undo: the held delete of [objectId] is dropped and the event drawn again. False once it is on its way. */
    fun undoDelete(objectId: String): Boolean {
        val id = objectId.lowercase()
        synchronized(heldLock) {
            if (id in heldSending || heldEntries.remove(id) == null) return false
            heldTimers.remove(id)?.cancel()
        }
        _state.update { it.copy(heldDeletes = it.heldDeletes - id) }
        scope.launch { saveHeld() }
        return true
    }

    /** The app leaves the front: every held delete goes now, and its Undo ends, since nobody is there to press it. */
    fun sendHeldDeletes() {
        val ids = synchronized(heldLock) { heldEntries.keys.filter { it !in heldSending } }
        for (id in ids) scope.launch { sendHeld(id, inFront = false) }
    }

    /** Held deletes no Undo time of this process waits for (kept from a process that ended, or not sent yet): sent. */
    private fun sendWaitingDeletes() {
        val ids = synchronized(heldLock) { heldEntries.keys.filter { it !in heldSending && it !in heldTimers } }
        for (id in ids) scope.launch { sendHeld(id, inFront = false) }
    }

    /**
     * Sends one held delete. Done, or the event already gone from the server: it leaves the copy. A refusal brings the
     * event back and is said. A server out of reach: with the person in front ([inFront], the Undo time ran out) that
     * is said like a refusal; otherwise nobody would read it, and the delete waits for the next connection or start.
     */
    private suspend fun sendHeld(
        id: String,
        inFront: Boolean,
    ) {
        val entry =
            synchronized(heldLock) {
                val entry = heldEntries[id] ?: return
                if (!heldSending.add(id)) return
                heldTimers.remove(id)?.cancel()
                entry
            }
        val failure =
            try {
                delete(entry.key, entry.request)
                null
            } catch (e: ApiError) {
                e
            }
        if (failure?.statusCode == 404) removeDeleted(entry.key, entry.request)
        val waits = failure?.isNotReached == true && !inFront
        synchronized(heldLock) {
            heldSending.remove(id)
            if (!waits) heldEntries.remove(id)
        }
        if (waits) return
        _state.update { it.copy(heldDeletes = it.heldDeletes - id) }
        saveHeld()
        if (failure != null && failure.statusCode != 404) refusals.trySend(EventWriteMessage.notDeleted(failure))
    }

    private suspend fun saveHeld() {
        heldSaves.withLock { copy.saveHeldDeletes(synchronized(heldLock) { heldEntries.values.toList() }) }
    }

    /**
     * The app came to the front: the copy is read (once), without opening the calendar, so the List's rows and line
     * are known before the calendar's first frame; a delete kept from a process that ended, or one that waited for a
     * connection, is sent.
     */
    fun start() {
        scope.launch {
            restore()
            sendWaitingDeletes()
        }
    }

    /** The person left the calendar: events declined meanwhile are hidden like every declined event. */
    fun leftCalendar() {
        if (_state.value.keptDeclined.isNotEmpty()) _state.update { it.copy(keptDeclined = emptySet()) }
    }

    private val notes = ConcurrentHashMap<String, ReplyNotes>()

    /**
     * The notes of the reply confirmation for one event, kept for as long as the app runs: a note typed and
     * not sent survives Cancel, a refusal and leaving the page.
     */
    fun replyNotes(objectId: String): ReplyNotes = notes[objectId.lowercase()] ?: ReplyNotes()

    fun setReplyNotes(
        objectId: String,
        value: ReplyNotes,
    ) {
        notes[objectId.lowercase()] = value
    }

    /** Reads again every known month holding [objectId]: a series written as a whole, as its live event would. */
    suspend fun reread(objectId: String) {
        read(monthsHolding(objectId).toList(), force = true)
    }

    /**
     * The server's copy of one event, read on its own: it replaces the copy in every known month and goes
     * into each known month it touches now, so the List shows what the event's page shows. The same copy
     * again changes nothing.
     */
    suspend fun take(event: EventInstanceOut) {
        val key = EventKey.of(event)
        held(key)
        var touched = emptySet<YearMonth>()
        _state.update { state ->
            val holding = monthsHolding(state, key)
            val belongs = monthsOf(event) intersect state.loadedMonths
            val same =
                holding == belongs &&
                    holding.all { month -> state.events[month].orEmpty().all { EventKey.of(it) != key || it == event } }
            touched = if (same) emptySet() else holding + belongs
            if (same) state else state.copy(events = state.events + merged(state, listOf(event), emptySet()))
        }
        saveMonths(touched)
    }

    /** The server no longer has the event under [key]: it leaves every known month. */
    suspend fun forget(key: EventKey) {
        goneSince[key.copy(objectId = key.objectId.lowercase())] = reads.get()
        var touched = emptySet<YearMonth>()
        _state.update { state ->
            touched = monthsHolding(state, key)
            if (touched.isEmpty()) state else state.copy(events = state.events + merged(state, emptyList(), setOf(key)))
        }
        saveMonths(touched)
    }

    /**
     * Keeps [request] on the phone and sends it when the server can be reached. A request without a uid
     * gets one, so a send repeated after a lost answer creates the event once. An event with guests is
     * never queued: its invitations would go out hours later, unseen.
     */
    suspend fun enqueue(request: EventCreateRequest): QueuedCreate {
        require(request.attendees.isNullOrEmpty()) { "an event with guests is sent with a connection, never queued" }
        val entry = QueuedCreate(request.copy(uid = request.uid ?: newUid()), clockMs())
        updateQueue { it + entry }
        scope.launch { drain() }
        return entry
    }

    /** The directory as the state holds it, written to the copy; null before the calendars were known. */
    private suspend fun saveDirectory(): SavedDirectory? {
        val state = _state.value
        val directory =
            SavedDirectory(
                state.calendars ?: return null,
                state.ownAddresses,
                state.identityAddresses,
                state.calendarAddresses,
                state.settings,
                state.lastCalendar,
                state.invitations,
            )
        copy.saveDirectory(directory)
        return directory
    }

    /** A new event went to [calendarId]: the next one starts there, while the default calendar setting stays as it is now. */
    suspend fun calendarPicked(calendarId: String) {
        _state.update { it.copy(lastCalendar = LastCalendar(calendarId, it.settings?.defaultCalendarId)) }
        saveDirectory()
    }

    /** The default calendar setting was picked again: new events go there, whatever was picked for one before. */
    suspend fun forgetCalendarPick() {
        if (_state.value.lastCalendar == null) return
        _state.update { it.copy(lastCalendar = null) }
        saveDirectory()
    }

    /**
     * Brings the event under [key], starting on [day], into view in the List and selects its day, so the strip, the
     * title and the List name the same day; a day beyond the List's edge re-centres the List on it.
     */
    fun reveal(
        key: EventKey,
        day: LocalDate,
    ) {
        hasChosenDay = true
        _state.update { state ->
            val selected =
                if (day in state.window) {
                    state.copy(selectedDay = day)
                } else {
                    state.copy(selectedDay = day, window = CalendarWindow(day), viewport = null)
                }
            selected.copy(reveal = CalendarState.Reveal(key, day, reveals.incrementAndGet()))
        }
    }

    /** The List showed [reveal]. */
    fun revealed(reveal: CalendarState.Reveal) {
        _state.update { if (it.reveal == reveal) it.copy(reveal = null) else it }
    }

    private val reveals = AtomicLong()

    /** One event, or one occurrence, as the server holds it now; [EventKey.recurrenceId] null reads a series' own times. */
    suspend fun fetch(key: EventKey): EventInstanceOut = backend.event(key, zone())

    /** No organizer at all, or the organizer is the address the event's calendar answers as: the person's own event. */
    fun organizedBySelf(event: EventInstanceOut): Boolean {
        val organizer = event.organizer ?: return true
        val address = _state.value.answerAddress(event.calendarId) ?: return false
        return organizer.email.lowercase() == address
    }

    /** Creates an event with a connection; its answer goes into the List at once. A failure is the caller's to show. */
    suspend fun create(request: EventCreateRequest): EventInstanceOut {
        val created = backend.create(request)
        held(EventKey.of(created))
        _state.update { state -> state.copy(events = state.events + merged(state, listOf(created), emptySet())) }
        saveMonths(monthsOf(created))
        return created
    }

    /**
     * Changes an event: the answer goes into the List at once; a change of a whole series reads every month
     * holding it again, since the answer is the series and not each of its occurrences.
     */
    suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ): EventInstanceOut {
        val answer = backend.update(objectId, request)
        if (answer.isRecurring && request.recurrenceId == null) reread(objectId) else take(answer)
        return answer
    }

    /**
     * Deletes [key] as [request] says: one occurrence leaves the List, else every occurrence of the object. A read
     * that left before the delete does not bring it back ([goneAfter]). Answers whom the server mailed a
     * cancellation to.
     */
    suspend fun delete(
        key: EventKey,
        request: EventDeleteRequest?,
    ): EventMailOut? {
        val mailed = backend.delete(key.objectId, request)
        removeDeleted(key, request)
        return mailed
    }

    /** [key], deleted as [request] says, leaves the phone's months. */
    private suspend fun removeDeleted(
        key: EventKey,
        request: EventDeleteRequest?,
    ) {
        if (request?.scope == RecurrenceScope.This) return forget(key)
        val months = monthsHolding(key.objectId)
        val id = key.objectId.lowercase()
        goneSince[EventKey(id, null)] = reads.get()
        _state.update { state ->
            state.copy(
                events = state.events.mapValues { (_, events) -> events.filterNot { it.objectId.lowercase() == id } },
            )
        }
        saveMonths(months)
    }

    /**
     * Drops a queued event; the person discarded it or took it back. A send already on its way is waited for: when
     * the server took the event meanwhile, its copy there is deleted (nobody was mailed, so nobody is told), so a
     * take-back never loses to the queue.
     */
    suspend fun discard(uid: String) {
        val delivered =
            drainLock.withLock {
                if (_state.value.queued(uid) != null) {
                    updateQueue { queue -> queue.filterNot { it.uid == uid } }
                    return
                }
                _state.value.events.values
                    .asSequence()
                    .flatten()
                    .firstOrNull { it.uid.equals(uid, ignoreCase = true) }
            } ?: return
        delete(EventKey.of(delivered), EventDeleteRequest(notify = false))
    }

    /**
     * Sends every waiting entry, oldest first, one at a time. An entry the server takes leaves the queue
     * and its event is shown in its place at once; one it refuses stays with the reason; one that does
     * not reach the server stops the round, to be sent again on the next connection.
     */
    suspend fun drain() {
        drainLock.withLock {
            for (entry in _state.value.queue.filter { it.isWaiting }) {
                val created =
                    try {
                        backend.create(entry.request)
                    } catch (e: ApiError) {
                        if (!e.isRefusal()) return
                        updateQueue { queue ->
                            queue.map {
                                if (it.uid ==
                                    entry.uid
                                ) {
                                    it.copy(refusal = e.userMessage)
                                } else {
                                    it
                                }
                            }
                        }
                        continue
                    }
                // One change: the queued row and the event the server made never show side by side.
                _state.update { state ->
                    state.copy(
                        events = merged(state, listOf(created), emptySet()),
                        queue = state.queue.filterNot { it.uid == entry.uid },
                    )
                }
                copy.saveQueue(_state.value.queue)
                saveMonths(monthsOf(created))
            }
        }
    }

    private suspend fun restore() {
        restoreLock.withLock {
            if (restored) return
            restored = true
            val saved = copy.read()
            val held =
                synchronized(heldLock) {
                    for (entry in saved.heldDeletes) heldEntries.putIfAbsent(entry.objectId.lowercase(), entry)
                    heldEntries.keys.toSet()
                }
            _state.update { state ->
                // A month whose first read is still under way shows the copy meanwhile: a read asked for before the
                // copy was read (the List asks as it is first drawn) must not keep its rows away until it answers.
                val unknown =
                    saved.months.filterKeys { state.status(it) == null || state.status(it) == MonthStatus.Loading }
                state.copy(
                    months =
                        state.months +
                            unknown.mapValues { (month, saved) ->
                                MonthStatus.Loaded(
                                    saved.savedAtMs,
                                    saved.truncated,
                                    fromCopy = true,
                                    refreshing = state.status(month) == MonthStatus.Loading,
                                )
                            },
                    events = state.events + unknown.mapValues { it.value.events },
                    calendars = state.calendars ?: saved.directory?.calendars,
                    ownAddresses = state.ownAddresses.ifEmpty { saved.directory?.ownAddresses.orEmpty() },
                    identityAddresses =
                        state.identityAddresses.ifEmpty {
                            saved.directory
                                ?.identityAddresses
                                .orEmpty()
                        },
                    calendarAddresses =
                        state.calendarAddresses.ifEmpty {
                            saved.directory?.calendarAddresses.orEmpty()
                        },
                    settings = state.settings ?: saved.directory?.settings,
                    lastCalendar = state.lastCalendar ?: saved.directory?.lastCalendar,
                    invitations = state.invitations ?: saved.directory?.invitations,
                    queue = saved.queue + state.queue.filter { entry -> saved.queue.none { it.uid == entry.uid } },
                    heldDeletes = state.heldDeletes + held,
                )
            }
            if (saved.heldDeletes.isNotEmpty()) sendWaitingDeletes()
        }
    }

    private suspend fun readDirectory() {
        val read =
            try {
                val links = backend.links()
                val identities = links.associate { it.identityId to it.identityAddress.lowercase() }
                val calendars = backend.calendars()
                val linked =
                    buildMap {
                        for (row in links) for (id in row.calendarIds) putIfAbsent(id, row.identityAddress.lowercase())
                    }
                SavedDirectory(calendars, identities.values.toSet(), identities, linked)
            } catch (e: ApiError) {
                return
            }
        // The settings are read on their own: without them the calendars still show, and the last ones read stay.
        val settings =
            try {
                backend.newEventSettings()
            } catch (e: ApiError) {
                null
            } ?: _state.value.settings
        val before = _state.value.calendars
        _state.update {
            it.copy(
                calendars = read.calendars,
                ownAddresses = read.ownAddresses,
                identityAddresses = read.identityAddresses,
                calendarAddresses = read.calendarAddresses,
                settings = settings,
            )
        }
        val directory = saveDirectory() ?: return
        // The months the server lists depend on which calendars are enabled.
        val enabled = { calendars: List<CalendarResponse>? ->
            calendars?.filter { it.isEnabled }?.map { it.id }?.toSet()
        }
        if (before != null && enabled(before) != enabled(directory.calendars)) {
            read(_state.value.loadedMonths.toList(), force = true)
        }
    }

    /**
     * Reads [months] in one request. A month known before keeps showing what it had while it is read
     * again, and keeps it when the read fails, marked as not refreshed; a month never known shows as
     * loading and then failed. Without [force], a month known, being read or failed by the time this runs
     * is left out. A month asked for again while this read is under way takes the later read's answer
     * only, so an answer that left before a change never draws over the one that came after it.
     */
    private suspend fun read(
        months: List<YearMonth>,
        force: Boolean,
    ) {
        val ticket = reads.incrementAndGet()
        val asked = mutableListOf<YearMonth>()
        _state.update { state ->
            asked.clear()
            val statuses = state.months.toMutableMap()
            for (month in months.distinct()) {
                val status = statuses[month]
                if (!force && status != null) continue
                if (status == MonthStatus.Loading) continue
                asked += month
                statuses[month] = (status as? MonthStatus.Loaded)?.copy(refreshing = true) ?: MonthStatus.Loading
            }
            state.copy(months = statuses)
        }
        if (asked.isEmpty()) return
        for (month in asked) lastRead[month] = ticket
        val latest = { month: YearMonth -> lastRead[month] == ticket }
        val answers =
            try {
                backend.months(asked, zone())
            } catch (e: ApiError) {
                _state.update { state ->
                    state.copy(
                        months =
                            state.months +
                                asked.filter(latest).associateWith { month ->
                                    (state.status(month) as? MonthStatus.Loaded)?.copy(
                                        refreshing = false,
                                        refreshFailed = true,
                                    ) ?: MonthStatus.Failed(failureText(e), e.statusCode)
                                },
                    )
                }
                return
            }
        // Rows landing before the first count would have the List's line arrive over them a moment later: they wait
        // for it, briefly.
        firstCount?.takeIf { it.isActive && _state.value.invitations == null }?.let { count ->
            withTimeoutOrNull(FIRST_COUNT_WAIT_MS) { count.join() }
        }
        val now = clockMs()
        val fresh = answers.filterKeys(latest)
        _state.update { state ->
            state.copy(
                months =
                    state.months +
                        fresh.mapValues { (_, answer) ->
                            MonthStatus.Loaded(now, answer.truncated, fromCopy = false)
                        },
                events =
                    state.events +
                        fresh.mapValues { (month, answer) ->
                            val kept = answer.events.filterNot { goneAfter(ticket, it) }
                            kept + heldAfter(ticket, state, month, kept)
                        },
            )
        }
        for ((month, answer) in fresh) copy.saveMonth(month, SavedMonth(answer.events, answer.truncated, now))
    }

    /**
     * The events of [month] this phone put there after the read [ticket] left, which its answer cannot know yet: an
     * answer that left before an event was made or taken never takes it out of the List (the row a reveal shows
     * blinking out and back). The next read, which left after it, decides.
     */
    private fun heldAfter(
        ticket: Long,
        state: CalendarState,
        month: YearMonth,
        answer: List<EventInstanceOut>,
    ): List<EventInstanceOut> =
        state.events[month].orEmpty().filter { held ->
            val key = EventKey.of(held)
            (heldSince[key] ?: -1) >= ticket && answer.none { EventKey.of(it) == key }
        }

    /**
     * Whether this phone took [event] out after the read [ticket] left, which its answer cannot know yet: an answer
     * that left before a delete never brings the event back (a deleted row flashing back). The next read decides.
     */
    private fun goneAfter(
        ticket: Long,
        event: EventInstanceOut,
    ): Boolean {
        val key = EventKey.of(event)
        val since = maxOf(goneSince[key] ?: -1, goneSince[EventKey(key.objectId, null)] ?: -1)
        return since >= ticket
    }

    /**
     * Reads the count of what waits for the person again, without opening the calendar: the Calendar tab's
     * badge is this count, so the tab and the List's line never disagree.
     */
    fun refreshInvitations() {
        scope.launch { readInvitations() }
    }

    /** New-event settings written on the settings screen: the quick sheet and the form start from them at once. */
    suspend fun takeSettings(settings: NewEventSettings) {
        if (_state.value.settings == settings) return
        _state.update { it.copy(settings = settings) }
        saveDirectory()
    }

    /** Reads the calendars again: their own resolved reminder follows a change of the general one. */
    fun refreshCalendars() {
        scope.launch { readDirectory() }
    }

    /**
     * The server's copy of one calendar after a change made here: it replaces the calendar, so the List, the strips
     * and the calendars list show it at once; a new one joins them. A calendar enabled or taken out reads every
     * known month again, since the months the server lists depend on it.
     */
    suspend fun takeCalendar(calendar: CalendarResponse) {
        val before = _state.value.calendars.orEmpty()
        val known = before.any { it.id == calendar.id }
        _state.update { state ->
            val calendars = state.calendars.orEmpty()
            state.copy(
                calendars =
                    if (known) {
                        calendars.map {
                            if (it.id ==
                                calendar.id
                            ) {
                                calendar
                            } else {
                                it
                            }
                        }
                    } else {
                        calendars + calendar
                    },
            )
        }
        saveDirectory()
        if (before.firstOrNull { it.id == calendar.id }?.isEnabled != calendar.isEnabled) {
            read(_state.value.loadedMonths.toList(), force = true)
        }
    }

    /** The Birthdays calendar from [contacts], for the years the List can reach. */
    fun setBirthdays(contacts: List<com.frederikberg.mailverdict.contract.ContactResponse>) {
        val window = _state.value.window
        val entries = BirthdayCalendar.entries(contacts, window.first.year..window.last.year)
        if (entries != _state.value.birthdays) _state.update { it.copy(birthdays = entries) }
    }

    /** The Birthdays calendar drawn or hidden, on this phone. */
    fun showBirthdays(shown: Boolean) {
        _state.update { it.copy(showsBirthdays = shown) }
    }

    /** Week numbers shown or hidden, on this phone. */
    fun showWeekNumbers(shown: Boolean) {
        _state.update { it.copy(showsWeekNumbers = shown) }
    }

    /**
     * The invitations list's own count, the number of rows opening it shows: the line and the tab say what the list
     * says, also when an event or a count route answered something else a moment earlier.
     */
    fun takeInvitationCount(count: Int) {
        if (_state.value.invitations == count) return
        _state.update { it.copy(invitations = count) }
        scope.launch { saveDirectory() }
    }

    /** The count as the server gave it, kept with the copy for the next cold start. */
    private suspend fun setInvitations(count: Int) {
        if (_state.value.invitations == count) return
        _state.update { it.copy(invitations = count) }
        saveDirectory()
    }

    /**
     * The server's count of what waits for the person. A read that fails keeps the last number: the count
     * is absent only until the server has answered once.
     */
    private suspend fun readInvitations() {
        val count =
            try {
                backend.invitationCount()
            } catch (e: ApiError) {
                return
            }
        setInvitations(count)
    }

    /** What a failed read says: the server's own words, or for a bare status line, that it could not answer. */
    private fun failureText(error: ApiError): String =
        if (error is ApiError.Http) {
            "The server could not answer (${error.statusCode})."
        } else {
            error.userMessage
        }

    private suspend fun onLive(invalidations: List<LiveInvalidation>) {
        var everything = false
        var invitations = false
        var toldInvitations: Int? = null
        val months = mutableSetOf<YearMonth>()
        for (invalidation in invalidations) {
            when (invalidation) {
                is LiveInvalidation.CalendarObjectChanged -> {
                    // An answer given in another calendar app reaches MailVerdict only as an event change.
                    invitations = true
                    when (
                        val targets =
                            CalendarLiveTargets.of(invalidation, monthsHolding(invalidation.objectId), zone())
                    ) {
                        CalendarLiveTargets.Everything -> everything = true
                        is CalendarLiveTargets.Months -> months += targets.months
                    }
                }
                is LiveInvalidation.CalendarInvitationsChanged -> {
                    invitations = true
                    toldInvitations = invalidation.count ?: toldInvitations
                }
                is LiveInvalidation.CalendarsChanged,
                is LiveInvalidation.CalendarServersChanged,
                LiveInvalidation.CalendarLinksChanged,
                -> readDirectory()
                LiveInvalidation.Resync -> {
                    catchUp()
                    return
                }
                else -> Unit
            }
        }
        // A count the server sent is taken as it is; only a change without one is read again.
        val told = toldInvitations
        if (told != null) {
            setInvitations(told)
        } else if (invitations) {
            readInvitations()
        }
        val loaded = _state.value.loadedMonths
        read((if (everything) loaded else months intersect loaded).toList(), force = true)
    }

    /**
     * Back after a gap: every known month read again; months that failed are tried again, the queue and the deletes
     * that waited for a connection are sent.
     */
    private suspend fun catchUp() {
        readDirectory()
        readInvitations()
        read(_state.value.loadedMonths.toList(), force = true)
        read(
            _state.value.months
                .filterValues { it is MonthStatus.Failed }
                .keys
                .toList(),
            force = true,
        )
        drain()
        sendWaitingDeletes()
    }

    /** The known months' events with [changed] put in every known month they overlap and [removed] taken out. */
    private fun merged(
        state: CalendarState,
        changed: List<EventInstanceOut>,
        removed: Set<EventKey>,
    ): Map<YearMonth, List<EventInstanceOut>> {
        val gone = removed + changed.map { EventKey.of(it) }
        return state.loadedMonths.associateWith { month ->
            state.events[month].orEmpty().filterNot { EventKey.of(it) in gone } +
                changed.filter { month in monthsOf(it) }
        }
    }

    /** The months, in the phone's zone, an event's times overlap. */
    private fun monthsOf(event: EventInstanceOut): Set<YearMonth> {
        val start = MailFormat.parseInstant(event.dtstart) ?: return emptySet()
        val end = MailFormat.parseInstant(event.dtend) ?: start
        val first = YearMonth.from(start.atZone(zone()))
        // An exclusive end at midnight belongs to the day before.
        val last = YearMonth.from(maxOf(start, end.minusMillis(1)).atZone(zone()))
        return generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.toSet()
    }

    private fun monthsHolding(
        state: CalendarState,
        key: EventKey,
    ): Set<YearMonth> = state.events.filterValues { events -> events.any { EventKey.of(it) == key } }.keys

    private fun monthsHolding(objectId: String?): Set<YearMonth> {
        val id = objectId?.lowercase() ?: return emptySet()
        return _state.value.events
            .filterValues { events -> events.any { it.objectId.lowercase() == id } }
            .keys
    }

    private suspend fun saveMonths(months: Set<YearMonth>) {
        val state = _state.value
        for (month in months) {
            val status = state.status(month) as? MonthStatus.Loaded ?: continue
            copy.saveMonth(month, SavedMonth(state.events[month].orEmpty(), status.truncated, status.savedAtMs))
        }
    }

    private suspend fun updateQueue(change: (List<QueuedCreate>) -> List<QueuedCreate>) {
        _state.update { it.copy(queue = change(it.queue)) }
        copy.saveQueue(_state.value.queue)
    }
}

/** How long a month read waits for the first invitations count before its rows are shown without it. */
private const val FIRST_COUNT_WAIT_MS = 3_000L
