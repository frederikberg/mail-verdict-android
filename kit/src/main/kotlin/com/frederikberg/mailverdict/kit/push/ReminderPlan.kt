package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.HeldChange
import com.frederikberg.mailverdict.kit.calendar.EventLinks
import com.frederikberg.mailverdict.kit.calendar.EventReminderIds
import com.frederikberg.mailverdict.kit.calendar.QueuedCreate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * A notification the phone schedules itself: a reminder's own copy, a snoozed reminder or the queue's
 * notice. Plain values, so the plan is tested without Android, and kept on the phone as they are, so an
 * alarm that fires in a process started for it, or a restart, has everything it shows.
 */
@Serializable
data class LocalReminder(
    val identifier: String,
    @SerialName("deliver_at_ms") val deliverAtMs: Long,
    val title: String,
    val body: String,
    val action: ReminderAction = ReminderAction.None,
    val extras: Map<String, String> = emptyMap(),
    /** Remind in 10 min: the person asked for it again, so it shows whatever showed before. */
    val snoozed: Boolean = false,
) {
    val deliverAt: Instant get() = Instant.ofEpochMilli(deliverAtMs)

    /** The reminder's own time, for a reminder; null for the queue's notice. */
    val reminderFiresAt: Instant? get() = PushWireDate.parse(extras[CalendarPushKeys.FIRES_AT])

    val uid: String? get() = extras[CalendarPushKeys.UID]

    val isQueueNotice: Boolean get() = identifier == ReminderPlan.QUEUE_NOTICE
}

/**
 * Which reminders the phone keeps its own copy of, and how the alarms set get there. Every reminder's id and
 * time are the server's (`reminders[].id`, `fires_at`) and whether an occurrence reminds is the server's
 * `reminds`: nothing here repeats a rule of the server's. Only an event not saved yet has times the phone
 * works out, under names of its own ([EventReminderIds.queued]).
 */
object ReminderPlan {
    /** The window of own copies: a phone opened at least every two days always has one. */
    const val HORIZON_SECONDS = 48L * 3600

    /** The most own copies set at once, nearest first; the rest of the window follows at the next rebuild. */
    const val LIMIT = 40

    /** The queue's notice, and how long after the oldest waiting event was made it shows. */
    const val QUEUE_NOTICE = "mvq-unsent"
    const val QUEUE_NOTICE_DELAY_SECONDS = 4L * 3600

    private const val SNOOZE_SECONDS = 600L

    /**
     * The own copies wanted now: every reminder of an occurrence the server says reminds, and of every event
     * waiting in the queue, that fires after [now] and within the window, unless it has [shown] already;
     * nearest first, at most [limit].
     */
    fun wanted(
        events: List<EventInstanceOut>,
        queue: List<QueuedCreate>,
        now: Instant,
        clock: PushBannerClock,
        shown: Set<String> = emptySet(),
        limit: Int = LIMIT,
    ): List<LocalReminder> {
        val end = now.plusSeconds(HORIZON_SECONDS)
        val seen = mutableSetOf<String>()
        return facts(events, queue, clock.zone)
            .filter {
                it.firesAt.isAfter(now) &&
                    !it.firesAt.isAfter(end) &&
                    it.reminderId !in shown &&
                    seen.add(it.reminderId)
            }.sortedWith(compareBy({ it.firesAt }, { it.reminderId }))
            .take(limit)
            .map { local(it, clock) }
    }

    /** Every reminder the phone knows of, at any time: what decides whether an alarm whose time has come is still right. */
    fun known(
        events: List<EventInstanceOut>,
        queue: List<QueuedCreate>,
        zone: ZoneId,
    ): Set<String> = facts(events, queue, zone).map { it.reminderId }.toSet()

    private fun facts(
        events: List<EventInstanceOut>,
        queue: List<QueuedCreate>,
        zone: ZoneId,
    ): List<ReminderFacts> = events.flatMap(::reminders) + queue.filter { it.isWaiting }.flatMap { reminders(it, zone) }

