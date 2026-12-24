package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.calendar.QueuedCreate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * What the scheduler needs of the phone: the alarms it set (Android cannot list them, so the phone keeps
 * them), the reminder notifications on screen and the list of reminders that have shown. The app's is
 * `AlarmManager` and the notification manager; tests use a fake.
 */
interface ReminderCenter {
    /** Every alarm set, as it was set. */
    fun pending(): List<LocalReminder>

    fun add(reminder: LocalReminder)

    fun removePending(identifiers: Collection<String>)

    /** The reminder notifications and the queue's notice on screen. */
    fun delivered(): List<ShownNotification>

    fun removeDelivered(identifiers: Collection<String>)

    fun shown(): List<ShownReminder>

    fun saveShown(entries: List<ShownReminder>)
}

/** Keeps the phone's own reminder alarms equal to the reminders wanted now. One rebuild at a time. */
class ReminderScheduler(
    private val center: ReminderCenter,
    private val clock: () -> PushBannerClock,
    private val now: () -> Instant = Instant::now,
) {
    /** What a rebuild works from: the calendar as the phone holds it, and what the phone may show. */
    data class Input(
        val events: List<EventInstanceOut>,
        val queue: List<QueuedCreate>,
        /** Every day the window's reminders can belong to is on the phone. */
        val windowIsKnown: Boolean,
        val remindersOn: Boolean,
        /** The system lets the app post notifications. */
        val mayNotify: Boolean,
    )

    private val lock = Mutex()

    /** Rebuilds from [input]; null takes back everything the phone set (the calendar does not show, or the person signed out). */
    suspend fun rebuild(input: Input?) = lock.withLock { apply(input) }

    private fun apply(input: Input?) {
        val now = now()
        val clock = clock()
        val pending = center.pending()
        val own = pending.map { it.identifier }.filter(ReminderName::isOwn)
        val notice = pending.filter { it.isQueueNotice }.map { it.identifier }
        val delivered = center.delivered()

        if (input == null || !input.mayNotify) {
            center.removePending(own + notice)
            if (input == null) {
                center.removeDelivered(
                    delivered.map { it.tag }.filter { ReminderName.isOwn(it) || it == ReminderPlan.QUEUE_NOTICE },
                )
                center.saveShown(emptyList())
            }
            return
        }

        val shown = center.shown()
        val wanted =
            if (input.remindersOn) {
                ReminderPlan.wanted(input.events, input.queue, now, clock, shown.map { it.name }.toSet())
            } else {
                emptyList()
            }
        val changes =
            if (input.remindersOn) {
                ReminderPlan.changes(
                    pending = own,
                    wanted = wanted,
                    known = ReminderPlan.known(input.events, input.queue, clock.zone),
                    held = ReminderPlan.held(pending, input.events),
                    queue = input.queue,
                    windowIsKnown = input.windowIsKnown,
                    now = now,
                )
            } else {
                ReminderPlan.Changes(add = emptyList(), remove = own)
            }
        if (changes.remove.isNotEmpty()) center.removePending(changes.remove)
        changes.add.forEach(center::add)

        // The queue's notice follows the queue, whether or not reminders are on: it is about the person's own
        // events, not a reminder. One already set or on screen with the same words is left as it is, so a
        // rebuild never sounds it again.
        // With reminders on the calendar's background refresh sends the queue itself (the app's job, every few
        // hours with a connection).
        val wantedNotice = ReminderPlan.queueNotice(input.queue, now, clock.zone, sentInBackground = input.remindersOn)
        val noticeOnScreen = delivered.firstOrNull { it.tag == ReminderPlan.QUEUE_NOTICE }
        if (wantedNotice == null) {
            if (notice.isNotEmpty()) center.removePending(notice)
            if (noticeOnScreen != null) center.removeDelivered(listOf(ReminderPlan.QUEUE_NOTICE))
        } else {
            val words = wantedNotice.title + "\n" + wantedNotice.body
            val set = pending.firstOrNull { it.isQueueNotice }?.extras?.get(NOTICE_WORDS)
            val shownBefore = shown.any { it.name == noticeName(words) }
            if (set != words && noticeOnScreen?.extras?.get(NOTICE_WORDS) != words && !shownBefore) {
                center.add(wantedNotice.copy(extras = wantedNotice.extras + (NOTICE_WORDS to words)))
            }
        }

        val known = ReminderPlan.known(input.events, input.queue, clock.zone)
        val ended = ReminderPlan.ended(delivered, now) + ReminderPlan.gone(delivered, known, input.windowIsKnown)
        if (ended.isNotEmpty()) center.removeDelivered(ended.distinct())
        center.saveShown(ShownReminder.pruned(shown, now))
    }

    /**
     * An alarm fired for [identifier]: what to post, or null when there is nothing to (the alarm was taken back
     * meanwhile, or the push or another alarm showed that firing already). What it posts is recorded as shown,
     * and is no longer set.
     */
    suspend fun alarmFired(identifier: String): LocalReminder? =
        lock.withLock {
            val reminder = center.pending().firstOrNull { it.identifier == identifier } ?: return@withLock null
            center.removePending(listOf(identifier))
            val shown = center.shown()
            if (!ReminderArrival.alarmPosts(reminder, shown)) return@withLock null
            val now = now()
            val entry =
                if (reminder.isQueueNotice) {
                    ShownReminder(noticeName(reminder.extras[NOTICE_WORDS].orEmpty()), now.toEpochMilli())
                } else {
                    ShownReminder(identifier, (reminder.reminderFiresAt ?: now).toEpochMilli(), reminder.uid)
                }
            center.saveShown(ShownReminder.recorded(shown, entry, now))
            reminder
        }

    /**
     * A reminder's push arrived for [facts]: whether to show it, after taking back the alarms it replaces. A
     * push that shows is recorded as shown, so its alarm, should it still fire, posts nothing.
     */
    suspend fun pushArrived(facts: ReminderFacts): Boolean =
        lock.withLock {
            val shown = center.shown()
            val decision =
                ReminderArrival.decide(
                    facts.reminderId,
                    facts.uid,
                    facts.firesAt,
                    shown,
                    center.pending().map { it.identifier }.toSet(),
                )
            if (decision.cancel.isNotEmpty()) center.removePending(decision.cancel)
            if (decision.post) {
                val entry = ShownReminder(facts.reminderId, facts.firesAt.toEpochMilli(), facts.uid)
                center.saveShown(ShownReminder.recorded(shown, entry, now()))
            }
            decision.post
        }

    /** A reminder the server dismissed elsewhere: its alarm and its notification go, whichever there is. */
    suspend fun withdraw(reminderId: String) =
        lock.withLock {
            center.removePending(listOf(reminderId))
            center.removeDelivered(listOf(reminderId))
        }

    /** Remind in 10 min, on the reminder a notification carries. */
    suspend fun snooze(extras: Map<String, String>) {
        val facts = ReminderFacts.fromExtras(extras) ?: return
        lock.withLock { center.add(ReminderPlan.snooze(facts, now(), clock())) }
    }

    private companion object {
        /** The queue notice's words, kept with it so a rebuild can tell whether the one set or shown says the same. */
        const val NOTICE_WORDS = "notice_words"

        /** The shown list's entry for a queue notice that said [words]: the same words do not sound twice. */
        fun noticeName(words: String) = "${ReminderPlan.QUEUE_NOTICE}|${words.hashCode()}"
    }
}

/**
 * Alarms and notifications kept in memory: what a fixture run schedules (so it never touches the phone's own
 * alarms), and the double the tests drive. [fire] is an alarm going off.
 */
class InMemoryReminderCenter : ReminderCenter {
    val alarms = linkedMapOf<String, LocalReminder>()
    val onScreen = mutableListOf<ShownNotification>()
    var shownList: List<ShownReminder> = emptyList()

    override fun pending(): List<LocalReminder> = alarms.values.toList()

    override fun add(reminder: LocalReminder) {
        alarms[reminder.identifier] = reminder
    }

    override fun removePending(identifiers: Collection<String>) {
        identifiers.forEach(alarms::remove)
    }

    override fun delivered(): List<ShownNotification> = onScreen.toList()

    override fun removeDelivered(identifiers: Collection<String>) {
        onScreen.removeAll { it.tag in identifiers }
    }

    override fun shown(): List<ShownReminder> = shownList

    override fun saveShown(entries: List<ShownReminder>) {
        shownList = entries
    }
}
