package com.frederikberg.mailverdict.push

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.fixtures.FixtureClock
import com.frederikberg.mailverdict.kit.push.NativeAlert
import com.frederikberg.mailverdict.kit.push.PushPayload
import com.frederikberg.mailverdict.kit.push.PushTarget
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone

/**
 * The calendar's notifications as the phone posts them, from the server's own sealed vectors, and the proof
 * that without the calendar every push is shown exactly as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CalendarNotifierTest {
    private val app = ApplicationProvider.getApplicationContext<MailVerdictApp>()
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val shown get() = shadowOf(manager).allNotifications

    /** The plaintext of the server's sealed test vector [name] (`kit`'s test resources hold the sealed files). */
    private fun vector(name: String): PushPayload =
        NativeAlert.parse(PLAINTEXTS.getValue(name).toByteArray()).toPayload()

    private val reminder get() = vector("push_envelope_reminder_v1")
    private val invitation get() = vector("push_envelope_invitation_v1")
    private val mail get() = vector("push_envelope_v1")

    /** A fixture run whose person said yes to reminders on this phone, as the server's sending assumes. */
    private fun calendarOn(clock: FixtureClock = FixtureClock()): Pair<AppGraph, PushNotifier> {
        val graph =
            AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = true, fixtureClock = clock)
        val settings =
            runBlocking {
                withTimeout(10_000) {
                    graph.calendarNotifications!!
                        .settings
                        .filterNotNull()
                        .first()
                }
            }
        runBlocking { settings.answer(remind = true) }
        return graph to PushNotifier(app) { graph.calendarNotifications }
    }

    /** The words are written in the phone's zone and clock; the vectors' times read 15:00 in Berlin on a 24-hour phone. */
    @Before
    fun berlinOnATwentyFourHourPhone() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
    }

    @After
    fun restoreZone() = TimeZone.setDefault(null)

    private fun Notification.title() = extras.getString(Notification.EXTRA_TITLE)

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun Notification.buttons() = actions?.map { it.title.toString() }.orEmpty()

    private fun tagOf(notification: Notification) =
        shadowOf(manager).activeNotifications.single { it.notification === notification }

    @Test
    fun aRemindersPushIsTheReminderUnderItsReminderIdWithItsButtons() {
        val (_, notifier) = calendarOn()
        notifier.show(reminder)

        val posted = shown.single()
        val active = tagOf(posted)
        assertEquals("mvr-dc1940549fe3a6590e14f85ab6b62b35@20261221T134500Z", active.tag)
        assertEquals(CalendarNotifier.REMINDER_ID, active.id)
        assertEquals(CalendarNotifier.REMINDERS_CHANNEL, posted.channelId)
        assertEquals("Dentist", posted.title())
        // Written for the moment it shows (a fixture run's clock, which stands on the day the test runs).
        assertTrue(posted.text(), posted.text()!!.endsWith(" · Praxis Dr. Weber, Theaterstr. 12"))
        assertEquals(listOf("Join", "Remind in 10 min"), posted.buttons())
        // The server's clearing still reaches it, by the alert id it carries.
        assertEquals(listOf("5c9e2b71-0a3d-4f8e-b6c1-7d2e4f6a8b90"), notifier.shownTags())

        // Its tap opens the event over the calendar on the event's day.
        val tap = shadowOf(posted.contentIntent).savedIntent
        assertEquals(
            PushTarget.CalendarEvent(
                EventKey("3f2b8c1e-5d4a-4e6f-9a7b-0c1d2e3f4a5b", null),
                LocalDate.of(2026, 12, 21),
            ),
            PushNotifier.targetOf(tap),
        )
    }

    /** A refused entry's alert names a day, not a message: the tap carries the link there. */
    @Test
    fun anAlertsLinkIsWhereItsTapLeads() {
        val (_, notifier) = calendarOn()
        notifier.show(PushPayload(title = "Not saved", url = "/calendar?view=day&date=2027-01-04", tag = "a9"))
        assertEquals(
            PushTarget.CalendarDay(LocalDate.of(2027, 1, 4)),
            PushNotifier.targetOf(shadowOf(shown.single().contentIntent).savedIntent),
        )
    }

    @Test
    fun theSamePushTwiceIsOneNotification() {
        val (_, notifier) = calendarOn()
        notifier.show(reminder)
        notifier.show(reminder)
        assertEquals(1, shown.size)
    }

    @Test
    fun aWithdrawnReminderGoesByItsReminderIdAndByItsAlertId() {
        val (_, notifier) = calendarOn()
        notifier.show(reminder)
        notifier.cancel("mvr-dc1940549fe3a6590e14f85ab6b62b35@20261221T134500Z")
        assertTrue(shown.isEmpty())

        val (_, again) = calendarOn()
        again.show(reminder)
        again.cancel("5c9e2b71-0a3d-4f8e-b6c1-7d2e4f6a8b90")
        assertTrue(shown.isEmpty())
    }

    @Test
    fun anInvitationStandsInForItsMailWithAcceptAndDecline() {
        // A few days before the event: its day is written without the year only within the same year.
        val (_, notifier) = calendarOn(FixtureClock(real = { Instant.parse("2026-12-18T09:00:00Z") }))
        notifier.show(invitation)

        val posted = shown.single()
        val active = tagOf(posted)
        assertEquals("8b3d5f7a-2c4e-4a6b-9d8f-0e1a2b3c4d5e", active.tag)
        assertEquals(1, active.id)
        assertEquals(CalendarNotifier.INVITATIONS_CHANNEL, posted.channelId)
        assertEquals("Mira Klein invited you", posted.title())
        assertEquals("Quarterly planning Q1 · Mon 21 Dec, 15:30 – 16:30 · overlaps Dentist", posted.text())
        // Accept and Decline open the page and send nothing; no Mark as read, which would answer nothing, and no
        // Open, which a tap on the notification already is.
        assertEquals(listOf("Accept", "Decline"), posted.buttons())
        val accept = PushNotifier.targetOf(shadowOf(posted.actions[0].actionIntent).savedIntent)
        assertEquals(
            PushTarget.CalendarEvent(
                EventKey("7d4e1f2a-9b3c-4d5e-8f6a-1b2c3d4e5f60", null),
                LocalDate.of(2026, 12, 21),
                "2e6f8a1c-4b3d-4e5f-9a7b-8c9d0e1f2a3b",
                answer = true,
            ),
            accept,
        )
        val decline = PushNotifier.targetOf(shadowOf(posted.actions[1].actionIntent).savedIntent)
        assertEquals(false, (decline as PushTarget.CalendarEvent).answer)
        val tap = PushNotifier.targetOf(shadowOf(posted.contentIntent).savedIntent) as PushTarget.CalendarEvent
        assertNull(tap.answer)
        // Read elsewhere, it goes like the mail alert it stands for.
        assertEquals(listOf("8b3d5f7a-2c4e-4a6b-9d8f-0e1a2b3c4d5e"), notifier.shownTags())
    }

    /**
     * A switch turned off on this phone is off at once, though the server, not told yet, still sends: a reminder
     * posts nothing, an invitation shows as the mail alert it stands in for.
     */
    @Test
    fun aSwitchTurnedOffHereIsOffAtOnceWhileTheServerStillSends() {
        val (graph, notifier) = calendarOn()
        val settings = graph.calendarNotifications!!.settings.value!!
        runBlocking {
            settings.setReminders(false)
            settings.setInvitations(false)
        }
        notifier.show(reminder)
        assertTrue(
            "no reminder posted: ${shown.map { it.title() }}",
            shown.none {
                it.channelId ==
                    CalendarNotifier.REMINDERS_CHANNEL
            },
        )
        notifier.show(invitation)
        assertTrue("no invitation notification", shown.none { it.channelId == CalendarNotifier.INVITATIONS_CHANNEL })
        assertEquals("the invitation's mail alert", 1, shown.size)
    }

    /** With the calendar switched off, a reminder or an invitation that reached the phone shows as any unknown alert did. */
    @Test
    fun withoutTheCalendarEveryPushShowsAsItAlwaysDid() {
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = false)
        assertNull(graph.calendarNotifications)
        val notifier = PushNotifier(app) { graph.calendarNotifications }
        notifier.show(reminder)
        val posted = shown.single()
        assertEquals("5c9e2b71-0a3d-4f8e-b6c1-7d2e4f6a8b90", tagOf(posted).tag)
        assertEquals(1, tagOf(posted).id)
        assertEquals("alerts-system", posted.channelId)
        assertEquals("Dentist", posted.title())
        assertEquals("Mon 21 Dec, 15:00 - 15:45 · Praxis Dr. Weber, Theaterstr. 12", posted.text())
        assertEquals(PushTarget.Alerts, PushNotifier.targetOf(shadowOf(posted.contentIntent).savedIntent))
    }

    /** A mail alert is the same notification whether or not the calendar shows: its channel, its id, its button, its tap. */
    @Test
    fun aMailAlertIsTheSameWithTheCalendarOnOrOff() {
        fun post(notifier: PushNotifier): Notification {
            manager.cancelAll()
            notifier.show(mail)
            return shown.single()
        }
        val off = post(PushNotifier(app))
        val offTag = tagOf(off).tag to tagOf(off).id
        val offTarget = PushNotifier.targetOf(shadowOf(off.contentIntent).savedIntent)
        val on = post(calendarOn().second)
        assertEquals(offTag, tagOf(on).tag to tagOf(on).id)
        assertEquals(off.channelId, on.channelId)
        assertEquals(off.title(), on.title())
        assertEquals(off.text(), on.text())
        assertEquals(off.buttons(), on.buttons())
        assertEquals(offTarget, PushNotifier.targetOf(shadowOf(on.contentIntent).savedIntent))
        assertEquals("alerts-mail", on.channelId)
        assertEquals(listOf("Mark as read"), on.buttons())
    }

    /**
     * The receivers and the job that carry reminders while the app is closed are declared off: a build that does
     * not show the calendar never turns them on, and only the calendar's notifications do.
     */
    @Test
    fun theReminderComponentsAreOffUntilTheCalendarsNotificationsTurnThemOn() {
        val packages = app.packageManager

        fun enabled(component: Class<*>): Boolean {
            val name = ComponentName(app, component)
            return when (packages.getComponentEnabledSetting(name)) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
                else ->
                    if (component == ReminderRefreshJob::class.java) {
                        packages.getServiceInfo(name, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
                    } else {
                        packages.getReceiverInfo(name, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
                    }
            }
        }
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = false)
        graph.readSyncOnForeground()
        for (component in AlarmReminderCenter.components) assertFalse(component.simpleName, enabled(component))

        AlarmReminderCenter.setComponentsEnabled(app, true)
        for (component in AlarmReminderCenter.components) assertTrue(component.simpleName, enabled(component))
        AlarmReminderCenter.setComponentsEnabled(app, false)
        for (component in AlarmReminderCenter.components) assertFalse(component.simpleName, enabled(component))
    }

    private companion object {
        val PLAINTEXTS =
            mapOf(
                "push_envelope_reminder_v1" to
                    "{\"v\":1,\"alert_id\":\"5c9e2b71-0a3d-4f8e-b6c1-7d2e4f6a8b90\",\"kind\":\"remin" +
                    "der\",\"title\":\"Dentist\",\"body\":\"Mon 21 Dec, 15:00 - 15:45 · Praxis Dr. " +
                    "Weber, Theaterstr. 12\",\"account_id\":null,\"message_id\":null,\"folder_id\"" +
                    ":null,\"url\":\"/calendar?view=day&date=2026-12-21\",\"badge\":0,\"object_id\"" +
                    ":\"3f2b8c1e-5d4a-4e6f-9a7b-0c1d2e3f4a5b\",\"recurrence_id\":null,\"uid\":\"de" +
                    "ntist-2026-12-21@example.com\",\"reminder_id\":\"mvr-dc1940549fe3a6590e14f" +
                    "85ab6b62b35@20261221T134500Z\",\"fires_at\":\"2026-12-21T13:45:00Z\",\"start" +
                    "\":\"2026-12-21T14:00:00Z\",\"end\":\"2026-12-21T14:45:00Z\",\"all_day\":false," +
                    "\"place\":\"Praxis Dr. Weber, Theaterstr. 12\",\"link\":\"https://meet.google" +
                    ".com/abc-defg-hij\",\"resolved\":[\"19a8b7c6-d5e4-4f3a-8b2c-1d0e9f8a7b6c\"," +
                    "\"mvr-5617c642f9679b8eed555c9d5c6785a0@20261228T134500Z\"]}",
                "push_envelope_invitation_v1" to
                    "{\"v\":1,\"alert_id\":\"8b3d5f7a-2c4e-4a6b-9d8f-0e1a2b3c4d5e\",\"kind\":\"invit" +
                    "ation\",\"title\":\"Mira Klein invited you\",\"body\":\"Quarterly planning Q1 " +
                    "· Mon 21 Dec, 15:30 - 16:30 · overlaps Dentist\",\"account_id\":\"4a5b6c7d" +
                    "-8e9f-4a0b-9c1d-2e3f4a5b6c7d\",\"message_id\":\"2e6f8a1c-4b3d-4e5f-9a7b-8c" +
                    "9d0e1f2a3b\",\"folder_id\":\"9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a\",\"url\":\"" +
                    "/?message=2e6f8a1c-4b3d-4e5f-9a7b-8c9d0e1f2a3b\",\"badge\":2,\"invitation\"" +
                    ":\"new\",\"organizer\":\"Mira Klein\",\"summary\":\"Quarterly planning Q1\",\"ove" +
                    "rlap\":\"Dentist\",\"object_id\":\"7d4e1f2a-9b3c-4d5e-8f6a-1b2c3d4e5f60\",\"re" +
                    "currence_id\":null,\"start\":\"2026-12-21T14:30:00Z\",\"end\":\"2026-12-21T15:" +
                    "30:00Z\",\"all_day\":false,\"resolved\":[\"19a8b7c6-d5e4-4f3a-8b2c-1d0e9f8a7" +
                    "b6c\"]}",
                "push_envelope_v1" to
                    "{\"v\":1,\"alert_id\":\"8d1e6c52-4b0a-4f3e-a2c9-5e7f10b2d3a4\",\"kind\":\"mail\"" +
                    ",\"title\":\"Grüße aus Aachen\",\"body\":\"Anna Schmidt <anna@example.com>\",\"" +
                    "account_id\":\"0b7d9e21-6c4f-4a8b-b1d2-3e4f5a6b7c8d\",\"message_id\":\"c4a2f" +
                    "0e8-9d7b-4c5a-8e3f-1b2c3d4e5f60\",\"folder_id\":\"e5f60718-293a-4b4c-9d5e-" +
                    "6f708192a3b4\",\"url\":\"/?message=c4a2f0e8-9d7b-4c5a-8e3f-1b2c3d4e5f60\",\"" +
                    "badge\":3,\"resolved\":[\"19a8b7c6-d5e4-4f3a-8b2c-1d0e9f8a7b6c\"]}",
            )
    }
}
