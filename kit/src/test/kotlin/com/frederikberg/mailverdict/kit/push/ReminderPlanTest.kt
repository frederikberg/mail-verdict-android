package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.HeldChange
import com.frederikberg.mailverdict.kit.calendar.QueuedCreate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** One event instance as the events route returns it, with only what the reminder code reads set. */
internal fun event(
    objectId: String = UUID.randomUUID().toString(),
    recurrenceId: String? = null,
    uid: String = "uid-1",
    summary: String = "Dentist",
    start: String,
    end: String,
    allDay: Boolean = false,
    location: String? = null,
    url: String? = null,
    reminders: List<EventReminder>,
    reminds: Boolean = true,
    heldChange: HeldChange? = null,
) = EventInstanceOut(
    objectId = objectId,
    recurrenceId = recurrenceId,
    calendarId = "c1",
    uid = uid,
    summary = summary,
    dtstart = start,
    dtend = end,
    allDay = allDay,
    location = location,
    status = "confirmed",
    sequence = 0,
    isRecurring = false,
    isException = false,
    pending = false,
    readOnly = false,
    reminders = reminders,
    transparency = "opaque",
    url = url,
    reminds = reminds,
    heldChange = heldChange,
)

internal fun reminder(
    id: String,
    firesAt: String,
    offset: Int = -15,
) = EventReminder(offsetMinutes = offset, id = id, firesAt = firesAt)

/** A reminder id of the server's shape at [time], under one key. */
internal fun rid(
    key: String,
    time: String,
) = "mvr-$key@${ReminderName.stamp(instant(time))}"

internal fun queued(
    uid: String,
    summary: String,
    start: String,
    end: String,
    allDay: Boolean = false,
    offsets: List<Int> = listOf(-15),
    queuedAt: Instant,
) = QueuedCreate(
    EventCreateRequest(
        calendarId = "c1",
        summary = summary,
        dtstart = start,
        dtend = end,
        uid = uid,
        allDay = allDay,
        reminders = offsets.map { EventReminder(offsetMinutes = it) },
    ),
    queuedAt.toEpochMilli(),
)

/** One reminder, one notification: the phone's own alarm and the server's push, in either order. */
class ReminderOneNotificationTest {
    private fun dentist(payload: PushPayload) =
        event(
            objectId = payload.objectId!!,
            uid = payload.uid!!,
            summary = payload.title!!,
            start = "2026-12-21T14:00:00Z",
            end = "2026-12-21T14:45:00Z",
            location = "Praxis Dr. Weber, Theaterstr. 12",
            url = "https://meet.google.com/abc-defg-hij",
            reminders = listOf(reminder(payload.reminderId!!, "2026-12-21T13:45:00Z")),
        )

    @Test
    fun theOwnCopyAndThePushAreOneNotificationUnderTheServersId() {
        val payload = openVector("push_envelope_reminder_v1").toPayload()
        val own =
            ReminderPlan
                .wanted(
                    listOf(dentist(payload)),
                    emptyList(),
                    instant("2026-12-21T12:00:00Z"),
                    CLOCK_24,
                ).first()
        // Same name, same words, same buttons: the phone never names a server's reminder itself.
        assertEquals(payload.reminderId, own.identifier)
        val pushed = payload.reminderFacts!!
        assertEquals(pushed.title, own.title)
        assertEquals(pushed.body(own.deliverAt, CLOCK_24), own.body)
        assertEquals(pushed.action, own.action)
        // Android's alarm fires at the reminder's time itself.
        assertEquals(instant("2026-12-21T13:45:00Z"), own.deliverAt)
        assertNull("the server's clearing looks for an alert id", own.extras[CalendarPushKeys.ALERT_ID])
        assertNull("nor a UUID", runCatching { UUID.fromString(own.identifier) }.getOrNull())

        // The push comes first: its alarm must not follow it.
        val first =
            ReminderArrival.decide(
                own.identifier,
                payload.uid,
                pushed.firesAt,
                emptyList(),
                setOf(own.identifier),
            )
        assertTrue(first.post)
        assertEquals(listOf(own.identifier), first.cancel)

        // The alarm fired first, without reception: the push arriving later posts nothing.
        val shown = listOf(ShownReminder(own.identifier, pushed.firesAt.toEpochMilli(), payload.uid))
        val late = ReminderArrival.decide(own.identifier, payload.uid, pushed.firesAt, shown, emptySet())
        assertFalse(late.post)
        assertTrue(late.cancel.isEmpty())
        // And the push that showed first keeps the alarm, should it still fire, from posting.
        assertFalse(ReminderArrival.alarmPosts(own, shown))
        assertTrue(ReminderArrival.alarmPosts(own, emptyList()))
    }

