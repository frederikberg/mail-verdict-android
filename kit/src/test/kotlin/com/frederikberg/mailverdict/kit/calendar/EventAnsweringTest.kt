@file:OptIn(ExperimentalCoroutinesApi::class)

package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventAttendeeOut
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.EventOverlapOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Answering an invitation from its page and the person's own side: what the reply confirmation asks and
 * sends per choice, which reminder it starts from, that a typed note survives a refusal, Cancel and Send
 * again, and that changing one's own side mails nobody. The cases are the iPhone kit's
 * (`CalendarAnsweringTests`), so the two phones answer alike.
 */
class EventAnsweringTest {
    /** Monday 21 December 2026, 14:02 in Berlin. */
    private val now = local("2026-12-21T14:02")
    private val clock = CalendarClock(BERLIN, clock24 = true)
    private val mira = EventOrganizerOut("mira.klein@example.com", "Mira Klein")
    private val sam = "sam@example.com"

    private fun local(text: String): Instant = LocalDateTime.parse(text).atZone(BERLIN).toInstant()

    /** Tomorrow 15:30, from Mira, in Work (which answers as sam@example.com), not answered. */
    private fun invitation(
        allDay: Boolean = false,
        rrule: String? = null,
        reminders: List<EventReminder> = emptyList(),
        partstat: Partstat = Partstat.NeedsAction,
        ownReply: OwnReplyOut? = null,
        isException: Boolean = false,
    ) = EventInstanceOut(
        objectId = "e40",
        recurrenceId =
            if (rrule == null) {
                null
            } else if (allDay) {
                "20261228"
            } else {
                "20261222T143000Z"
            },
        calendarId = "work",
        uid = "40@example.com",
        summary = "Quarterly planning",
        dtstart = if (allDay) "2026-12-28T00:00:00Z" else local("2026-12-22T15:30").toString(),
        dtend = if (allDay) "2026-12-29T00:00:00Z" else local("2026-12-22T16:30").toString(),
        tz = if (allDay) null else "Europe/Berlin",
        allDay = allDay,
        status = "confirmed",
        sequence = 0,
        rrule = rrule,
        organizer = mira,
        attendees =
            listOf(
                EventAttendeeOut("mira.klein@example.com", "Mira Klein", Partstat.Accepted, "chair"),
                EventAttendeeOut(sam, "Sam Berger", partstat, "req-participant"),
            ),
        partstat = partstat,
        isRecurring = rrule != null,
        isException = isException,
        pending = false,
        ownReply = ownReply,
        sourceMessageId = "m41",
        readOnly = false,
        reminders = reminders,
        transparency = "opaque",
    )

    private fun work(defaultMinutes: Int? = 15): CalendarResponse =
        calendar("work", color = "#2563eb").copy(
            displayName = "Work",
            identityId = "id-1",
            resolvedDefaultReminderMinutes = defaultMinutes,
        )

    private fun model(
        event: EventInstanceOut,
        reply: Reply = Reply.Accepted,
        defaultMinutes: Int? = 15,
        purpose: EventReplyConfirmation.Purpose = EventReplyConfirmation.Purpose.Answer,
        wholeSeries: Boolean = true,
    ) = EventReplyConfirmation.make(
        event,
        work(defaultMinutes),
        listOf(work(defaultMinutes), calendar("personal").copy(displayName = "Personal")),
        sam,
        reply,
        mailUnread = true,
        now = now,
        clock = clock,
        purpose = purpose,
        wholeSeries = wholeSeries,
    )

    // The reminder an answer carries

