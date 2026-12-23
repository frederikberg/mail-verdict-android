package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventAttendeeOut
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventListResponse
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.YearMonth
import java.time.ZoneId

/**
 * A fixture run's calendar with its writes kept: what the person creates, changes, deletes or answers stays in
 * memory and is laid over every later read, so the screen after a write shows what a server would. The canned
 * answers underneath never change; nothing here is used outside a fixture run.
 */
class FixtureCalendarWrites(
    private val fixtures: CalendarBackend,
    /** The fixture run's invitations list, whose count the line shows, as the server's count route equals its list's. */
    private val invitations: InvitationsBackend? = null,
) : CalendarBackend by fixtures,
    CalendarWriteBackend,
    CalendarMoveBackend {
    override suspend fun invitationCount(): Int = invitations?.invitations()?.count ?: fixtures.invitationCount()

    private val written = LinkedHashMap<EventKey, EventInstanceOut>()
    private val removed = mutableSetOf<EventKey>()
    private val removedObjects = mutableSetOf<String>()

    private fun gone(event: EventInstanceOut) =
        EventKey.of(event) in removed || event.objectId.lowercase() in removedObjects

    private fun overlay(events: List<EventInstanceOut>): List<EventInstanceOut> =
        events.filterNot(::gone).map { written[EventKey.of(it)] ?: it }

    override suspend fun months(
        months: List<YearMonth>,
        zone: ZoneId,
    ): Map<YearMonth, EventListResponse> {
        val answers = fixtures.months(months, zone)
        return synchronized(this) {
            answers.mapValues { (month, answer) ->
                val listed = overlay(answer.events)
                val added =
                    written.values.filter { event ->
                        listed.none { EventKey.of(it) == EventKey.of(event) } &&
                            !gone(event) &&
                            touches(event, month, zone)
                    }
                answer.copy(events = (listed + added).sortedBy { it.dtstart })
            }
        }
    }

    private fun touches(
        event: EventInstanceOut,
        month: YearMonth,
        zone: ZoneId,
    ): Boolean {
        val start = MailFormat.parseInstant(event.dtstart) ?: return false
        val end = MailFormat.parseInstant(event.dtend) ?: start
        val first = YearMonth.from(start.atZone(zone))
        val last = YearMonth.from(maxOf(start, end.minusMillis(1)).atZone(zone))
        return month in first..last
    }

    override suspend fun event(
        key: EventKey,
        zone: ZoneId,
    ): EventInstanceOut {
        if (key in removed || key.objectId in removedObjects) {
            throw com.frederikberg.mailverdict.kit.net.ApiError
                .Http(404, "Not Found")
        }
        written[key]?.let { return it }
        return fixtures.event(key, zone).let { written[EventKey.of(it)] ?: it }
    }

    override suspend fun create(request: EventCreateRequest): EventInstanceOut {
        val instance =
            QueuedCreate(request, 0)
                .instance()
                .copy(
                    objectId = "fx-${request.uid.orEmpty().lowercase()}",
                    pending = false,
                    attendees =
                        request.attendees.orEmpty().map {
                            EventAttendeeOut(it.email, it.cn, Partstat.NeedsAction, "REQ-PARTICIPANT")
                        },
                    mailed =
                        EventMailOut(
                            invited = if (request.notify) request.attendees.orEmpty().map { it.email } else emptyList(),
                        ),
                )
        synchronized(this) { written[EventKey.of(instance)] = instance.copy(mailed = null) }
        return instance
    }

    override suspend fun update(
        objectId: String,
        request: EventUpdateRequest,
    ): EventInstanceOut {
        val key = EventKey(objectId.lowercase(), request.recurrenceId.takeIf { request.scope == RecurrenceScope.This })
        val base = event(key, ZoneId.systemDefault())
        val changed =
            base.copy(
                calendarId = request.calendarId ?: base.calendarId,
                summary = request.summary ?: base.summary,
                dtstart = request.dtstart ?: base.dtstart,
                dtend = request.dtend ?: base.dtend,
                allDay = request.allDay ?: base.allDay,
                location = request.location ?: base.location,
                description = request.description ?: base.description,
                rrule = request.rrule?.ifEmpty { null } ?: base.rrule.takeIf { request.rrule == null },
                reminders = request.reminders ?: base.reminders,
                transparency = request.transparency ?: base.transparency,
                attendees =
                    request.attendees?.map { guest ->
                        base.attendees.firstOrNull { it.email.equals(guest.email, true) }
                            ?: EventAttendeeOut(guest.email, guest.cn, Partstat.NeedsAction, "REQ-PARTICIPANT")
                    } ?: base.attendees,
            )
        val told = if (request.notify == true) changed.attendees.map { it.email } else emptyList()
        synchronized(this) { written[EventKey.of(changed)] = changed }
        return changed.copy(mailed = EventMailOut(updated = told))
    }

    override suspend fun delete(
        objectId: String,
        request: EventDeleteRequest?,
    ): EventMailOut? {
        val key = EventKey(objectId.lowercase(), request?.recurrenceId)
        val guests = (written.values.firstOrNull { it.objectId.equals(objectId, true) })?.attendees.orEmpty()
        synchronized(this) {
            if (request?.scope == RecurrenceScope.This) removed += key else removedObjects += objectId.lowercase()
        }
        return EventMailOut(cancelled = if (request?.notify == true) guests.map { it.email } else emptyList())
    }

    /** The occurrence as the canned series has it, its own change dropped. */
    override suspend fun revert(
        objectId: String,
        recurrenceId: String,
        notify: Boolean,
    ): EventInstanceOut {
        val key = EventKey(objectId.lowercase(), recurrenceId)
        synchronized(this) { written.remove(key) }
        return fixtures.event(key, ZoneId.systemDefault()).copy(isException = false, mailed = EventMailOut())
    }

    override suspend fun respond(
        objectId: String,
        request: RespondRequest,
    ): EventInstanceOut {
        val key = EventKey(objectId.lowercase(), request.recurrenceId)
        val base = event(key, ZoneId.systemDefault())
        val answered =
            base.copy(
                partstat = request.partstat,
                ownReply =
                    if (request.sendReply) {
                        OwnReplyOut(
                            request.partstat,
                            "fx-reply",
                            "sent",
                            updatedAt =
                                java.time.Instant.EPOCH
                                    .toString(),
                        )
                    } else {
                        base.ownReply
                    },
                reminders = request.reminders ?: base.reminders,
            )
        synchronized(this) { written[EventKey.of(answered)] = answered }
        return answered
    }
}