    @Test
    fun aPushForAMovedReminderTakesBackTheAlarmAtTheOldTime() {
        val old = rid("k1", "2026-12-21T13:45:00Z")
        val new = rid("k1", "2026-12-21T15:45:00Z")
        val other = rid("k2", "2026-12-21T15:45:00Z")
        val decision = ReminderArrival.decide(new, "u", instant("2026-12-21T15:45:00Z"), emptyList(), setOf(old, other))
        assertEquals(listOf(old), decision.cancel)
        assertTrue(decision.post)
    }

    @Test
    fun aPushForAnEventMadeOfflineTakesBackThePhonesOwnNames() {
        val local = "mvl-u-9|o-15@20261222T111500Z"
        val server = rid("k9", "2026-12-22T11:15:00Z")
        // The phone's own copy fired while offline; the server's push for the same firing follows.
        val shown = listOf(ShownReminder(local, instant("2026-12-22T11:15:00Z").toEpochMilli(), "u-9"))
        val decision = ReminderArrival.decide(server, "u-9", instant("2026-12-22T11:15:00Z"), shown, emptySet())
        assertFalse(decision.post)
        // Not shown yet: the push shows, and the phone-made alarm goes.
        val pending = ReminderArrival.decide(server, "u-9", instant("2026-12-22T11:15:00Z"), emptyList(), setOf(local))
        assertTrue(pending.post)
        assertEquals(listOf(local), pending.cancel)
    }
}

class ReminderWindowTest {
    private val now = instant("2026-12-21T12:00:00Z")

    @Test
    fun onlyRemindingOccurrencesWithinTheNextTwoDaysAndNotYetDue() {
        val events =
            listOf(
                event(
                    start = "2026-12-21T14:00:00Z",
                    end = "2026-12-21T15:00:00Z",
                    reminders = listOf(reminder(rid("a", "2026-12-21T13:45:00Z"), "2026-12-21T13:45:00Z")),
                ),
                // Already due: the push, or the alarm set since, covers it.
                event(
                    start = "2026-12-21T12:10:00Z",
                    end = "2026-12-21T13:00:00Z",
                    reminders = listOf(reminder(rid("b", "2026-12-21T11:55:00Z"), "2026-12-21T11:55:00Z")),
                ),
                // Beyond the window.
                event(
                    start = "2026-12-24T14:00:00Z",
                    end = "2026-12-24T15:00:00Z",
                    reminders = listOf(reminder(rid("c", "2026-12-23T12:00:01Z"), "2026-12-23T12:00:01Z")),
                ),
                // Cancelled, declined or from a switched-off calendar: the server says it does not remind.
                event(
                    start = "2026-12-21T16:00:00Z",
                    end = "2026-12-21T17:00:00Z",
                    reminders = listOf(reminder(rid("d", "2026-12-21T15:45:00Z"), "2026-12-21T15:45:00Z")),
                    reminds = false,
                ),
                // A series' master read whole: the server gives it no id, and the phone invents none.
                event(
                    start = "2026-12-21T18:00:00Z",
                    end = "2026-12-21T19:00:00Z",
                    reminders = listOf(EventReminder(offsetMinutes = -15)),
                ),
            )
        val wanted = ReminderPlan.wanted(events, emptyList(), now, CLOCK_24)
        assertEquals(listOf(rid("a", "2026-12-21T13:45:00Z")), wanted.map { it.identifier })
    }

