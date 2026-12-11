package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.net.ApiClient
import kotlinx.serialization.builtins.ListSerializer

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

suspend fun ApiClient.getEvent(
    objectId: String,
    recurrenceId: String? = null,
): EventInstanceOut =
    send(EventInstanceOut.serializer(), "/calendar/events/$objectId", query = query("recurrence_id" to recurrenceId))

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
