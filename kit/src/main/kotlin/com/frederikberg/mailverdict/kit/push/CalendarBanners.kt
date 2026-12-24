package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/**
 * The names a calendar notification carries in its extras, in the push the server sends and in the copies
 * this phone schedules itself, so a tap, a button and the phone's own clean-up read them back alike.
 */
object CalendarPushKeys {
    /** An event's reminder, from the server's push or the phone's own copy. */
    const val REMINDER_KIND = "reminder"

    /** An invitation mail, notified as an invitation in place of the plain mail alert. */
    const val INVITATION_KIND = "invitation"

    /** The phone's own notice that events made here have not reached the server yet. */
    const val QUEUE_KIND = "calendar_queue"

    const val KIND = "kind"
    const val ALERT_ID = "alert_id"
    const val MESSAGE_ID = "message_id"
    const val REMINDER_ID = "reminder_id"
    const val FIRES_AT = "fires_at"
    const val OBJECT_ID = "object_id"
    const val RECURRENCE_ID = "recurrence_id"
    const val UID = "uid"
    const val SUMMARY = "summary"
    const val START = "start"
    const val END = "end"
    const val ALL_DAY = "all_day"
    const val PLACE = "place"
    const val LINK = "link"

    /** `change` while the organizer's change by mail waits to be applied; absent otherwise. */
    const val HELD_CHANGE = "held_change"
    const val INVITATION = "invitation"

    /** The day the queue's notice opens the calendar on, `yyyy-MM-dd`. */
    const val DAY = "day"
}

/**
 * The phone's zone and clock style, which every calendar banner is written in. Day and month names are
 * English whatever the phone's region, as everywhere in the app.
 */
data class PushBannerClock(
    val zone: ZoneId,
    val clock24: Boolean,
) {
    /** The wall-clock day of [instant] here; an all-day event's day is its UTC day instead. */
    internal fun day(
        instant: Instant,
        utc: Boolean = false,
    ): LocalDate = instant.atZone(if (utc) ZoneOffset.UTC else zone).toLocalDate()

    /** "15:00", or "3:00 PM" on a 12-hour phone. */
    internal fun time(instant: Instant): String {
        val local = instant.atZone(zone)
        val hour = local.hour
        val minute = local.minute
        if (clock24) return String.format(Locale.ROOT, "%02d:%02d", hour, minute)
        val shown = if (hour % 12 == 0) 12 else hour % 12
        return String.format(Locale.ROOT, "%d:%02d", shown, minute) + if (hour < 12) " AM" else " PM"
    }

    /** "Wed 23 Dec", the year added when it is not [reference]'s. */
    internal fun dayText(
        day: LocalDate,
        reference: LocalDate,
    ): String {
        val base = "${weekday(day.dayOfWeek)} ${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}"
        return if (day.year == reference.year) base else "$base ${day.year}"
    }

    internal fun weekday(day: DayOfWeek): String = WEEKDAYS[day.value - 1]

    private companion object {
        val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }
}

/**
 * When an event is, in the words a banner uses. No word depends on the day the banner is read: never
 * "today" or "in 15 minutes", which turn false while the banner still lies there.
 */
object CalendarBannerWhen {
    /**
     * "15:00 – 15:45" for a timed event on the day [sameDayAs] falls on (a reminder's firing), otherwise
     * "Wed 23 Dec, 08:12 – 10:47"; "Thu 24 Dec, all day" and "Thu 24 – Sat 26 Dec" for all-day events,
     * which always carry their day. A year only when it is not the current one.
     */
    fun text(
        start: Instant,
        end: Instant,
        allDay: Boolean,
        sameDayAs: Instant?,
        now: Instant,
        clock: PushBannerClock,
    ): String {
        val reference = clock.day(sameDayAs ?: now)
        if (allDay) {
            val first = clock.day(start, utc = true)
            // The end is exclusive: the last day is the one before it.
            val last = clock.day(maxOf(start, end.minusSeconds(1)), utc = true)
            if (first == last) return "${clock.dayText(first, reference)}, all day"
            if (first.year == last.year && first.monthValue == last.monthValue) {
                return "${clock.weekday(first.dayOfWeek)} ${first.dayOfMonth} – ${clock.dayText(last, reference)}"
            }
            return "${clock.dayText(first, reference)} – ${clock.dayText(last, reference)}"
        }
        val from = clock.day(start)
        val to = clock.day(end)
        val fromText = if (sameDayAs != null && from == reference) "" else "${clock.dayText(from, reference)}, "
        if (!end.isAfter(start)) return fromText + clock.time(start)
        if (to == from) return "$fromText${clock.time(start)} – ${clock.time(end)}"
        return "$fromText${clock.time(start)} – ${clock.dayText(to, reference)}, ${clock.time(end)}"
    }
}

