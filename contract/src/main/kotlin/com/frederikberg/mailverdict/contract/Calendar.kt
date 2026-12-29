@file:OptIn(ExperimentalSerializationApi::class)

package com.frederikberg.mailverdict.contract

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/*
 * The calendar shapes: the invitation a message carries, the event it became, the calendars, the event
 * list of one month, the event and calendar writes, the identity-to-calendar links and the calendar
 * servers (DAV accounts) behind them.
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

/** Which events of a series a change or a delete reaches. The server answers 422 to [Following]. */
@Serializable
@JvmInline
value class RecurrenceScope(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val This = RecurrenceScope("this")
        val All = RecurrenceScope("all")
        val Following = RecurrenceScope("following")
        val known: Set<String> = setOf(This.raw, All.raw, Following.raw)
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

/**
 * One display alarm: exactly one of [offsetMinutes] (negative is before the start) and [at] is set. On a
 * read, [id] names this firing of this occurrence (the key plus `@` and [firesAt] in UTC), the name a
 * reminder notification carries; both are null on an absolute reminder of every occurrence but the one it
 * belongs to, and on a series answered as a whole (a create's or a whole-series write's answer). A write
 * that sends them back is accepted and they are ignored.
 */
@Serializable
data class EventReminder(
    @SerialName("offset_minutes") val offsetMinutes: Int? = null,
    val at: String? = null,
    val id: String? = null,
    @SerialName("fires_at") val firesAt: String? = null,
)

/** Another event an undecided invitation overlaps: busy, timed, not declined or cancelled, in a shown calendar. */
@Serializable
data class EventOverlapOut(
    @SerialName("object_id") val objectId: String,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    val summary: String,
    val start: String,
    val end: String,
    @SerialName("calendar_id") val calendarId: String,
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
    /** The event's own link, only ever http or https. */
    val url: String? = null,
    /** Whether this occurrence reminds the person at all, as the server's reminder alerts decide it. */
    val reminds: Boolean = false,
    /**
     * Up to three events this one overlaps, while the person's own answer is undecided (no answer yet, or
     * tentative); null otherwise.
     */
    val overlaps: List<EventOverlapOut>? = null,
    /** Who a write mailed and how, on the answer of a create, an edit or a revert; null on every read. */
    val mailed: EventMailOut? = null,
    /**
     * A change or a cancellation of this occurrence the organizer sent by mail, held for the person to
     * confirm and not applied yet; null when nothing is held.
     */
    @SerialName("held_change") val heldChange: HeldChange? = null,
)

/** What an organizer's mail holds for an occurrence until the person confirms it. */
@Serializable
@JvmInline
value class HeldChange(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Change = HeldChange("change")
        val Cancellation = HeldChange("cancellation")
        val known: Set<String> = setOf(Change.raw, Cancellation.raw)
    }
}

/** The addresses each kind of mail a write sent went to; empty lists when it mailed nobody. */
@Serializable
data class EventMailOut(
    val invited: List<String> = emptyList(),
    val updated: List<String> = emptyList(),
    val cancelled: List<String> = emptyList(),
)

/** `POST /calendar/events/{object_id}/occurrences/{recurrence_id}/revert`: the occurrence follows its series again. */
@Serializable
data class EventRevertRequest(
    /** False reverts without mailing the guests. */
    @EncodeDefault val notify: Boolean = true,
)

/** `GET /calendar/invitations/count`: what waits for the person and is neither set aside nor from mail marked as spam. */
@Serializable
data class InvitationCountResponse(
    val count: Int,
)

/**
 * One thing that waits for the person, in `GET /calendar/invitations`: an event whose own answer is open
 * (`needs_answer`, a series once, at its next occurrence that needs one), a change or cancellation the organizer
 * mailed that is not applied yet (`pending_review`), or an invitation that reached no calendar (`unfiled`).
 */
