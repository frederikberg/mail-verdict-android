package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.contract.PushSubscriptionResponse
import com.frederikberg.mailverdict.contract.PushSubscriptionUpdate
import com.frederikberg.mailverdict.contract.PushTransport
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** The device's row as the server keeps it, and every change the phone sent it. */
private class FakeRow(
    var row: PushSubscriptionResponse? =
        PushSubscriptionResponse(
            id = "s1",
            transport = PushTransport("native"),
            mutedChannels = emptyList<PushChannel>(),
            remindersEnabled = false,
            createdAt = "2026-12-01T00:00:00Z",
        ),
) {
    val changes = mutableListOf<PushSubscriptionUpdate>()
    var refuse = false

    suspend fun update(change: PushSubscriptionUpdate): PushSubscriptionResponse? {
        val current = row ?: return null
        if (refuse) throw ApiError.Transport("offline")
        changes += change
        return current
            .copy(
                remindersEnabled = change.remindersEnabled ?: current.remindersEnabled,
                invitationsEnabled = change.invitationsEnabled ?: current.invitationsEnabled,
                timeZone = change.timeZone ?: current.timeZone,
            ).also { row = it }
    }
}

private class FakePlatform(
    var enabled: Boolean = true,
    var requestable: Boolean = false,
    var exact: Boolean = true,
    var zone: ZoneId = ZoneId.of("Europe/Berlin"),
    var remindersChannel: Boolean = false,
) : CalendarNotificationPlatform {
    override fun notificationsEnabled() = enabled

    override fun remindersChannelOff() = remindersChannel

    override fun permissionRequestable() = requestable

    override fun exactAlarms() = exact

    override fun zone() = zone
}

class CalendarNotificationSettingsTest {
    private fun make(
        row: FakeRow = FakeRow(),
        platform: FakePlatform = FakePlatform(),
        choices: CalendarNotificationChoices = InMemoryCalendarNotificationChoices(),
    ) = CalendarNotificationSettings(choices, platform, { row.row }, row::update)

    @Test
    fun nothingRemindsAndNothingIsSentBeforeTheQuestionWasAnswered() =
        runBlocking {
            val row = FakeRow()
            val settings = make(row)
            assertTrue(settings.state.value.asksQuestion)
            assertFalse(settings.state.value.remindersOn)
            // A phone that does not show the calendar tells the server nothing.
            assertFalse(settings.syncServer(calendarShown = false))
            assertTrue(row.changes.isEmpty())
        }

    @Test
    fun yesTellsTheServerWithTheZoneOnceAndAnotherSwitchSendsOnlyItself() =
        runBlocking {
            val row = FakeRow()
            val settings = make(row)
            settings.answer(remind = true)
            assertTrue(settings.state.value.remindersOn)
            assertEquals(
                listOf(
                    PushSubscriptionUpdate(
                        remindersEnabled = true,
                        invitationsEnabled = true,
                        timeZone = "Europe/Berlin",
                    ),
                ),
                row.changes,
            )
            // Told once: a second pass asks nothing.
            settings.syncServer(calendarShown = true)
            assertEquals(1, row.changes.size)
            settings.setInvitations(false)
            assertEquals(PushSubscriptionUpdate(invitationsEnabled = false), row.changes.last())
        }

    @Test
    fun aChoiceTheServerCouldNotTakeHoldsAndReachesItLater() =
        runBlocking {
            val row = FakeRow().apply { refuse = true }
            val settings = make(row)
            settings.setReminders(true)
            assertTrue("the phone follows the choice at once", settings.state.value.remindersOn)
            row.refuse = false
            assertTrue(settings.syncServer(calendarShown = true))
            assertEquals(
                listOf(
                    PushSubscriptionUpdate(
                        remindersEnabled = true,
                        invitationsEnabled = true,
                        timeZone = "Europe/Berlin",
                    ),
                ),
                row.changes,
            )
        }

