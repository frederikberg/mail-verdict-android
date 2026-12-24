package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventListResponse
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CompletableDeferred
import java.time.YearMonth
import java.time.ZoneId

internal val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

/** An event as the server lists it; times are ISO instants. */
internal fun event(
    id: String,
    start: String,
    end: String,
    summary: String = id,
    calendar: String = "cal-1",
    recurrenceId: String? = null,
    allDay: Boolean = false,
    status: String = "confirmed",
    partstat: Partstat? = null,
    organizer: String? = null,
    location: String? = null,
    transparency: String = "opaque",
    recurring: Boolean = recurrenceId != null,
) = EventInstanceOut(
    objectId = id,
    recurrenceId = recurrenceId,
    calendarId = calendar,
    uid = "$id@example.com",
    summary = summary,
    dtstart = start,
    dtend = end,
    allDay = allDay,
    location = location,
    status = status,
    sequence = 0,
    organizer = organizer?.let { EventOrganizerOut(it, it.substringBefore('@').replaceFirstChar(Char::uppercase)) },
    partstat = partstat,
    isRecurring = recurring,
    isException = false,
    pending = false,
    readOnly = false,
    transparency = transparency,
)

internal fun calendar(
    id: String,
    visible: Boolean = true,
    enabled: Boolean = true,
    synced: Boolean = true,
    color: String = "#3b82f6",
) = CalendarResponse(
    id = id,
    davAccountId = "dav-1",
    davAccountName = "Nextcloud",
    displayName = id,
    color = color,
    isVisible = visible,
    isEnabled = enabled,
    readOnly = false,
    intake = "none",
    holdsEvents = true,
    initialSyncDone = synced,
    totalCount = 0,
)

internal fun createRequest(
    summary: String,
    start: String,
    end: String,
    uid: String? = null,
) = EventCreateRequest(
    calendarId = "cal-1",
    summary = summary,
    dtstart = start,
    dtend = end,
    uid = uid,
    tz = "Europe/Berlin",
)

/** The server, as the store sees it: months answered from [events], every request remembered. */
internal class FakeCalendarBackend : CalendarBackend {
    val events = mutableMapOf<YearMonth, List<EventInstanceOut>>()
    val truncated = mutableSetOf<YearMonth>()
    var calendars = listOf(calendar("cal-1"))
    var identities = mapOf("id-1" to "alex@example.com")

    /** Calendars linked to an identity without being its own, by identity id. */
    var linked = emptyMap<String, List<String>>()
    var settings: NewEventSettings? = null

    /** What `GET /calendar/invitations/count` answers. */
    var invitations = 0
    var invitationsAsked = 0

    /** What a single event read answers, by key; a key missing is a 404. */
    val single = mutableMapOf<EventKey, EventInstanceOut>()

    /** Every months request, in order. */
    val asked = mutableListOf<List<YearMonth>>()

    /** Set: month reads answer only once it completes, as a slow server's would. */
    var monthsGate: CompletableDeferred<Unit>? = null

    /** Set: every read fails with it. */
    var readFailure: ApiError? = null

    /** Set: every create fails with it. */
    var createFailure: ApiError? = null
    val created = mutableListOf<EventCreateRequest>()

    override suspend fun months(
        months: List<YearMonth>,
        zone: ZoneId,
    ): Map<YearMonth, EventListResponse> {
        asked += months
        monthsGate?.await()
        readFailure?.let { throw it }
        return months.associateWith { EventListResponse(events[it].orEmpty(), it in truncated) }
    }

    override suspend fun calendars(): List<CalendarResponse> {
        readFailure?.let { throw it }
        return calendars
    }

    override suspend fun links(): List<CalendarLinkRowOut> {
        readFailure?.let { throw it }
        return identities.map { (id, address) ->
            CalendarLinkRowOut(id, address, "account-1", linked[id].orEmpty())
        }
    }

    override suspend fun newEventSettings(): NewEventSettings? {
        readFailure?.let { throw it }
        return settings
    }

    override suspend fun event(
        key: EventKey,
        zone: ZoneId,
    ): EventInstanceOut {
        readFailure?.let { throw it }
        return single[key] ?: throw ApiError.Http(404, "Event not found")
    }

    /** Set: the count answers only once it completes, as a slow server's would. */
    var invitationsGate: CompletableDeferred<Unit>? = null

    override suspend fun invitationCount(): Int {
        invitationsAsked++
        invitationsGate?.await()
        readFailure?.let { throw it }
        return invitations
    }

    /** How long a create takes, so a test can type while one is on its way. */
    var createDelayMs = 0L

    /** What every write reports it mailed. */
    var mailed: EventMailOut? = null

    override suspend fun create(request: EventCreateRequest): EventInstanceOut {
        created += request
        if (createDelayMs > 0) kotlinx.coroutines.delay(createDelayMs)
        createFailure?.let { throw it }
        val entry = QueuedCreate(request, 0)
        return entry.instance().copy(objectId = "srv-${request.uid}", pending = false, mailed = mailed)
    }

    /** Set: every update and delete fails with it. */
    var writeFailure: ApiError? = null
    val updates = mutableListOf<Pair<String, EventUpdateRequest>>()
    val deletes = mutableListOf<Pair<String, EventDeleteRequest?>>()

    /** What an update answers: the event as [single] or the months hold it, with the request's title applied. */
    override suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ): EventInstanceOut {
        updates += objectId to request
        writeFailure?.let { throw it }
        val known =
            single.values.firstOrNull { it.objectId.equals(objectId, true) && it.recurrenceId == request.recurrenceId }
                ?: events.values.flatten().first { it.objectId.equals(objectId, true) }
        return known.copy(summary = request.summary ?: known.summary, mailed = mailed)
    }

    override suspend fun delete(
        objectId: String,
        request: EventDeleteRequest?,
    ): EventMailOut? {
        deletes += objectId to request
        writeFailure?.let { throw it }
        return mailed
    }
}

/** A copy held in memory, so a second store can start from what the first one saved. */
internal class MemoryCalendarCopy : CalendarCopy {
    val months = mutableMapOf<YearMonth, SavedMonth>()
    var directory: SavedDirectory? = null
    var queue: List<QueuedCreate> = emptyList()
    var heldDeletes: List<HeldDelete> = emptyList()

    override suspend fun read() = SavedCalendar(months.toMap(), directory, queue, heldDeletes)

    override suspend fun saveMonth(
        month: YearMonth,
        saved: SavedMonth,
    ) {
        months[month] = saved
    }

    override suspend fun saveDirectory(directory: SavedDirectory) {
        this.directory = directory
    }

    override suspend fun saveQueue(queue: List<QueuedCreate>) {
        this.queue = queue
    }

    override suspend fun saveHeldDeletes(deletes: List<HeldDelete>) {
        heldDeletes = deletes
    }
}