/** What a reminder's notification offers besides Remind in 10 min: Join for a meeting, Directions for a place. */
enum class ReminderAction {
    Join,
    Directions,
    None,
}

/**
 * Everything a reminder's notification is written from, whether the server pushed it or the phone
 * scheduled its own copy: one function writes both, so the two read the same.
 */
data class ReminderFacts(
    /** The reminder id the server gave, or the phone's own `mvl-` name for an event not saved yet. */
    val reminderId: String,
    val firesAt: Instant,
    val objectId: String?,
    val recurrenceId: String?,
    val uid: String?,
    val summary: String,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean,
    val place: String?,
    /** A video meeting's link, never any other kind of address. */
    val link: String?,
    /**
     * The organizer changed the event by mail and the change waits to be applied: the notification still
     * names the event as it was, and says so.
     */
    val heldChange: Boolean = false,
) {
    val title: String get() = summary.trim().ifEmpty { "(no title)" }

    /**
     * "15:00 – 15:45 · Praxis Dr. Weber", "Wed 23 Dec, 08:12 – 10:47 · Aachen Hbf",
     * "Started 09:00 · Video call", "15:00 – 15:45 · the organizer sent a change you have not accepted".
     */
    fun body(
        shownAt: Instant,
        clock: PushBannerClock,
    ): String {
        val location = cleanPlace ?: if (cleanLink == null) null else "Video call"
        val note = if (heldChange) HELD_CHANGE_NOTE else null
        return listOfNotNull(whenText(shownAt, clock), location, note).joinToString(" · ")
    }

    private val cleanPlace: String? get() = place?.trim()?.ifEmpty { null }

    private val cleanLink: String? get() = link?.trim()?.ifEmpty { null }

    private fun whenText(
        shownAt: Instant,
        clock: PushBannerClock,
    ): String {
        if (allDay || shownAt.epochSecond - start.epochSecond < STARTED_AFTER_SECONDS) {
            return CalendarBannerWhen.text(start, end, allDay, sameDayAs = firesAt, now = shownAt, clock = clock)
        }
        if (clock.day(start) != clock.day(shownAt)) {
            return "Started ${clock.dayText(clock.day(start), clock.day(shownAt))}, ${clock.time(start)}"
        }
        return "Started ${clock.time(start)}"
    }

    /** Join for a meeting with a link, otherwise Directions for a place; Remind in 10 min always. */
    val action: ReminderAction
        get() =
            when {
                cleanLink != null -> ReminderAction.Join
                cleanPlace != null -> ReminderAction.Directions
                else -> ReminderAction.None
            }

    /** What the notification carries for a tap, a button and the phone's own clean-up. */
    val extras: Map<String, String>
        get() =
            buildMap {
                put(CalendarPushKeys.KIND, CalendarPushKeys.REMINDER_KIND)
                put(CalendarPushKeys.REMINDER_ID, reminderId)
                put(CalendarPushKeys.FIRES_AT, PushWireDate.string(firesAt))
                put(CalendarPushKeys.SUMMARY, summary)
                put(CalendarPushKeys.START, PushWireDate.string(start))
                put(CalendarPushKeys.END, PushWireDate.string(end))
                put(CalendarPushKeys.ALL_DAY, allDay.toString())
                objectId?.let { put(CalendarPushKeys.OBJECT_ID, it) }
                recurrenceId?.let { put(CalendarPushKeys.RECURRENCE_ID, it) }
                uid?.let { put(CalendarPushKeys.UID, it) }
                cleanPlace?.let { put(CalendarPushKeys.PLACE, it) }
                cleanLink?.let { put(CalendarPushKeys.LINK, it) }
                if (heldChange) put(CalendarPushKeys.HELD_CHANGE, "change")
            }

    companion object {
        /** What the server's own reminder text ends with for such an event. */
        const val HELD_CHANGE_NOTE = "the organizer sent a change you have not accepted"

        /**
         * A notification shown this long after the start says "Started 09:00": a reminder at the start itself
         * reaches the phone a few seconds late and still reads as the event's time.
         */
        private const val STARTED_AFTER_SECONDS = 60L

        /** Read back off a notification's [extras], for Remind in 10 min; null for anything else. */
        fun fromExtras(extras: Map<String, String>): ReminderFacts? {
            if (extras[CalendarPushKeys.KIND] != CalendarPushKeys.REMINDER_KIND) return null
            return ReminderFacts(
                reminderId = extras[CalendarPushKeys.REMINDER_ID] ?: return null,
                firesAt = PushWireDate.parse(extras[CalendarPushKeys.FIRES_AT]) ?: return null,
                objectId = extras[CalendarPushKeys.OBJECT_ID],
                recurrenceId = extras[CalendarPushKeys.RECURRENCE_ID],
                uid = extras[CalendarPushKeys.UID],
                summary = extras[CalendarPushKeys.SUMMARY].orEmpty(),
                start = PushWireDate.parse(extras[CalendarPushKeys.START]) ?: return null,
                end = PushWireDate.parse(extras[CalendarPushKeys.END]) ?: return null,
                allDay = extras[CalendarPushKeys.ALL_DAY] == "true",
                place = extras[CalendarPushKeys.PLACE],
                link = extras[CalendarPushKeys.LINK],
                heldChange = extras[CalendarPushKeys.HELD_CHANGE] == "change",
            )
        }
    }
}