    @Test
    fun theNearestFortyAreKept() {
        val events =
            (1..45).map { index ->
                val fires = now.plusSeconds(index * 600L)
                event(
                    start = fires.plusSeconds(900).toString(),
                    end = fires.plusSeconds(3600).toString(),
                    reminders = listOf(reminder(rid("k$index", fires.toString()), fires.toString())),
                )
            }
        val wanted = ReminderPlan.wanted(events.shuffled(), emptyList(), now, CLOCK_24)
        assertEquals(40, wanted.size)
        assertEquals(rid("k1", now.plusSeconds(600).toString()), wanted.first().identifier)
        assertEquals(rid("k40", now.plusSeconds(24_000).toString()), wanted.last().identifier)
    }

    @Test
    fun aMovedEventsCopyFollowsItAndACancelledOnesGoes() {
        val old = rid("moved", "2026-12-21T13:45:00Z")
        val new = rid("moved", "2026-12-21T15:45:00Z")
        val gone = rid("gone", "2026-12-21T14:45:00Z")
        val kept = rid("kept", "2026-12-21T16:45:00Z")
        val events =
            listOf(
                event(
                    start = "2026-12-21T16:00:00Z",
                    end = "2026-12-21T17:00:00Z",
                    reminders = listOf(reminder(new, "2026-12-21T15:45:00Z")),
                ),
                event(
                    start = "2026-12-21T17:00:00Z",
                    end = "2026-12-21T18:00:00Z",
                    reminders = listOf(reminder(kept, "2026-12-21T16:45:00Z")),
                ),
                event(
                    start = "2026-12-21T15:00:00Z",
                    end = "2026-12-21T16:00:00Z",
                    reminders = listOf(reminder(gone, "2026-12-21T14:45:00Z")),
                    reminds = false,
                ),
            )
        val wanted = ReminderPlan.wanted(events, emptyList(), now, CLOCK_24)
        val known = ReminderPlan.known(events, emptyList(), BERLIN)
        val changes = ReminderPlan.changes(listOf(old, gone, kept), wanted, known, emptySet(), emptyList(), true, now)
        assertEquals(listOf(new), changes.add.map { it.identifier })
        assertEquals(listOf(gone, old).sorted(), changes.remove)

        // With part of the window not on the phone, only what is known to be wrong goes.
        val partial = ReminderPlan.changes(listOf(old, gone, kept), wanted, known, emptySet(), emptyList(), false, now)
        assertEquals(listOf(old), partial.remove)
    }

    @Test
    fun anAlarmWhoseTimeHasComeStaysUntilItShowsUnlessItsReminderIsGone() {
        val due = rid("due", "2026-12-21T11:59:40Z")
        val stale = rid("stale", "2026-12-21T11:59:40Z")
        val events =
            listOf(
                event(
                    start = "2026-12-21T12:14:40Z",
                    end = "2026-12-21T13:00:00Z",
                    reminders = listOf(reminder(due, "2026-12-21T11:59:40Z")),
                ),
            )
        val changes =
            ReminderPlan.changes(
                listOf(due, stale),
                emptyList(),
                ReminderPlan.known(events, emptyList(), BERLIN),
                emptySet(),
                emptyList(),
                true,
                now,
            )
        assertEquals(listOf(stale), changes.remove)
    }

