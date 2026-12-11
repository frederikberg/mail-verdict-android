@file:OptIn(ExperimentalSerializationApi::class)

package com.frederikberg.mailverdict.contract

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The calendar shapes a message's invitation card needs: the invitation itself, the event it became,
 * the calendars it can go to, and the two writes (add it, answer it). Calendar screens are not part of
 * this app.
 */

/** An attendee's answer to an event. */
@Serializable
@JvmInline
value class Partstat(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val NeedsAction = Partstat("needs-action")
        val Accepted = Partstat("accepted")
        val Declined = Partstat("declined")
        val Tentative = Partstat("tentative")
        val known: Set<String> = setOf(NeedsAction.raw, Accepted.raw, Declined.raw, Tentative.raw)
    }
}

/** The iTIP method of the calendar part a message carries. */
@Serializable
@JvmInline
value class InvitationMethod(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Request = InvitationMethod("REQUEST")
        val Reply = InvitationMethod("REPLY")
        val Cancel = InvitationMethod("CANCEL")
        val Counter = InvitationMethod("COUNTER")
        val known: Set<String> = setOf(Request.raw, Reply.raw, Cancel.raw, Counter.raw)
    }
}

/** What the server's intake did with an invitation. A value outside [known] shows no status section. */
@Serializable
@JvmInline
value class InvitationStatus(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Imported = InvitationStatus("imported")
        val Updated = InvitationStatus("updated")
        val Unlinked = InvitationStatus("unlinked")
        val Cancelled = InvitationStatus("cancelled")
        val IgnoredStale = InvitationStatus("ignored_stale")
        val Failed = InvitationStatus("failed")
        val Ignored = InvitationStatus("ignored")
        val Unauthorized = InvitationStatus("unauthorized")
        val Pending = InvitationStatus("pending")
        val PendingReview = InvitationStatus("pending_review")
        val known: Set<String> =
            setOf(
                Imported,
                Updated,
                Unlinked,
                Cancelled,
                IgnoredStale,
                Failed,
                Ignored,
                Unauthorized,
                Pending,
                PendingReview,
            ).map { it.raw }.toSet()
    }
}

@Serializable
data class EventAttendeeOut(
    val email: String,
    val cn: String? = null,
    val partstat: Partstat,
    val role: String,
)

@Serializable
data class EventOrganizerOut(
    val email: String,
    val cn: String? = null,
)

/** The last reply mail this identity's answer produced for an event. */
@Serializable
data class OwnReplyOut(
    val partstat: Partstat,
    @SerialName("outbox_id") val outboxId: String,
    /** `pending`, `processing`, `sent`, `failed`, `dead` or `unknown`. */
    @SerialName("outbox_status") val outboxStatus: String,
    val error: String? = null,
    @SerialName("updated_at") val updatedAt: String,
)

/** One display alarm: exactly one of [offsetMinutes] (negative is before the start) and [at] is set. */
@Serializable
data class EventReminder(
    @SerialName("offset_minutes") val offsetMinutes: Int? = null,
    val at: String? = null,
)

/** One event: the master, or one named occurrence ([recurrenceId] set). */
@Serializable
data class EventInstanceOut(
    @SerialName("object_id") val objectId: String,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    @SerialName("calendar_id") val calendarId: String,
    val uid: String,
    val summary: String,
    val dtstart: String,
    val dtend: String,
    val tz: String? = null,
    @SerialName("all_day") val allDay: Boolean,
    val location: String? = null,
    val description: String? = null,
    val status: String,
    val sequence: Int,
    val rrule: String? = null,
    val organizer: EventOrganizerOut? = null,
    val attendees: List<EventAttendeeOut> = emptyList(),
    /** The caller's own answer; null when the caller is not an attendee. */
    val partstat: Partstat? = null,
    @SerialName("is_recurring") val isRecurring: Boolean,
    @SerialName("is_exception") val isException: Boolean,
    val pending: Boolean,
    @SerialName("sync_error") val syncError: String? = null,
    @SerialName("own_reply") val ownReply: OwnReplyOut? = null,
    @SerialName("source_message_id") val sourceMessageId: String? = null,
    @SerialName("read_only") val readOnly: Boolean,
    val reminders: List<EventReminder> = emptyList(),
    val transparency: String,
)

/** `GET /calendar/invitations/{message_id}`: the parsed invitation and what the intake did with it. */
@Serializable
data class InvitationResponse(
    @SerialName("message_id") val messageId: String,
    val method: InvitationMethod,
    val status: InvitationStatus,
    val uid: String,
    val summary: String,
    val dtstart: String,
    val dtend: String,
    @SerialName("all_day") val allDay: Boolean,
    val location: String? = null,
    val organizer: EventOrganizerOut? = null,
    val attendees: List<EventAttendeeOut> = emptyList(),
    /** The account's own address among the attendees; null when the invitation was forwarded to it. */
    @SerialName("own_address") val ownAddress: String? = null,
    val sequence: Int,
    @SerialName("calendar_id") val calendarId: String? = null,
    @SerialName("calendar_name") val calendarName: String? = null,
    @SerialName("object_id") val objectId: String? = null,
    val error: String? = null,
    @SerialName("own_reply") val ownReply: OwnReplyOut? = null,
    /** The message's envelope sender, shown beside the claimed organizer on a card awaiting review. */
    @SerialName("from_addr") val fromAddr: String? = null,
)

/** `POST /calendar/events/{object_id}/respond`; [partstat] is never `needs-action`. */
@Serializable
data class RespondRequest(
    @SerialName("identity_id") val identityId: String,
    val partstat: Partstat,
    val comment: String? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    /** False records the answer without mailing the organizer. */
    @SerialName("send_reply") @EncodeDefault val sendReply: Boolean = true,
)

/** `POST /calendar/invitations/{message_id}/import`; no calendar confirms a change awaiting review. */
@Serializable
data class ImportInvitationRequest(
    @SerialName("calendar_id") val calendarId: String? = null,
    /** Always use this calendar for the organizer's invitations from now on. */
    @EncodeDefault val link: Boolean = false,
)

/** `GET /calendars`: a calendar merged with its preferences. */
@Serializable
data class CalendarResponse(
    val id: String,
    @SerialName("dav_account_id") val davAccountId: String,
    @SerialName("dav_account_name") val davAccountName: String,
    @SerialName("display_name") val displayName: String,
    val color: String,
    @SerialName("color_override") val colorOverride: String? = null,
    @SerialName("is_visible") val isVisible: Boolean,
    @SerialName("is_enabled") val isEnabled: Boolean,
    @SerialName("read_only") val readOnly: Boolean,
    /** The identity an answer to an event in this calendar is sent from. */
    @SerialName("identity_id") val identityId: String? = null,
    val intake: String,
    @SerialName("supported_components") val supportedComponents: List<String> = emptyList(),
    @SerialName("holds_events") val holdsEvents: Boolean,
    @SerialName("sync_error") val syncError: String? = null,
    @SerialName("initial_sync_done") val initialSyncDone: Boolean,
    @SerialName("total_count") val totalCount: Int,
    @SerialName("default_reminder_minutes") val defaultReminderMinutes: Int? = null,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean? = null,
    @SerialName("resolved_default_reminder_minutes") val resolvedDefaultReminderMinutes: Int? = null,
)
