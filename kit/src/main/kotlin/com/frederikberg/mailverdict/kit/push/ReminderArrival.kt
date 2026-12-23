package com.frederikberg.mailverdict.kit.push

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The names a reminder's notification goes by. The server names a firing `mvr-<32 hex>@yyyyMMddTHHmmssZ`
 * (its reminder id, read off the events route and the push, never worked out here); an event made on this
 * phone and not saved yet gets the phone's own `mvl-<uid>|<trigger>@<time>`. Neither ever parses as a UUID,
 * so the clearing pass that looks up alert ids leaves both alone.
 */
object ReminderName {
    const val SERVER_PREFIX = "mvr-"
    const val LOCAL_PREFIX = "mvl-"

    private val stamp = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    /** A notification or an alarm this phone's reminder code owns. */
    fun isOwn(name: String): Boolean = name.startsWith(SERVER_PREFIX) || name.startsWith(LOCAL_PREFIX)

    /** The part before `@`: the same reminder at any time, which stays when the event moves. */
    fun key(name: String): String? = name.lastIndexOf('@').takeIf { it >= 0 }?.let { name.substring(0, it) }

    /** The firing the name carries after `@`. */
    fun firesAt(name: String): Instant? {
        val at = name.lastIndexOf('@').takeIf { it >= 0 } ?: return null
        return runCatching { Instant.from(stamp.parse(name.substring(at + 1))) }.getOrNull()
    }

    /** The uid in a phone-made name. */
    fun localUid(name: String): String? {
        if (!name.startsWith(LOCAL_PREFIX)) return null
        val bar = name.indexOf('|').takeIf { it >= 0 } ?: return null
        return name.substring(LOCAL_PREFIX.length, bar)
    }

    fun stamp(instant: Instant): String = stamp.format(instant)
}

/** One reminder that has shown on this phone, by its alarm or by the push, kept until a day after its time. */
@Serializable
data class ShownReminder(
    val name: String,
    @SerialName("fires_at_ms") val firesAtMs: Long,
    val uid: String? = null,
) {
    val firesAt: Instant get() = Instant.ofEpochMilli(firesAtMs)

    /** This entry stands for the firing of [name] at [firesAt], or for the phone's own name of it. */
    fun covers(
        name: String,
        uid: String?,
        firesAt: Instant,
    ): Boolean = this.name == name || (uid != null && this.uid == uid && this.firesAtMs == firesAt.toEpochMilli())

    companion object {
        /** How long a shown reminder is remembered: past the push's longest life, which is an hour. */
        const val KEPT_MS = 24L * 3600 * 1000

        /** [list] with [entry] added and every entry older than a day dropped. */
        fun recorded(
            list: List<ShownReminder>,
            entry: ShownReminder,
            now: Instant,
        ): List<ShownReminder> = pruned(list.filter { it.name != entry.name } + entry, now)

        fun pruned(
            list: List<ShownReminder>,
            now: Instant,
        ): List<ShownReminder> = list.filter { it.firesAtMs + KEPT_MS > now.toEpochMilli() }.sortedBy { it.firesAtMs }
    }
}

/**
 * One reminder is one notification, whether the phone's own alarm or the server's push got there first.
 * The phone keeps a list of the reminders that have shown here, written when an alarm or a push posts one,
 * never when an alarm is set: a copy taken back before its time was never shown, so the push for it shows.
 */
object ReminderArrival {
    data class Decision(
        /** Show the push as the reminder; false when this phone has shown it already, by its own alarm. */
        val post: Boolean,
        /**
         * Alarms not to fire: this reminder at another time (the event moved), every phone-made copy of the
         * event now that the server named its reminders, and, when the push shows, this firing's own alarm.
         */
        val cancel: List<String>,
    )

    /**
     * What a push for reminder [reminderId] (of event [uid], firing at [firesAt]) does, given the reminders
     * that have [shown] and the alarms [pending].
     */
    fun decide(
        reminderId: String,
        uid: String?,
        firesAt: Instant,
        shown: List<ShownReminder>,
        pending: Set<String>,
    ): Decision {
        val key = ReminderName.key(reminderId) ?: reminderId
        val localPrefix = uid?.let { "${ReminderName.LOCAL_PREFIX}$it|" }
        val cancel =
            pending
                .filter { name ->
                    (name.startsWith("$key@") && name != reminderId) ||
                        (localPrefix != null && name.startsWith(localPrefix))
                }.toSortedSet()
        if (shown.any { it.covers(reminderId, uid, firesAt) }) return Decision(post = false, cancel = cancel.toList())
        if (reminderId in pending) cancel += reminderId
        return Decision(post = true, cancel = cancel.toList())
    }

    /**
     * Whether an alarm that fired for [reminder] posts its notification: not when the push or an alarm already
     * showed that firing. A snoozed reminder is the person's own request and always shows.
     */
    fun alarmPosts(
        reminder: LocalReminder,
        shown: List<ShownReminder>,
    ): Boolean {
        if (reminder.snoozed) return true
        val firesAt = reminder.reminderFiresAt ?: return true
        return shown.none { it.covers(reminder.identifier, reminder.uid, firesAt) }
    }
}