@Serializable
data class InvitationItemOut(
    /** The key "Not now" is stored under: `event:<object id>` or `mail:<account id>:<message key>`. */
    val item: String,
    val kind: String,
    /** `pending_review`, `unlinked` or `failed` on a mail item; null on an answer owed. */
    val status: String? = null,
    @SerialName("message_id") val messageId: String? = null,
    /** `REQUEST` or `CANCEL` on a mail item. */
    val method: String? = null,
    val uid: String,
    val summary: String,
    /** An answer owed: the occurrence to answer. A change: the time the mail proposes. A cancellation: the time cancelled. */
    val start: String,
    val end: String,
    @SerialName("all_day") val allDay: Boolean,
    /** A change: the time the calendar holds now. */
    @SerialName("old_start") val oldStart: String? = null,
    @SerialName("old_end") val oldEnd: String? = null,
    val organizer: EventOrganizerOut? = null,
    /** The mail's sender, beside the organizer it names. */
    @SerialName("from_addr") val fromAddr: String? = null,
    @SerialName("object_id") val objectId: String? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    @SerialName("calendar_id") val calendarId: String? = null,
    val rrule: String? = null,
    /** The server's reason it could not file an invitation. */
    val error: String? = null,
    val overlaps: List<EventOverlapOut> = emptyList(),
    @SerialName("set_aside") val setAside: Boolean,
    @SerialName("from_spam") val fromSpam: Boolean,
) {
    companion object {
        const val NEEDS_ANSWER = "needs_answer"
        const val PENDING_REVIEW = "pending_review"
        const val UNFILED = "unfiled"
    }
}

/** `GET /calendar/invitations`: every item, those set aside and those from mail marked as spam included and flagged. */
@Serializable
data class InvitationListResponse(
    val items: List<InvitationItemOut>,
    /** The items that are neither set aside nor from mail marked as spam. */
    val count: Int,
)

/** `POST /calendar/invitations/set-aside`: "Not now" for the items named, or its Undo; answered with the new count. */
@Serializable
data class InvitationSetAsideRequest(
    val items: List<String>,
    @SerialName("set_aside") val setAside: Boolean,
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
    /** The person's own reminders for what they answer, never mailed: null leaves them, a list replaces them, empty removes them. */
    val reminders: List<EventReminder>? = null,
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
    /**
     * Whether this calendar's events remind the person at all, on every device. The server always sends
     * it; null only in a copy saved from an older server, where nothing is decided in its place.
     */
    @SerialName("notify_reminders") val notifyReminders: Boolean? = null,
)

/**
 * `GET /calendar/events`: the events overlapping one month, a series expanded to its occurrences and the
 * list sorted by start. An event spanning a month edge is in both months' answers. [truncated] says the
 * server's time budget ran out, so events are missing and an empty list is not proof of an empty month.
 */
@Serializable
data class EventListResponse(
    val events: List<EventInstanceOut>,
    val truncated: Boolean = false,
)

/** Where an event search matched: `title`, `place`, `notes`, `guest` or `organizer`, and the text a result shows for it. */
@Serializable
data class EventSearchMatchOut(
    val field: String,
    val text: String,
)

/**
 * One event an event search found. A series is one hit, shown as its next occurrence not yet over (or its
 * last); [recurrenceId] names that occurrence, null for an event that does not repeat.
 */
@Serializable
data class EventSearchHitOut(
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
    val status: String,
    val rrule: String? = null,
    @SerialName("is_recurring") val isRecurring: Boolean,
    val organizer: EventOrganizerOut? = null,
    /** The caller's own answer; null when the caller is not a guest. */
    val partstat: Partstat? = null,
    /** Not over yet. */
    val upcoming: Boolean,
    @SerialName("calendar_hidden") val calendarHidden: Boolean,
    val match: EventSearchMatchOut,
)

/**
 * `GET /calendar/events/search`: upcoming hits nearest first, then past ones newest first. [truncated] says
 * the search ran out of time, so a hit may be missing.
 */
@Serializable
data class EventSearchResponse(
    val hits: List<EventSearchHitOut>,
    @SerialName("next_cursor") val nextCursor: String? = null,
    val truncated: Boolean = false,
)

@Serializable
data class EventAttendeeIn(
    val email: String,
    val cn: String? = null,
)

/**
 * `POST /calendar/events`. A timed event with [tz] is read as the wall-clock time written in
 * [dtstart] and [dtend] (no offset) in that zone; an all-day event sends midnight UTC of its days, with
 * the exclusive last day in [dtend] and no [tz]. [attendees] are mailed an invitation at once. A [uid]
 * makes the create idempotent per calendar. [reminders] null is none.
 */
