package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventListResponse
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.kit.api.createEvent
import com.frederikberg.mailverdict.kit.api.deleteEvent
import com.frederikberg.mailverdict.kit.api.getCalendarLinks
import com.frederikberg.mailverdict.kit.api.getEvent
import com.frederikberg.mailverdict.kit.api.getInvitationCount
import com.frederikberg.mailverdict.kit.api.getSettings
import com.frederikberg.mailverdict.kit.api.listCalendars
import com.frederikberg.mailverdict.kit.api.listEvents
import com.frederikberg.mailverdict.kit.api.updateEvent
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.YearMonth
import java.time.ZoneId

/** What the calendar store reads from and writes to: the server, or a stand-in in tests. */
interface CalendarBackend {
    /**
     * The events of each of [months], read as the phone's [zone] sees them, all or nothing. A month the
     * server could not finish is [EventListResponse.truncated].
     */
    suspend fun months(
        months: List<YearMonth>,
        zone: ZoneId,
    ): Map<YearMonth, EventListResponse>

    suspend fun calendars(): List<CalendarResponse>

    /**
     * The person's mail identities, each with its address and the calendars linked to it: an event organized
     * from one of them is theirs, and a calendar answers invitations as the address of its identity, else of
     * the identity it is linked to.
     */
    suspend fun links(): List<CalendarLinkRowOut>

    /** What a new event starts from: the person's default length and calendar. */
    suspend fun newEventSettings(): NewEventSettings?

    /** One event, or one occurrence of a series, as the server holds it now; 404 when it is gone. */
    suspend fun event(
        key: EventKey,
        zone: ZoneId,
    ): EventInstanceOut

    /** How many things wait for the person, as the invitations line shows it. */
    suspend fun invitationCount(): Int

    /** Creates an event; the server answers a [EventCreateRequest.uid] it already holds with that event. */
    suspend fun create(request: EventCreateRequest): EventInstanceOut

    /** Changes an event, or one occurrence of a series; the answer says whom it mailed. */
    suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ): EventInstanceOut

    /** Deletes an event, a series or one occurrence; answers whom it mailed a cancellation to, null when the server does not say. */
    suspend fun delete(
        objectId: String,
        request: EventDeleteRequest?,
    ): EventMailOut?

    /**
     * What changed since [token] (null: since nothing), or null when the server cannot say, and every
     * loaded month is read again instead. The server has no such feed yet, so [ApiCalendarBackend]
     * answers null; the feed fills this in.
     */
    suspend fun changesSince(token: String?): CalendarChanges?
}

/** The answer of a changes feed: events new or changed, events gone, and where to ask from next time. */
data class CalendarChanges(
    val changed: List<EventInstanceOut>,
    val removed: Set<EventKey>,
    val token: String,
)

class ApiCalendarBackend(
    private val api: ApiClient,
) : CalendarBackend {
    /**
     * One request per run of months ([CalendarRanges.runs]), split back into months. The server cannot
     * say which part of an unfinished request is incomplete, so every month of it is marked truncated.
     */
    override suspend fun months(
        months: List<YearMonth>,
        zone: ZoneId,
    ): Map<YearMonth, EventListResponse> =
        coroutineScope {
            CalendarRanges
                .runs(months)
                .map { run ->
                    async {
                        val (start, end) = CalendarRanges.span(run)
                        val answer = api.listEvents(start, end, zone)
                        CalendarRanges.split(answer.events, run, zone).mapValues { (_, events) ->
                            EventListResponse(events, answer.truncated)
                        }
                    }
                }.awaitAll()
                .fold(emptyMap()) { all, part -> all + part }
        }

    override suspend fun calendars(): List<CalendarResponse> = api.listCalendars()

    override suspend fun links(): List<CalendarLinkRowOut> = api.getCalendarLinks().rows

    override suspend fun newEventSettings(): NewEventSettings? = NewEventSettings.of(api.getSettings("calendar"))

    override suspend fun event(
        key: EventKey,
        zone: ZoneId,
    ): EventInstanceOut = api.getEvent(key.objectId, key.recurrenceId, zone)

    override suspend fun invitationCount(): Int = api.getInvitationCount()

    override suspend fun create(request: EventCreateRequest): EventInstanceOut = api.createEvent(request)

    override suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ): EventInstanceOut = api.updateEvent(objectId, request)

    override suspend fun delete(
        objectId: String,
        request: EventDeleteRequest?,
    ): EventMailOut? = api.deleteEvent(objectId, request)

    override suspend fun changesSince(token: String?): CalendarChanges? = null
}

/**
 * Whether the server turned a write down for good, as opposed to not being reached: a client error
 * other than a rejected credential, a timeout or too many requests. A refused write is kept and shown
 * with the reason; anything else is tried again later.
 */
fun ApiError.isRefusal(): Boolean {
    val status = statusCode ?: return false
    return status in 400..499 && status !in setOf(401, 408, 429) && !isAuthenticationFailure
}
