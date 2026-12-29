package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarLinksOut
import com.frederikberg.mailverdict.contract.CalendarLinksUpdateRequest
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.contract.DavAccountCreateRequest
import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountUpdateRequest
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventDeleteResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventListResponse
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventRevertRequest
import com.frederikberg.mailverdict.contract.EventSearchRequest
import com.frederikberg.mailverdict.contract.EventSearchResponse
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationCountResponse
import com.frederikberg.mailverdict.contract.InvitationListResponse
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationSetAsideRequest
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import java.time.ZoneId

/** The invitation a message carries; 404 when it carries none the server could read. */
suspend fun ApiClient.getInvitation(messageId: String): InvitationResponse =
    send(InvitationResponse.serializer(), "/calendar/invitations/$messageId")

/** Adds the invitation to a calendar, or with no calendar confirms a change awaiting review. */
suspend fun ApiClient.importInvitation(
    messageId: String,
    request: ImportInvitationRequest,
): InvitationResponse =
    send(
        InvitationResponse.serializer(),
        "/calendar/invitations/$messageId/import",
        method = "POST",
        body = encode(ImportInvitationRequest.serializer(), request),
    )

suspend fun ApiClient.listCalendars(): List<CalendarResponse> =
    send(ListSerializer(CalendarResponse.serializer()), "/calendars")

/**
 * One event, or one occurrence of a series. [zone], the device's, places the reminders of an all-day event
 * the way the event list does, so their ids agree with the list's.
 */
suspend fun ApiClient.getEvent(
    objectId: String,
    recurrenceId: String? = null,
    zone: ZoneId? = null,
): EventInstanceOut =
    send(
        EventInstanceOut.serializer(),
        "/calendar/events/$objectId",
        query = query("recurrence_id" to recurrenceId, "tz" to zone?.id),
    )

/** How many things wait for the person: the number the calendar's invitations line shows. */
suspend fun ApiClient.getInvitationCount(): Int =
    send(InvitationCountResponse.serializer(), "/calendar/invitations/count").count

/** Answers an event; [RespondRequest.sendReply] false records the answer without mailing the organizer. */
suspend fun ApiClient.respondToEvent(
    objectId: String,
    request: RespondRequest,
): EventInstanceOut =
    send(
        EventInstanceOut.serializer(),
        "/calendar/events/$objectId/respond",
        method = "POST",
        body = encode(RespondRequest.serializer(), request),
    )

/**
 * The events overlapping the days [start] up to, not including, [end] (at most [MAX_RANGE_DAYS] days), read
 * from midnight to midnight in [zone], the device's own; an all-day event has no zone of its own.
 * [calendarIds] narrows the answer to those calendars, hidden ones included; null is every enabled
 * calendar.
 */
suspend fun ApiClient.listEvents(
    start: LocalDate,
    end: LocalDate,
    zone: ZoneId,
    calendarIds: Collection<String>? = null,
): EventListResponse =
    send(
        EventListResponse.serializer(),
        "/calendar/events",
        query =
            query(
                "start" to start,
                "end" to end,
                "calendars" to calendarIds?.joinToString(","),
                "tz" to zone.id,
            ),
    )

/**
 * Events where any of [attendees] is a guest or the organizer, one hit per event, upcoming first. [zone], the
 * device's, is the one the server reads days in.
 */
suspend fun ApiClient.searchEvents(
    attendees: Collection<String>,
    zone: ZoneId,
    limit: Int? = null,
): EventSearchResponse =
    send(
        EventSearchResponse.serializer(),
        "/calendar/events/search",
        method = "POST",
        body =
            encode(
                EventSearchRequest.serializer(),
                EventSearchRequest(attendee = attendees.toList(), tz = zone.id, limit = limit),
            ),
        isRead = true,
    )

/**
 * Events whose title, place, notes, guests or organizer hold [text], in every calendar the event list covers
 * (hidden ones included and marked), one hit per event; [cursor] is the last page's `next_cursor`.
 */
suspend fun ApiClient.searchEvents(
    text: String,
    zone: ZoneId,
    limit: Int,
    cursor: String? = null,
): EventSearchResponse =
    send(
        EventSearchResponse.serializer(),
        "/calendar/events/search",
        method = "POST",
        body =
            encode(
                EventSearchRequest.serializer(),
                EventSearchRequest(q = text, tz = zone.id, limit = limit, cursor = cursor),
            ),
        isRead = true,
    )

/** Everything that waits for the person, the items set aside and from mail marked as spam included and flagged. */
suspend fun ApiClient.listInvitations(): InvitationListResponse =
    send(InvitationListResponse.serializer(), "/calendar/invitations")

/** "Not now" for [items] (at most 500), or with [setAside] false its Undo; answers the new count. */
suspend fun ApiClient.setInvitationsAside(
    items: List<String>,
    setAside: Boolean,
): Int =
    send(
        InvitationCountResponse.serializer(),
        "/calendar/invitations/set-aside",
        method = "POST",
        body = encode(InvitationSetAsideRequest.serializer(), InvitationSetAsideRequest(items, setAside)),
    ).count