@Serializable
data class EventCreateRequest(
    @SerialName("calendar_id") val calendarId: String,
    val summary: String,
    val dtstart: String,
    val dtend: String,
    val uid: String? = null,
    val tz: String? = null,
    @SerialName("all_day") @EncodeDefault val allDay: Boolean = false,
    val location: String? = null,
    val description: String? = null,
    val rrule: String? = null,
    val attendees: List<EventAttendeeIn>? = null,
    val reminders: List<EventReminder>? = null,
    /** `opaque` or `transparent`. */
    val transparency: String? = null,
    /** An http or https link of the event's own. */
    val url: String? = null,
    /** The mail the event is made from, shown on its page. */
    @SerialName("source_message_id") val sourceMessageId: String? = null,
    /** False saves the event without mailing [attendees] an invitation. Sent always: the server's own default mails. */
    @EncodeDefault val notify: Boolean = false,
)

/**
 * `PATCH /calendar/events/{object_id}`: a field left out stays as it is. [dtstart] and [dtend] are
 * instants against the zone the event already has; the phone never sends `tz` here. An empty [rrule] removes
 * the repeat rule, an empty [reminders] list removes every reminder. [attendees], on an event the person
 * organizes, is the whole new guest list: the added are invited, the removed cancelled, the rest updated,
 * each only with [notify]. [scope] [RecurrenceScope.This] needs [recurrenceId]; [recurrenceId] with any other scope is
 * refused.
 */
@Serializable
data class EventUpdateRequest(
    @SerialName("calendar_id") val calendarId: String? = null,
    val summary: String? = null,
    val dtstart: String? = null,
    val dtend: String? = null,
    @SerialName("all_day") val allDay: Boolean? = null,
    val location: String? = null,
    val description: String? = null,
    val rrule: String? = null,
    val scope: RecurrenceScope? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    val reminders: List<EventReminder>? = null,
    /** `opaque` or `transparent`. */
    val transparency: String? = null,
    /** An http or https link; an empty one removes it. */
    val url: String? = null,
    /** False stores the change without mailing the guests; null is the server's default, which mails. */
    val notify: Boolean? = null,
    val attendees: List<EventAttendeeIn>? = null,
)

/** The answer of `DELETE /calendar/events/{object_id}`: whom it mailed a cancellation to. */
@Serializable
data class EventDeleteResponse(
    val mailed: EventMailOut,
)

/** The optional body of `DELETE /calendar/events/{object_id}`; none deletes the whole event or series. */
@Serializable
data class EventDeleteRequest(
    val scope: RecurrenceScope? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    /** False deletes without mailing the guests; null is the server's default, which mails. */
    val notify: Boolean? = null,
)

/** `POST /calendars`: a new calendar on one of the person's calendar servers. */
@Serializable
data class CalendarCreateRequest(
    @SerialName("dav_account_id") val davAccountId: String,
    @SerialName("display_name") val displayName: String,
    val color: String? = null,
)

/**
 * `PATCH /calendars/{id}`: a field left out stays as it is. The five that fall back to an inherited
 * value when cleared are [JsonElement]s, because the server reads a clear only from an explicit `null`:
 * left out (Kotlin null), cleared ([JsonNull]) and set are three values, built by [color], [identity],
 * [reminderMinutes], [remindersOn] and [notify]. [intake] is `none`, `import` or `import_and_link`.
 */
