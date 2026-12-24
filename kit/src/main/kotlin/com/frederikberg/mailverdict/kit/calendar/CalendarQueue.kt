package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.format.MailFormat
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * A delete the person made that waits out its Undo before it is sent. Kept with the copy, so an app that ends
 * inside that time still sends it at its next start, and the event never comes back by itself.
 */
@Serializable
data class HeldDelete(
    @SerialName("object_id") val objectId: String,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    val request: EventDeleteRequest,
) {
    val key: EventKey get() = EventKey(objectId, recurrenceId)
}

/**
 * An event created on the phone that the server has not taken yet. Its [request] carries the uid the
 * phone made, so sending it twice creates it once. [refusal] is the server's reason once it turned the
 * event down for good (the calendar was deleted or became read-only); the entry then stays, shown with
 * that reason, until the person edits or discards it.
 */
@Serializable
data class QueuedCreate(
    val request: EventCreateRequest,
    @SerialName("queued_at_ms") val queuedAtMs: Long,
    val refusal: String? = null,
) {
    init {
        require(request.uid != null) { "a queued create carries its uid" }
    }

    val uid: String get() = request.uid!!

    val isWaiting: Boolean get() = refusal == null

    /** The row's identity in a list, apart from every event the server knows. */
    val key: EventKey get() = EventKey(LOCAL_PREFIX + uid.lowercase(), null)

    val start: Instant get() = instant(request.dtstart)

    val end: Instant get() = instant(request.dtend)

    /**
     * The event as the calendar draws it until the server has it: the request's fields under the
     * phone-only key, marked pending.
     */
    fun instance(): EventInstanceOut =
        EventInstanceOut(
            objectId = key.objectId,
            calendarId = request.calendarId,
            uid = uid,
            summary = request.summary,
            dtstart = start.toString(),
            dtend = end.toString(),
            tz = request.tz,
            allDay = request.allDay,
            location = request.location,
            description = request.description,
            status = "confirmed",
            sequence = 0,
            rrule = request.rrule,
            isRecurring = request.rrule != null,
            isException = false,
            pending = true,
            readOnly = false,
            reminders = request.reminders.orEmpty(),
            transparency = request.transparency ?: "opaque",
        )

    /** A timed create names a wall-clock time in its zone; every other write an instant. */
    private fun instant(text: String): Instant {
        val zone = request.tz
        return if (zone != null && !request.allDay) {
            CalendarTimeRules.instant(LocalDateTime.parse(text), ZoneId.of(zone))
        } else {
            Instant.parse(text)
        }
    }

    companion object {
        const val LOCAL_PREFIX = "local:"
    }
}

/** One firing of a reminder: its name and when it fires. */
data class ReminderFiring(
    val id: String,
    val firesAt: Instant,
)

/**
 * The names the phone's own reminder copies go by. The server names each firing of an event it knows
 * on the events route; an event made offline has no server name before the queue is answered and goes
 * by a phone-only one instead.
 */
object EventReminderIds {
    private val utc = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    /**
     * The server's names for [event]'s firings: none when the occurrence does not remind at all
     * ([EventInstanceOut.reminds]), and none for a reminder the server names no firing for (an absolute
     * one on another occurrence, or a series answered as a whole, which the next list read names).
     */
    fun server(event: EventInstanceOut): List<ReminderFiring> {
        if (!event.reminds) return emptyList()
        return event.reminders.mapNotNull { reminder ->
            val id = reminder.id ?: return@mapNotNull null
            val firesAt = MailFormat.parseInstant(reminder.firesAt) ?: return@mapNotNull null
            ReminderFiring(id, firesAt)
        }
    }

    /**
     * `mvl-<uid>|<trigger>@<time>` for each reminder of [entry]'s first occurrence. The trigger is `o`
     * and the offset in minutes, or `a` and an absolute time in UTC; the time is the start plus the
     * offset, for an all-day event the offset read as wall-clock time on its day in [zone].
     */
    fun queued(
        entry: QueuedCreate,
        zone: ZoneId,
    ): List<ReminderFiring> {
        // An all-day event's offset is wall-clock time on its day here, as the server reads it: "09:00 on the
        // day" stays 09:00 on the night the clocks change.
        val midnight =
            entry.start
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
                .atStartOfDay()
        return entry.request.reminders.orEmpty().mapNotNull { reminder ->
            val offset = reminder.offsetMinutes
            val at = MailFormat.parseInstant(reminder.at)
            val (trigger, firesAt) =
                when {
                    offset != null && entry.request.allDay ->
                        "o$offset" to CalendarTimeRules.instant(midnight.plusMinutes(offset.toLong()), zone)
                    offset != null -> "o$offset" to entry.start.plusSeconds(offset * 60L)
                    at != null -> "a${utc.format(at)}" to at
                    else -> return@mapNotNull null
                }
            ReminderFiring("mvl-${entry.uid}|$trigger@${utc.format(firesAt)}", firesAt)
        }
    }
}
