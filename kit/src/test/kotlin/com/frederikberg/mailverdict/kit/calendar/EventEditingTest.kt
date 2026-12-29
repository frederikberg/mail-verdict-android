@file:OptIn(ExperimentalCoroutinesApi::class)

package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventAttendeeOut
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.contacts.NewEventRequest
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The quick sheet, the full form and the one question before mail goes out, against a fake server: what each
 * sends, what each keeps of the person's typing, and when each asks first. The cases are the iPhone kit's
 * (`CalendarEditingTests`), read on Monday 21 December 2026, 14:02 in Berlin, so the two phones create and
 * change events alike.
 */
class EventEditingTest {
    private val now = local("2026-12-21T14:02")
    private val clock = CalendarClock(BERLIN, clock24 = true)
    private val sam = EventOrganizerOut("sam@example.com", "Sam Berger")

    private fun local(text: String): Instant = LocalDateTime.parse(text).atZone(BERLIN).toInstant()

    private fun day(text: String): LocalDate = LocalDate.parse(text)

    private fun guest(
        name: String,
        email: String,
    ) = EventAttendeeOut(email, name, Partstat.NeedsAction, "REQ-PARTICIPANT")

    /** Personal (no address, default reminder 30 min before) and Work (answers as sam@, 15 min). */
    private fun backend(vararg events: EventInstanceOut): FakeCalendarBackend {
        val backend = FakeCalendarBackend()
        backend.calendars =
            listOf(
                calendar("personal").copy(displayName = "Personal", resolvedDefaultReminderMinutes = 30),
                calendar("work").copy(displayName = "Work", identityId = "id-1", resolvedDefaultReminderMinutes = 15),
            )
        backend.identities = mapOf("id-1" to "sam@example.com")
        backend.settings = NewEventSettings(60, "work")
        backend.events[YearMonth.of(2026, 12)] = events.toList()
        for (event in events) backend.single[EventKey.of(event)] = event
        return backend
    }

    private suspend fun TestScope.store(backend: FakeCalendarBackend): CalendarStore {
        val store =
            CalendarStore(backend, MemoryCalendarCopy(), backgroundScope, { BERLIN }, { day("2026-12-21") }, {
                now.toEpochMilli()
            })
        store.open()
        runCurrent()
        return store
    }

    private suspend fun TestScope.quick(
        store: CalendarStore,
        drafts: EventDraftStorage = MemoryEventDrafts(),
        context: QuickEventStore.Context = QuickEventStore.Context(),
    ): QuickEventStore {
        var uids = 0
        val sheet =
            QuickEventStore(context, store, drafts, backgroundScope, { now }, { clock }, 1) { "uid-${++uids}" }
        sheet.open()
        return sheet
    }

    private suspend fun TestScope.form(
        store: CalendarStore,
        mode: EventFormStore.Mode,
        drafts: EventDraftStorage = MemoryEventDrafts(),
        at: Instant = now,
    ): EventFormStore {
        val form = EventFormStore(mode, store, drafts, backgroundScope, { at }, { clock }, 1)
        form.open()
        return form
    }

    // The quick sheet

    @Test
    fun defaultsAreTheSelectedDayAllDayTheLastCalendarAndNoReminderWithoutATime() =
        runTest {
            val store = store(backend())
            store.calendarPicked("personal")
            val sheet = quick(store, context = QuickEventStore.Context(day = day("2026-12-22")))
            sheet.setLine("Lunch with Lena")

            val form = sheet.form()
            assertTrue("no time typed is an all-day event, never an invented time", form.allDay)
            assertEquals(day("2026-12-22"), form.startDay)
            assertEquals("the calendar used last on this phone", "personal", form.calendarId)
            assertEquals("an all-day event gets no reminder by default", emptyList<EventReminder>(), form.reminders)
            assertEquals("New event on Tue 22 Dec", sheet.placeholder)
            assertTrue(
                "a selected day that is not today is pointed out",
                sheet.chips().first { it.chip == QuickEventStore.Chip.Day }.isAmber,
            )

            sheet.setLine("Lunch with Lena 12:30")
            assertFalse(sheet.form().allDay)
            assertEquals("the person's own default length", 60, sheet.form().lengthMinutes)
            assertEquals(
                "the calendar's own default",
                listOf(EventReminder(offsetMinutes = -30)),
                sheet.form().reminders,
            )
        }

    @Test
    fun withoutALastCalendarTheDefaultCalendarIsUsed() =
        runTest {
            val sheet = quick(store(backend()))
            sheet.setLine("Call 15:00")
            assertEquals("the server's default calendar", "work", sheet.form().calendarId)
        }

    @Test
    fun aDefaultCalendarChangedSinceThePickOutranksIt() =
        runTest {
            val backend = backend()
            backend.calendars += calendar("family").copy(displayName = "Family")
            backend.settings = NewEventSettings(60, "personal")
            val store = store(backend)
            store.calendarPicked("work")
            val before = quick(store)
            before.setLine("Call 15:00")
            assertEquals("the pick stands while the setting is as it was", "work", before.form().calendarId)

            backend.settings = NewEventSettings(60, "family")
            store.refresh()
            runCurrent()
            val sheet = quick(store)
            sheet.setLine("Call 15:00")
            assertEquals("the setting changed after the pick: it is the newer word", "family", sheet.form().calendarId)
        }

    /**
     * "New event from this mail" as the first thing a process does: the calendar was never shown, so nothing has
     * read the calendars yet. The sheet reads them before it could say there is none, and the event is added.
     */
    @Test
    fun aSheetOpenedBeforeTheCalendarReadsTheCalendarsAndAdds() =
        runTest {
            val backend = backend()
            val store =
                CalendarStore(backend, MemoryCalendarCopy(), backgroundScope, { BERLIN }, { day("2026-12-21") }, {
                    now.toEpochMilli()
                })
            val sheet =
                quick(store, context = QuickEventStore.Context(title = "Quarterly figures", sourceMessageId = "m-1"))
            sheet.add()
            assertNull(sheet.state.value.notice)
            assertEquals(listOf("Quarterly figures"), backend.created.map { it.summary })
            assertEquals("work", backend.created.single().calendarId)
        }

    /** Only when the calendars really cannot be read does the sheet refuse, and then it says why, keeping the line. */
    @Test
    fun calendarsThatCannotBeReadAreSaidAsSuchNotAsNone() =
        runTest {
            val backend = backend()
            backend.readFailure = ApiError.Transport("no route to host")
            val store =
                CalendarStore(backend, MemoryCalendarCopy(), backgroundScope, { BERLIN }, { day("2026-12-21") }, {
                    now.toEpochMilli()
                })
            val sheet = quick(store, context = QuickEventStore.Context(title = "Quarterly figures"))
            sheet.add()
            assertTrue(backend.created.isEmpty())
            assertEquals("Quarterly figures", sheet.state.value.line)
            assertEquals(
                "The calendars could not be read: the server cannot be reached. What you typed is kept.",
                sheet.state.value.notice,
            )
        }

    /** A time slot pressed and closed without a word leaves nothing behind: "+" opens on the plain defaults. */
    @Test
    fun aSlotClosedWithoutWordsIsNoDraftForTheNextSheet() =
        runTest {
            val store = store(backend())
            val drafts = MemoryEventDrafts()
            val slot = quick(store, drafts, QuickEventStore.Context(day = day("2026-12-22"), minute = 18 * 60))
            assertEquals(18 * 60, slot.state.value.choices.minute)
            slot.flushDraft()
            val plus = quick(store, drafts)
            assertEquals("", plus.state.value.line)
            assertNull("the slot's time stays with the slot", plus.state.value.choices.minute)
            assertTrue(plus.form().allDay)
        }