    @Test
    fun anEventMadeOfflineRemindsUnderThePhonesNamesUntilTheServerNamesThem() {
        val entry =
            queued(
                "6f1c0c1e-9d0b-4f3a-8a53-2b7e5a1d9c40",
                "Call the landlord",
                "2026-12-22T11:30:00Z",
                "2026-12-22T12:00:00Z",
                queuedAt = now,
            )
        val wanted = ReminderPlan.wanted(emptyList(), listOf(entry), now, CLOCK_24)
        assertEquals(
            listOf("mvl-6f1c0c1e-9d0b-4f3a-8a53-2b7e5a1d9c40|o-15@20261222T111500Z"),
            wanted.map { it.identifier },
        )

        // Sent: the server's copy carries its own ids, the phone's names are taken back.
        val saved =
            event(
                uid = entry.uid,
                summary = "Call the landlord",
                start = "2026-12-22T11:30:00Z",
                end = "2026-12-22T12:00:00Z",
                reminders = listOf(reminder(rid("srv", "2026-12-22T11:15:00Z"), "2026-12-22T11:15:00Z")),
            )
        val after = ReminderPlan.wanted(listOf(saved), emptyList(), now, CLOCK_24)
        val changes =
            ReminderPlan.changes(
                wanted.map { it.identifier },
                after,
                ReminderPlan.known(listOf(saved), emptyList(), BERLIN),
                emptySet(),
                emptyList(),
                false,
                now,
            )
        assertEquals(wanted.map { it.identifier }, changes.remove)
        assertEquals(listOf(rid("srv", "2026-12-22T11:15:00Z")), changes.add.map { it.identifier })
    }

    @Test
    fun anAllDayEventMadeOfflineRemindsAtItsDaysWallClockHere() {
        // 09:00 on 29 March 2026 in Berlin, the night the clocks go forward: 07:00 UTC.
        val entry =
            queued(
                "u",
                "Garden",
                "2026-03-29T00:00:00Z",
                "2026-03-30T00:00:00Z",
                allDay = true,
                offsets = listOf(540),
                queuedAt = instant("2026-03-28T08:00:00Z"),
            )
        val wanted = ReminderPlan.wanted(emptyList(), listOf(entry), instant("2026-03-28T08:00:00Z"), CLOCK_24)
        assertEquals(listOf("mvl-u|o540@20260329T070000Z"), wanted.map { it.identifier })
    }

    @Test
    fun ownNotificationsOnScreenGoOnceTheirEventEnded() {
        val delivered =
            listOf(
                ShownNotification("mvr-a@20261221T090000Z", mapOf(CalendarPushKeys.END to "2026-12-21T11:00:00Z")),
                ShownNotification("mvr-b@20261221T110000Z", mapOf(CalendarPushKeys.END to "2026-12-21T13:00:00Z")),
                // An invitation's is the server's to withdraw.
                ShownNotification(
                    "5c9e2b71-0a3d-4f8e-b6c1-7d2e4f6a8b90",
                    mapOf(
                        CalendarPushKeys.END to "2026-12-21T11:00:00Z",
                    ),
                ),
            )
        assertEquals(listOf("mvr-a@20261221T090000Z"), ReminderPlan.ended(delivered, now))
    }

    @Test
    fun remindInTenMinutesReplacesTheNotificationItCameFrom() {
        val facts = openVector("push_envelope_reminder_v1").toPayload().reminderFacts!!
        val again =
            ReminderPlan.snooze(
                ReminderFacts.fromExtras(facts.extras)!!,
                instant("2026-12-21T13:55:00Z"),
                CLOCK_24,
            )
        assertEquals(facts.reminderId, again.identifier)
        assertEquals(instant("2026-12-21T14:05:00Z"), again.deliverAt)
        println("BANNER | ${again.title} | ${again.body}")
        assertEquals("Started 15:00 · Praxis Dr. Weber, Theaterstr. 12", again.body)
        assertTrue(again.snoozed)
        assertNull(again.extras[CalendarPushKeys.ALERT_ID])
    }
}

/** The organizer's change or cancellation by mail that waits to be applied. */
class HeldByMailReminderTest {
    private val now = instant("2026-12-21T12:00:00Z")
    private val firing = rid("held", "2026-12-21T13:45:00Z")

    private fun lunch(
        held: HeldChange?,
        reminds: Boolean,
    ) = event(
        summary = "Team lunch",
        start = "2026-12-21T14:00:00Z",
        end = "2026-12-21T14:45:00Z",
        location = "Mensa",
        reminders = listOf(reminder(firing, "2026-12-21T13:45:00Z")),
        reminds = reminds,
        heldChange = held,
    )