    @Test
    fun anAcceptedMeetingRemindsByTheEventsOwnElseTheCalendarsUsualElseNone() {
        val own = listOf(EventReminder(offsetMinutes = -60))
        assertEquals(
            EventReplyConfirmation.ReminderChoice.AsInvitation(own),
            EventReplyConfirmation.initialReminder(invitation(reminders = own), work(), Reply.Accepted),
        )
        assertEquals(
            EventReplyConfirmation.ReminderChoice.Offset(-15),
            EventReplyConfirmation.initialReminder(invitation(), work(), Reply.Tentative),
        )
        // The usual reminder counts minutes before the start: for an all-day event the evening before.
        assertEquals(
            EventReplyConfirmation.ReminderChoice.None,
            EventReplyConfirmation.initialReminder(invitation(allDay = true), work(), Reply.Accepted),
        )
        assertEquals(
            EventReplyConfirmation.ReminderChoice.None,
            EventReplyConfirmation.initialReminder(invitation(), work(defaultMinutes = null), Reply.Accepted),
        )
        assertNull(EventReplyConfirmation.initialReminder(invitation(), work(), Reply.Declined))
        assertTrue(
            "declining asks nothing about a reminder",
            model(invitation(), Reply.Declined).reminderOptions.isEmpty(),
        )
    }

    @Test
    fun anAllDayInvitationIsOfferedOnlyTheAllDayPresets() {
        assertEquals(
            listOf(
                "On the day at 09:00",
                "The day before at 18:00",
                "2 days before at 09:00",
                "1 week before at 09:00",
                "None",
            ),
            model(invitation(allDay = true)).reminderOptions.map { it.title },
        )
    }

    // The request

    @Test
    fun theAnswerGoesToTheSeriesOrTheOccurrenceWithTheChosenReminderAndNote() {
        val series = invitation(rrule = "FREQ=MONTHLY;INTERVAL=3")
        val whole =
            model(
                series,
            ).request("id-1", "  See you there \n", EventReplyConfirmation.ReminderChoice.Offset(-15), true, true)
        assertNull(whole.recurrenceId)
        assertEquals(listOf(EventReminder(offsetMinutes = -15)), whole.reminders)
        assertEquals("See you there", whole.comment)
        assertTrue(whole.sendReply)
        assertEquals(Partstat.Accepted, whole.partstat)

        val one = model(series).request("id-1", " ", EventReplyConfirmation.ReminderChoice.Offset(-15), false, false)
        assertEquals("20261222T143000Z", one.recurrenceId)
        assertNull(one.comment)
        assertFalse(one.sendReply)
    }

    /** An answer that tells nobody carries no note: it would reach nobody. */
    @Test
    fun aNoteTravelsOnlyInAReplyThatIsMailed() {
        val silent = model(invitation()).request("id-1", "Running late", null, sendReply = false, wholeSeries = true)
        assertNull(silent.comment)
        assertFalse(silent.sendReply)
    }

    @Test
    fun theInvitationsOwnRemindersAreLeftAloneAndNoneClearsOnlyWhatIsThere() {
        val own = invitation(reminders = listOf(EventReminder(offsetMinutes = -60)))
        assertNull(
            model(
                own,
            ).request(
                "id-1",
                "",
                EventReplyConfirmation.ReminderChoice.AsInvitation(own.reminders),
                true,
                true,
            ).reminders,
        )
        assertEquals(
            emptyList<EventReminder>(),
            model(own).request("id-1", "", EventReplyConfirmation.ReminderChoice.None, true, true).reminders,
        )
        assertNull(
            model(invitation()).request("id-1", "", EventReplyConfirmation.ReminderChoice.None, true, true).reminders,
        )
        // Left out, the server leaves the event's own reminders alone.
        val body =
            ContractJson.encodeToString(
                RespondRequest.serializer(),
                RespondRequest("id-1", Partstat.Declined, sendReply = false),
            )
        assertFalse(body.contains("reminders"))
        assertTrue(body.contains("\"send_reply\":false"))
    }

    /** The confirmation names the event it answers, and its reminder row says "Keep" once the person has answered. */
    @Test
    fun theConfirmationNamesTheEventAndAnAnsweredOnesRemindersAreKept() {
        val asked =
            model(invitation(rrule = "FREQ=MONTHLY;INTERVAL=3", reminders = listOf(EventReminder(offsetMinutes = -15))))
        assertEquals("Accept this invitation?", asked.title)
        assertEquals("Quarterly planning", asked.eventTitle)
        assertEquals("Tue 22 Dec · 15:30 – 16:30", asked.eventTime)
        assertTrue(asked.offersSeriesChoice)
        assertNull(asked.scopeLine)
        assertEquals("Mira Klein", asked.recipient)
        assertEquals("Add a note for Mira (optional)", asked.notePlaceholder)
        assertEquals("As in the invitation: 15 min before", asked.reminderOptions.first().title)

        val changing =
            model(
                invitation(reminders = listOf(EventReminder(offsetMinutes = -15)), partstat = Partstat.Accepted),
                Reply.Tentative,
            )
        assertEquals("Keep: 15 min before", changing.reminderOptions.first().title)
    }