    @Test
    fun returnAddsTheEventEmptiesTheLineAndKeepsTheDayItOpenedWith() =
        runTest {
            val backend = backend()
            val store = store(backend)
            val drafts = MemoryEventDrafts()
            val sheet = quick(store, drafts, QuickEventStore.Context(day = day("2026-12-22")))

            sheet.setLine("Lunch with Lena tomorrow 12:30")
            sheet.add()
            sheet.setLine("Dentist")
            sheet.add()

            assertEquals(listOf("Lunch with Lena", "Dentist"), backend.created.map { it.summary })
            assertEquals("tomorrow, read on the day it was typed", "2026-12-22T12:30:00", backend.created[0].dtstart)
            assertEquals(
                "the next line still defaults to the opened day",
                "2026-12-22T00:00:00Z",
                backend.created[1].dtstart,
            )
            assertEquals(
                "each add is its own event",
                2,
                backend.created
                    .mapNotNull { it.uid }
                    .toSet()
                    .size,
            )
            assertEquals("", sheet.state.value.line)
            assertEquals(
                "Added: Dentist, Tue 22 Dec",
                sheet.state.value.added
                    ?.message,
            )
            assertEquals("New event on Tue 22 Dec", sheet.placeholder)
            assertNull(sheet.state.value.question)
            assertTrue(
                "the List shows it at once",
                store.state.value.events.values.flatten().any {
                    it.summary ==
                        "Dentist"
                },
            )
            assertNull("nothing is left to restore once the server has the event", drafts.loadQuick().current)
        }

    /** The List brings the added event to its top, and the strip and the title go with it to the event's day. */
    @Test
    fun anAddShowsItsRowInTheListAndSelectsItsDay() =
        runTest {
            val store = store(backend())
            val sheet = quick(store, context = QuickEventStore.Context(day = day("2026-12-22")))
            sheet.setLine("Lunch with Lena 12:30")
            sheet.add()

            val added =
                sheet.state.value.added
                    ?.key
            assertNotNull(added)
            assertEquals("the strip names the day the List shows", day("2026-12-22"), store.state.value.selectedDay)
            assertEquals(
                added,
                store.state.value.reveal
                    ?.key,
            )
            assertEquals(
                day("2026-12-22"),
                store.state.value.reveal
                    ?.day,
            )
        }

    @Test
    fun fromAMailOrAPersonTheSheetOpensWithTheSubjectOrTheirNameAndKeepsTheMail() =
        runTest {
            val backend = backend()
            val store = store(backend)
            val fromMail =
                quick(
                    store,
                    context = QuickEventStore.Context.of(NewEventRequest.from("Re: AW: Climbing on Saturday?", "m1")),
                )
            assertEquals("Climbing on Saturday?", fromMail.state.value.line)
            fromMail.setLine("Climbing on Saturday? 10:00")
            fromMail.add()
            assertEquals("m1", backend.created.last().sourceMessageId)

            val lena =
                quick(
                    store,
                    context =
                        QuickEventStore.Context.of(
                            NewEventRequest(personName = "Lena Hofmann", personEmail = "lena@example.com"),
                        ),
                )
            assertEquals("with Lena", lena.state.value.line)
            assertEquals("Lena Hofmann is not a guest", lena.preview()?.uninvited)
            val nameOnly =
                quick(store, context = QuickEventStore.Context.of(NewEventRequest(personName = "Lena Hofmann")))
            assertEquals("with Lena", nameOnly.state.value.line)
            assertNull("without an address there is no one to invite", nameOnly.preview()?.uninvited)
        }

    @Test
    fun anEmptyTitleIsNeverSaved() =
        runTest {
            val backend = backend()
            val sheet = quick(store(backend))
            sheet.setLine("tomorrow 12:30")
            sheet.add()
            assertTrue(backend.created.isEmpty())
            assertTrue(sheet.state.value.titleMissing)
            assertEquals("Give it a title", sheet.placeholder)
            assertEquals("what was typed stays", "tomorrow 12:30", sheet.state.value.line)
        }

    @Test
    fun theLineSurvivesClosingTheSheetAndAServerRefusal() =
        runTest {
            val backend = backend()
            val store = store(backend)
            val drafts = MemoryEventDrafts()
            val first = quick(store, drafts)
            first.setLine("Call plumber fri")
            first.flushDraft()

            val reopened = quick(store, drafts)
            assertEquals("Call plumber fri", reopened.state.value.line)

            backend.createFailure = ApiError.Detail("This calendar is read-only", 400)
            reopened.add()
            assertEquals("a refusal empties nothing", "Call plumber fri", reopened.state.value.line)
            assertEquals("Not added: This calendar is read-only. What you typed is kept.", reopened.state.value.notice)
            assertEquals("Call plumber fri", drafts.loadQuick().current?.line)

            // A server that says only its status is put in words: "Not Found" alone is no sentence.
            backend.createFailure = ApiError.Detail("Not Found", 404)
            reopened.add()
            assertEquals(
                "Not added: the calendar was not found on the server; pick another one. What you typed is kept.",
                reopened.state.value.notice,
            )
        }

    @Test
    fun aContextSetsAKeptDraftAsideAndOffersItInsteadOfLosingIt() =
        runTest {
            val store = store(backend())
            val drafts = MemoryEventDrafts()
            val first = quick(store, drafts)
            first.setLine("Call plumber fri")
            first.flushDraft()

            val lena = EventForm.Guest("lena@example.com", "Lena Hofmann")
            val withLena = quick(store, drafts, QuickEventStore.Context(person = lena))
            assertEquals("with Lena", withLena.state.value.line)
            assertEquals(
                "Call plumber fri",
                withLena.state.value.earlierDraft
                    ?.line,
            )
            assertEquals("her name invites nobody", "Lena Hofmann is not a guest", withLena.preview()?.uninvited)
            assertEquals(emptyList<EventForm.Guest>(), withLena.form().guests)

            withLena.useEarlierDraft()
            assertEquals("Call plumber fri", withLena.state.value.line)
        }

    /** Three things for tomorrow name the day once: after an add the next line starts on its day. */
    @Test
    fun theNextLineStartsOnTheDayJustUsed() =
        runTest {
            val sheet = quick(store(backend()))
            val today = sheet.form().startDay
            sheet.setLine("Lunch tomorrow 12:30")
            val tomorrow = sheet.form().startDay
            assertNotEquals(today, tomorrow)
            sheet.add()
            sheet.setLine("Call the landlord 15:00")
            assertEquals(tomorrow, sheet.form().startDay)
        }

    /**
     * An add kept on this phone says so only while it waits: once the queue has sent it, the confirmation says it was
     * added, and Undo takes back the server's copy.
     */
    @Test
    fun aQueuedAddSaysAddedOnceSentAndUndoTakesBackTheServersCopy() =
        runTest {
            val backend = backend()
            val store = store(backend)
            backend.createFailure = ApiError.Transport("unreachable")
            val sheet = quick(store)
            sheet.setLine("Collect parcel 18:00")
            sheet.add()
            assertEquals(
                "Saved on this phone, waiting for a connection: Collect parcel, Mon 21 Dec, 18:00",
                sheet.state.value.added
                    ?.message,
            )

            backend.createFailure = null
            store.drain()
            runCurrent()
            assertTrue(
                store.state.value.queue
                    .isEmpty(),
            )
            assertEquals(
                "Added: Collect parcel, Mon 21 Dec, 18:00",
                sheet.state.value.added
                    ?.message,
            )
            assertTrue(sheet.canUndo)

            sheet.undo()
            assertEquals("the delivered event is deleted, not a queue entry that is gone", 1, backend.deletes.size)
            assertEquals("Collect parcel 18:00", sheet.state.value.line)
        }