    @Test
    fun theChoiceOutlivesTheAppAndASignOutForgetsIt() =
        runBlocking {
            val choices = InMemoryCalendarNotificationChoices()
            make(choices = choices).answer(remind = true)
            assertTrue(make(choices = choices).state.value.remindersOn)
            make(choices = choices).forget()
            assertTrue(make(choices = choices).state.value.asksQuestion)
        }

    /** After a flight the server hears of the new zone at the next pass; a fixed offset is never sent, since the server refuses one. */
    @Test
    fun theZoneFollowsThePhoneAsARegionOnly() =
        runBlocking {
            val row = FakeRow()
            val platform = FakePlatform()
            val settings = make(row, platform)
            settings.answer(remind = false)
            platform.zone = ZoneId.of("America/New_York")
            settings.syncServer(calendarShown = true)
            assertEquals(PushSubscriptionUpdate(timeZone = "America/New_York"), row.changes.last())
            assertNull(ReminderReadiness.regionId(ZoneId.of("GMT+01:00")))
            assertNull(ReminderReadiness.regionId(ZoneOffset.ofHours(2)))
            assertEquals("Asia/Kolkata", ReminderReadiness.regionId(ZoneId.of("Asia/Kolkata")))
        }

    @Test
    fun theOneCheckSaysWhyAReminderCannotShow() {
        assertEquals(
            ReminderObstacle.NotificationsOff,
            ReminderReadiness.obstacle(NotificationPermission.Denied, remindersOn = false, pushWorks = false),
        )
        assertEquals(
            ReminderObstacle.OffOnThisPhone,
            ReminderReadiness.obstacle(NotificationPermission.Allowed, remindersOn = false, pushWorks = false),
        )
        assertEquals(
            ReminderObstacle.NoPush,
            ReminderReadiness.obstacle(NotificationPermission.Allowed, remindersOn = true, pushWorks = false),
        )
        assertNull(ReminderReadiness.obstacle(NotificationPermission.Allowed, remindersOn = true, pushWorks = true))
        assertEquals(
            ReminderObstacle.LateWithoutConnection,
            ReminderReadiness.obstacle(
                NotificationPermission.Allowed,
                remindersOn = true,
                pushWorks = true,
                exactAlarms = false,
            ),
        )
        // Never asked on Android 13: asking may still allow it, so it is the person's switch that speaks.
        assertEquals(
            ReminderObstacle.OffOnThisPhone,
            ReminderReadiness.obstacle(NotificationPermission.NotAsked, remindersOn = false, pushWorks = true),
        )
    }

    @Test
    fun aPermissionNeverAskedIsNotADenialUntilTheDialogWasAnswered() {
        val platform = FakePlatform(enabled = false, requestable = true)
        val settings = make(platform = platform)
        assertEquals(NotificationPermission.NotAsked, settings.state.value.permission)
        settings.permissionAnswered()
        assertEquals(NotificationPermission.Denied, settings.state.value.permission)
    }