/** An invitation's notification, written from the push: who, what and when, always dated, because it stays until answered. */
data class InvitationFacts(
    val kind: Kind,
    val organizer: String?,
    val summary: String,
    val start: Instant?,
    val end: Instant?,
    val allDay: Boolean,
    val overlap: String?,
    /** The event in the person's calendar; null when the invitation reached no calendar. */
    val objectId: String?,
    val recurrenceId: String?,
    /** The invitation mail. */
    val messageId: String?,
) {
    enum class Kind(
        val raw: String,
    ) {
        New("new"),
        Change("change"),
        Cancellation("cancellation"),
        ;

        companion object {
            fun of(raw: String?): Kind? = entries.firstOrNull { it.raw == raw }
        }
    }

    private val who: String? get() = organizer?.trim()?.ifEmpty { null }

    val title: String
        get() =
            when (kind) {
                Kind.New -> who?.let { "$it invited you" } ?: "New invitation"
                Kind.Change -> who?.let { "$it changed an event" } ?: "An event changed"
                Kind.Cancellation -> who?.let { "$it cancelled an event" } ?: "An event was cancelled"
            }

    /** "Quarterly planning Q1 · Mon 21 Dec, 15:30 – 16:30 · overlaps Dentist". */
    fun body(
        now: Instant,
        clock: PushBannerClock,
    ): String {
        val parts = mutableListOf(summary.trim().ifEmpty { "(no title)" })
        if (start != null && end != null) {
            val text = CalendarBannerWhen.text(start, end, allDay, sameDayAs = null, now = now, clock = clock)
            parts += if (kind == Kind.Change) "now $text" else text
        }
        val overlapping = overlap?.trim()?.ifEmpty { null }
        if (kind != Kind.Cancellation && overlapping != null) parts += "overlaps $overlapping"
        if (kind == Kind.New && objectId == null) parts += "not in a calendar yet"
        return parts.joinToString(" · ")
    }

    /** Accept and Decline only where they mean one thing: a new invitation that is in a calendar. */
    val offersAnswers: Boolean get() = kind == Kind.New && objectId != null

    /** What the notification carries for a tap and its buttons. */
    val extras: Map<String, String>
        get() =
            buildMap {
                put(CalendarPushKeys.KIND, CalendarPushKeys.INVITATION_KIND)
                put(CalendarPushKeys.INVITATION, kind.raw)
                put(CalendarPushKeys.ALL_DAY, allDay.toString())
                objectId?.let { put(CalendarPushKeys.OBJECT_ID, it) }
                recurrenceId?.let { put(CalendarPushKeys.RECURRENCE_ID, it) }
                start?.let { put(CalendarPushKeys.START, PushWireDate.string(it)) }
                messageId?.let { put(CalendarPushKeys.MESSAGE_ID, it) }
            }
}

/**
 * The waiting queue's own notice, for events made on this phone that have not reached the server after
 * hours.
 */
object QueueNoticeWords {
    fun title(count: Int): String = if (count == 1) "1 event is not saved yet" else "$count events are not saved yet"

    /**
     * [sentInBackground]: the phone sends the queue by itself once it is online (the calendar's background refresh,
     * which runs while reminders are on), so opening the app would add nothing; otherwise opening it is what sends.
     */
    fun body(
        count: Int,
        firstTitle: String,
        sentInBackground: Boolean,
    ): String {
        val sent =
            when {
                sentInBackground && count == 1 -> "It is sent when the phone is online."
                sentInBackground -> "They are sent when the phone is online."
                count == 1 -> "Open MailVerdict to send it."
                else -> "Open MailVerdict to send them."
            }
        if (count != 1) return "They are on this phone only. $sent"
        val name = firstTitle.trim().ifEmpty { null }?.let { "“$it”" } ?: "An event"
        return "$name is on this phone only. $sent"
    }
}

/** The server's date text as it comes in a push and as the phone writes it back into a notification. */
object PushWireDate {
    fun parse(text: String?): Instant? = MailFormat.parseInstant(text)

    fun string(instant: Instant): String = instant.toString()
}
