package com.frederikberg.mailverdict.kit.push

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Base64

internal val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
internal val CLOCK_24 = PushBannerClock(BERLIN, clock24 = true)

internal fun instant(text: String): Instant = Instant.parse(text)

/** The server's sealed test vector [name], opened under its own key: the plaintext a phone reads. */
internal fun openVector(name: String): NativeAlert {
    val vector =
        Json
            .parseToJsonElement(CalendarBannersTest::class.java.getResource("/$name.json")!!.readText())
            .jsonObject
            .mapValues { it.value.jsonPrimitive.content }
    val plaintext =
        PushEnvelope.open(
            vector.getValue("blob"),
            Base64.getDecoder().decode(vector.getValue("content_key_base64")),
            vector.getValue("installation_id"),
        )
    assertEquals(vector.getValue("plaintext"), plaintext.decodeToString())
    return NativeAlert.parse(plaintext)
}

/** Every notification's words, printed so a reviewer can read them in the test log, and held to the sentences the app promises. */
class CalendarBannersTest {
    private fun say(
        title: String,
        body: String,
    ) = println("BANNER | $title | $body")

    @Test
    fun theReminderVectorCarriesItsOccurrenceFiringAndTheWithdrawnFiringsAfterTheAlerts() {
        val alert = openVector("push_envelope_reminder_v1")
        val reminder = alert.toPayload().reminderFacts!!
        assertEquals("mvr-dc1940549fe3a6590e14f85ab6b62b35@20261221T134500Z", reminder.reminderId)
        assertEquals(instant("2026-12-21T13:45:00Z"), reminder.firesAt)
        assertEquals("3f2b8c1e-5d4a-4e6f-9a7b-0c1d2e3f4a5b", reminder.objectId)
        assertEquals("dentist-2026-12-21@example.com", reminder.uid)
        // An alert id withdraws a pushed notification; a reminder id the phone's own copy of that firing.
        assertEquals(
            listOf("19a8b7c6-d5e4-4f3a-8b2c-1d0e9f8a7b6c", "mvr-5617c642f9679b8eed555c9d5c6785a0@20261228T134500Z"),
            alert.resolved,
        )
    }

    @Test
    fun theInvitationVectorNamesItsEventAndItsMail() {
        val invitation = openVector("push_envelope_invitation_v1").toPayload().invitationFacts!!
        assertEquals(InvitationFacts.Kind.New, invitation.kind)
        assertEquals("7d4e1f2a-9b3c-4d5e-8f6a-1b2c3d4e5f60", invitation.objectId)
        assertEquals("Dentist", invitation.overlap)
        assertEquals("2e6f8a1c-4b3d-4e5f-9a7b-8c9d0e1f2a3b", invitation.messageId)
        assertEquals("Mira Klein invited you", invitation.title)
        assertEquals(
            "Quarterly planning Q1 · Mon 21 Dec, 15:30 – 16:30 · overlaps Dentist",
            invitation.body(instant("2026-12-21T12:41:00Z"), CLOCK_24),
        )
        assertTrue(invitation.offersAnswers)
    }

    @Test
    fun theRemindersNotificationFromThePushIsTheEventTimeAndPlaceWithJoin() {
        val reminder = openVector("push_envelope_reminder_v1").toPayload().reminderFacts!!
        val body = reminder.body(instant("2026-12-21T13:45:04Z"), CLOCK_24)
        say(reminder.title, body)
        assertEquals("Dentist", reminder.title)
        assertEquals("15:00 – 15:45 · Praxis Dr. Weber, Theaterstr. 12", body)
        assertEquals(ReminderAction.Join, reminder.action)
        assertEquals(CalendarPushKeys.REMINDER_KIND, reminder.extras[CalendarPushKeys.KIND])
    }