    fun reminders(event: EventInstanceOut): List<ReminderFacts> {
        val start = PushWireDate.parse(event.dtstart) ?: return emptyList()
        val end = PushWireDate.parse(event.dtend) ?: return emptyList()
        val link = EventLinks.meetingLink(listOf(event.url, event.location, event.description))?.url
        return EventReminderIds.server(event).map { firing ->
            ReminderFacts(
                reminderId = firing.id,
                firesAt = firing.firesAt,
                objectId = event.objectId.lowercase(),
                recurrenceId = event.recurrenceId,
                uid = event.uid,
                summary = event.summary,
                start = start,
                end = end,
                allDay = event.allDay,
                place = event.location?.take(PLACE_LIMIT),
                link = link,
                heldChange = event.heldChange == HeldChange.Change,
            )
        }
    }

    /** An event made on this phone: its first occurrence's reminders, under the phone's own names. */
    private fun reminders(
        queued: QueuedCreate,
        zone: ZoneId,
    ): List<ReminderFacts> {
        val link = EventLinks.meetingLink(listOf(queued.request.location, queued.request.description))?.url
        return EventReminderIds.queued(queued, zone).map { firing ->
            ReminderFacts(
                reminderId = firing.id,
                firesAt = firing.firesAt,
                objectId = null,
                recurrenceId = null,
                uid = queued.uid,
                summary = queued.request.summary,
                start = queued.start,
                end = queued.end,
                allDay = queued.request.allDay,
                place = queued.request.location?.take(PLACE_LIMIT),
                link = link,
            )
        }
    }

    /** The own copy of one reminder, at its time, worded as its push would be when shown at that moment. */
    fun local(
        facts: ReminderFacts,
        clock: PushBannerClock,
    ): LocalReminder =
        LocalReminder(
            identifier = facts.reminderId,
            deliverAtMs = facts.firesAt.toEpochMilli(),
            title = facts.title,
            body = facts.body(facts.firesAt, clock),
            action = facts.action,
            extras = facts.extras,
        )

    /**
     * Remind in 10 min: the same reminder again under its own name, so it replaces the notification it came
     * from rather than adding one, worded for the moment it shows.
     */
    fun snooze(
        facts: ReminderFacts,
        now: Instant,
        clock: PushBannerClock,
    ): LocalReminder {
        val at = now.plusSeconds(SNOOZE_SECONDS)
        return LocalReminder(
            identifier = facts.reminderId,
            deliverAtMs = at.toEpochMilli(),
            title = facts.title,
            body = facts.body(at, clock),
            action = facts.action,
            extras = facts.extras,
            snoozed = true,
        )
    }

    /** "1 event is not saved yet", four hours after the oldest event still waiting was made (at once when that is past); null while nothing waits. */
    fun queueNotice(
        queue: List<QueuedCreate>,
        now: Instant,
        zone: ZoneId,
        sentInBackground: Boolean,
    ): LocalReminder? {
        val waiting = queue.filter { it.isWaiting }.sortedBy { it.queuedAtMs }
        val first = waiting.firstOrNull() ?: return null
        val day = first.start.atZone(if (first.request.allDay) ZoneOffset.UTC else zone).toLocalDate()
        val due = Instant.ofEpochMilli(first.queuedAtMs).plusSeconds(QUEUE_NOTICE_DELAY_SECONDS)
        return LocalReminder(
            identifier = QUEUE_NOTICE,
            deliverAtMs = maxOf(due, now.plusSeconds(1)).toEpochMilli(),
            title = QueueNoticeWords.title(waiting.size),
            body = QueueNoticeWords.body(waiting.size, first.request.summary, sentInBackground),
            extras =
                mapOf(
                    CalendarPushKeys.KIND to CalendarPushKeys.QUEUE_KIND,
                    CalendarPushKeys.DAY to day.toString(),
                ),
        )
    }

    data class Changes(
        val add: List<LocalReminder>,
        val remove: List<String>,
    )