    /**
     * Mailing the answer on record says which answer goes out and asks nothing the answer already settled: no
     * scope switch (a line says which events it is for), no reminder, no mail to mark read, one button. The
     * title is short enough for one line; what goes out to whom is the card's first line.
     */
    @Test
    fun mailingTheAnswerOnRecordNamesItAndAsksNothingAgain() {
        val answered =
            invitation(
                rrule = "FREQ=MONTHLY;INTERVAL=3",
                reminders = listOf(EventReminder(offsetMinutes = -15)),
                partstat = Partstat.Accepted,
            )
        val again = model(answered, purpose = EventReplyConfirmation.Purpose.SendAgain)
        assertEquals("Send again?", again.title)
        assertEquals("Accepted · to Mira Klein", again.recordLine)
        assertEquals("For the whole series", again.scopeLine)
        assertFalse(again.offersSeriesChoice)
        assertTrue(again.reminderOptions.isEmpty())
        assertNull(again.reminder)
        assertFalse(again.offersMarkRead)
        assertNull("an answer mailed again has nobody to keep it from", again.silentTitle)
        val request = again.request("id-1", "", again.reminder, sendReply = true, wholeSeries = true)
        assertNull("the reminders stay as they are", request.reminders)
        assertNull(request.recurrenceId)

        val late = model(answered, purpose = EventReplyConfirmation.Purpose.SendLate, wholeSeries = false)
        assertEquals("Send your answer?", late.title)
        assertEquals("For this event, Tue 22 Dec", late.scopeLine)
    }

    @Test
    fun aRefusalIsItsOwnSentenceAndSaysWhatWasKept() {
        assertEquals(
            "Not sent. This calendar is read-only. Your answer and note are still here.",
            EventReplyConfirmation.failureText(ApiError.Detail("This calendar is read-only", 400)),
        )
        assertEquals(
            "Not sent. The server cannot be reached. Your answer and note are still here.",
            EventReplyConfirmation.failureText(ApiError.Transport("offline")),
        )
    }

    @Test
    fun theOverlapIsSaidAsTheServerNamedIt() {
        val dentist =
            EventOverlapOut(
                "d1",
                null,
                "Dentist",
                local("2026-12-21T15:00").toString(),
                local("2026-12-21T15:45").toString(),
                "personal",
            )
        assertEquals(
            "Overlaps Dentist, 15:00 – 15:45 in Personal.",
            OverlapSentence.text(
                listOf(dentist),
                listOf(calendar("personal").copy(displayName = "Personal")),
                now,
                clock,
            ),
        )
        assertNull(OverlapSentence.text(emptyList(), emptyList(), now, clock))
    }

    // What became of the reply