    /**
     * Undo pressed while the queue is sending the add: the take-back waits for that send and deletes what the server
     * made, so the event the person undid does not stay behind.
     */
    @Test
    fun undoOfAQueuedAddWhileItIsBeingSentDeletesTheServersCopy() =
        runTest {
            val backend = backend()
            val store = store(backend)
            backend.createFailure = ApiError.Transport("unreachable")
            val sheet = quick(store)
            sheet.setLine("Collect parcel 18:00")
            sheet.add()
            runCurrent()
            backend.createFailure = null
            backend.createDelayMs = 1_000
            val tries = backend.created.size
            backgroundScope.launch { store.drain() }
            runCurrent()
            assertEquals("the send is out", tries + 1, backend.created.size)

            val undo = backgroundScope.launch { sheet.undo() }
            advanceTimeBy(2_000)
            runCurrent()
            assertTrue(undo.isCompleted)
            assertEquals(listOf("srv-uid-1"), backend.deletes.map { it.first })
            assertTrue(
                store.state.value.events.values
                    .flatten()
                    .none { it.uid == "uid-1" },
            )
            assertEquals("Collect parcel 18:00", sheet.state.value.line)
        }

    /**
     * The app ends while a queued add still offers Undo: the add was kept with the copy at once, so it reaches the
     * server at the next start. Nothing is held back for the Undo, so nothing is lost by leaving.
     */
    @Test
    fun aQueuedAddReachesTheServerWhenTheAppEndsInsideItsUndo() =
        runTest {
            val backend = backend()
            val copy = MemoryCalendarCopy()
            val ended = kotlinx.coroutines.CoroutineScope(coroutineContext + kotlinx.coroutines.Job())
            val first = CalendarStore(backend, copy, ended, { BERLIN }, { day("2026-12-21") }, { now.toEpochMilli() })
            first.open()
            runCurrent()
            backend.createFailure = ApiError.Transport("unreachable")
            val sheet =
                QuickEventStore(QuickEventStore.Context(), first, MemoryEventDrafts(), ended, { now }, { clock }, 1) {
                    "uid-1"
                }
            sheet.open()
            sheet.setLine("Collect parcel 18:00")
            sheet.add()
            runCurrent()
            assertTrue(sheet.canUndo)
            ended.coroutineContext[kotlinx.coroutines.Job]!!.cancel()

            backend.createFailure = null
            val next =
                CalendarStore(backend, copy, backgroundScope, { BERLIN }, { day("2026-12-21") }, {
                    now.toEpochMilli()
                })
            next.open()
            runCurrent()
            assertEquals("Collect parcel", backend.created.last().summary)
            assertTrue(copy.queue.isEmpty())
        }

    @Test
    fun offlineAnEventWithoutGuestsIsQueuedAndOneWithGuestsIsKeptAsADraft() =
        runTest {
            val backend = backend()
            val store = store(backend)
            backend.createFailure = ApiError.Transport("unreachable")
            val sheet = quick(store)

            sheet.setLine("Collect parcel 18:00")
            sheet.add()
            assertEquals(
                listOf("Collect parcel"),
                store.state.value.queue
                    .map { it.request.summary },
            )
            assertEquals(
                "Saved on this phone, waiting for a connection: Collect parcel, Mon 21 Dec, 18:00",
                sheet.state.value.added
                    ?.message,
            )
            assertEquals("", sheet.state.value.line)

            sheet.setLine("Workshop 10:00 /work")
            sheet.setGuests(listOf(EventForm.Guest("ben@example.com", "Ben Fischer")))
            sheet.add()
            assertEquals(
                EventQuestion.Kind.SendInvitations,
                sheet.state.value.question
                    ?.kind,
            )
            sheet.answer(mail = true)
            assertEquals("an invitation is never queued to go out hours later", 1, store.state.value.queue.size)
            assertEquals(
                "Invitations can only be sent with a connection. Your event is kept as a draft.",
                sheet.state.value.notice,
            )
            assertEquals("Workshop 10:00 /work", sheet.state.value.line)
        }

    @Test
    fun guestsTurnReturnIntoTheQuestionAndSaveWithoutSendingMailsNobody() =
        runTest {
            val backend = backend()
            val sheet = quick(store(backend))
            sheet.setLine("Workshop tomorrow 10:00 /work")
            sheet.setGuests(listOf(EventForm.Guest("ben@example.com", "Ben Fischer")))

            sheet.add()
            assertTrue("nothing goes out before the person answers", backend.created.isEmpty())
            assertEquals(
                "An invitation is mailed to ben@example.com from sam@example.com. " +
                    "It is sent at once and cannot be recalled.",
                sheet.state.value.question
                    ?.message,
            )

            sheet.answer(mail = false)
            assertEquals(
                "the guest stays on the event",
                listOf(
                    "ben@example.com",
                ),
                backend.created.first().attendees?.map {
                    it.email
                },
            )
            assertEquals(false, backend.created.first().notify)
        }

    @Test
    fun takingAReadingBackLeavesItAsTitleText() =
        runTest {
            val sheet = quick(store(backend()))
            sheet.setLine("Dinner fri sat")
            assertEquals(day("2026-12-26"), sheet.form().startDay)
            assertEquals(
                "sat",
                sheet
                    .preview()
                    ?.time
                    ?.first()
                    ?.takeBack,
            )

            sheet.takeBack("sat")
            assertEquals(day("2026-12-25"), sheet.form().startDay)
            assertEquals("Dinner sat", sheet.form().title)
        }

    @Test
    fun aPickedChipReplacesTheTypedValueInTheLine() =
        runTest {
            val sheet = quick(store(backend()))
            sheet.setLine("Dentist wed 15:00")
            sheet.pickTime(16 * 60 + 30)
            assertEquals("Dentist wed", sheet.state.value.line)
            assertEquals(16 * 60 + 30, sheet.form().startMinute)
            sheet.setLine("Dentist wed at 9")
            assertEquals("a time typed after the pick is the newer one", 9 * 60, sheet.form().startMinute)
        }

    @Test
    fun undoRemovesTheAddedEventWithoutMailAndBringsTheLineBack() =
        runTest {
            val backend = backend()
            val store = store(backend)
            val sheet = quick(store)
            sheet.setLine("Lunch 12:30")
            sheet.add()
            assertTrue(sheet.canUndo)

            sheet.undo()
            assertEquals(1, backend.deletes.size)
            assertEquals(
                false,
                backend.deletes
                    .first()
                    .second
                    ?.notify,
            )
            assertEquals("Lunch 12:30", sheet.state.value.line)
            assertFalse(
                store.state.value.events.values
                    .flatten()
                    .any { it.summary == "Lunch" },
            )
        }

    @Test
    fun noUndoIsOfferedAfterInvitationsWereMailed() =
        runTest {
            val backend = backend()
            backend.mailed = EventMailOut(invited = listOf("ben@example.com"))
            val sheet = quick(store(backend))
            sheet.setLine("Workshop 10:00 /work")
            sheet.setGuests(listOf(EventForm.Guest("ben@example.com")))
            sheet.add()
            sheet.answer(mail = true)
            assertEquals(
                false,
                sheet.state.value.added
                    ?.canUndo,
            )
            assertFalse(sheet.canUndo)
            sheet.undo()
            assertTrue(backend.deletes.isEmpty())
        }

