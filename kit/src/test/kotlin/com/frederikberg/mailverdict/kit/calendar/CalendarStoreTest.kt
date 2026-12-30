@file:OptIn(ExperimentalCoroutinesApi::class)

package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventAttendeeIn
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventListResponse
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class CalendarStoreTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val now = Instant.parse("2026-12-21T13:02:00Z")
    private val dec = YearMonth.of(2026, 12)

    private val backend = FakeCalendarBackend()
    private val copy = MemoryCalendarCopy()
    private val live = MutableSharedFlow<List<LiveEvent>>()
    private val reachability = MutableStateFlow<Reachability>(Reachability.Online)
    private var clock = now.toEpochMilli()

    private fun TestScope.store(): CalendarStore =
        CalendarStore(
            backend,
            copy,
            backgroundScope,
            { BERLIN },
            { today },
            { clock },
            { "uid-${backend.created.size + 1}" },
        ).also {
            it.follow(live, reachability)
            // Starts the followers, so a change emitted next is collected.
            runCurrent()
        }

    private suspend fun change(change: LiveInvalidation) = live.emit(listOf(LiveEvent(change, 0)))

    private fun model(store: CalendarStore) = CalendarListModel.of(store.state.value, now, BERLIN, today)

    private fun titles(store: CalendarStore) =
        model(store).rows.filterIsInstance<CalendarRow.Event>().map { "${it.day} ${it.event.summary}" }

    @Test
    fun openingReadsTheRangeAroundTodayAndTheTwoMonthsAfterIt() =
        runTest {
            val store = store()
            store.open()

            assertEquals(
                listOf(listOf(dec.minusMonths(1), dec, dec.plusMonths(1)), listOf(dec.plusMonths(2))),
                backend.asked,
            )
            assertEquals(
                setOf(dec.minusMonths(1), dec, dec.plusMonths(1), dec.plusMonths(2)),
                store.state.value.loadedMonths,
            )
        }

    @Test
    fun aRangeArrivingAboveIsItsThreeMonthsAndIsReadOnce() =
        runTest {
            val store = store()
            store.open()
            backend.asked.clear()
            backend.events[YearMonth.of(2026, 9)] =
                listOf(event("e-sep", "2026-09-10T08:00:00Z", "2026-09-10T09:00:00Z", summary = "September"))

            store.need(YearMonth.of(2026, 9))
            store.need(YearMonth.of(2026, 8))
            runCurrent()

            assertEquals(
                listOf(listOf(YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 10))),
                backend.asked,
            )
            assertTrue(titles(store).contains("2026-09-10 September"))
            val unknown = model(store).rows.filterIsInstance<CalendarRow.MonthUnknown>().map { it.month }
            assertFalse(YearMonth.of(2026, 9) in unknown)
            assertTrue(YearMonth.of(2026, 7) in unknown)
        }

    @Test
    fun theListEndsTwentyFourMonthsOutAfterEightRangesEachWay() =
        runTest {
            val store = store()
            store.open()
            backend.asked.clear()
            val window = store.state.value.window
            var month = dec.plusMonths(2)
            while (month in window) {
                store.need(month)
                runCurrent()
                month = month.plusMonths(1)
            }
            month = dec.minusMonths(2)
            while (month in window) {
                store.need(month)
                runCurrent()
                month = month.minusMonths(1)
            }
            store.need(dec.plusMonths(25))
            runCurrent()

            // The month after the current two was read on open; the rest of each side are eight ranges.
            assertEquals(16, backend.asked.size)
            assertEquals(dec.minusMonths(24)..dec.plusMonths(24), window.first..window.last)
            assertTrue(model(store).rows.none { it is CalendarRow.MonthUnknown })
        }

    @Test
    fun aLiveChangeReadsAgainOnlyTheMonthsItTouches() =
        runTest {
            val store = store()
            backend.events[dec] = listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Old"))
            store.open()
            backend.asked.clear()
            backend.events[dec] = emptyList()
            backend.events[YearMonth.of(2027, 1)] =
                listOf(event("e1", "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z", summary = "Moved"))

            change(
                LiveInvalidation.CalendarObjectChanged(
                    "e1",
                    "cal-1",
                    "update",
                    "2027-01-05T09:00:00Z",
                    "2027-01-05T10:00:00Z",
                    false,
                ),
            )
            runCurrent()

            // The month it left and the month it went to; none of the other known months.
            assertEquals(listOf(setOf(dec, YearMonth.of(2027, 1))), backend.asked.map { it.toSet() })
            assertEquals(listOf("2027-01-05 Moved"), titles(store))
        }

    @Test
    fun aSeriesChangeReadsEveryKnownMonthAgain() =
        runTest {
            val store = store()
            store.open()
            backend.asked.clear()

            change(LiveInvalidation.CalendarObjectChanged("s1", "cal-1", "update", null, null, true))
            runCurrent()

            assertEquals(store.state.value.loadedMonths, backend.asked.flatten().toSet())
        }

    @Test
    fun anEventSpanningAMonthEdgeIsOneEventAndEachOccurrenceOfASeriesIsItsOwn() =
        runTest {
            val night = event("night", "2026-12-31T21:00:00Z", "2027-01-01T03:00:00Z", summary = "Night")
            backend.events[dec] =
                listOf(
                    night,
                    event("s", "2026-12-22T08:00:00Z", "2026-12-22T08:15:00Z", recurrenceId = "20261222T080000Z"),
                    event("s", "2026-12-29T08:00:00Z", "2026-12-29T08:15:00Z", recurrenceId = "20261229T080000Z"),
                )
            backend.events[YearMonth.of(2027, 1)] = listOf(night)
            val store = store()
            store.open()

            val rows = titles(store)
            assertEquals(listOf("2026-12-31 Night", "2027-01-01 Night"), rows.filter { it.endsWith("Night") })
            assertEquals(2, rows.count { it.endsWith(" s") })
        }

    @Test
    fun theSavedCopyShowsAtOnceAndIsReadAgainQuietly() =
        runTest {
            backend.events[dec] =
                listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dentist"))
            store().open()
            val savedAt = clock

            clock += 3_600_000
            backend.readFailure = ApiError.Transport("offline")
            reachability.value = Reachability.Offline
            val second = store()
            second.open()

            val status = second.state.value.status(dec) as MonthStatus.Loaded
            assertTrue(status.fromCopy)
            assertEquals(savedAt, status.savedAtMs)
            assertEquals(listOf("2026-12-22 Dentist"), titles(second))
            // A month the phone never saw stays not known, and says so instead of looking free.
            assertEquals(
                CalendarRow.MonthUnknown.Reason.NotSaved,
                CalendarListModel
                    .of(second.state.value.copy(online = false), now, BERLIN, today)
                    .rows
                    .filterIsInstance<CalendarRow.MonthUnknown>()
                    .first()
                    .reason,
            )
        }

    @Test
    fun aQueuedEventWaitsOfflineAndIsSentOnceWithItsUidWhenTheServerIsBack() =
        runTest {
            val store = store()
            store.open()
            backend.createFailure = ApiError.Transport("offline")
            reachability.value = Reachability.Offline
            runCurrent()

            val entry = store.enqueue(createRequest("Call the landlord", "2026-12-21T20:30:00", "2026-12-21T21:00:00"))
            runCurrent()

            assertEquals("uid-1", entry.uid)
            assertEquals(listOf(entry), copy.queue)
            val row = model(store).rows.filterIsInstance<CalendarRow.Event>().single()
            assertEquals(QueueMark.Waiting, row.queued)
            assertEquals(1, model(store).waiting)

            backend.createFailure = null
            reachability.value = Reachability.Online
            runCurrent()

            assertEquals(listOf("uid-1", "uid-1"), backend.created.map { it.uid })
            assertTrue(
                store.state.value.queue
                    .isEmpty(),
            )
            assertTrue(copy.queue.isEmpty())
            val shown = model(store).rows.filterIsInstance<CalendarRow.Event>().single()
            assertNull(shown.queued)
            assertEquals("Call the landlord", shown.event.summary)
        }

    @Test
    fun aRefusedEventStaysWithTheServersReasonAndDoesNotCountAsWaiting() =
        runTest {
            val store = store()
            store.open()
            backend.createFailure = ApiError.Detail("Travel is read-only.", 400)

            store.enqueue(createRequest("Collect the parcel", "2026-12-21T21:30:00", "2026-12-21T21:45:00"))
            runCurrent()

            val row = model(store).rows.filterIsInstance<CalendarRow.Event>().single()
            assertEquals(QueueMark.Refused("Travel is read-only."), row.queued)
            assertEquals(0, model(store).waiting)
            assertEquals("Travel is read-only.", copy.queue.single().refusal)

            // Not sent again on the next connection: a refusal is final until the person changes it.
            reachability.value = Reachability.Offline
            runCurrent()
            reachability.value = Reachability.Online
            runCurrent()
            assertEquals(1, backend.created.size)

            store.discard(copy.queue.single().uid)
            assertTrue(model(store).rows.none { it is CalendarRow.Event })
        }

    @Test
    fun aRejectedCredentialIsNotARefusal() =
        runTest {
            val store = store()
            store.open()
            backend.createFailure = ApiError.Http(403, "Forbidden")

            store.enqueue(createRequest("Lunch", "2026-12-22T12:00:00", "2026-12-22T13:00:00"))
            runCurrent()

            assertTrue(
                store.state.value.queue
                    .single()
                    .isWaiting,
            )
        }

    @Test
    fun theQueueOutlivesTheStore() =
        runTest {
            backend.createFailure = ApiError.Transport("offline")
            store().enqueue(createRequest("Lunch", "2026-12-22T12:00:00", "2026-12-22T13:00:00"))
            runCurrent()

            backend.createFailure = null
            val second = store()
            second.open()

            assertEquals(listOf("uid-1", "uid-1"), backend.created.map { it.uid })
            assertTrue(
                second.state.value.queue
                    .isEmpty(),
            )
        }

    @Test(expected = IllegalArgumentException::class)
    fun anEventWithGuestsIsNeverQueued() =
        runTest {
            store().enqueue(
                createRequest("Planning", "2026-12-22T12:00:00", "2026-12-22T13:00:00").copy(
                    attendees = listOf(EventAttendeeIn("ada@example.com")),
                ),
            )
        }

    @Test
    fun aReconnectReadsEveryKnownMonthAgain() =
        runTest {
            val store = store()
            store.open()
            backend.asked.clear()

            change(LiveInvalidation.Resync)
            runCurrent()

            assertEquals(store.state.value.loadedMonths, backend.asked.flatten().toSet())
        }

    @Test
    fun aDayBeyondTheEdgeRecentresTheList() =
        runTest {
            val store = store()
            val far = today.plusMonths(30)

            store.select(far)

            assertEquals(far, store.state.value.window.center)
            store.select(far.plusDays(3))
            assertEquals(far, store.state.value.window.center)
        }

    @Test
    fun aRefreshThatFailsKeepsTheCopyAndSaysItIsNotRefreshedUntilOneSucceeds() =
        runTest {
            backend.events[dec] =
                listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dentist"))
            val store = store()
            store.open()
            val savedAt = clock
            clock += 600_000

            backend.readFailure = ApiError.Http(502, "Bad Gateway")
            store.refresh()
            runCurrent()
            val failed = store.state.value.status(dec) as MonthStatus.Loaded
            assertTrue("marked as not refreshed: $failed", failed.refreshFailed)
            assertEquals(savedAt, failed.savedAtMs)
            assertEquals(listOf("2026-12-22 Dentist"), titles(store))

            backend.readFailure = null
            store.refresh()
            runCurrent()
            assertFalse((store.state.value.status(dec) as MonthStatus.Loaded).refreshFailed)
        }

    /** The server answers when the test opens the gate: an answer that left first may arrive last. */
    private class GatedBackend(
        val real: FakeCalendarBackend,
    ) : CalendarBackend by real {
        var hold = false
        val gates = mutableListOf<CompletableDeferred<Unit>>()

        override suspend fun months(
            months: List<YearMonth>,
            zone: ZoneId,
        ): Map<YearMonth, EventListResponse> {
            val answer = real.months(months, zone)
            if (hold) CompletableDeferred<Unit>().also { gates += it }.await()
            return answer
        }
    }

    @Test
    fun anEventDeletedElsewhereLeavesOnceEvenWhenAnOlderReadAnswersLast() =
        runTest {
            val gated = GatedBackend(backend)
            backend.events[dec] =
                listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dinner"))
            val store =
                CalendarStore(gated, copy, backgroundScope, { BERLIN }, { today }, { clock }).also {
                    it.follow(live, reachability)
                    runCurrent()
                }
            store.open()
            val drawn = mutableListOf<Boolean>()
            backgroundScope.launch { store.state.collect { drawn += "2026-12-22 Dinner" in titles(store) } }
            runCurrent()

            gated.hold = true
            store.refresh()
            runCurrent()
            backend.events[dec] = emptyList()
            change(
                LiveInvalidation.CalendarObjectChanged(
                    "e1",
                    "cal-1",
                    "delete",
                    "2026-12-22T09:00:00Z",
                    "2026-12-22T10:00:00Z",
                    false,
                ),
            )
            runCurrent()
            assertEquals("reads under way", 2, gated.gates.size)
            gated.gates[1].complete(Unit)
            runCurrent()
            gated.gates[0].complete(Unit)
            runCurrent()

            val changes = drawn.zipWithNext().count { (a, b) -> a != b }
            assertEquals("the event drawn, state by state: $drawn", 1, changes)
            assertFalse(drawn.last())
        }

    /**
     * An event taken from the server alone (Show in calendar from a person's page) while a month read is on its way:
     * the read that left before it never takes the row out, so it does not blink; the next read decides.
     */
    @Test
    fun aReadThatLeftBeforeAnEventWasTakenDoesNotDropIt() =
        runTest {
            val gated = GatedBackend(backend)
            val lunch = event("lunch", "2026-12-22T11:30:00Z", "2026-12-22T12:30:00Z", summary = "Lunch with Lena")
            val store =
                CalendarStore(gated, copy, backgroundScope, { BERLIN }, { today }, { clock }).also {
                    it.follow(live, reachability)
                    runCurrent()
                }
            store.open()
            val drawn = mutableListOf<Boolean>()
            backgroundScope.launch { store.state.collect { drawn += "2026-12-22 Lunch with Lena" in titles(store) } }
            runCurrent()

            gated.hold = true
            store.refresh()
            runCurrent()
            store.take(lunch)
            backend.events[dec] = listOf(lunch)
            gated.gates.forEach { it.complete(Unit) }
            runCurrent()
            assertEquals("the lunch drawn, state by state: $drawn", 1, drawn.zipWithNext().count { (a, b) -> a != b })
            assertTrue(drawn.last())

            // A read that left after it is the server's word: gone there, gone here.
            gated.hold = false
            backend.events[dec] = emptyList()
            store.refresh()
            runCurrent()
            assertFalse("2026-12-22 Lunch with Lena" in titles(store))
        }

    /**
     * An event deleted here, a whole object or one occurrence, while a month read is on its way: the read that left
     * before the delete never brings it back, so it does not flash back; the next read decides.
     */
    @Test
    fun aReadThatLeftBeforeADeleteDoesNotBringTheEventBack() =
        runTest {
            val gated = GatedBackend(backend)
            backend.events[dec] =
                listOf(
                    event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dinner"),
                    event(
                        "s1",
                        "2026-12-23T09:00:00Z",
                        "2026-12-23T10:00:00Z",
                        summary = "Standup",
                        recurrenceId = "r1",
                    ),
                )
            val store =
                CalendarStore(gated, copy, backgroundScope, { BERLIN }, { today }, { clock }).also {
                    it.follow(live, reachability)
                    runCurrent()
                }
            store.open()
            runCurrent()
            val drawn = mutableListOf<Set<String>>()
            backgroundScope.launch {
                store.state.collect {
                    drawn += setOf("2026-12-22 Dinner", "2026-12-23 Standup").filter { it in titles(store) }.toSet()
                }
            }
            runCurrent()

            gated.hold = true
            store.refresh()
            runCurrent()
            store.delete(EventKey("e1", null), null)
            store.delete(EventKey("s1", "r1"), EventDeleteRequest(scope = RecurrenceScope.This, recurrenceId = "r1"))
            gated.gates.forEach { it.complete(Unit) }
            runCurrent()
            assertTrue(
                "drawn, state by state: $drawn",
                drawn.dropWhile { it.size == 2 }.all {
                    "2026-12-22 Dinner" !in
                        it
                },
            )
            assertTrue(
                "drawn, state by state: $drawn",
                drawn.dropWhile { "2026-12-23 Standup" in it }.none {
                    "2026-12-23 Standup" in
                        it
                },
            )

            // A read that left after the delete is the server's word: there again, here again.
            gated.hold = false
            store.refresh()
            runCurrent()
            assertTrue("2026-12-22 Dinner" in titles(store))
        }

    @Test
    fun aNewDayOpensOnToday() =
        runTest {
            var day = today
            val store = CalendarStore(backend, copy, backgroundScope, { BERLIN }, { day }, { clock })
            store.select(today.plusDays(10))
            store.saveViewport(CalendarViewport("day:2026-12-31", 12))

            store.arrive()
            assertEquals(today.plusDays(10), store.state.value.selectedDay)

            day = today.plusDays(1)
            store.arrive()
            assertEquals(day, store.state.value.selectedDay)
            assertNull(store.state.value.viewport)
        }

    /** Left open over midnight: the marked day, which a new event starts on, goes along unless another was chosen. */
    @Test
    fun midnightTakesACalendarOnTodayAlongAndLeavesAChosenDay() =
        runTest {
            var day = today
            val store = CalendarStore(backend, copy, backgroundScope, { BERLIN }, { day }, { clock })
            day = today.plusDays(1)
            store.dayTurned()
            assertEquals(day, store.state.value.selectedDay)

            store.select(today.plusDays(9))
            day = today.plusDays(2)
            store.dayTurned()
            assertEquals(today.plusDays(9), store.state.value.selectedDay)
        }

    /** The invitations line shows the server's own count, never one counted from the months the phone holds. */
    @Test
    fun theInvitationCountIsTheServersAndFollowsItsChanges() =
        runTest {
            backend.events[dec] =
                listOf(
                    event(
                        "inv",
                        "2026-12-22T09:00:00Z",
                        "2026-12-22T10:00:00Z",
                        partstat = Partstat.NeedsAction,
                        organizer = "olga@example.com",
                    ),
                )
            backend.invitations = 4
            val store = store()
            assertNull("not known before the server answered", store.state.value.invitations)
            store.open()
            assertEquals(4, store.state.value.invitations)

            val asked = backend.invitationsAsked
            change(LiveInvalidation.CalendarInvitationsChanged(3))
            runCurrent()
            assertEquals(3, store.state.value.invitations)
            assertEquals("a count the server sent is not read again", asked, backend.invitationsAsked)

            backend.invitations = 5
            change(LiveInvalidation.CalendarInvitationsChanged(null))
            runCurrent()
            assertEquals("a change without its count is read again", 5, store.state.value.invitations)

            // The Calendar tab asks for the count without the calendar being opened.
            backend.invitations = 3
            store.refreshInvitations()
            runCurrent()
            assertEquals(3, store.state.value.invitations)

            // An answer given in another calendar app reaches MailVerdict only as an event change.
            backend.invitations = 2
            change(LiveInvalidation.CalendarObjectChanged("inv", "cal-1", "update", null, null, false))
            runCurrent()
            assertEquals(2, store.state.value.invitations)

            backend.readFailure = ApiError.Transport("offline")
            store.refresh()
            runCurrent()
            assertEquals("a failed read keeps the last count", 2, store.state.value.invitations)
        }

    /**
     * A cold start draws the List's line and the tab's badge from the count the copy kept, so neither appears over
     * rows already read once the server answers, seconds later on a slow connection.
     */
    @Test
    fun aColdStartShowsTheLastCountBeforeTheServerAnswers() =
        runTest {
            backend.invitations = 2
            val before = store()
            before.open()
            assertEquals(2, before.state.value.invitations)

            backend.readFailure = ApiError.Transport("offline")
            val after = store()
            after.knowCalendars()
            assertEquals("the copy's count, before any answer", 2, after.state.value.invitations)
        }

    /**
     * After the app ended, the List asks for its months as it is first drawn, before the copy has been read. The copy's
     * rows and its count still show at once, while those reads are out: a month only being read is no reason to keep
     * the saved rows away (they would arrive with the server's answer, seconds later, below a line that came first).
     */
    @Test
    fun theCopyShowsAtOnceAlsoForMonthsTheListAskedForFirst() =
        runTest {
            backend.events[dec] =
                listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dentist"))
            backend.invitations = 2
            store().open()

            backend.monthsGate = CompletableDeferred()
            val second = store()
            second.need(dec)
            runCurrent()
            assertEquals(MonthStatus.Loading, second.state.value.status(dec))
            second.knowCalendars()
            runCurrent()

            assertEquals(listOf("2026-12-22 Dentist"), titles(second))
            assertEquals(2, second.state.value.invitations)
            val status = second.state.value.status(dec) as MonthStatus.Loaded
            assertTrue(status.fromCopy && status.refreshing)

            backend.events[dec] =
                listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dentist at 10"))
            backend.monthsGate?.complete(Unit)
            runCurrent()
            assertEquals("the server's answer replaces the copy", listOf("2026-12-22 Dentist at 10"), titles(second))
            assertFalse((second.state.value.status(dec) as MonthStatus.Loaded).fromCopy)
        }

    /** The app coming to the front reads the copy without opening the calendar, so its first frame has the rows. */
    @Test
    fun startReadsTheCopyBeforeTheCalendarOpens() =
        runTest {
            backend.events[dec] =
                listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Dentist"))
            backend.invitations = 1
            store().open()
            val asked = backend.asked.size

            val second = store()
            second.start()
            runCurrent()
            assertEquals(listOf("2026-12-22 Dentist"), titles(second))
            assertEquals(1, second.state.value.invitations)
            assertEquals("nothing read from the server for it", asked, backend.asked.size)
        }

    /**
     * A first start, with no copy: the List asks for its months while the count is still on its way. The rows wait
     * for it, so the line is drawn with them instead of arriving over them and pushing them down; a count that never
     * comes holds them only briefly.
     */
    @Test
    fun aFirstStartsRowsWaitForTheFirstCount() =
        runTest {
            backend.events[dec] = listOf(event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z"))
            backend.invitations = 2
            val gate = CompletableDeferred<Unit>()
            backend.invitationsGate = gate
            val store = store()
            backgroundScope.launch { store.open() }
            runCurrent()
            store.need(dec)
            runCurrent()
            assertTrue("the months were asked for", backend.asked.flatten().contains(dec))
            assertEquals(null, store.state.value.invitations)
            assertTrue("no rows before the count", store.state.value.status(dec) !is MonthStatus.Loaded)

            gate.complete(Unit)
            runCurrent()
            assertEquals(2, store.state.value.invitations)
            assertTrue(store.state.value.status(dec) is MonthStatus.Loaded)

            // A count that does not answer holds a first start's rows for a moment only.
            val later = YearMonth.of(2027, 6)
            val slow = FakeCalendarBackend().apply { invitationsGate = CompletableDeferred() }
            val stuck = CalendarStore(slow, MemoryCalendarCopy(), backgroundScope, { BERLIN }, { today }, { 0L })
            backgroundScope.launch { stuck.open() }
            runCurrent()
            stuck.need(later)
            advanceTimeBy(10_000)
            runCurrent()
            assertTrue(stuck.state.value.status(later) is MonthStatus.Loaded)
        }

    @Test
    fun anEventReadOnItsOwnReplacesTheListsCopyAndAGoneOneLeavesIt() =
        runTest {
            val first = event("e1", "2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z", summary = "Planning")
            backend.events[dec] = listOf(first)
            val store = store()
            store.open()

            // Moved into January by another device: it leaves December and appears in January.
            store.take(
                first.copy(
                    summary = "Planning, moved",
                    dtstart = "2027-01-05T09:00:00Z",
                    dtend = "2027-01-05T10:00:00Z",
                ),
            )
            assertEquals(listOf("2027-01-05 Planning, moved"), titles(store))
            assertEquals(
                listOf("Planning, moved"),
                copy.months
                    .getValue(YearMonth.of(2027, 1))
                    .events
                    .map { it.summary },
            )
            assertTrue(
                copy.months
                    .getValue(dec)
                    .events
                    .isEmpty(),
            )

            store.forget(EventKey.of(first))
            assertEquals(emptyList<String>(), titles(store))
            assertNull(store.state.value.event(EventKey.of(first)))
        }

    @Test
    fun aCalendarAnswersAsTheAddressOfItsIdentity() =
        runTest {
            backend.calendars = listOf(calendar("cal-1").copy(identityId = "id-1"), calendar("cal-2"))
            val store = store()
            store.open()

            assertEquals("alex@example.com", store.state.value.answerAddress("cal-1"))
            assertNull("no identity linked", store.state.value.answerAddress("cal-2"))
            assertEquals(setOf("alex@example.com"), copy.directory?.ownAddresses)
        }
}