    @Test
    fun theLineUnderTheBarFollowsTheOutboxAndNamesWhoIsTold() {
        fun status(
            outbox: String?,
            replied: Partstat = Partstat.Accepted,
            answer: Partstat = Partstat.Accepted,
            silent: Boolean = false,
            offline: Boolean = false,
        ) = AnswerStatus.make(
            invitation(
                partstat = answer,
                ownReply =
                    outbox?.let {
                        OwnReplyOut(
                            replied,
                            "o77",
                            it,
                            updatedAt = local("2026-12-21T14:03").toString(),
                        )
                    },
            ),
            sending = false,
            silent = silent,
            offline = offline,
            ownAddress = sam,
            now = now,
            clock = clock,
        )
        assertEquals("Reply sent to Mira Klein 14:03", status("sent")?.text)
        assertEquals("Sending to Mira Klein…", status("pending")?.text)
        assertEquals("sending", status("pending")?.rowNote)
        assertEquals("Your answer was not sent to Mira Klein.", status("dead")?.text)
        assertEquals(true, status("dead")?.waits)
        assertEquals(true, status("dead")?.offersSendAgain)
        assertEquals("not sent", status("dead")?.rowNote)
        assertEquals("offline a tap could only fail", false, status("dead", offline = true)?.offersSendAgain)
        assertEquals("Mira Klein was not told: no reply was mailed.", status(null, silent = true)?.text)
        // A silent answer read again later: no flag of this page's, and still no reply on record.
        assertEquals("No reply to Mira Klein was mailed from MailVerdict.", status(null)?.text)
        // Where no reply went out, one can be mailed now; never offline, and never beside one that went out.
        assertEquals(true, status(null)?.offersSendOne)
        assertEquals(true, status(null, silent = true)?.offersSendOne)
        assertEquals(false, status(null, offline = true)?.offersSendOne)
        assertEquals(false, status("sent")?.offersSendOne)
        assertEquals(false, status("dead")?.offersSendOne)
        assertEquals(
            "No reply was mailed for this answer: Mira Klein was last told “Accepted”.",
            status("sent", replied = Partstat.Accepted, answer = Partstat.Declined)?.text,
        )
        assertNull("nothing answered, nothing to say", status(null, answer = Partstat.NeedsAction))
    }

    // Answering from the page

    /** The server's writes, recorded and answered the way the server answers them. */
    private class FakeWrites(
        private val backend: FakeCalendarBackend,
    ) : CalendarWriteBackend {
        val responds = mutableListOf<RespondRequest>()
        val updates = mutableListOf<EventUpdateRequest>()
        var failure: ApiError? = null

        override suspend fun respond(
            objectId: String,
            request: RespondRequest,
        ): EventInstanceOut {
            responds += request
            failure?.let { throw it }
            return rewrite(objectId) {
                it.copy(
                    partstat = request.partstat,
                    ownReply =
                        if (request.sendReply) {
                            OwnReplyOut(request.partstat, "o77", "pending", updatedAt = "2026-12-21T13:02:00Z")
                        } else {
                            it.ownReply
                        },
                    reminders = request.reminders ?: it.reminders,
                )
            }
        }

        override suspend fun update(
            objectId: String,
            request: EventUpdateRequest,
        ): EventInstanceOut {
            updates += request
            failure?.let { throw it }
            return rewrite(objectId) {
                it.copy(
                    reminders = request.reminders ?: it.reminders,
                    transparency = request.transparency ?: it.transparency,
                    calendarId = request.calendarId ?: it.calendarId,
                )
            }
        }

        private fun rewrite(
            objectId: String,
            change: (EventInstanceOut) -> EventInstanceOut,
        ): EventInstanceOut {
            for ((month, events) in backend.events) {
                backend.events[month] =
                    events.map { if (it.objectId == objectId) change(it) else it }
            }
            for ((key, event) in backend.single.toMap()) {
                if (event.objectId ==
                    objectId
                ) {
                    backend.single[key] = change(event)
                }
            }
            return backend.events.values
                .flatten()
                .first { it.objectId == objectId }
        }
    }

    private val live = MutableSharedFlow<List<LiveEvent>>()
    private val reachability = MutableStateFlow<Reachability>(Reachability.Online)

    private class Stores(
        val ownSide: EventOwnSideStore,
        val writes: FakeWrites,
        val calendar: CalendarStore,
        val backend: FakeCalendarBackend,
        val marked: MutableList<String>,
    )

    private suspend fun TestScope.stores(event: EventInstanceOut): Stores {
        val backend = FakeCalendarBackend()
        backend.events[YearMonth.of(2026, 12)] = listOf(event)
        backend.single[EventKey.of(event)] = event
        backend.calendars = listOf(work(), calendar("personal").copy(displayName = "Personal", identityId = "id-1"))
        backend.identities = mapOf("id-1" to sam)
        val store =
            CalendarStore(backend, MemoryCalendarCopy(), backgroundScope, {
                BERLIN
            }, { LocalDate.of(2026, 12, 21) }, { now.toEpochMilli() })
        store.follow(live, reachability)
        runCurrent()
        store.open()
        val page =
            EventPageStore(EventKey.of(event), store, backend, backgroundScope, { BERLIN }, { now.toEpochMilli() })
        val writes = FakeWrites(backend)
        val marked = mutableListOf<String>()
        val mail = InvitationMail({ InvitationMail.MailState(it, "acc", isSeen = false) }) { marked += it.messageId }
        return Stores(EventOwnSideStore(page, store, writes, mail, { now }, { clock }), writes, store, backend, marked)
    }