    @Test
    fun typingDuringASlowAddStaysInTheLine() =
        runTest {
            val backend = backend()
            backend.createDelayMs = 200
            val sheet = quick(store(backend))
            sheet.setLine("Dentist wed 15:00")
            val adding = launch { sheet.add() }
            advanceTimeBy(50)
            sheet.setLine("Dentist wed 15:00 Lunch fri")
            adding.join()
            assertEquals(listOf("Dentist"), backend.created.map { it.summary })
            assertEquals("the next line, typed while the first was on its way", "Lunch fri", sheet.state.value.line)

            sheet.setLine("Call Ben")
            val second = launch { sheet.add() }
            advanceTimeBy(50)
            sheet.setLine("Something else entirely")
            second.join()
            assertEquals("Something else entirely", sheet.state.value.line)
        }

    @Test
    fun undoAfterAnAddBringsBackTheChoicesAndNeverOverwritesANewLine() =
        runTest {
            val sheet = quick(store(backend()))
            sheet.setLine("Lunch")
            sheet.pickTime(13 * 60)
            sheet.add()
            sheet.undo()
            assertEquals("Lunch", sheet.state.value.line)
            assertEquals("the time picked comes back too", 13 * 60, sheet.form().startMinute)

            sheet.add()
            sheet.setLine("Dinner")
            sheet.undo()
            assertEquals("the line being typed stays", "Dinner", sheet.state.value.line)
            assertEquals(
                "the undone event is offered, not lost",
                "Lunch",
                sheet.state.value.earlierDraft
                    ?.line,
            )
        }

    @Test
    fun openingTheTimePickerOnAnAllDayEventMakesWhatItShowsTheTime() =
        runTest {
            val sheet = quick(store(backend()))
            sheet.setLine("Dentist wed")
            assertTrue(sheet.form().allDay)
            sheet.toggleChip(QuickEventStore.Chip.Time)
            assertFalse(sheet.form().allDay)
            assertEquals(sheet.timeWheelMinute, sheet.form().startMinute)
        }

    // The full form

    private fun dentist(reminders: List<EventReminder> = listOf(EventReminder(offsetMinutes = -30))) =
        event(
            "e3",
            local("2026-12-23T15:00").toString(),
            local("2026-12-23T15:45").toString(),
            summary = "Dentist",
            calendar = "personal",
            location = "Praxis Dr. Weber",
        ).copy(tz = "Europe/Berlin", description = "Bring the card", reminders = reminders)

    /** The server refuses a move to another calendar account, so an event that exists is offered none of its calendars. */
    @Test
    fun anExistingEventIsOfferedOnlyCalendarsOfItsOwnAccount() =
        runTest {
            val backend = backend(dentist())
            backend.calendars = backend.calendars + calendar("elsewhere").copy(davAccountId = "dav-2")
            val store = store(backend)

            val edit = form(store, EventFormStore.Mode.Edit(EventKey.of(dentist())))
            assertEquals(emptyList<String>(), edit.calendarChoices.map { it.id }.filter { it == "elsewhere" })
            assertTrue(edit.calendarChoices.any { it.id == "work" })
            val new = form(store, EventFormStore.Mode.New(EventForm(startDay = day("2026-12-22"))))
            assertTrue(new.calendarChoices.any { it.id == "elsewhere" })
        }