    @Test
    fun theSwitchesSayWhenTheyAreOnAndNothingCanShow() {
        fun say(section: CalendarNotificationSection) {
            println("SECTION | ${section.warning?.let { "${it.lead} ${it.text} ${it.actionTitle}" } ?: "-"}")
            println("SECTION | ${section.reminders.title} | ${section.reminders.line}")
            println("SECTION | ${section.invitations.title} | ${section.invitations.line}")
        }
        val denied = CalendarNotificationSection(NotificationPermission.Denied, true, true, true)
        say(denied)
        assertTrue(denied.reminders.lineIsWarning)
        assertTrue(denied.invitations.lineIsWarning)
        assertEquals(CalendarNotificationSection.Warning.Action.SystemSettings, denied.warning?.action)

        val fine = CalendarNotificationSection(NotificationPermission.Allowed, true, true, true)
        say(fine)
        assertNull(fine.warning)
        assertFalse(fine.reminders.lineIsWarning || fine.invitations.lineIsWarning)

        // Without push the phone's own reminders still show; invitations cannot.
        val noPush = CalendarNotificationSection(NotificationPermission.Allowed, true, true, false)
        say(noPush)
        assertFalse(noPush.reminders.lineIsWarning)
        assertTrue(noPush.invitations.lineIsWarning)
        assertEquals(CalendarNotificationSection.Warning.Action.PushSettings, noPush.warning?.action)
        assertEquals("Reminders may come late on this phone:", noPush.warning?.lead)
        assertEquals("On · cannot arrive until the server reaches this phone", noPush.invitations.line)
        assertEquals(CalendarNotificationSection.NOTHING_SHOWS, denied.invitations.line)

        // Android without exact alarms: a grey line, a fact about timing, not a fault.
        val inexact = CalendarNotificationSection(NotificationPermission.Allowed, true, true, true, exactAlarms = false)
        say(inexact)
        assertEquals(CalendarNotificationSection.INEXACT_LINE, inexact.reminders.line)
        assertFalse(inexact.reminders.lineIsWarning)
        assertNull(inexact.warning)
    }

    /** One channel off in the phone's settings: only that kind's row warns, and the card names only it. */
    @Test
    fun aChannelSwitchedOffWarnsOnlyForItsOwnKind() {
        val remindersOff =
            CalendarNotificationSection(NotificationPermission.Allowed, true, true, true, remindersChannelOff = true)
        assertTrue(remindersOff.reminders.lineIsWarning)
        assertFalse("invitations still show", remindersOff.invitations.lineIsWarning)
        assertEquals("This phone will not show reminders:", remindersOff.warning?.lead)

        val invitationsOff =
            CalendarNotificationSection(NotificationPermission.Allowed, true, true, true, invitationsChannelOff = true)
        assertFalse("reminders still show", invitationsOff.reminders.lineIsWarning)
        assertTrue(invitationsOff.invitations.lineIsWarning)
        assertEquals("This phone will not show invitations:", invitationsOff.warning?.lead)

        val platform = FakePlatform().apply { remindersChannel = true }
        val settings = make(platform = platform)
        runBlocking { settings.answer(remind = true) }
        assertEquals("the event page's line", ReminderObstacle.NotificationsOff, settings.state.value.obstacle)
    }
}

class CalendarPushRoutingTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun aReminderOpensItsEventOverTheCalendarOnItsDay() {
        val extras =
            ReminderFacts(
                "mvr-a@20261221T134500Z",
                instant("2026-12-21T13:45:00Z"),
                "3f2b8c1e-5d4a-4e6f-9a7b-0c1d2e3f4a5b",
                "20261221T140000Z",
                "u",
                "Dentist",
                instant("2026-12-21T23:30:00Z"),
                instant("2026-12-22T00:30:00Z"),
                allDay = false,
                place = null,
                link = null,
            ).extras
        assertEquals(
            PushTarget.CalendarEvent(
                EventKey("3f2b8c1e-5d4a-4e6f-9a7b-0c1d2e3f4a5b", "20261221T140000Z"),
                LocalDate.of(2026, 12, 22),
            ),
            CalendarPushRouting.target(extras, berlin),
        )
    }

    @Test
    fun anEventNotSavedYetOpensFromTheQueue() {
        val extras =
            ReminderFacts(
                "mvl-U7|o-15@20261222T111500Z",
                instant("2026-12-22T11:15:00Z"),
                null,
                null,
                "U7",
                "Call",
                instant("2026-12-22T11:30:00Z"),
                instant("2026-12-22T12:00:00Z"),
                allDay = false,
                place = null,
                link = null,
            ).extras
        assertEquals(
            PushTarget.CalendarEvent(EventKey("local:u7", null), LocalDate.of(2026, 12, 22)),
            CalendarPushRouting.target(extras, berlin),
        )
    }

    @Test
    fun anInvitationOpensItsEventWithItsAnswerOrWithoutACalendarTheListOnItsRow() {
        val filed =
            mapOf(
                "kind" to "invitation",
                "object_id" to "O1",
                "message_id" to "m1",
                "start" to "2026-12-21T14:30:00Z",
                "all_day" to "false",
            )
        assertEquals(
            PushTarget.CalendarEvent(EventKey("o1", null), LocalDate.of(2026, 12, 21), "m1", answer = true),
            CalendarPushRouting.target(filed, berlin, answer = true),
        )
        assertEquals(
            PushTarget.CalendarInvitations("m1"),
            CalendarPushRouting.target(
                mapOf(
                    "kind" to "invitation",
                    "message_id" to "m1",
                ),
                berlin,
            ),
        )
    }

    /** An invitation in no calendar opens the list on its row; on a phone that does not show the calendar, its mail. */
    @Test
    fun anInvitationInNoCalendarOpensTheListOrWithoutTheCalendarItsMail() =
        runBlocking {
            val target = PushTarget.CalendarInvitations("m1")
            val resolver =
                com.frederikberg.mailverdict.kit.reader.MessagePlaceResolver(
                    {
                        throw com.frederikberg.mailverdict.kit.net.ApiError
                            .Http(404, "Not Found")
                    },
                    unifiedViews = { emptyList() },
                    recent =
                        com.frederikberg.mailverdict.kit.reader
                            .InMemoryRecentViewRecord(),
                )
            val api =
                com.frederikberg.mailverdict.kit.net.ApiClient(
                    com.frederikberg.mailverdict.kit.net.RequestFactory("http://127.0.0.1:9", "Test phone") {
                        com.frederikberg.mailverdict.kit.auth.AuthMode.None
                    },
                    okhttp3.OkHttpClient(),
                )
            assertEquals(
                PushDestination.CalendarInvitations("m1"),
                target.resolve(resolver, api, calendarShown = true),
            )
            assertEquals(PushDestination.Alerts, target.resolve(resolver, api, calendarShown = false))
        }

    @Test
    fun theQueuesNoticeOpensTheCalendarOnTheWaitingEventsDay() {
        assertEquals(
            PushTarget.CalendarDay(LocalDate.of(2026, 12, 22)),
            CalendarPushRouting.target(mapOf("kind" to "calendar_queue", "day" to "2026-12-22"), berlin),
        )
        assertNull(CalendarPushRouting.target(mapOf("kind" to "mail"), berlin))
        assertNull(CalendarPushRouting.target(emptyMap(), berlin))
    }

    /** Set to notify while the calendar showed: on a phone where it no longer does, a reminder opens what an unknown alert always did. */
    @Test
    fun withoutTheCalendarAReminderLandsOnTheAlertList() =
        runBlocking {
            val target = PushTarget.CalendarEvent(EventKey("o1", null), LocalDate.of(2026, 12, 22))
            val resolver =
                com.frederikberg.mailverdict.kit.reader.MessagePlaceResolver(
                    { error("not asked") },
                    unifiedViews = { emptyList() },
                    recent =
                        com.frederikberg.mailverdict.kit.reader
                            .InMemoryRecentViewRecord(),
                )
            val api =
                com.frederikberg.mailverdict.kit.net.ApiClient(
                    com.frederikberg.mailverdict.kit.net.RequestFactory("http://127.0.0.1:9", "Test phone") {
                        com.frederikberg.mailverdict.kit.auth.AuthMode.None
                    },
                    okhttp3.OkHttpClient(),
                )
            assertEquals(
                PushDestination.CalendarEvent(EventKey("o1", null), LocalDate.of(2026, 12, 22)),
                target.resolve(resolver, api, calendarShown = true),
            )
            assertEquals(PushDestination.Alerts, target.resolve(resolver, api, calendarShown = false))
        }
}