    @Test
    fun anInvitationAsksFirstAndSendsTheChosenAnswerToTheOrganizer() =
        runTest {
            val s = stores(invitation())
            s.ownSide.readMailState()
            assertNull(s.ownSide.answer(Reply.Accepted, wholeSeries = false))
            val asking = s.ownSide.state.value.asking!!
            assertEquals("the confirmation opens before anything is sent", 0, s.writes.responds.size)
            assertEquals("Mira Klein", asking.confirmation.recipient)
            assertTrue("the mail is unread: the switch is offered", asking.confirmation.offersMarkRead)

            assertTrue(
                s.ownSide.confirm(EventReplyConfirmation.ReminderChoice.Offset(-15), sendReply = true, markRead = true),
            )
            assertNull("the confirmation closes once the server took the answer", s.ownSide.state.value.asking)
            val sent = s.writes.responds.single()
            assertEquals("id-1", sent.identityId)
            assertEquals(Partstat.Accepted, sent.partstat)
            assertTrue(sent.sendReply)
            assertEquals(listOf(EventReminder(offsetMinutes = -15)), sent.reminders)
            assertEquals(listOf("m41"), s.marked)
            // The page and the List show the server's answer, and the count is read again for the tab.
            assertEquals(
                Partstat.Accepted,
                s.calendar.state.value
                    .event(EventKey.of(invitation()))
                    ?.partstat,
            )
            assertEquals("Sending to Mira Klein…", s.ownSide.status()?.text)
            runCurrent()
            assertTrue(s.backend.invitationsAsked >= 2)
        }

    @Test
    fun aDeclinedEventStaysStruckThroughUntilThePersonLeavesTheCalendar() =
        runTest {
            val s = stores(invitation())
            s.ownSide.answer(Reply.Declined, wholeSeries = true)
            s.ownSide.confirm(null, sendReply = true, markRead = false)

            fun row() =
                CalendarListModel
                    .of(s.calendar.state.value, now, BERLIN, LocalDate.of(2026, 12, 21))
                    .rows
                    .filterIsInstance<CalendarRow.Event>()
                    .firstOrNull { it.event.objectId == "e40" }
            assertEquals("declined here: still drawn, struck through", true, row()?.look?.struck)
            s.calendar.leftCalendar()
            assertNull("after leaving, hidden like every declined event", row())
        }

    /** A refusal is read in the confirmation, which stays open with the note as typed; Cancel keeps the note too. */
    @Test
    fun theNoteSurvivesARefusalAndCancelAndLeavesOnlyWithTheReplyThatCarriedIt() =
        runTest {
            val s = stores(invitation())
            s.writes.failure = ApiError.Detail("This calendar is read-only", 400)
            s.ownSide.answer(Reply.Accepted, wholeSeries = true)
            s.ownSide.note = "Running ten minutes late"
            assertFalse(s.ownSide.confirm(null, sendReply = true, markRead = false))
            assertNotNull("the confirmation stays where the answer was given", s.ownSide.state.value.asking)
            assertEquals(
                "Not sent. This calendar is read-only. Your answer and note are still here.",
                s.ownSide.state.value.failure,
            )
            assertEquals("Running ten minutes late", s.ownSide.note)
            assertEquals(
                Partstat.NeedsAction,
                s.calendar.state.value
                    .event(EventKey.of(invitation()))
                    ?.partstat,
            )
            assertTrue(
                s.calendar.state.value.keptDeclined
                    .isEmpty(),
            )

            s.ownSide.cancel()
            assertNull(s.ownSide.state.value.asking)
            s.ownSide.answer(Reply.Tentative, wholeSeries = true)
            assertEquals("Cancel kept what was typed", "Running ten minutes late", s.ownSide.note)
            assertNull("a fresh confirmation starts without the old refusal", s.ownSide.state.value.failure)

            s.writes.failure = null
            assertTrue(s.ownSide.confirm(null, sendReply = true, markRead = false))
            assertEquals(
                "Running ten minutes late",
                s.writes.responds
                    .last()
                    .comment,
            )
            assertEquals("sent: the next answer starts empty", "", s.ownSide.note)
        }