    @Test
    fun noWordDependsOnTheDayTheNotificationIsRead() {
        val train =
            ReminderFacts(
                "mvr-a@20261222T071200Z",
                instant("2026-12-22T07:12:00Z"),
                "o",
                null,
                "u",
                "Aachen Hbf → Utrecht Centraal",
                instant("2026-12-23T07:12:00Z"),
                instant("2026-12-23T09:47:00Z"),
                allDay = false,
                place = "Aachen Hbf",
                link = null,
            )
        val dayBefore = train.body(train.firesAt, CLOCK_24)
        say(train.title, dayBefore)
        assertEquals("Wed 23 Dec, 08:12 – 10:47 · Aachen Hbf", dayBefore)
        assertEquals(ReminderAction.Directions, train.action)

        val christmas =
            ReminderFacts(
                "mvr-b@20261224T080000Z",
                instant("2026-12-24T08:00:00Z"),
                "o",
                null,
                "u",
                "Christmas Eve",
                instant("2026-12-24T00:00:00Z"),
                instant("2026-12-25T00:00:00Z"),
                allDay = true,
                place = null,
                link = null,
            )
        say(christmas.title, christmas.body(christmas.firesAt, CLOCK_24))
        assertEquals("Thu 24 Dec, all day", christmas.body(christmas.firesAt, CLOCK_24))
        assertEquals(ReminderAction.None, christmas.action)

        val holidays =
            ReminderFacts(
                "mvr-c@20261223T170000Z",
                instant("2026-12-23T17:00:00Z"),
                "o",
                null,
                "u",
                "Holidays",
                instant("2026-12-24T00:00:00Z"),
                instant("2026-12-27T00:00:00Z"),
                allDay = true,
                place = null,
                link = null,
            )
        say(holidays.title, holidays.body(holidays.firesAt, CLOCK_24))
        assertEquals("Thu 24 – Sat 26 Dec", holidays.body(holidays.firesAt, CLOCK_24))

        val newYear =
            ReminderFacts(
                "mvr-d@20261231T180000Z",
                instant("2026-12-31T18:00:00Z"),
                "o",
                null,
                "u",
                "Brunch",
                instant("2027-01-01T10:00:00Z"),
                instant("2027-01-01T12:00:00Z"),
                allDay = false,
                place = null,
                link = null,
            )
        say(newYear.title, newYear.body(newYear.firesAt, CLOCK_24))
        assertEquals("Fri 1 Jan 2027, 11:00 – 13:00", newYear.body(newYear.firesAt, CLOCK_24))
    }

    @Test
    fun aReminderShownAfterTheStartSaysWhenItStarted() {
        val standup =
            ReminderFacts(
                "mvr-e@20261221T080000Z",
                instant("2026-12-21T08:00:00Z"),
                "o",
                null,
                "u",
                "Standup",
                instant("2026-12-21T08:00:00Z"),
                instant("2026-12-21T08:15:00Z"),
                allDay = false,
                place = null,
                link = "https://meet.google.com/abc",
            )
        // At the start itself, the seconds a push takes do not make it "started".
        assertEquals("09:00 – 09:15 · Video call", standup.body(instant("2026-12-21T08:00:08Z"), CLOCK_24))
        val late = standup.body(instant("2026-12-21T08:03:00Z"), CLOCK_24)
        say(standup.title, late)
        assertEquals("Started 09:00 · Video call", late)
    }

    @Test
    fun aTwelveHourPhoneReadsItsOwnClock() {
        val dentist =
            ReminderFacts(
                "mvr-f@20261221T134500Z",
                instant("2026-12-21T13:45:00Z"),
                "o",
                null,
                "u",
                "Dentist",
                instant("2026-12-21T14:00:00Z"),
                instant("2026-12-21T14:45:00Z"),
                allDay = false,
                place = "Praxis Dr. Weber",
                link = null,
            )
        val body = dentist.body(dentist.firesAt, PushBannerClock(BERLIN, clock24 = false))
        say(dentist.title, body)
        assertEquals("3:00 PM – 3:45 PM · Praxis Dr. Weber", body)
    }