    /**
     * From the own copies set now ([pending], their names) to [wanted].
     *
     * [known] is every reminder the phone knows of at any time ([known]). [windowIsKnown] says whether the
     * phone holds every day the window's reminders can belong to; while it does not, an alarm is taken back
     * only when the phone knows it is wrong: its reminder now fires at another time, its occurrence is on the
     * phone without it ([held]), or its event left the queue.
     */
    fun changes(
        pending: List<String>,
        wanted: List<LocalReminder>,
        known: Set<String>,
        held: Set<String>,
        queue: List<QueuedCreate>,
        windowIsKnown: Boolean,
        now: Instant,
    ): Changes {
        val wantedIds = wanted.map { it.identifier }.toSet()
        val wantedKeys = mutableMapOf<String, String>()
        for (item in wanted) ReminderName.key(item.identifier)?.let { wantedKeys.putIfAbsent(it, item.identifier) }
        val waitingUids = queue.filter { it.isWaiting }.map { it.uid }.toSet()
        val remove =
            pending.filter { name ->
                if (!ReminderName.isOwn(name) || name in wantedIds) return@filter false
                // A phone-made copy of an event no longer waiting: the server's names take over.
                val uid = ReminderName.localUid(name)
                if (uid != null && uid !in waitingUids) return@filter true
                // Its time has come (the alarm is due, or it was snoozed): kept while the reminder is still one the phone knows.
                val firesAt = ReminderName.firesAt(name)
                if (firesAt != null && !firesAt.isAfter(now) && name in known) return@filter false
                if (windowIsKnown) return@filter true
                // Declined, cancelled or without this reminder now, in a month the phone holds.
                if (name in held && name !in known) return@filter true
                val key = ReminderName.key(name)
                key != null && wantedKeys[key]?.let { it != name } == true
            }
        val pendingIds = pending.toSet()
        return Changes(add = wanted.filter { it.identifier !in pendingIds }, remove = remove.sorted())
    }

    /**
     * The alarms set whose occurrence is among [events], which the phone holds: such a copy is the phone's to
     * judge by that occurrence alone, whether or not the rest of the window is on the phone.
     */
    fun held(
        pending: List<LocalReminder>,
        events: List<EventInstanceOut>,
    ): Set<String> {
        val occurrences = events.map { occurrence(it.objectId.lowercase(), it.recurrenceId) }.toSet()
        return pending
            .filter { item ->
                val objectId = item.extras[CalendarPushKeys.OBJECT_ID] ?: return@filter false
                ReminderName.isOwn(item.identifier) &&
                    occurrence(objectId.lowercase(), item.extras[CalendarPushKeys.RECURRENCE_ID]) in occurrences
            }.map { it.identifier }
            .toSet()
    }

    private fun occurrence(
        objectId: String,
        recurrenceId: String?,
    ) = "$objectId|${recurrenceId ?: "-"}"

    /** The reminder notifications on screen whose event has ended, which nothing else takes back. */
    fun ended(
        delivered: List<ShownNotification>,
        now: Instant,
    ): List<String> =
        delivered
            .filter { item ->
                val end = PushWireDate.parse(item.extras[CalendarPushKeys.END])
                ReminderName.isOwn(item.tag) && end != null && end.isBefore(now)
            }.map { it.tag }

    /**
     * The reminder notifications on screen whose event a read of the whole window no longer holds: deleted (or
     * declined) elsewhere, which only a push would otherwise take back. A reminder whose event moved keeps its key
     * (the part before its firing) and stays; one the phone named itself for an event still waiting to be sent is
     * left to the server's names.
     */
    fun gone(
        delivered: List<ShownNotification>,
        known: Set<String>,
        windowIsKnown: Boolean,
    ): List<String> {
        if (!windowIsKnown) return emptyList()
        val keys = known.mapNotNull(ReminderName::key).toSet()
        return delivered
            .map { it.tag }
            .filter { tag ->
                ReminderName.isOwn(tag) &&
                    ReminderName.localUid(tag) == null &&
                    tag !in known &&
                    ReminderName.key(tag) !in keys
            }
    }

    private const val PLACE_LIMIT = 200
}

/** A notification on screen, as the reminder code sees it: its tag and the extras it carries. */
data class ShownNotification(
    val tag: String,
    val extras: Map<String, String>,
)