    /** Send again opens the confirmation once more, with the note the first reply carried. */
    @Test
    fun sendAgainOffersTheAnswerOnRecordWithTheNoteItCarried() =
        runTest {
            val s = stores(invitation())
            s.ownSide.answer(Reply.Declined, wholeSeries = true)
            s.ownSide.note = "Away that week"
            s.ownSide.confirm(null, sendReply = true, markRead = false)

            s.ownSide.sendAgain()
            val again = s.ownSide.state.value.asking!!
            assertEquals(EventReplyConfirmation.Purpose.SendAgain, again.confirmation.purpose)
            assertEquals(Reply.Declined, again.confirmation.reply)
            assertEquals("Declined · to Mira Klein", again.confirmation.recordLine)
            assertEquals("Away that week", s.ownSide.note)
            s.ownSide.confirm(null, sendReply = true, markRead = false)
            assertEquals(2, s.writes.responds.size)
            assertEquals(
                "Away that week",
                s.writes.responds
                    .last()
                    .comment,
            )
            assertEquals(
                Partstat.Declined,
                s.writes.responds
                    .last()
                    .partstat,
            )
        }

    /** An answer that told nobody can be mailed afterwards, with a note, the reminders left alone. */
    @Test
    fun anAnswerThatToldNobodyCanBeMailedAfterwards() =
        runTest {
            val s = stores(invitation(reminders = listOf(EventReminder(offsetMinutes = -60))))
            s.ownSide.answer(Reply.Accepted, wholeSeries = true)
            s.ownSide.confirm(null, sendReply = false, markRead = false)
            assertEquals(true, s.ownSide.status()?.offersSendOne)

            s.ownSide.sendLate()
            val late = s.ownSide.state.value.asking!!
            assertEquals(EventReplyConfirmation.Purpose.SendLate, late.confirmation.purpose)
            s.ownSide.note = "Sorry, forgot to tell you"
            s.ownSide.confirm(late.confirmation.reminder, sendReply = true, markRead = false)
            val sent = s.writes.responds.last()
            assertTrue(sent.sendReply)
            assertEquals(Partstat.Accepted, sent.partstat)
            assertEquals("Sorry, forgot to tell you", sent.comment)
            assertNull(sent.reminders)
        }

    /** Offline nothing is sent: the confirmation stays with a line saying answering needs a connection. */
    @Test
    fun offlineNothingIsSentAndNothingOffersToSendNow() =
        runTest {
            val dead = OwnReplyOut(Partstat.Accepted, "o77", "dead", updatedAt = "2026-12-21T13:02:00Z")
            val s = stores(invitation(partstat = Partstat.Accepted, ownReply = dead))
            s.backend.readFailure = ApiError.Transport("offline")
            val page =
                EventPageStore(
                    EventKey.of(invitation()),
                    s.calendar,
                    s.backend,
                    backgroundScope,
                    { BERLIN },
                    { now.toEpochMilli() },
                )
            val ownSide = EventOwnSideStore(page, s.calendar, s.writes, null, { now }, { clock })
            page.refresh()
            assertTrue(ownSide.isOffline)
            assertEquals(false, ownSide.status()?.offersSendAgain)
            assertEquals(true, ownSide.status()?.waits)

            ownSide.answer(Reply.Declined, wholeSeries = true)
            ownSide.note = "Sorry"
            assertFalse(ownSide.confirm(null, sendReply = true, markRead = false))
            assertEquals(EventReplyConfirmation.NEEDS_CONNECTION, ownSide.state.value.failure)
            assertTrue(s.writes.responds.isEmpty())
            assertEquals("Sorry", ownSide.note)
        }

