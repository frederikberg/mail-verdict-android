package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.Partstat

/**
 * How one event is drawn, worked out once so every surface that draws it agrees: the web's
 * `deriveEventLook`, plus the one mark the web has no flag for, an event marked Free.
 */
data class EventLook(
    val presence: Presence,
    val cancelled: Boolean,
    val pending: Boolean,
    val failed: Boolean,
    val recurring: Boolean,
    val isException: Boolean,
    /** The person's answer was given but the mail carrying it could not be sent. */
    val replyNotSent: Boolean,
    val readOnly: Boolean,
    /** Marked Free: drawn lighter, never counted for an overlap. */
    val free: Boolean,
) {
    /** The bar or block: [Solid] yours or accepted, [Hollow] not answered, [Hatched] tentative, [Declined] struck and faded. */
    enum class Presence { Solid, Hollow, Hatched, Declined }

    /** Struck through and faded: cancelled, or declined. */
    val struck: Boolean get() = cancelled || presence == Presence.Declined

    /** Waits for the person's answer. */
    val needsAnswer: Boolean get() = presence == Presence.Hollow && !cancelled

    companion object {
        fun of(event: EventInstanceOut): EventLook {
            val isOrganizer = event.organizer == null
            val partstat = event.partstat
            val presence =
                when {
                    partstat == Partstat.Declined -> Presence.Declined
                    partstat == Partstat.Tentative -> Presence.Hatched
                    partstat == Partstat.NeedsAction && !isOrganizer -> Presence.Hollow
                    else -> Presence.Solid
                }
            val replyNotSent =
                partstat != null &&
                    partstat != Partstat.NeedsAction &&
                    event.ownReply?.outboxStatus == "dead"
            return EventLook(
                presence = presence,
                cancelled = event.status == "cancelled",
                pending = event.pending,
                failed = event.syncError != null,
                recurring = event.isRecurring,
                isException = event.isException,
                replyNotSent = replyNotSent,
                readOnly = event.readOnly,
                free = event.transparency == "transparent",
            )
        }
    }
}

/** Which events a calendar view draws at all. */
object EventDrawRules {
    /**
     * Drawn: events of calendars that are shown and enabled; not a cancelled occurrence of the person's own
     * event (one they organize, or one without organizer), which would read as a deleted event left
     * behind; not a declined event unless [showDeclined], or unless the person declined it while looking
     * ([keepDeclined], object ids, so a series declined whole stays too), so the row stays, struck through,
     * until they leave; not an event whose delete waits out its Undo ([heldDeletes], object ids). An event of a
     * calendar the list does not know yet is drawn: hiding it would show a busy day as free.
     */
    fun drawn(
        event: EventInstanceOut,
        calendars: Map<String, CalendarResponse>,
        ownAddresses: Set<String>,
        showDeclined: Boolean,
        keepDeclined: Set<String> = emptySet(),
        heldDeletes: Set<String> = emptySet(),
    ): Boolean {
        if (heldDeletes.isNotEmpty() && event.objectId.lowercase() in heldDeletes) return false
        val calendar = calendars[event.calendarId]
        if (calendar != null && (!calendar.isVisible || !calendar.isEnabled)) return false
        if (event.status == "cancelled" && isOwn(event, ownAddresses)) return false
        if (event.partstat == Partstat.Declined && !showDeclined) return event.objectId.lowercase() in keepDeclined
        return true
    }

    /** The person organizes it: no organizer at all, or one of their own addresses. */
    fun isOwn(
        event: EventInstanceOut,
        ownAddresses: Set<String>,
    ): Boolean {
        val organizer = event.organizer ?: return true
        return organizer.email.lowercase() in ownAddresses
    }
}