    /** The phone's own copy, the push and a snooze of either end the way the server's text does. */
    @Test
    fun aHeldChangeRemindsAtTheStoredTimeAndSaysTheChangeIsNotAccepted() {
        val own = ReminderPlan.wanted(listOf(lunch(HeldChange.Change, true)), emptyList(), now, CLOCK_24).first()
        assertEquals(instant("2026-12-21T13:45:00Z"), own.deliverAt)
        assertEquals("15:00 – 15:45 · Mensa · the organizer sent a change you have not accepted", own.body)

        val pushed =
            NativeAlert
                .parse(
                    """{"v":1,"alert_id":"a1","kind":"reminder","title":"Team lunch","badge":0,"reminder_id":"$firing",
                    |"fires_at":"2026-12-21T13:45:00Z","start":"2026-12-21T14:00:00Z","end":"2026-12-21T14:45:00Z",
                    |"all_day":false,"place":"Mensa","held_change":"change"}
                    """.trimMargin().toByteArray(),
                ).toPayload()
                .reminderFacts!!
        assertEquals("the push and the own copy read alike", own.body, pushed.body(own.deliverAt, CLOCK_24))

        val again =
            ReminderPlan.snooze(
                ReminderFacts.fromExtras(pushed.extras)!!,
                instant("2026-12-21T13:46:00Z"),
                CLOCK_24,
            )
        assertTrue(again.body, again.body.endsWith(" · the organizer sent a change you have not accepted"))

        val plain = ReminderPlan.wanted(listOf(lunch(null, true)), emptyList(), now, CLOCK_24).first()
        assertEquals("15:00 – 15:45 · Mensa", plain.body)
    }

    /** The server answers `reminds` false for an occurrence whose cancellation by mail is held: no alarm, and one set already goes. */
    @Test
    fun aHeldCancellationIsNotScheduledAndASetAlarmIsTakenBack() {
        val events = listOf(lunch(HeldChange.Cancellation, false))
        val wanted = ReminderPlan.wanted(events, emptyList(), now, CLOCK_24)
        assertTrue(wanted.isEmpty())
        val changes =
            ReminderPlan.changes(
                listOf(firing),
                wanted,
                ReminderPlan.known(events, emptyList(), BERLIN),
                emptySet(),
                emptyList(),
                true,
                now,
            )
        assertEquals(listOf(firing), changes.remove)
    }
}

class ReminderSchedulerTest {
    private val now = instant("2026-12-21T12:00:00Z")
    private val name = rid("a", "2026-12-21T13:45:00Z")

    private fun make(
        center: InMemoryReminderCenter,
        at: Instant = now,
    ) = ReminderScheduler(center, clock = { CLOCK_24 }, now = { at })

    private fun dentist(
        objectId: String = "0f2b8c1e-5d4a-4e6f-9a7b-0c1d2e3f4a5b",
        reminds: Boolean = true,
    ) = event(
        objectId = objectId,
        start = "2026-12-21T14:00:00Z",
        end = "2026-12-21T15:00:00Z",
        reminders = listOf(reminder(name, "2026-12-21T13:45:00Z")),
        reminds = reminds,
    )

    private fun input(
        events: List<EventInstanceOut> = listOf(dentist()),
        queue: List<QueuedCreate> = emptyList(),
        windowIsKnown: Boolean = true,
        remindersOn: Boolean = true,
        mayNotify: Boolean = true,
    ) = ReminderScheduler.Input(events, queue, windowIsKnown, remindersOn, mayNotify)

    private val facts get() = ReminderPlan.reminders(dentist()).single()

    @Test
    fun aPhoneThatSaidYesGetsItsAlarms() =
        runBlocking {
            val center = InMemoryReminderCenter()
            make(center).rebuild(input())
            assertEquals(listOf(name), center.alarms.keys.toList())
            // Nothing has shown: the list is written when a reminder shows, never when it is set.
            assertTrue(center.shownList.isEmpty())
        }