@Serializable
data class CalendarUpdateRequest(
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("color_override") val colorOverride: JsonElement? = null,
    @SerialName("is_visible") val isVisible: Boolean? = null,
    @SerialName("is_enabled") val isEnabled: Boolean? = null,
    @SerialName("identity_id") val identityId: JsonElement? = null,
    val intake: String? = null,
    @SerialName("default_reminder_minutes") val defaultReminderMinutes: JsonElement? = null,
    @SerialName("reminders_enabled") val remindersEnabled: JsonElement? = null,
    @SerialName("notify_reminders") val notifyReminders: JsonElement? = null,
) {
    companion object {
        /** A colour to set, or `null` to go back to the server's own. */
        fun color(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

        /** An identity to link, or `null` to unlink. */
        fun identity(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

        /** Minutes before the start to remind, or `null` to follow the person's own default. */
        fun reminderMinutes(value: Int?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

        /** Reminders on or off for this calendar, or `null` to follow the person's own default. */
        fun remindersOn(value: Boolean?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

        /** Whether this calendar's events remind the person, or `null` for the server's default (off for a read-only calendar). */
        fun notify(value: Boolean?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull
    }
}

/** One mail identity and the calendars it owns, in `GET /calendar/links`. */
@Serializable
data class CalendarLinkRowOut(
    @SerialName("identity_id") val identityId: String,
    @SerialName("identity_address") val identityAddress: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("calendar_ids") val calendarIds: List<String>,
    /** The one calendar the identity's invitations are added to; null when it owns none. */
    @SerialName("receives_invitations_calendar_id") val receivesInvitationsCalendarId: String? = null,
)

/** The whole identity-to-calendar mapping; [baseRevision] is what a replacement is checked against. */
@Serializable
data class CalendarLinksOut(
    @SerialName("base_revision") val baseRevision: Int,
    val rows: List<CalendarLinkRowOut>,
)

@Serializable
data class CalendarLinkRowIn(
    @SerialName("identity_id") val identityId: String,
    @SerialName("calendar_ids") val calendarIds: List<String>,
    @SerialName("receives_invitations_calendar_id") val receivesInvitationsCalendarId: String? = null,
)

/**
 * `PUT /calendar/links`: replaces the whole mapping, refused with 409 when [baseRevision] is no longer
 * the server's. An identity with calendars names exactly one that receives its invitations.
 */
@Serializable
data class CalendarLinksUpdateRequest(
    @SerialName("base_revision") val baseRevision: Int,
    val rows: List<CalendarLinkRowIn>,
)

/** What a calendar server's sync has reached: `created`, `syncing`, `active`, `locked` (waits for one of the person's devices after a restart), `error` or `disabled`. */
@Serializable
@JvmInline
value class DavAccountState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Created = DavAccountState("created")
        val Syncing = DavAccountState("syncing")
        val Active = DavAccountState("active")
        val Locked = DavAccountState("locked")
        val Error = DavAccountState("error")
        val Disabled = DavAccountState("disabled")
        val known: Set<String> = setOf(Created.raw, Syncing.raw, Active.raw, Locked.raw, Error.raw, Disabled.raw)
    }
}

/**
 * What a calendar server's error says went wrong, as the server reads its free-text `state_error`:
 * `sign_in_refused`, `account_not_found`, `unreachable` or `unknown`.
 */
@Serializable
@JvmInline
value class DavStateProblem(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val SignInRefused = DavStateProblem("sign_in_refused")
        val AccountNotFound = DavStateProblem("account_not_found")
        val Unreachable = DavStateProblem("unreachable")
        val Unknown = DavStateProblem("unknown")
        val known: Set<String> = setOf(SignInRefused.raw, AccountNotFound.raw, Unreachable.raw, Unknown.raw)
    }
}

/** Whether a collection of a calendar server holds events or contacts. */
@Serializable
@JvmInline
value class DavCollectionKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Calendar = DavCollectionKind("calendar")
        val Addressbook = DavCollectionKind("addressbook")
        val known: Set<String> = setOf(Calendar.raw, Addressbook.raw)
    }
}

@Serializable
data class DavCollectionSummary(
    val id: String,
    val kind: DavCollectionKind,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("sync_tier") val syncTier: String? = null,
    @SerialName("initial_sync_done") val initialSyncDone: Boolean,
    @SerialName("total_count") val totalCount: Int,
    @SerialName("backfill_total") val backfillTotal: Int? = null,
    @SerialName("last_synced_at") val lastSyncedAt: String? = null,
)

/** `GET /dav-accounts`: one calendar and contacts server of the person's, with its collections. */
@Serializable
data class DavAccountResponse(
    val id: String,
    val name: String,
    @SerialName("discovery_url") val discoveryUrl: String,
    val username: String,
    @SerialName("is_active") val isActive: Boolean,
    val state: DavAccountState,
    @SerialName("state_error") val stateError: String? = null,
    /** Null while the state is not an error, and from a server older than the field. */
    @SerialName("state_problem") val stateProblem: DavStateProblem? = null,
    @SerialName("last_polled_at") val lastPolledAt: String? = null,
    val collections: List<DavCollectionSummary> = emptyList(),
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

/** `POST /dav-accounts`: the server finds the person's calendars and address books from [discoveryUrl]. */
@Serializable
data class DavAccountCreateRequest(
    val name: String,
    @SerialName("discovery_url") val discoveryUrl: String,
    val username: String,
    val password: String,
)

/** `PATCH /dav-accounts/{id}`: a field left out stays as it is. */
@Serializable
data class DavAccountUpdateRequest(
    val name: String? = null,
    val password: String? = null,
    @SerialName("is_active") val isActive: Boolean? = null,
)