    /** The bar, and with it the confirmation, waits until the calendar's address and identity are known. */
    @Test
    fun nothingCanBeAnsweredBeforeTheCalendarsAddressIsKnown() =
        runTest {
            val backend = FakeCalendarBackend()
            backend.single[EventKey.of(invitation())] = invitation()
            backend.calendars = listOf(work())
            backend.identities = mapOf("id-1" to sam)
            val store =
                CalendarStore(backend, MemoryCalendarCopy(), backgroundScope, {
                    BERLIN
                }, { LocalDate.of(2026, 12, 21) }, { now.toEpochMilli() })
            val page =
                EventPageStore(
                    EventKey.of(invitation()),
                    store,
                    backend,
                    backgroundScope,
                    { BERLIN },
                    { now.toEpochMilli() },
                )
            val ownSide = EventOwnSideStore(page, store, FakeWrites(backend), null, { now }, { clock })
            page.refresh()
            assertNotNull("the event is on the page", ownSide.event)
            assertFalse("its calendar's address is not read yet", ownSide.canAnswer)
            ownSide.answer(Reply.Accepted, wholeSeries = true)
            assertNull(ownSide.state.value.asking)

            store.open()
            assertTrue(ownSide.canAnswer)
            ownSide.answer(Reply.Accepted, wholeSeries = true)
            assertNotNull(ownSide.state.value.asking)
        }

    // The person's own side mails nobody

    @Test
    fun everyOwnSideChangeSendsOnlyItsOwnFieldAndASeriesChangesAsAWhole() =
        runTest {
            val s = stores(invitation(rrule = "FREQ=WEEKLY", partstat = Partstat.Accepted))
            assertNull(s.ownSide.setReminders(listOf(EventReminder(offsetMinutes = -30))))
            assertNull(s.ownSide.setFree(true))
            assertNull(s.ownSide.move("personal"))

            assertEquals(3, s.writes.updates.size)
            for (request in s.writes.updates) {
                // Nothing a guest sees: the server mails an update only for those.
                assertEquals(
                    EventUpdateRequest(
                        calendarId = request.calendarId,
                        scope = RecurrenceScope.All,
                        reminders = request.reminders,
                        transparency = request.transparency,
                    ),
                    request,
                )
            }
            assertEquals(listOf(EventReminder(offsetMinutes = -30)), s.writes.updates[0].reminders)
            assertEquals("transparent", s.writes.updates[1].transparency)
            assertEquals("personal", s.writes.updates[2].calendarId)
        }

    @Test
    fun anUnchangedReminderListSendsNothing() =
        runTest {
            val s =
                stores(invitation(reminders = listOf(EventReminder(offsetMinutes = -15)), partstat = Partstat.Accepted))
            assertNull(s.ownSide.setReminders(listOf(EventReminder(offsetMinutes = -15))))
            assertTrue(s.writes.updates.isEmpty())
        }

    /** Done on the reminders' list: a refusal keeps the list as the person made it, with the server's words in it; once taken, it closes. */
    @Test
    fun theRemindersListStaysOpenWithARefusalAndClosesOnceTaken() =
        runTest {
            val s =
                stores(invitation(reminders = listOf(EventReminder(offsetMinutes = -15)), partstat = Partstat.Accepted))
            s.ownSide.editReminders()
            s.ownSide.changeReminders(listOf(EventReminder(offsetMinutes = -60)))
            s.writes.failure = ApiError.Detail("This calendar is read-only", 400)
            assertFalse(s.ownSide.saveReminders())
            val open = s.ownSide.state.value.reminders
            assertEquals("the edit is still there", listOf(EventReminder(offsetMinutes = -60)), open?.reminders)
            assertEquals("Not saved. This calendar is read-only. Your reminders are still here.", open?.failure)

            s.writes.failure = null
            assertTrue(s.ownSide.saveReminders())
            assertNull(s.ownSide.state.value.reminders)
            assertEquals(
                listOf(EventReminder(offsetMinutes = -60)),
                s.writes.updates
                    .last()
                    .reminders,
            )
        }
}