    /** The four kinds of invitation notification, each from a push as the server sends it. */
    @Test
    fun theFourInvitationNotifications() {
        fun facts(json: String): InvitationFacts {
            val payload =
                NativeAlert
                    .parse(
                        """{"v":1,"alert_id":"a1","kind":"invitation","title":"fallback","body":"fallback","all_day":false,
                        |"url":"/?message=m1",$json}
                        """.trimMargin()
                            .toByteArray(),
                    ).toPayload()
            return payload.invitationFacts!!
        }
        val rows =
            listOf(
                Triple(
                    facts(
                        """"invitation":"new","organizer":"Mira Klein","summary":"Quarterly planning Q1","overlap":"Dentist",
                        |"object_id":"o1","start":"2026-12-21T14:30:00Z","end":"2026-12-21T15:30:00Z"
                        """.trimMargin(),
                    ),
                    "Mira Klein invited you" to "Quarterly planning Q1 · Mon 21 Dec, 15:30 – 16:30 · overlaps Dentist",
                    true,
                ),
                Triple(
                    facts(
                        """"invitation":"change","organizer":"Mira Klein","summary":"Quarterly planning Q1","object_id":"o1",
                        |"start":"2026-12-22T09:00:00Z","end":"2026-12-22T10:00:00Z"
                        """.trimMargin(),
                    ),
                    "Mira Klein changed an event" to "Quarterly planning Q1 · now Tue 22 Dec, 10:00 – 11:00",
                    false,
                ),
                Triple(
                    facts(
                        """"invitation":"cancellation","organizer":"Ada Lovelace","summary":"Team wrap-up","object_id":"o1",
                        |"start":"2026-12-23T15:00:00Z","end":"2026-12-23T16:00:00Z"
                        """.trimMargin(),
                    ),
                    "Ada Lovelace cancelled an event" to "Team wrap-up · Wed 23 Dec, 16:00 – 17:00",
                    false,
                ),
                Triple(
                    facts(
                        """"invitation":"new","organizer":"Jonas Weber","summary":"Offsite",
                        |"start":"2027-01-07T08:00:00Z","end":"2027-01-07T16:00:00Z"
                        """.trimMargin(),
                    ),
                    "Jonas Weber invited you" to "Offsite · Thu 7 Jan 2027, 09:00 – 17:00 · not in a calendar yet",
                    false,
                ),
            )
        for ((made, words, answers) in rows) {
            val body = made.body(instant("2026-12-21T12:41:00Z"), CLOCK_24)
            say(made.title, body)
            assertEquals(words.first, made.title)
            assertEquals(words.second, body)
            // Accept and Decline only on a new invitation that is in a calendar.
            assertEquals(words.first, answers, made.offersAnswers)
        }
        val nameless = rows.first().first.copy(organizer = null)
        assertEquals("New invitation", nameless.title)
        assertEquals("An event changed", nameless.copy(kind = InvitationFacts.Kind.Change).title)
        assertEquals("An event was cancelled", nameless.copy(kind = InvitationFacts.Kind.Cancellation).title)
    }

    @Test
    fun theQueuesNoticeNamesTheEventItWaitsFor() {
        say(QueueNoticeWords.title(1), QueueNoticeWords.body(1, "Call the landlord", sentInBackground = true))
        // With reminders on, the background refresh sends it: opening the app would add nothing.
        assertEquals(
            "“Call the landlord” is on this phone only. It is sent when the phone is online.",
            QueueNoticeWords.body(1, "Call the landlord", sentInBackground = true),
        )
        assertEquals(
            "“Call the landlord” is on this phone only. Open MailVerdict to send it.",
            QueueNoticeWords.body(1, "Call the landlord", sentInBackground = false),
        )
        assertEquals(
            "They are on this phone only. They are sent when the phone is online.",
            QueueNoticeWords.body(3, "x", sentInBackground = true),
        )
        say(QueueNoticeWords.title(3), QueueNoticeWords.body(3, "x", sentInBackground = false))
        assertEquals("3 events are not saved yet", QueueNoticeWords.title(3))
    }

    /** The mail vector reads exactly as before calendar notifications existed: no calendar facts, the same notification. */
    @Test
    fun aMailAlertIsWhatItWasBeforeCalendarNotificationsExisted() {
        val payload = openVector("push_envelope_v1").toPayload()
        assertNull(payload.reminderFacts)
        assertNull(payload.invitationFacts)
        assertEquals(
            PushPayload(
                title = "Grüße aus Aachen",
                body = "Anna Schmidt <anna@example.com>",
                url = "/?message=c4a2f0e8-9d7b-4c5a-8e3f-1b2c3d4e5f60",
                tag = "8d1e6c52-4b0a-4f3e-a2c9-5e7f10b2d3a4",
                kind = "mail",
            ),
            payload,
        )
        assertEquals(com.frederikberg.mailverdict.contract.PushChannel.Mail, payload.channel)
        assertEquals(PushTarget.Message("c4a2f0e8-9d7b-4c5a-8e3f-1b2c3d4e5f60"), payload.target)
    }

    @Test
    fun aReminderIsReadBackOffItsNotificationForRemindLater() {
        val reminder = openVector("push_envelope_reminder_v1").toPayload().reminderFacts!!
        assertEquals(reminder, ReminderFacts.fromExtras(reminder.extras))
        assertFalse(reminder.extras.containsKey(CalendarPushKeys.ALERT_ID))
    }
}