    /** Deleted on the web after its reminder showed here: the next read of the window takes the notification back. */
    @Test
    fun aShownReminderOfAnEventDeletedElsewhereGoesAtTheNextRead() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val at = instant("2026-12-21T13:50:00Z")
            center.onScreen += ShownNotification(name, emptyMap())
            make(center, at).rebuild(input())
            assertEquals("still in the calendar: it stays", listOf(name), center.onScreen.map { it.tag })

            // Moved later on the web: the same reminder at another time, still the event's.
            make(center, at).rebuild(
                input(
                    events =
                        listOf(
                            dentist().copy(
                                reminders = listOf(reminder(rid("a", "2026-12-21T14:45:00Z"), "2026-12-21T14:45:00Z")),
                            ),
                        ),
                ),
            )
            assertEquals("a moved event's reminder stays", listOf(name), center.onScreen.map { it.tag })

            make(center, at).rebuild(input(events = emptyList(), windowIsKnown = false))
            assertEquals("a read that does not hold the window decides nothing", 1, center.onScreen.size)

            make(center, at).rebuild(input(events = emptyList()))
            assertTrue("gone from the calendar: taken back", center.onScreen.isEmpty())
        }

    @Test
    fun aPhoneThatNeverSaidYesOrMayNotNotifySchedulesNothing() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            scheduler.rebuild(input(remindersOn = false))
            assertTrue(center.alarms.isEmpty())
            scheduler.rebuild(input(mayNotify = false))
            assertTrue(center.alarms.isEmpty())
        }

    @Test
    fun turningRemindersOffOrSigningOutTakesEveryOwnAlarmBack() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            scheduler.rebuild(input())
            scheduler.rebuild(input(remindersOn = false))
            assertTrue(center.alarms.isEmpty())

            scheduler.rebuild(input())
            center.onScreen += ShownNotification(rid("x", "2026-12-21T09:00:00Z"), emptyMap())
            center.shownList =
                listOf(ShownReminder(rid("x", "2026-12-21T09:00:00Z"), instant("2026-12-21T09:00:00Z").toEpochMilli()))
            scheduler.rebuild(null)
            assertTrue(center.alarms.isEmpty())
            assertTrue(center.onScreen.isEmpty())
            assertTrue(center.shownList.isEmpty())
        }

    /** Declined on this phone, accepted again on the web while it slept: the server's push is the reminder, with its sound. */
    @Test
    fun anAlarmTakenBackBeforeItFiredLeavesThePushToShowInEveryWindow() =
        runBlocking {
            for (windowIsKnown in listOf(true, false)) {
                val center = InMemoryReminderCenter()
                val scheduler = make(center)
                scheduler.rebuild(input(windowIsKnown = windowIsKnown))
                assertEquals(listOf(name), center.alarms.keys.toList())
                scheduler.rebuild(input(events = listOf(dentist(reminds = false)), windowIsKnown = windowIsKnown))
                assertTrue("window known: $windowIsKnown", center.alarms.isEmpty())
                assertTrue(
                    "window known: $windowIsKnown",
                    make(center, instant("2026-12-21T13:45:05Z")).pushArrived(facts),
                )
            }
        }

    @Test
    fun anAlarmTakenBackWhileThePhoneMayNotNotifyLeavesThePushToShow() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            scheduler.rebuild(input())
            scheduler.rebuild(input(mayNotify = false))
            assertTrue(center.alarms.isEmpty())
            assertTrue(make(center).pushArrived(facts))
        }

    /** The alarm went off without reception; the push that follows, after any rebuild, posts nothing. */
    @Test
    fun anAlarmThatPostedKeepsALatePushSilentAfterAnyRebuild() =
        runBlocking {
            val center = InMemoryReminderCenter()
            make(center).rebuild(input())
            val fired = make(center, instant("2026-12-21T13:45:00Z")).alarmFired(name)
            assertEquals(name, fired?.identifier)
            assertTrue(center.alarms.isEmpty())
            val later = make(center, instant("2026-12-21T13:50:00Z"))
            later.rebuild(input(events = listOf(dentist(reminds = false))))
            assertFalse(later.pushArrived(facts))
            later.rebuild(input(remindersOn = false))
            assertFalse(later.pushArrived(facts))
        }

    /** The push showed first, before the reminder's time on this phone's clock: no rebuild sets its alarm again, and an alarm left posts nothing. */
    @Test
    fun aPushThatShowedIsNotFollowedByTheOwnCopy() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            scheduler.rebuild(input(windowIsKnown = false))
            assertTrue(make(center, instant("2026-12-21T11:59:58Z")).pushArrived(facts))
            assertTrue(center.alarms.isEmpty())
            for (windowIsKnown in listOf(true, false)) {
                scheduler.rebuild(input(windowIsKnown = windowIsKnown))
                assertTrue("window known: $windowIsKnown", center.alarms.isEmpty())
            }
            center.add(ReminderPlan.local(facts, CLOCK_24))
            assertNull(make(center, instant("2026-12-21T13:45:00Z")).alarmFired(name))
        }

    @Test
    fun anAlarmOfAnOccurrenceThePhoneHoldsGoesWhenItStopsRemindingWhateverTheWindow() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            val other =
                event(
                    start = "2026-12-21T17:00:00Z",
                    end = "2026-12-21T18:00:00Z",
                    reminders = listOf(reminder(rid("b", "2026-12-21T16:45:00Z"), "2026-12-21T16:45:00Z")),
                )
            scheduler.rebuild(input(events = listOf(dentist(), other), windowIsKnown = false))
            // The reminder removed from the event, in a month the phone holds; the other event's month is no
            // longer on the phone, so its alarm is not known wrong and stays.
            val withoutReminder =
                event(
                    objectId = dentist().objectId,
                    start = "2026-12-21T14:00:00Z",
                    end = "2026-12-21T15:00:00Z",
                    reminders = emptyList(),
                )
            scheduler.rebuild(input(events = listOf(withoutReminder), windowIsKnown = false))
            assertEquals(listOf(rid("b", "2026-12-21T16:45:00Z")), center.alarms.keys.toList())
        }

    @Test
    fun theQueuesNoticeFollowsTheQueueAndSoundsOnce() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            val entry =
                queued(
                    "u",
                    "Call the landlord",
                    "2026-12-22T11:30:00Z",
                    "2026-12-22T12:00:00Z",
                    queuedAt = instant("2026-12-21T10:00:00Z"),
                )
            scheduler.rebuild(input(events = emptyList(), queue = listOf(entry), remindersOn = false))
            val notice = center.alarms[ReminderPlan.QUEUE_NOTICE]!!
            assertEquals(instant("2026-12-21T14:00:00Z"), notice.deliverAt)
            assertEquals("2026-12-22", notice.extras[CalendarPushKeys.DAY])
            // Reminders off: no background refresh sends it, opening the app does.
            assertTrue(notice.body, notice.body.endsWith("Open MailVerdict to send it."))

            // It shows and is swiped away: the next rebuild does not set it again while its words are the same.
            assertEquals(
                notice.title,
                make(center, instant("2026-12-21T14:00:00Z")).alarmFired(ReminderPlan.QUEUE_NOTICE)?.title,
            )
            make(
                center,
                instant("2026-12-21T14:30:00Z"),
            ).rebuild(input(events = emptyList(), queue = listOf(entry), remindersOn = false))
            assertNull(center.alarms[ReminderPlan.QUEUE_NOTICE])

            scheduler.rebuild(input(events = emptyList(), queue = emptyList(), remindersOn = false))
            assertNull(center.alarms[ReminderPlan.QUEUE_NOTICE])
        }

    @Test
    fun aReminderTheServerWithdrewLeavesNeitherAlarmNorNotification() =
        runBlocking {
            val center = InMemoryReminderCenter()
            val scheduler = make(center)
            scheduler.rebuild(input())
            center.onScreen += ShownNotification(name, emptyMap())
            scheduler.withdraw(name)
            assertTrue(center.alarms.isEmpty())
            assertTrue(center.onScreen.isEmpty())
        }
}