    @Test
    fun anEditSendsOnlyWhatChangedAndClearsWithEmptyValues() =
        runTest {
            val backend = backend(dentist())
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(dentist())))

            editor.update { it.copy(title = "Dentist (check-up)") }
            editor.update { it.copy(place = "") }
            editor.update { it.copy(reminders = emptyList()) }
            val outcome = editor.save()

            val request = backend.updates.first().second
            assertEquals("Dentist (check-up)", request.summary)
            assertEquals("a cleared place is sent empty; the server leaves null alone", "", request.location)
            assertEquals(emptyList<EventReminder>(), request.reminders)
            assertNull("untouched times are not written back", request.dtstart)
            assertNull(request.description)
            assertNull(request.rrule)
            assertNull(request.calendarId)
            assertEquals(EventFormStore.Outcome.Saved(EventKey.of(dentist()), "Saved"), outcome)
        }

    @Test
    fun aRemovedReminderComesBackWithUndoWhereItStood() =
        runTest {
            val reminders = listOf(EventReminder(offsetMinutes = -60), EventReminder(offsetMinutes = -30))
            val editor = form(store(backend(dentist(reminders))), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.removeReminder(0)
            assertEquals(
                "Reminder removed",
                editor.state.value.removal
                    ?.message,
            )
            editor.update { it.copy(title = "Dentist (check-up)") }
            assertNull("Undo is for the last change only", editor.state.value.removal)

            editor.removeReminder(0)
            editor.undoRemoval()
            assertEquals(listOf(EventReminder(offsetMinutes = -30)), editor.state.value.form.reminders)
            assertEquals("what was changed since stays", "Dentist (check-up)", editor.state.value.form.title)
        }

    @Test
    fun endsBeforeStartsCannotBeSaved() =
        runTest {
            val backend = backend(dentist())
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.update { it.withEnd(day("2026-12-23"), 14 * 60) }
            assertEquals("Ends before it starts", editor.saveBlockReason)
            assertNull(editor.save())
            assertTrue(backend.updates.isEmpty())
        }

    @Test
    fun changingStartsMovesEndsAndKeepsTheLength() =
        runTest {
            val editor = form(store(backend(dentist())), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.update { it.withStart(day("2026-12-24"), 9 * 60) }
            assertEquals(LocalDateTime.parse("2026-12-24T09:45"), editor.state.value.form.end)
        }

    @Test
    fun aRuleTheFormCannotShowIsKeptUntilAnotherIsPicked() =
        runTest {
            val series = dentist().copy(rrule = "FREQ=MONTHLY;BYSETPOS=-1;BYDAY=MO,TU", isRecurring = true)
            val backend = backend(series)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(series)))
            assertTrue(
                editor.state.value.form
                    .keepsUnknownRule(BERLIN),
            )

            editor.update { it.copy(title = "Dentist, again") }
            editor.save()
            val request = backend.updates.first().second
            assertNull("the stored rule is left as it is", request.rrule)
            assertEquals("Dentist, again", request.summary)
        }

    @Test
    fun aRefusedSaveKeepsTheFormOpenWithTheServersReason() =
        runTest {
            val backend = backend(dentist())
            backend.writeFailure = ApiError.Detail("This calendar is read-only", 400)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.update { it.copy(title = "Dentist!") }
            assertNull(editor.save())
            assertEquals(
                "Not saved: This calendar is read-only. Pick another calendar.",
                editor.state.value.saveFailure,
            )
            assertEquals("Dentist!", editor.state.value.form.title)
        }

    @Test
    fun aMoveToAnotherAccountsCalendarIsRefusedInTheServersWords() =
        runTest {
            val backend = backend(dentist())
            val reason = "an event cannot be moved to a calendar of another calendar account"
            backend.writeFailure = ApiError.Detail(reason, 409)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.update { it.copy(title = "Dentist!") }
            assertNull(editor.save())
            assertEquals("Not saved: $reason", editor.state.value.saveFailure)
            assertEquals("Dentist!", editor.state.value.form.title)
        }

    @Test
    fun anEditOfAnEventDeletedElsewhereSaysItIsGoneAndKeepsWhatWasTyped() =
        runTest {
            val backend = backend(dentist())
            val store = store(backend)
            backend.writeFailure = ApiError.Detail("Event not found", 404)
            val editor = form(store, EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.update { it.copy(title = "Dentist!") }
            assertNull(editor.save())
            val said =
                editor.state.value.saveFailure
                    .orEmpty()
            assertTrue(said, said.contains("no longer on the server"))
            assertFalse("the server's raw words are not shown", said.contains("Event not found"))
            assertEquals("Dentist!", editor.state.value.form.title)
            assertNull("the List lets it go", store.state.value.event(EventKey.of(dentist())))
        }

    @Test
    fun aNewEventsDraftIsTheWholeFormAndComesBack() =
        runTest {
            val store = store(backend())
            val drafts = MemoryEventDrafts()
            val prefill = EventForm(startDay = day("2026-12-22"))
            val first = form(store, EventFormStore.Mode.New(prefill), drafts)
            first.update { it.copy(title = "Book club") }
            first.update { it.copy(notes = "Chapter 4") }
            first.flushDraft()

            val reopened = form(store, EventFormStore.Mode.New(prefill), drafts)
            assertEquals("Book club", reopened.state.value.form.title)
            assertEquals("Chapter 4", reopened.state.value.form.notes)
            assertEquals("Restored what you had typed at 14:02.", reopened.state.value.restoredLine)
        }

    @Test
    fun anEditsDraftIsLaidOverTheEventAsItIsNowAndSaysWhenItChangedSince() =
        runTest {
            val backend = backend(dentist())
            val store = store(backend)
            val drafts = MemoryEventDrafts()
            val first = form(store, EventFormStore.Mode.Edit(EventKey.of(dentist())), drafts)
            first.update { it.copy(title = "Dentist, bring X-rays") }
            first.flushDraft()

            // Elsewhere, the place changes; the draft holds only the title.
            store.take(dentist().copy(location = "Praxis Dr. Klein", sequence = 1))

            val later = now.plusSeconds(2 * 86400)
            val reopened = form(store, EventFormStore.Mode.Edit(EventKey.of(dentist())), drafts, later)
            assertEquals("the person's change", "Dentist, bring X-rays", reopened.state.value.form.title)
            assertEquals(
                "the event as it is now, never last week's",
                "Praxis Dr. Klein",
                reopened.state.value.form.place,
            )
            assertEquals(
                "Restored your changes to the title from Mon 21 Dec, 14:02. " +
                    "The event changed since; your changes are laid over it.",
                reopened.state.value.restoredLine,
            )
        }

    @Test
    fun discardingTheRestoredDraftCanBeUndoneAndKeepsItUntilTheFormCloses() =
        runTest {
            val store = store(backend(dentist()))
            val drafts = MemoryEventDrafts()
            val key = EventKey.of(dentist())
            val first = form(store, EventFormStore.Mode.Edit(key), drafts)
            first.update { it.copy(notes = "Ask about the crown") }
            first.flushDraft()

            val reopened = form(store, EventFormStore.Mode.Edit(key), drafts)
            reopened.discardRestored()
            assertEquals("Bring the card", reopened.state.value.form.notes)
            reopened.flushDraft()
            assertNotNull("a slip costs nothing, even if the app leaves now", drafts.load(EventDraftKey.Edit(key)))

            reopened.undoRemoval()
            assertEquals("Ask about the crown", reopened.state.value.form.notes)
            assertNotNull(reopened.state.value.restoredLine)
        }

    @Test
    fun moreShowsTheLineJustTypedAndOffersTheOlderDraft() =
        runTest {
            val store = store(backend())
            val drafts = MemoryEventDrafts()
            val older = form(store, EventFormStore.Mode.New(EventForm(startDay = day("2026-12-21"))), drafts)
            older.update { it.copy(title = "Book club") }
            older.flushDraft()

            val prefill = EventForm(title = "Lunch with Lena", startDay = day("2026-12-22"))
            val more = form(store, EventFormStore.Mode.New(prefill), drafts)
            assertEquals("Lunch with Lena", more.state.value.form.title)
            assertEquals("Book club", more.state.value.earlierDraftTitle)
            more.flushDraft()
            assertEquals("the older draft is not overwritten by the new form's", 1, drafts.loadSetAside().size)

            more.useEarlierDraft()
            assertEquals("Book club", more.state.value.form.title)
            assertEquals("what the form held is kept in turn", "Lunch with Lena", more.state.value.earlierDraftTitle)

            more.dismissEarlierDraft()
            assertNull(more.state.value.earlierDraftTitle)
            assertTrue(drafts.loadSetAside().isEmpty())
            more.undoDismissEarlier()
            assertEquals("Lunch with Lena", more.state.value.earlierDraftTitle)
            assertNull(more.state.value.dismissedEarlier)
        }

    @Test
    fun theSameFormBroughtBackAfterTheProcessEndedShowsEverythingTypedWithItsNotice() =
        runTest {
            val store = store(backend())
            val drafts = MemoryEventDrafts()
            // More from the quick sheet: the line's reading is the prefill, and the person goes on in the form.
            val prefill = EventForm(title = "Pottery class", startDay = day("2026-12-24"))
            val first = form(store, EventFormStore.Mode.New(prefill), drafts)
            first.update { it.withAllDay(false).copy(startMinute = 9 * 60, place = "Old mill") }
            first.flushDraft()

            val resumed =
                EventFormStore(
                    EventFormStore.Mode.New(prefill),
                    store,
                    drafts,
                    backgroundScope,
                    { now },
                    { clock },
                    1,
                    resumed = true,
                )
            resumed.open()
            val form = resumed.state.value.form
            assertEquals("Old mill", form.place)
            assertFalse(form.allDay)
            assertEquals(9 * 60, form.startMinute)
            assertNotNull("it says what came back, as the contact form does", resumed.state.value.restoredLine)
            assertNull("its own draft is not offered to it as an earlier one", resumed.state.value.earlierDraftTitle)
            assertTrue(drafts.loadSetAside().isEmpty())
        }

    @Test
    fun returnInTheTitleConfirmsIt() =
        runTest {
            val editor = form(store(backend(dentist())), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            assertTrue(editor.setTitle("Dentist\n"))
            assertEquals("Dentist", editor.state.value.form.title)
        }

    @Test
    fun switchingAnEditToAllDayFitsATimedReminderAndOffersUndo() =
        runTest {
            val editor = form(store(backend(dentist())), EventFormStore.Mode.Edit(EventKey.of(dentist())))
            editor.setAllDay(true)
            assertEquals(listOf(EventReminder(offsetMinutes = 9 * 60)), editor.state.value.form.reminders)
            assertNotNull(editor.state.value.removal)
            editor.undoRemoval()
            assertEquals(listOf(EventReminder(offsetMinutes = -30)), editor.state.value.form.reminders)
            assertTrue(editor.state.value.form.allDay)
        }

    @Test
    fun guestsPickedReachTheEventAtOnceAndDoneKeepsATypedAddress() {
        val seen = mutableListOf<List<EventForm.Guest>>()
        val picker = GuestPicker(emptyList()) { seen += it }
        picker.add(EventForm.Guest("lena@example.com", "Lena Hofmann"))
        assertEquals("Back after this keeps Lena", listOf("lena@example.com"), seen.last().map { it.email })

        picker.remove(EventForm.Guest("lena@example.com"))
        assertEquals(emptyList<EventForm.Guest>(), seen.last())
        picker.undoRemoval()
        assertEquals(listOf("lena@example.com"), seen.last().map { it.email })

        assertTrue(picker.finish(" ben@example.com ", emptyList()))
        assertEquals(listOf("lena@example.com", "ben@example.com"), seen.last().map { it.email })
        assertFalse("a name is no address", picker.finish("Ben Fisch", emptyList()))
    }

    // The one question

    private fun review(
        attendees: List<EventAttendeeOut>,
        recurring: Boolean,
    ) = event(
        "e7",
        local("2026-12-21T11:00").toString(),
        local("2026-12-21T12:30").toString(),
        summary = "Design review",
        calendar = "work",
        recurrenceId = if (recurring) "20261221T100000Z" else null,
    ).copy(
        tz = "Europe/Berlin",
        rrule = if (recurring) "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO" else null,
        organizer = if (attendees.isEmpty()) null else sam,
        attendees = attendees,
        reminders = listOf(EventReminder(offsetMinutes = -15)),
    )

    private val threeGuests =
        listOf(
            guest("Sam Berger", "sam@example.com"),
            guest("Mira Klein", "mira.klein@example.com"),
            guest("Ben Fischer", "ben@example.com"),
            guest("Ada Lovelace", "ada@example.org"),
        )

    private suspend fun TestScope.question(
        event: EventInstanceOut,
        change: (EventForm) -> EventForm,
    ): EventQuestion? {
        val backend = backend(event)
        val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(event)))
        editor.update(change)
        editor.save()
        return editor.state.value.question
    }

    @Test
    fun whichPartsTheQuestionShowsFollowsTheEvent() =
        runTest {
            val rename = { form: EventForm -> form.copy(title = "Design review 2") }
            assertNull("a single event without guests asks nothing", question(review(emptyList(), false), rename))

            val series = question(review(emptyList(), true), rename)
            assertEquals("Only this event, 21 Dec", series?.scope?.thisLabel)
            assertNull(series?.mail)
            assertEquals("Design review repeats every 2 weeks on Monday.", series?.message)

            val guests = question(review(threeGuests, false), rename)
            assertNull(guests?.scope)
            assertEquals("Tell the 3 guests by mail", guests?.mail?.switchTitle)
            assertEquals("Save and mail 3 guests", guests?.confirmTitle(mail = true, wholeSeries = false))
            assertEquals("Save without mailing", guests?.confirmTitle(mail = false, wholeSeries = false))

            val both = question(review(threeGuests, true), rename)
            assertNotNull(both?.scope)
            assertNotNull(both?.mail)

            val listChanged =
                question(review(threeGuests, true)) { form ->
                    form.copy(
                        guests =
                            form.guests.filterNot { it.email == "ben@example.com" } +
                                EventForm.Guest("lena@example.com", "Lena Hofmann"),
                    )
                }
            assertNull("a guest list belongs to the whole series", listChanged?.scope)
            assertNotNull("and the question says so", listChanged?.seriesNote)
            assertEquals(
                listOf("Lena Hofmann gets an invitation", "Ben Fischer gets a cancellation", "2 guests get an update"),
                listChanged?.mail?.lines,
            )
            assertEquals("Save all and mail 4 guests", listChanged?.confirmTitle(mail = true, wholeSeries = false))

            val firstGuest =
                question(review(emptyList(), false)) { it.copy(guests = listOf(EventForm.Guest("lena@example.com"))) }
            assertEquals(
                "the first guest of an event is invited, not updated",
                EventQuestion.Kind.SendInvitations,
                firstGuest?.kind,
            )
        }

    @Test
    fun aChangeOfOnlyThePersonsOwnSideAsksNothingAndMailsNobody() =
        runTest {
            val event = review(threeGuests, true)
            val backend = backend(event)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(event)))
            editor.update { it.copy(reminders = listOf(EventReminder(offsetMinutes = -60))) }
            editor.update { it.copy(free = true) }
            val outcome = editor.save()
            assertNull(editor.state.value.question)
            assertNotNull(outcome)
            val request = backend.updates.first().second
            assertEquals(false, request.notify)
            assertEquals("transparent", request.transparency)
        }

    @Test
    fun theAnswerIsSentAsChosenAndTheMessageSaysWhatTheServerMailed() =
        runTest {
            val event = review(threeGuests, true)
            val backend = backend(event)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(event)))
            editor.update { it.withStart(day("2026-12-21"), 12 * 60) }
            editor.save()
            assertNotNull(editor.state.value.question)

            backend.mailed =
                EventMailOut(updated = listOf("mira.klein@example.com", "ben@example.com", "ada@example.org"))
            val outcome = editor.answer(mail = true, wholeSeries = false)
            val request = backend.updates.first().second
            assertEquals(true, request.notify)
            assertEquals(RecurrenceScope.This, request.scope)
            assertEquals("20261221T100000Z", request.recurrenceId)
            assertEquals("2026-12-21T11:00:00Z", request.dtstart)
            assertEquals("Moved, 3 guests told", outcome?.message)
        }

    @Test
    fun withoutMailTheChangeSaysNothingAboutGuests() =
        runTest {
            val event = review(threeGuests, false)
            val backend = backend(event)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(event)))
            editor.update { it.copy(title = "Design review, round three") }
            editor.save()
            val outcome = editor.answer(mail = false, wholeSeries = false)
            val request = backend.updates.first().second
            assertEquals(false, request.notify)
            assertNull(request.scope)
            assertEquals("Saved", outcome?.message)
        }

    @Test
    fun aChangeFromOneOccurrenceThatReachesTheWholeSeriesAlwaysAsksAndSaysSo() =
        runTest {
            val series = review(emptyList(), true)
            val backend = backend(series)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(series)))
            editor.update { it.copy(rrule = null) }
            editor.save()

            assertTrue("Repeat: Never on one occurrence is not saved without asking", backend.updates.isEmpty())
            val asked = editor.state.value.question
            assertNotNull(asked)
            assertNull("there is nothing to choose: the rule belongs to every event", asked?.scope)
            assertTrue(asked?.seriesNote?.contains("only the first event of the series stays") == true)
            assertEquals("Save for all events", asked?.confirmTitle(mail = true, wholeSeries = false))

            editor.answer(mail = true, wholeSeries = false)
            val request = backend.updates.first().second
            assertEquals(RecurrenceScope.All, request.scope)
            assertEquals("", request.rrule)
            assertEquals("no mail switch was shown, so nobody is mailed", false, request.notify)

            val moved = question(series) { it.copy(calendarId = "personal") }
            assertNotNull("moving one occurrence's calendar moves the series, so it asks", moved?.seriesNote)
            assertNull("and mails nobody: the calendar is the person's own side", moved?.mail)
        }

    @Test
    fun aNewTimeTogetherWithASeriesWideChangeSaysItReachesEveryEvent() =
        runTest {
            val asked =
                question(review(threeGuests, true)) {
                    it.withStart(it.startDay, 12 * 60).copy(
                        guests =
                            it.guests + EventForm.Guest("lena@example.com", "Lena Hofmann"),
                    )
                }
            assertTrue(asked?.seriesNote?.contains("the new time applies to every event too") == true)
            assertEquals("Moves to Mon 21 Dec, 12:00 – 13:30", asked?.change)
            assertNotNull(asked?.mail)
        }

    @Test
    fun aSaveThatAskedNothingTellsTheServerToMailNobody() =
        runTest {
            // The phone's copy has no guests; the server's may have, from another device.
            val single = review(emptyList(), false)
            val backend = backend(single)
            val store = store(backend)
            val editor = form(store, EventFormStore.Mode.Edit(EventKey.of(single)))
            editor.update { it.copy(title = "Design review, moved online") }
            editor.save()
            assertNull(editor.state.value.question)
            assertEquals(
                "never left to the server's default, which mails",
                false,
                backend.updates
                    .first()
                    .second.notify,
            )

            val creator = form(store, EventFormStore.Mode.New(EventForm(title = "Gym", startDay = day("2026-12-21"))))
            creator.save()
            assertEquals(false, backend.created.first().notify)

            val scopeOnly = review(emptyList(), true)
            val seriesBackend = backend(scopeOnly)
            val seriesEditor = form(store(seriesBackend), EventFormStore.Mode.Edit(EventKey.of(scopeOnly)))
            seriesEditor.update { it.copy(title = "Design review 2") }
            seriesEditor.save()
            assertNull(
                seriesEditor.state.value.question
                    ?.mail,
            )
            seriesEditor.answer(mail = true, wholeSeries = false)
            assertEquals(
                "a question without a mail switch mails nobody",
                false,
                seriesBackend.updates
                    .first()
                    .second.notify,
            )
        }

    /** An event added from the full form is said as the quick sheet says one, and its Undo takes it back unmailed. */
    @Test
    fun anAddFromTheFormIsSaidAsTheQuickSheetSaysItWithUndo() =
        runTest {
            val backend = backend()
            val store = store(backend)
            val sheet = quick(store)
            sheet.setLine("Gym tue 19:00")
            sheet.add()
            val sheetSaid =
                sheet.state.value.added
                    ?.message

            val editor =
                form(
                    store,
                    EventFormStore.Mode.New(
                        EventForm(title = "Gym", startDay = day("2026-12-22"), allDay = false)
                            .withStart(day("2026-12-22"), 19 * 60),
                    ),
                )
            val outcome = editor.save()
            assertEquals("Added: Gym, Tue 22 Dec, 19:00", outcome?.message)
            assertEquals(sheetSaid, outcome?.message)
            assertTrue(outcome!!.canUndo)

            editor.undoAdded(outcome)
            val deleted = backend.deletes.single()
            assertEquals((outcome as EventFormStore.Outcome.Saved).key.objectId, deleted.first)
            assertEquals(false, deleted.second?.notify)
        }

    @Test
    fun mailChosenAndNobodyMailedIsSaidSo() =
        runTest {
            val event = review(threeGuests, false)
            val backend = backend(event)
            backend.mailed = EventMailOut()
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(event)))
            editor.update { it.copy(title = "Design review, round three") }
            editor.save()
            assertEquals("Saved. The guests were not mailed.", editor.answer(mail = true, wholeSeries = false)?.message)
        }

    @Test
    fun aCalendarWithoutASendingAddressOffersNoMailSwitch() =
        runTest {
            val event = review(threeGuests, false).copy(calendarId = "personal", organizer = null)
            val backend = backend(event)
            val editor = form(store(backend), EventFormStore.Mode.Edit(EventKey.of(event)))
            editor.update { it.copy(title = "Design review, round three") }
            editor.save()
            assertNull(
                "a switch would promise mail that cannot go",
                editor.state.value.question
                    ?.mail,
            )
            assertNotNull(
                editor.state.value.question
                    ?.mailNote,
            )
            editor.answer(mail = true, wholeSeries = false)
            assertEquals(
                false,
                backend.updates
                    .first()
                    .second.notify,
            )
        }

    @Test
    fun aCalendarLinkedToAnAddressAnswersAsItWithoutAnIdentityOfItsOwn() =
        runTest {
            val backend = backend()
            backend.linked = mapOf("id-1" to listOf("personal"))
            val store = store(backend)
            assertEquals("sam@example.com", store.state.value.answerAddress("personal"))
        }

    // Delete

    private suspend fun TestScope.page(
        event: EventInstanceOut,
        backend: FakeCalendarBackend,
        store: CalendarStore,
    ): EventPageEditing {
        val page =
            EventPageStore(EventKey.of(event), store, backend, backgroundScope, { BERLIN }, { now.toEpochMilli() })
        return EventPageEditing(page, store, { now }, { clock })
    }

    @Test
    fun deleteAlwaysAsksAndSendsTheScopeAndTheMailAsChosen() =
        runTest {
            val event = review(threeGuests, true)
            val backend = backend(event)
            val store = store(backend)
            val page = page(event, backend, store)

            val question = page.deleteQuestion
            assertEquals(EventQuestion.Kind.Delete, question?.kind)
            assertEquals("A cancellation to Mira Klein, Ben Fischer, Ada Lovelace", question?.mail?.detail)
            assertEquals("Delete and mail 3 guests", question?.confirmTitle(mail = true, wholeSeries = false))
            assertTrue(question?.isDestructive == true)

            assertEquals(
                EventPageEditing.DeleteResult.Deleted("Deleted: Design review, Mon 21 Dec, 11:00"),
                page.delete(mail = false, wholeSeries = false),
            )
            val request = backend.deletes.first().second
            assertEquals(RecurrenceScope.This, request?.scope)
            assertEquals("20261221T100000Z", request?.recurrenceId)
            assertEquals(false, request?.notify)
            assertNull("it leaves the List at once", store.state.value.event(EventKey.of(event)))
        }

    @Test
    fun deleteAsksOnlyWhereItHasSomethingToAsk() =
        runTest {
            for ((event, asks) in listOf(
                review(emptyList(), true) to true,
                review(threeGuests, false) to true,
                review(emptyList(), false) to false,
            )) {
                val backend = backend(event)
                val page = page(event, backend, store(backend))
                assertEquals(event.summary + if (event.isRecurring) " series" else "", !asks, page.deletesWithUndo)
            }
        }

    /**
     * A single event without guests leaves every view at once; the delete goes to the server only once Undo's time
     * is over, and Undo before that sends nothing and draws it again. The words name the event, as an add's do.
     */
    @Test
    fun aDeleteWithUndoIsSentOnlyAfterItsTimeAndUndoSendsNothing() =
        runTest {
            val event = review(emptyList(), false)
            val backend = backend(event)
            val store = store(backend)
            val page = page(event, backend, store)
            val id = event.objectId.lowercase()

            assertEquals("Deleted: Design review, Mon 21 Dec, 11:00", page.deleteWithUndo(30_000))
            assertTrue("it leaves the views at once", id in store.state.value.heldDeletes)
            assertTrue(store.canUndoDelete(event.objectId))
            assertTrue(store.undoDelete(event.objectId))
            assertFalse("Undo draws it again", id in store.state.value.heldDeletes)
            advanceTimeBy(60_000)
            runCurrent()
            assertTrue("Undo sends nothing", backend.deletes.isEmpty())

            page.deleteWithUndo(10_000)
            advanceTimeBy(9_000)
            runCurrent()
            assertTrue("nothing before its time", backend.deletes.isEmpty())
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(1, backend.deletes.size)
            assertEquals(
                false,
                backend.deletes
                    .single()
                    .second
                    ?.notify,
            )
            assertNull(store.state.value.event(EventKey.of(event)))
            assertTrue(
                store.state.value.heldDeletes
                    .isEmpty(),
            )
            assertFalse("an Undo after the delete went out does nothing", store.undoDelete(event.objectId))
        }

    /** A delete the server refuses after its Undo's time brings the event back and says why. */
    @Test
    fun aRefusedDeleteWithUndoBringsTheEventBack() =
        runTest {
            val event = review(emptyList(), false)
            val backend = backend(event)
            val store = store(backend)
            val page = page(event, backend, store)
            val said = mutableListOf<String>()
            backgroundScope.launch { store.deleteRefusals.collect { said += it } }
            backend.writeFailure = ApiError.Transport("offline")
            page.deleteWithUndo(10)
            advanceTimeBy(20)
            runCurrent()
            assertNotNull(store.state.value.event(EventKey.of(event)))
            assertTrue(
                store.state.value.heldDeletes
                    .isEmpty(),
            )
            assertEquals(listOf("Not deleted: the server cannot be reached. Delete again when you are online."), said)
        }

    /**
     * The app leaves the front inside the Undo time: the delete goes at once, and Undo, which nobody is there to
     * press, ends with it.
     */
    @Test
    fun aHeldDeleteGoesAtOnceWhenTheAppLeavesTheFront() =
        runTest {
            val event = review(emptyList(), false)
            val backend = backend(event)
            val store = store(backend)
            page(event, backend, store).deleteWithUndo(10_000)
            advanceTimeBy(4_000)
            store.sendHeldDeletes()
            runCurrent()
            assertEquals(listOf(event.objectId), backend.deletes.map { it.first })
            assertFalse("Undo is over", store.canUndoDelete(event.objectId))
            assertFalse(store.undoDelete(event.objectId))
            assertNull(store.state.value.event(EventKey.of(event)))
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals("sent once", 1, backend.deletes.size)
        }

    /**
     * The app ends inside the Undo time (swiped away, or stopped by the system before it could send): the delete was
     * kept with the copy, so the next start sends it, and the event is drawn nowhere meanwhile.
     */
    @Test
    fun aHeldDeleteSurvivesTheAppEndingAndGoesAtTheNextStart() =
        runTest {
            val event = review(emptyList(), false)
            val backend = backend(event)
            val copy = MemoryCalendarCopy()
            val ended = kotlinx.coroutines.CoroutineScope(coroutineContext + kotlinx.coroutines.Job())
            val first = CalendarStore(backend, copy, ended, { BERLIN }, { day("2026-12-21") }, { now.toEpochMilli() })
            first.open()
            runCurrent()
            val page =
                EventPageStore(EventKey.of(event), first, backend, ended, { BERLIN }, { now.toEpochMilli() })
            EventPageEditing(page, first, { now }, { clock }).deleteWithUndo(10_000)
            advanceTimeBy(4_000)
            runCurrent()
            ended.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
            assertTrue("nothing sent before the app ended", backend.deletes.isEmpty())
            assertEquals(listOf(event.objectId), copy.heldDeletes.map { it.objectId })

            val next =
                CalendarStore(backend, copy, backgroundScope, { BERLIN }, { day("2026-12-21") }, {
                    now.toEpochMilli()
                })
            next.start()
            runCurrent()
            assertEquals(listOf(event.objectId), backend.deletes.map { it.first })
            assertEquals(
                false,
                backend.deletes
                    .single()
                    .second
                    ?.notify,
            )
            assertTrue(copy.heldDeletes.isEmpty())
            assertTrue(
                next.state.value.heldDeletes
                    .isEmpty(),
            )
            assertNull(next.state.value.event(EventKey.of(event)))
        }

    /**
     * Sent at the next start, a delete the server already made (the request went out before the app ended) is done,
     * not refused; one the server could not be reached for waits for the next connection, drawn nowhere.
     */
    @Test
    fun aHeldDeleteFromAnEndedAppIsDoneWhenGoneAndWaitsWhenOffline() =
        runTest {
            val event = review(emptyList(), false)
            val copy = MemoryCalendarCopy()
            copy.heldDeletes = listOf(HeldDelete(event.objectId, null, EventDeleteRequest(notify = false)))
            val gone = backend(event)
            gone.writeFailure = ApiError.Http(404, "Event not found")
            val said = mutableListOf<String>()
            val first =
                CalendarStore(gone, copy, backgroundScope, { BERLIN }, { day("2026-12-21") }, { now.toEpochMilli() })
            backgroundScope.launch { first.deleteRefusals.collect { said += it } }
            first.start()
            runCurrent()
            assertTrue(said.isEmpty())
            assertTrue(copy.heldDeletes.isEmpty())

            copy.heldDeletes = listOf(HeldDelete(event.objectId, null, EventDeleteRequest(notify = false)))
            val offline = backend(event)
            offline.writeFailure = ApiError.Transport("offline")
            val second =
                CalendarStore(offline, copy, backgroundScope, { BERLIN }, { day("2026-12-21") }, {
                    now.toEpochMilli()
                })
            backgroundScope.launch { second.deleteRefusals.collect { said += it } }
            second.open()
            runCurrent()
            assertTrue("nothing is said while it waits", said.isEmpty())
            assertEquals(1, copy.heldDeletes.size)
            assertTrue(event.objectId.lowercase() in second.state.value.heldDeletes)
            assertTrue(
                "drawn nowhere meanwhile",
                CalendarListModel
                    .of(second.state.value, now, BERLIN, day("2026-12-21"), false)
                    .rows
                    .none { it is CalendarRow.Event && it.event.objectId == event.objectId },
            )
        }

    @Test
    fun theDeleteMessageSaysWhoTheServerSentACancellationTo() =
        runTest {
            val event = review(threeGuests, false)
            val backend = backend(event)
            backend.mailed = EventMailOut(cancelled = listOf("mira.klein@example.com", "ben@example.com"))
            val told = page(event, backend, store(backend)).delete(mail = true, wholeSeries = false)
            assertEquals(
                "the server's count, not the three asked",
                EventPageEditing.DeleteResult.Deleted("Deleted and told 2 guests: Design review, Mon 21 Dec, 11:00"),
                told,
            )

            val second = review(threeGuests, true)
            val silent = backend(second)
            silent.mailed = EventMailOut()
            val none = page(second, silent, store(silent)).delete(mail = true, wholeSeries = true)
            assertEquals(
                "a whole series is named by its title",
                EventPageEditing.DeleteResult.Deleted("Deleted: Design review. The guests were not mailed."),
                none,
            )
            assertEquals(
                RecurrenceScope.All,
                silent.deletes
                    .first()
                    .second
                    ?.scope,
            )
        }

    @Test
    fun aDuplicateInvitesNobodyAndARefusedQueuedEventOpensAsEnteredWithoutItsCalendar() =
        runTest {
            val event = review(threeGuests, false)
            val backend = backend(event)
            val store = store(backend)
            val page = page(event, backend, store)
            val copy = page.duplicatePrefill
            assertEquals("Design review", copy?.title)
            assertEquals(
                "a copy invites nobody the person did not pick again",
                emptyList<EventForm.Guest>(),
                copy?.guests,
            )
            assertEquals("work", copy?.calendarId)

            backend.createFailure = ApiError.Detail("This calendar is read-only", 400)
            store.enqueue(
                EventForm(
                    title = "Plumber",
                    startDay = day("2026-12-23"),
                    calendarId = "gone",
                ).createRequest(BERLIN, "q1", false)!!,
            )
            runCurrent()
            val refused = page.refusedQueuedPrefill("q1")
            assertEquals("Plumber", refused?.title)
            assertNull("a calendar that cannot be written is picked again", refused?.calendarId)
        }
}