/** The longest span of days one event list may cover; the server refuses a longer one. */
const val MAX_RANGE_DAYS = 100

/** Creates an event; a [EventCreateRequest.uid] already in the calendar answers that event instead. */
suspend fun ApiClient.createEvent(request: EventCreateRequest): EventInstanceOut =
    send(
        EventInstanceOut.serializer(),
        "/calendar/events",
        method = "POST",
        body = encode(EventCreateRequest.serializer(), request),
    )

suspend fun ApiClient.updateEvent(
    objectId: String,
    request: EventUpdateRequest,
): EventInstanceOut =
    send(
        EventInstanceOut.serializer(),
        "/calendar/events/$objectId",
        method = "PATCH",
        body = encode(EventUpdateRequest.serializer(), request),
    )

/**
 * Drops the stored exception of one occurrence, so it follows its series again; an occurrence without one
 * is answered as it is, so a repeated call changes nothing.
 */
suspend fun ApiClient.revertOccurrence(
    objectId: String,
    recurrenceId: String,
    request: EventRevertRequest = EventRevertRequest(),
): EventInstanceOut =
    send(
        EventInstanceOut.serializer(),
        "/calendar/events/$objectId/occurrences/$recurrenceId/revert",
        method = "POST",
        body = encode(EventRevertRequest.serializer(), request),
    )

/**
 * Deletes the event or series; with [request] one occurrence is cancelled instead. Answers whom the server
 * mailed a cancellation to; null from a server that answers a delete without a body.
 */
suspend fun ApiClient.deleteEvent(
    objectId: String,
    request: EventDeleteRequest? = null,
): EventMailOut? =
    try {
        send(
            EventDeleteResponse.serializer(),
            "/calendar/events/$objectId",
            "DELETE",
            body = request?.let { encode(EventDeleteRequest.serializer(), it) },
        ).mailed
    } catch (e: ApiError.Decoding) {
        null
    }

suspend fun ApiClient.createCalendar(request: CalendarCreateRequest): CalendarResponse =
    send(
        CalendarResponse.serializer(),
        "/calendars",
        method = "POST",
        body = encode(CalendarCreateRequest.serializer(), request),
    )

suspend fun ApiClient.updateCalendar(
    calendarId: String,
    request: CalendarUpdateRequest,
): CalendarResponse =
    send(
        CalendarResponse.serializer(),
        "/calendars/$calendarId",
        method = "PATCH",
        body = encode(CalendarUpdateRequest.serializer(), request),
    )

/** Destroys the calendar and its events on the server; [eventCount] is the calendar's `total_count`, which the server checks. */
suspend fun ApiClient.deleteCalendar(
    calendarId: String,
    eventCount: Int,
) = sendNoContent("/calendars/$calendarId", "DELETE", query = query("confirm_event_count" to eventCount))

suspend fun ApiClient.getCalendarLinks(): CalendarLinksOut = send(CalendarLinksOut.serializer(), "/calendar/links")

suspend fun ApiClient.putCalendarLinks(request: CalendarLinksUpdateRequest): CalendarLinksOut =
    send(
        CalendarLinksOut.serializer(),
        "/calendar/links",
        method = "PUT",
        body = encode(CalendarLinksUpdateRequest.serializer(), request),
    )

/** The person's calendar and contacts servers, each with its calendars and address books. */
suspend fun ApiClient.listDavAccounts(): List<DavAccountResponse> =
    send(ListSerializer(DavAccountResponse.serializer()), "/dav-accounts")

suspend fun ApiClient.getDavAccount(davAccountId: String): DavAccountResponse =
    send(DavAccountResponse.serializer(), "/dav-accounts/$davAccountId")

suspend fun ApiClient.createDavAccount(request: DavAccountCreateRequest): DavAccountResponse =
    send(
        DavAccountResponse.serializer(),
        "/dav-accounts",
        method = "POST",
        body = encode(DavAccountCreateRequest.serializer(), request),
    )

suspend fun ApiClient.updateDavAccount(
    davAccountId: String,
    request: DavAccountUpdateRequest,
): DavAccountResponse =
    send(
        DavAccountResponse.serializer(),
        "/dav-accounts/$davAccountId",
        method = "PATCH",
        body = encode(DavAccountUpdateRequest.serializer(), request),
    )

/** Removes the server's copy of the account; nothing on the calendar server itself is touched. */
suspend fun ApiClient.deleteDavAccount(davAccountId: String) = sendNoContent("/dav-accounts/$davAccountId", "DELETE")

/** Asks the server to sync now instead of at its next poll. */
suspend fun ApiClient.syncDavAccount(davAccountId: String) = sendNoContent("/dav-accounts/$davAccountId/sync", "POST")
