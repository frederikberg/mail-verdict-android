@file:OptIn(ExperimentalCoroutinesApi::class)

package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventMailOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The time grids, the month view, the view menu and moving an event by dragging it, against a fake server: what
 * each column and row draws, where a drag lands, what a drop sends, and what Undo takes back. The cases are the
 * iPhone kit's (`CalendarGridTests`), read on Monday 21 December 2026, 14:02 in Berlin.
 */
class CalendarGridTest {
    private val today = LocalDate.parse("2026-12-21")
    private val now = local("2026-12-21T14:02")
    private val clock = CalendarClock(BERLIN, clock24 = true)

    private fun local(text: String): Instant = LocalDateTime.parse(text).atZone(BERLIN).toInstant()

    private fun day(text: String): LocalDate = LocalDate.parse(text)

    private fun timed(
        id: String,
        title: String,
        from: String,
        to: String,
        calendar: String = "personal",
    ) = event(id, local(from).toString(), local(to).toString(), title, calendar)

    /** Midnight UTC of [day] to midnight UTC [days] later: an all-day event on the wire. */
    private fun allDay(
        id: String,
        title: String,
        day: String,
        days: Long = 1,
        calendar: String = "personal",
    ) = event(id, "${day}T00:00:00Z", "${day(day).plusDays(days)}T00:00:00Z", title, calendar, allDay = true)

    private val standard =
        listOf(
            timed("standup", "Standup", "2026-12-21T09:00", "2026-12-21T09:15", "work"),
            timed("mira", "1:1 with Mira", "2026-12-21T13:30", "2026-12-21T14:30", "work"),
            timed("dentist", "Dentist", "2026-12-21T15:00", "2026-12-21T15:45"),
        )

    /** A server whose writes move what they name, so a re-read after a write shows it moved. */
    private class Server(
        val fake: FakeCalendarBackend = FakeCalendarBackend(),
    ) : CalendarBackend by fake,
        CalendarMoveBackend {
        val updates = mutableListOf<Pair<String, EventUpdateRequest>>()
        val reverts = mutableListOf<Triple<String, String, Boolean>>()
        var writeFailure: ApiError? = null
        var mailed: EventMailOut? = null

        /** The occurrences as the series has them, for a revert. */
        val original = mutableMapOf<EventKey, EventInstanceOut>()

        private fun put(event: EventInstanceOut) {
            val key = EventKey.of(event)
            for ((month, events) in fake.events) fake.events[month] = events.filterNot { EventKey.of(it) == key }
            val month = YearMonth.from(Instant.parse(event.dtstart).atZone(BERLIN))
            fake.events[month] = fake.events[month].orEmpty() + event
        }

        override suspend fun update(
            objectId: String,
            request: EventUpdateRequest,
        ): EventInstanceOut {
            updates += objectId to request
            writeFailure?.let { throw it }
            if (request.scope == RecurrenceScope.All) {
                val master = fake.single.getValue(EventKey(objectId, null))
                val moved = master.copy(dtstart = request.dtstart!!, dtend = request.dtend!!)
                fake.single[EventKey(objectId, null)] = moved
                return moved.copy(mailed = mailed)
            }
            val key = EventKey(objectId, request.recurrenceId)
            val known =
                fake.events.values
                    .flatten()
                    .first { EventKey.of(it) == key }
            original.putIfAbsent(key, known)
            val moved =
                known.copy(
                    dtstart = Instant.parse(request.dtstart!!).toString(),
                    dtend = Instant.parse(request.dtend!!).toString(),
                    isException = request.recurrenceId != null || known.isException,
                )
            put(moved)
            return moved.copy(mailed = mailed)
        }

        override suspend fun revert(
            objectId: String,
            recurrenceId: String,
            notify: Boolean,
        ): EventInstanceOut {
            reverts += Triple(objectId, recurrenceId, notify)
            val back = original.getValue(EventKey(objectId, recurrenceId)).copy(isException = false)
            put(back)
            return back.copy(mailed = EventMailOut())
        }
    }

    /** Personal (no address) and Work (answers as sam@), in that order. */
    private suspend fun TestScope.store(
        events: List<EventInstanceOut> = standard,
        server: Server = Server(),
    ): CalendarStore {
        server.fake.calendars =
            listOf(
                calendar("personal").copy(displayName = "Personal"),
                calendar("work").copy(displayName = "Work", identityId = "id-1"),
                calendar("shared").copy(displayName = "Shared", readOnly = true),
            )
        server.fake.identities = mapOf("id-1" to "sam@example.com")
        for (event in events) {
            val month = YearMonth.from(Instant.parse(event.dtstart).atZone(BERLIN))
            server.fake.events[month] = server.fake.events[month].orEmpty() + event
            server.fake.single[EventKey.of(event)] = event
        }
        val store =
            CalendarStore(server, MemoryCalendarCopy(), backgroundScope, { BERLIN }, { today }, { now.toEpochMilli() })
        store.open()
        runCurrent()
        return store
    }

    private fun input(
        store: CalendarStore,
        drag: CalendarDragPreview? = null,
        placed: Map<EventKey, CalendarOccurrence> = emptyMap(),
    ) = CalendarGridInput.of(store.state.value, now, clock, placed, drag)

    private fun page(
        store: CalendarStore,
        from: LocalDate,
        columns: Int,
        drag: CalendarDragPreview? = null,
    ) = CalendarGridBuilder.page(from, columns, input(store, drag))

    private fun moves(
        store: CalendarStore,
        server: CalendarMoveBackend,
    ) = CalendarMoveStore(store, server, { clock }, { now })

    // The view menu, the remembered view, the kept day

    @Test
    fun theListIsTheDefaultAndTheChosenViewIsRememberedOnThisPhone() {
        val memory = MemoryCalendarViewMemory()
        val choice = CalendarViewChoice(memory)
        assertEquals(CalendarView.List, choice.state.value.current)
        choice.select(CalendarView.Week)
        assertEquals(CalendarView.Week, CalendarViewChoice(memory).state.value.current)
    }

    @Test
    fun comingBackToTheListOpensItOnTheDayTheOtherViewShowed() {
        val choice = CalendarViewChoice(MemoryCalendarViewMemory())
        assertFalse(choice.select(CalendarView.Day))
        assertFalse(choice.select(CalendarView.Week))
        assertEquals(day("2027-01-11"), CalendarView.Week.firstDay(day("2027-01-13"), DayOfWeek.MONDAY))
        assertEquals(day("2027-01-10"), CalendarView.Week.firstDay(day("2027-01-13"), DayOfWeek.SUNDAY))
        assertEquals(day("2027-01-13"), CalendarView.ThreeDays.firstDay(day("2027-01-13"), DayOfWeek.MONDAY))
        assertTrue("the List is told to open on the selected day", choice.select(CalendarView.List))
    }

    @Test
    fun aDayTappedInTheMonthOpensInListOrDayWhicheverWasUsedLast() {
        val choice = CalendarViewChoice(MemoryCalendarViewMemory())
        choice.select(CalendarView.Month)
        assertTrue(choice.open())
        assertEquals(CalendarView.List, choice.state.value.current)

        choice.select(CalendarView.Day)
        choice.select(CalendarView.Month)
        assertFalse(choice.open())
        assertEquals(CalendarView.Day, choice.state.value.current)
    }

    @Test
    fun aDayOpenedFromWeekOrMonthKeepsTheChosenViewAndHasAWayBack() {
        val memory = MemoryCalendarViewMemory()
        val choice = CalendarViewChoice(memory)
        choice.select(CalendarView.Week)
        choice.open(CalendarView.Day)
        assertEquals(CalendarView.Day, choice.state.value.current)
        assertEquals("Week", choice.state.value.backTitle)
        // The next start of the app opens in the view chosen, not the day stepped into.
        assertEquals(CalendarView.Week, CalendarViewChoice(memory).state.value.current)
        choice.back()
        assertEquals(CalendarView.Week, choice.state.value.current)
        assertNull(choice.state.value.backTitle)

        choice.select(CalendarView.Month)
        choice.open()
        assertEquals(CalendarView.List, choice.state.value.current)
        // The way back names the view, not the month: the title beside it names the month.
        assertEquals("Month", choice.state.value.backTitle)
        assertFalse(choice.back())
        assertEquals(CalendarView.Month, CalendarViewChoice(memory).state.value.current)

        // Choosing from the menu ends the step: no way back is offered.
        choice.open(CalendarView.Day)
        choice.select(CalendarView.ThreeDays)
        assertNull(choice.state.value.drillFrom)
    }

    // What each column draws

    @Test
    fun aWeekStartsOnThePhonesFirstDayAndOnlyTodayHasTheNowLine() =
        runTest {
            val store = store()
            val first = CalendarView.Week.firstDay(today, DayOfWeek.SUNDAY)
            assertEquals(day("2026-12-20"), first)
            val week = page(store, first, 7)
            assertEquals(listOf(today), week.columns.filter { it.isToday }.map { it.day })
            assertEquals(listOf(14 * 60 + 2), week.columns.mapNotNull { it.nowMinute })
            assertEquals(14 * 60 + 2, week.nowMinute)
            val next = page(store, first.plusDays(7), 7)
            assertNull(next.nowMinute)
            assertTrue(next.columns.all { it.nowMinute == null })
        }

    @Test
    fun overlappingEventsShareTheColumnAndWhatIsOverTodayIsDimmed() =
        runTest {
            val planning = timed("planning", "Quarterly planning", "2026-12-21T15:30", "2026-12-21T16:30")
            val store = store(standard + planning)
            val column = page(store, today, 1).columns[0]
            val byTitle = column.blocks.associateBy { it.title }
            // A finger on the right half at 16:00 takes the invitation, on the left at 15:10 the Dentist.
            assertEquals("Quarterly planning", CalendarGridGeometry.block(column, 300f, 960f, 340f)?.title)
            assertEquals("Dentist", CalendarGridGeometry.block(column, 20f, 910f, 340f)?.title)
            assertNull(CalendarGridGeometry.block(column, 20f, 600f, 340f))
            assertEquals(2, byTitle.getValue("Dentist").columns)
            assertEquals(1, byTitle.getValue("Quarterly planning").column)
            assertEquals(1, byTitle.getValue("Standup").columns)
            assertTrue(byTitle.getValue("Standup").dimmed)
            assertFalse(byTitle.getValue("1:1 with Mira").dimmed)
            assertEquals(15 * 60, byTitle.getValue("Dentist").startMinute)
            assertEquals(15 * 60 + 45, byTitle.getValue("Dentist").endMinute)
            assertEquals("Dentist, 15:00 to 15:45, Personal", byTitle.getValue("Dentist").spoken)
            // A short event is drawn tall enough for its title.
            assertEquals(9 * 60 + CalendarGridBlock.MINIMUM_MINUTES, byTitle.getValue("Standup").endMinute)
        }

    @Test
    fun anEventCrossingMidnightIsCutPerColumnAndItsWholeDaysSitInTheAllDayArea() =
        runTest {
            val store =
                store(
                    listOf(
                        timed("train", "Night train", "2026-12-22T22:30", "2026-12-24T06:00"),
                        allDay("conference", "Conference", "2026-12-22", days = 2),
                    ),
                )
            val three = page(store, day("2026-12-22"), 3)
            val first = three.columns[0].blocks.single { it.title == "Night train" }
            val last = three.columns[2].blocks.single { it.title == "Night train" }
            assertEquals(listOf(22 * 60 + 30, 1440), listOf(first.startMinute, first.endMinute))
            assertEquals(listOf(0, 6 * 60), listOf(last.startMinute, last.endMinute))
            assertTrue(three.columns[1].blocks.isEmpty())
            val columns = three.allDay.associate { it.title to listOf(it.startColumn, it.endColumn) }
            assertEquals(listOf(1, 1), columns["Night train"])
            assertEquals(listOf(0, 1), columns["Conference"])
        }

    // The all-day area

    @Test
    fun aDayFullOfAllDayEventsShowsEveryOneAndTheirOrder() =
        runTest {
            // Five on Wednesday the 23rd, entered in no particular order: two Work events, two Personal ones of
            // which one runs three days, and a Work event over two days.
            val store =
                store(
                    listOf(
                        allDay("payday", "Payday", "2026-12-23").copy(rrule = "FREQ=MONTHLY", isRecurring = true),
                        allDay("nomeet", "No meetings", "2026-12-23", calendar = "work"),
                        allDay("archive", "Archive day", "2026-12-23", calendar = "work"),
                        allDay("vacation", "Vacation", "2026-12-23", days = 3),
                        allDay("standin", "Stand-in for Mira", "2026-12-23", days = 2, calendar = "work"),
                    ),
                )
            for (columns in listOf(1, 3)) {
                val page = page(store, day("2026-12-23"), columns)
                // Nothing is folded away: every event has a pill, each in a lane of its own. The events over several
                // days come first, longest first, then the day's own by calendar (Personal before Work, as the
                // calendars are listed) and by title.
                assertEquals(
                    "$columns columns",
                    listOf("Vacation", "Stand-in for Mira", "Payday", "Archive day", "No meetings"),
                    page.allDay.sortedBy { it.lane }.map { it.title },
                )
                assertEquals(5, page.allDayLanes)
                assertTrue(page.allDay.single { it.title == "Payday" }.repeats)
            }
        }

    @Test
    fun anEventOverSeveralDaysKeepsOneLaneAcrossThemAboveEachDaysOwn() =
        runTest {
            val store =
                store(
                    listOf(
                        allDay("recycling", "Recycling", "2026-12-22"),
                        allDay("school", "School closed", "2026-12-22"),
                        allDay("payday", "Payday", "2026-12-23"),
                        allDay("standin", "Stand-in for Mira", "2026-12-23", days = 2, calendar = "work"),
                        allDay("bike", "Bike service", "2026-12-24"),
                    ),
                )
            val three = page(store, day("2026-12-22"), 3)
            val standIn = three.allDay.filter { it.title == "Stand-in for Mira" }
            // One pill across both its days, in the lane above Wednesday's and Thursday's own events.
            assertEquals(listOf(listOf(1, 2)), standIn.map { listOf(it.startColumn, it.endColumn) })
            for (title in listOf("Payday", "Bike service")) {
                assertTrue(title, three.allDay.single { it.title == title }.lane > standIn.single().lane)
            }
            for (item in three.allDay) {
                val overlapping =
                    three.allDay.filter {
                        it.lane == item.lane &&
                            it.key != item.key &&
                            it.startColumn <= item.endColumn &&
                            item.startColumn <= it.endColumn
                    }
                assertTrue(item.title, overlapping.isEmpty())
            }
            assertEquals(5, three.allDay.size)
        }

    @Test
    fun everyPillStaysWithinTheColumnsItCoversInEveryView() =
        runTest {
            val store =
                store(
                    listOf(
                        allDay("long", "No meetings whatsoever, all day long", "2026-12-21"),
                        allDay("vacation", "Vacation", "2026-12-22", days = 3),
                        allDay("standin", "Stand-in for Mira", "2026-12-23", days = 2, calendar = "work"),
                        allDay("recycling", "Recycling pickup", "2026-12-23"),
                        allDay("payday", "Payday", "2026-12-23"),
                        allDay("bike", "Pick up the bike", "2026-12-24"),
                        allDay("farewell", "Ada's farewell", "2026-12-24", calendar = "work"),
                    ),
                )
            // Week on a phone (seven columns of about 47 dp), 3 Days, Day, and a column narrower than any title.
            for ((columns, width) in listOf(7 to 47f, 3 to 109f, 1 to 330f, 7 to 3f)) {
                val page = page(store, today, columns)
                assertTrue(page.allDay.isNotEmpty())
                for (item in page.allDay) {
                    val frame = item.frame(width, 25f, 2f)
                    val label = "${item.title}, $columns columns of $width"
                    assertTrue(label, frame.x >= width * item.startColumn)
                    assertTrue(label, frame.x + frame.width <= width * (item.endColumn + 1))
                    assertTrue(label, frame.width >= 0f)
                    assertEquals(label, 25f * item.lane, frame.y)
                    assertEquals(label, 23f, frame.height)
                    for (other in page.allDay.filter { it.lane == item.lane && it.key != item.key }) {
                        val next = other.frame(width, 25f, 2f)
                        val apart = frame.x + frame.width <= next.x || next.x + next.width <= frame.x
                        assertTrue("$label against ${other.title}", apart)
                    }
                }
            }
        }

    @Test
    fun theAllDayAreaShowsUpToThreeRowsAndAHalfAndChangesHeightOnlyWhenThePageTurns() {
        assertEquals(0f, CalendarAllDayArea.rows(0))
        assertEquals(2f, CalendarAllDayArea.rows(2))
        assertEquals(3f, CalendarAllDayArea.rows(3))
        // More than three: three and a half, the cut row telling there is more to scroll to.
        assertEquals(3.5f, CalendarAllDayArea.rows(4))
        assertEquals(3.5f, CalendarAllDayArea.rows(9))

        var area = CalendarAllDayArea().pageTurned(2)
        assertEquals(2f, area.rows)
        // While the page is read: an event removed leaves the height, one more lane grows it once.
        area = area.contentChanged(1)
        assertEquals(2f, area.rows)
        area = area.contentChanged(3)
        assertEquals(3f, area.rows)
        // Turning the page takes the new page's height, smaller too, and none for a page without.
        assertEquals(3.5f, area.pageTurned(6).rows)
        assertEquals(0f, area.pageTurned(0).rows)
    }

    @Test
    fun theLooksOfAnInvitationTentativeFreeAndAnEventWaitingOnThePhone() =
        runTest {
            val server = Server()
            // Offline: what is made on the phone waits there.
            server.fake.createFailure = ApiError.Transport("offline")
            val store =
                store(
                    listOf(
                        timed("planning", "Planning", "2026-12-23T10:00", "2026-12-23T11:00", "work")
                            .copy(
                                organizer = EventOrganizerOut("mira@example.com", "Mira Klein"),
                                partstat = Partstat.NeedsAction,
                            ),
                        timed("book", "Book club", "2026-12-23T12:00", "2026-12-23T13:00")
                            .copy(
                                organizer = EventOrganizerOut("mira@example.com", "Mira Klein"),
                                partstat = Partstat.Tentative,
                            ),
                        timed("passport", "Renew passport", "2026-12-23T14:00", "2026-12-23T14:30")
                            .copy(transparency = "transparent"),
                    ),
                    server,
                )
            val blocks = page(store, day("2026-12-23"), 1).columns[0].blocks.associateBy { it.title }
            assertEquals(CalendarBlockStyle.Outlined, blocks.getValue("Planning").style)
            assertEquals(CalendarBlockStyle.Striped, blocks.getValue("Book club").style)
            assertEquals(CalendarBlockStyle.Free, blocks.getValue("Renew passport").style)
            assertEquals(EventDetail.InvitedBy("Mira Klein"), blocks.getValue("Planning").detail)

            store.enqueue(createRequest("Call the landlord", "2026-12-21T20:30:00", "2026-12-21T21:00:00", uid = "q1"))
            runCurrent()
            val waiting = page(store, today, 1).columns[0].blocks.single { it.title == "Call the landlord" }
            // Waiting to be saved is not "over": drawn at full strength, saying it is on the phone only.
            assertFalse(waiting.dimmed)
            assertNotNull(waiting.queued)
        }

    @Test
    fun aDayWhoseMonthIsNotKnownIsNeverDrawnFreeAndSaysItOnceAcrossThePage() =
        runTest {
            val store = store()
            val march = page(store, day("2027-03-10"), 1).columns[0]
            assertNotEquals(CalendarDayKnown.Known, march.known)
            assertTrue(march.blocks.isEmpty())
            // A week from the last days of March into April, neither of them read yet: each said once.
            val week = page(store, day("2027-03-28"), 7)
            assertEquals(listOf(0 to 3, 4 to 6), week.unknownRuns.map { it.startColumn to it.endColumn })
            store.need(YearMonth.of(2027, 3))
            runCurrent()
            assertEquals(CalendarDayKnown.Known, page(store, day("2027-03-10"), 1).columns[0].known)
        }

    @Test
    fun aPillOverDaysBeyondThePageSaysItRunsOn() =
        runTest {
            val store =
                store(
                    listOf(
                        allDay("conference", "Conference", "2026-12-20", days = 4),
                        allDay("holiday", "Holiday", "2026-12-21"),
                    ),
                )
            val day = page(store, today, 1)
            assertEquals(listOf("Conference", "Holiday"), day.allDay.map { it.title })
            val conference = day.allDay.single { it.title == "Conference" }
            assertTrue(conference.continuesBefore && conference.continuesAfter)
            val three = page(store, today, 3).allDay.single { it.title == "Conference" }
            assertTrue(three.continuesBefore)
            assertFalse(three.continuesAfter)
        }

    // Geometry

    @Test
    fun theGridOpensWithNowOrEightAThirdDownWhatIsVisible() {
        assertEquals(615f, CalendarGridGeometry.minute(CalendarGridGeometry.y(615f)), 0.001f)
        assertEquals(14 * 60 + 2, CalendarGridGeometry.openingMinute(true, now, clock))
        assertEquals(480, CalendarGridGeometry.openingMinute(false, now, clock))
        val offset = CalendarGridGeometry.openingOffset(480, 600f, 0f, 90f)
        // 08:00 sits a third down the 510 dp the slot leaves visible.
        assertEquals(170f, CalendarGridGeometry.y(480f) - offset, 0.001f)
        // Late in the day the grid cannot scroll past its end.
        val late = CalendarGridGeometry.openingOffset(1430, 600f, 0f, 90f)
        assertEquals(CalendarGridGeometry.CONTENT_HEIGHT + 90f - 600f, late, 0.001f)
        assertEquals(2, CalendarGridGeometry.column(130f, 350f, 7))
        assertEquals(6, CalendarGridGeometry.column(400f, 350f, 7))
    }

    /**
     * Another day opens with the hour before its first timed event at the top, 07:00 without one; today with now a
     * third down, moved up to a whole hour; every opening has its top hour's line under the edge, label whole.
     */
    @Test
    fun anotherDayOpensAnHourAboveItsFirstEventAndTodayOnNowAtAWholeHour() {
        val h = CalendarGridGeometry.HOUR_HEIGHT
        // First event at 09:00: 08:00 at the top.
        assertEquals(8 * h, CalendarGridGeometry.opening(false, 0, 9 * 60, 600f, 90f), 0.001f)
        // At 09:40 too: the hour before its hour.
        assertEquals(8 * h, CalendarGridGeometry.opening(false, 0, 9 * 60 + 40, 600f, 90f), 0.001f)
        assertEquals("no timed event", 7 * h, CalendarGridGeometry.opening(false, 0, null, 600f, 90f), 0.001f)
        assertEquals("an event at 00:30", 0f, CalendarGridGeometry.opening(false, 0, 30, 600f, 90f), 0.001f)
        for (viewport in listOf(400f, 510.67f, 600f, 700f)) {
            for (now in 0 until 1440 step 7) {
                val offset = CalendarGridGeometry.opening(true, now, null, viewport, 90f)
                val nowY = CalendarGridGeometry.y(now.toFloat()) - offset
                assertTrue("now ($now) in sight at $viewport: $nowY", nowY in 0f..(viewport - 90f))
                val highest = CalendarGridGeometry.CONTENT_HEIGHT + 90f - viewport
                if (offset < highest - 0.01f) {
                    // An offset of whole hours puts that hour's line [edge] under the top.
                    val past = offset % h
                    assertTrue("a whole hour at the top at $now, $viewport: $offset", past < 0.01f || h - past < 0.01f)
                }
            }
        }
    }

    @Test
    fun aPressJustBesideAShortEventStillHitsIt() {
        val block =
            CalendarGridBlock(
                EventKey("standup", null),
                today,
                9 * 60,
                9 * 60 + 20,
                0,
                1,
                true,
                "Standup",
                null,
                null,
                "1",
                CalendarBlockStyle.Solid,
                struck = false,
                dimmed = false,
                queued = null,
                phase = CalendarGridBlock.Phase.Normal,
                spoken = "Standup",
            )
        val column = CalendarGridColumn(today, false, false, CalendarDayKnown.Known, listOf(block), null)
        assertEquals(block, CalendarGridGeometry.blockNear(column, 10f, 9 * 60 - 10f, 100f, 15f))
        assertEquals(block, CalendarGridGeometry.blockNear(column, 10f, 9 * 60 + 30f, 100f, 15f))
        assertNull(CalendarGridGeometry.blockNear(column, 10f, 9 * 60 + 40f, 100f, 15f))
        assertNull(CalendarGridGeometry.block(column, 10f, 9 * 60 - 10f, 100f))

        // Between two short events, the nearer takes the press.
        val next = block.copy(key = EventKey("review", null), startMinute = 9 * 60 + 35, endMinute = 9 * 60 + 50)
        val two = column.copy(blocks = listOf(block, next))
        assertEquals(block, CalendarGridGeometry.blockNear(two, 10f, 9 * 60 + 24f, 100f, 15f))
        assertEquals(next, CalendarGridGeometry.blockNear(two, 10f, 9 * 60 + 31f, 100f, 15f))
        // An event's ghost, left where it was while it is dragged, takes no press.
        val ghost = column.copy(blocks = listOf(block.copy(phase = CalendarGridBlock.Phase.Ghost)))
        assertNull(CalendarGridGeometry.blockNear(ghost, 10f, 9 * 60 - 5f, 100f, 15f))
    }

    @Test
    fun hourLabelsFollowThePhonesClock() {
        assertEquals("08:00", CalendarGutter.hourLabel(clock, 8))
        val twelve = CalendarClock(BERLIN, clock24 = false)
        assertEquals("12 AM", CalendarGutter.hourLabel(twelve, 0))
        assertEquals("8 AM", CalendarGutter.hourLabel(twelve, 8))
        assertEquals("Noon", CalendarGutter.hourLabel(twelve, 12))
        assertEquals("3 PM", CalendarGutter.hourLabel(twelve, 15))
    }

    // Dragging

    @Test
    fun aDragSnapsToQuarterHoursKeepsTheLengthAndHoldsTheEventWhereItWasTaken() {
        val start = local("2026-12-21T15:00")
        val end = local("2026-12-21T15:45")
        // Taken 30 minutes below its top.
        val drag = CalendarDrag(EventKey("a", null), start, end, today, 930f, BERLIN)

        val still = drag.proposal(today, 935f)
        assertTrue(still.unchanged)
        assertEquals(start, still.start)

        val moved = drag.proposal(today, 1037f)
        assertEquals(local("2026-12-21T16:45"), moved.start)
        assertEquals(local("2026-12-21T17:30"), moved.end)
        assertFalse(moved.unchanged)
        assertNotEquals(still.step, moved.step)
        assertEquals(moved.step, drag.proposal(today, 1040f).step)

        assertEquals(local("2026-12-23T15:30"), drag.proposal(today.plusDays(2), 960f).start)

        // The event stays inside the day under the finger: a 45-minute event starts no later than 23:15, so it can
        // never be dropped into one that runs past midnight.
        assertEquals(local("2026-12-21T00:00"), drag.proposal(today, 5f).start)
        val late = drag.proposal(today, 1500f)
        assertEquals(local("2026-12-21T23:15"), late.start)
        assertEquals(local("2026-12-22T00:00"), late.end)
    }

    @Test
    fun anEventOffTheQuarterHourStaysPutUntilTheFingerMovesAStep() {
        val start = local("2026-12-23T08:12")
        val drag = CalendarDrag(EventKey("t", null), start, local("2026-12-23T10:47"), day("2026-12-23"), 500f, BERLIN)
        assertEquals(start, drag.proposal(day("2026-12-23"), 503f).start)
        assertEquals(local("2026-12-23T08:30"), drag.proposal(day("2026-12-23"), 515f).start)
    }

    @Test
    fun theLiftedEventIsDrawnWhereItWouldLandWithItsNewTimesAndAFadedOriginal() =
        runTest {
            val store = store()
            val preview =
                CalendarDragPreview(EventKey("dentist", null), local("2026-12-21T16:45"), local("2026-12-21T17:30"))
            val blocks = page(store, today, 1, preview).columns[0].blocks.filter { it.title == "Dentist" }
            assertEquals(listOf(CalendarGridBlock.Phase.Ghost, CalendarGridBlock.Phase.Lifted), blocks.map { it.phase })
            assertEquals(16 * 60 + 45, blocks.last().startMinute)
            assertEquals("16:45 – 17:30", blocks.last().movingTimes)
            assertEquals(1, blocks.last().columns)
            assertNotEquals(blocks[0].id, blocks[1].id)
        }

    @Test
    fun whatLiftsAndTheSentenceForWhatDoesNot() =
        runTest {
            val store = store()
            val entry = input(store).days.getValue(today).single { it.occurrence.key.objectId == "dentist" }
            val dentist = store.state.value.event(entry.occurrence.key)!!

            fun decide(
                event: EventInstanceOut?,
                queued: Boolean = false,
                saving: Boolean = false,
                online: Boolean = true,
            ) = CalendarLift.decide(entry, event, queued, saving, event?.let(store::organizedBySelf) ?: true, online)
            assertEquals(CalendarLift.Lift, decide(dentist))
            assertEquals(CalendarLift.Refuse("It can be moved once it is saved"), decide(dentist, queued = true))
            assertEquals(CalendarLift.Refuse("Dentist is still being saved"), decide(dentist, saving = true))
            assertEquals(CalendarLift.Refuse("This calendar is read-only"), decide(dentist.copy(readOnly = true)))
            assertEquals(
                CalendarLift.Refuse("Only the organizer can move this"),
                decide(dentist.copy(organizer = EventOrganizerOut("ada@example.com", null))),
            )
            // A series and an own meeting with guests lift; the drop asks first.
            assertEquals(CalendarLift.Lift, decide(dentist.copy(rrule = "FREQ=WEEKLY", isRecurring = true)))
            assertEquals(
                CalendarLift.Lift,
                decide(
                    dentist.copy(
                        calendarId = "work",
                        organizer = EventOrganizerOut("sam@example.com", "Sam"),
                    ),
                ),
            )
            // Refused at the lift, not after the drag: the drop could not be saved.
            assertEquals(CalendarLift.Refuse(CalendarLift.NEEDS_CONNECTION), decide(dentist, online = false))
        }

    @Test
    fun anEventThatFitsADayKeepsFittingAndOneOverMidnightLiftsFromEitherPart() =
        runTest {
            val store =
                store(
                    listOf(
                        timed("show", "Late show", "2026-12-21T23:30", "2026-12-22T00:30"),
                        timed("flight", "Long flight", "2026-12-21T22:00", "2026-12-23T06:00"),
                    ),
                )
            val days = input(store).days

            fun entry(
                id: String,
                on: LocalDate,
            ) = days.getValue(on).single { it.occurrence.key.objectId == id }
            val tomorrow = today.plusDays(1)
            val show = store.state.value.event(EventKey("show", null))!!
            for (on in listOf(today, tomorrow)) {
                val lift = CalendarLift.decide(entry("show", on), show, false, false, true, true)
                assertEquals("from $on", CalendarLift.Lift, lift)
            }
            assertEquals(
                CalendarLift.Refuse(
                    "Events over a whole day or several days cannot be moved by dragging. Open one to change its time.",
                ),
                CalendarLift.decide(
                    entry("flight", today),
                    store.state.value.event(EventKey("flight", null)),
                    false,
                    false,
                    true,
                    true,
                ),
            )
            // Taken from its second part at 00:10 and let go there: nothing moves.
            val drag =
                CalendarDrag(
                    EventKey("show", null),
                    local("2026-12-21T23:30"),
                    local("2026-12-22T00:30"),
                    tomorrow,
                    10f,
                    BERLIN,
                )
            assertTrue(drag.proposal(tomorrow, 12f).unchanged)
            // It was over midnight before, so it may stay so: dragged later it starts at 23:45 at most.
            assertEquals(local("2026-12-21T23:45"), drag.proposal(today, 1500f).start)
            // Taken from its second part and dragged into the first day's column, it lands there.
            assertEquals(local("2026-12-21T22:30"), drag.proposal(today, 1390f).start)
        }

    @Test
    fun theHourColumnShowsWhereAMovingEventStartsAndEndsAndNothingOverlaps() {
        val moving = CalendarDragPreview(EventKey("a", null), local("2026-12-21T14:15"), local("2026-12-21T15:00"))
        val labels = CalendarGutter.labels(clock, now, showsNow = true, moving = moving)
        val moved = labels.filter { it.kind == CalendarGutterLabel.Kind.Moving }.map { it.text }
        assertEquals(listOf("14:15", "15:00"), moved)
        // The time now (14:02) and the hours 14:00 and 15:00 give way to the moving edges.
        assertTrue(labels.none { it.kind == CalendarGutterLabel.Kind.Now })
        assertTrue(labels.none { it.kind == CalendarGutterLabel.Kind.Hour && it.minute in setOf(840, 900) })
        val sorted = labels.map { it.minute }.sorted()
        assertTrue("$sorted", sorted.zipWithNext().all { (a, b) -> b - a > 15 })

        // A short event shows its start only; without a move every hour is there but the one the time now sits on.
        val short = CalendarDragPreview(moving.key, local("2026-12-21T18:00"), local("2026-12-21T18:20"))
        assertEquals(
            listOf("18:00"),
            CalendarGutter
                .labels(clock, now, true, short)
                .filter { it.kind == CalendarGutterLabel.Kind.Moving }
                .map { it.text },
        )
        val still = CalendarGutter.labels(clock, now, true, null)
        assertEquals(24, still.count { it.kind == CalendarGutterLabel.Kind.Hour })
        assertEquals("14:02", still.single { it.kind == CalendarGutterLabel.Kind.Now }.text)
    }

    // Saving a move, and Undo

    @Test
    fun theDropSendsOnlyTheNewTimesAsInstantsAndMailsNobody() {
        val dentist = timed("dentist", "Dentist", "2026-12-21T15:00", "2026-12-21T15:45")
        val plan = CalendarMovePlan.of(dentist, local("2026-12-21T16:45"), local("2026-12-21T17:30"), BERLIN)
        assertEquals(
            EventUpdateRequest(dtstart = "2026-12-21T15:45:00Z", dtend = "2026-12-21T16:30:00Z", notify = false),
            plan.request,
        )
        assertEquals(
            CalendarUndo.Patch(
                "dentist",
                EventUpdateRequest(dtstart = "2026-12-21T14:00:00Z", dtend = "2026-12-21T14:45:00Z", notify = false),
            ),
            plan.undo,
        )
    }

    @Test
    fun undoOfAnOccurrenceRevertsOnlyWhenItFollowedItsSeriesBefore() {
        val occurrence =
            event(
                "standup",
                local("2026-12-21T09:00").toString(),
                local("2026-12-21T09:15").toString(),
                "Standup",
                recurrenceId = "20261221T080000Z",
            ).copy(rrule = "FREQ=DAILY")
        val plan = CalendarMovePlan.of(occurrence, local("2026-12-21T10:00"), local("2026-12-21T10:15"), BERLIN)
        assertEquals(RecurrenceScope.This, plan.request.scope)
        assertEquals("20261221T080000Z", plan.request.recurrenceId)
        assertEquals(CalendarUndo.Revert("standup", "20261221T080000Z"), plan.undo)

        // Already changed on its own (renamed, moved before): its earlier change survives the Undo.
        val back = CalendarUndo.before(occurrence.copy(isException = true), BERLIN) as CalendarUndo.Patch
        assertEquals("2026-12-21T08:00:00Z", back.request.dtstart)
        assertEquals(RecurrenceScope.This, back.request.scope)
        assertEquals(false, back.request.notify)
    }

    @Test
    fun aDropDrawsWhereItWasDroppedSavesAndOffersUndoThatPutsItBack() =
        runTest {
            val server = Server()
            val store = store(server = server)
            val key = EventKey("dentist", null)
            val dentist = store.state.value.event(key)!!
            val moves = moves(store, server)
            val at = local("2026-12-21T16:45")
            val until = local("2026-12-21T17:30")
            // An own event without guests, not of a series: nothing to ask.
            assertNull(moves.question(dentist, at, until))

            val outcome = moves.move(dentist, at, until)
            assertEquals("Dentist moved to 16:45", outcome.message)
            assertFalse(outcome.failed)
            val record = outcome.undo!!
            assertTrue(moves.placed.value.isEmpty())

            fun dentistStart() =
                page(store, today, 1)
                    .columns[0]
                    .blocks
                    .single { it.title == "Dentist" }
                    .startMinute
            assertEquals(16 * 60 + 45, dentistStart())

            val undone = moves.undo(record)
            assertEquals("Dentist is back at 15:00", undone.message)
            assertEquals(15 * 60, dentistStart())
            val sent = server.updates.map { it.second.dtstart }
            assertEquals(listOf("2026-12-21T15:45:00Z", "2026-12-21T14:00:00Z"), sent)
            assertEquals(listOf(false, false), server.updates.map { it.second.notify })
            assertTrue(moves.undoable.value.isEmpty())
        }

    @Test
    fun aMoveOfAnOccurrenceIsUndoneThroughRevert() =
        runTest {
            val occurrence =
                event(
                    "focus",
                    local("2026-12-22T09:00").toString(),
                    local("2026-12-22T10:00").toString(),
                    "Focus",
                    recurrenceId = "20261222T080000Z",
                ).copy(rrule = "FREQ=DAILY")
            val server = Server()
            val store = store(listOf(occurrence), server)
            val moves = moves(store, server)
            val moved = moves.move(occurrence, local("2026-12-23T11:00"), local("2026-12-23T12:00"))
            assertEquals(
                true,
                store.state.value
                    .event(EventKey.of(occurrence))
                    ?.isException,
            )
            val outcome = moves.undo(moved.undo!!)
            assertEquals("Focus is back at Tue 22 Dec, 09:00", outcome.message)
            assertEquals(listOf(Triple("focus", "20261222T080000Z", false)), server.reverts)
            assertEquals(
                false,
                store.state.value
                    .event(EventKey.of(occurrence))
                    ?.isException,
            )
        }

    @Test
    fun aDropOfASeriesAsksWhichEventsAndMovingThemAllShiftsTheSeriesOwnStart() =
        runTest {
            val master =
                event("focus", local("2026-12-14T09:00").toString(), local("2026-12-14T10:00").toString(), "Focus")
                    .copy(rrule = "FREQ=DAILY", isRecurring = true)
            val occurrence =
                event(
                    "focus",
                    local("2026-12-22T09:00").toString(),
                    local("2026-12-22T10:00").toString(),
                    "Focus",
                    recurrenceId = "20261222T080000Z",
                ).copy(rrule = "FREQ=DAILY")
            val server = Server()
            val store = store(listOf(occurrence), server)
            server.fake.single[EventKey("focus", null)] = master
            val moves = moves(store, server)
            val at = local("2026-12-22T10:30")
            val until = local("2026-12-22T11:30")

            val question = moves.question(occurrence, at, until)!!
            assertNotNull(question.scope)
            assertNull(question.mail)
            // Drawn where it was dropped while the question is open; Cancel puts it back.
            assertTrue(EventKey.of(occurrence) in moves.placed.value)
            moves.withdraw(EventKey.of(occurrence))
            assertTrue(moves.placed.value.isEmpty())

            // The switch's state is on by default even where no switch was shown: the answer still mails nobody.
            moves.move(occurrence, at, until, question, mail = true, wholeSeries = true)
            val sent = server.updates.last().second
            assertEquals("a question without a mail switch mails nobody", false, sent.notify)
            assertEquals(RecurrenceScope.All, sent.scope)
            assertNull(sent.recurrenceId)
            // The series' own first event moves by the same hour and a half.
            assertEquals("2026-12-14T09:30:00Z", sent.dtstart)
            assertEquals("2026-12-14T10:30:00Z", sent.dtend)
            val back =
                moves.undoable.value
                    .getValue(EventKey.of(occurrence))
                    .undo as CalendarUndo.Patch
            assertEquals("2026-12-14T08:00:00Z", back.request.dtstart)
            assertEquals(RecurrenceScope.All, back.request.scope)
        }

    @Test
    fun aMoveThatMailedOffersNoUndoAndSaysWhoWasTold() =
        runTest {
            val server = Server()
            val store = store(server = server)
            server.mailed = EventMailOut(updated = listOf("a@example.com", "b@example.com", "c@example.com"))
            val moves = moves(store, server)
            val dentist = store.state.value.event(EventKey("dentist", null))!!
            val outcome = moves.move(dentist, local("2026-12-21T16:45"), local("2026-12-21T17:30"), mail = true)
            assertEquals("Dentist moved to 16:45, 3 guests told", outcome.message)
            assertNull(outcome.undo)
            assertTrue(moves.undoable.value.isEmpty())
            assertEquals(
                true,
                server.updates
                    .last()
                    .second.notify,
            )
        }

    @Test
    fun aFailedMovePutsTheEventBackAndSaysWhereItStays() =
        runTest {
            val server = Server()
            val store = store(server = server)
            val key = EventKey("dentist", null)
            val dentist = store.state.value.event(key)!!
            val moves = moves(store, server)

            server.writeFailure = ApiError.Transport("offline")
            val offline = moves.move(dentist, local("2026-12-21T16:45"), local("2026-12-21T17:30"))
            assertEquals("Dentist was not moved: there is no connection. It stays at 15:00.", offline.message)
            assertTrue(offline.failed)
            assertTrue(moves.placed.value.isEmpty())
            assertEquals(
                dentist.dtstart,
                store.state.value
                    .event(key)
                    ?.dtstart,
            )

            server.writeFailure = ApiError.Detail("This calendar is read-only", 400)
            val refused = moves.move(dentist, local("2026-12-22T09:00"), local("2026-12-22T09:45"))
            assertEquals("Dentist was not moved: This calendar is read-only. It stays at 15:00.", refused.message)
            assertTrue(moves.undoable.value.isEmpty())
        }

    @Test
    fun eachMessagesUndoTakesBackItsOwnMoveAndNotAnotherOne() =
        runTest {
            val server = Server()
            val store = store(server = server)
            val moves = moves(store, server)
            val dentist = store.state.value.event(EventKey("dentist", null))!!
            val mira = store.state.value.event(EventKey("mira", null))!!

            val first = moves.move(dentist, local("2026-12-21T16:45"), local("2026-12-21T17:30"))
            val second = moves.move(mira, local("2026-12-21T18:00"), local("2026-12-21T19:00"))
            // The first message's Undo takes back the Dentist, not the move made after it.
            assertEquals("Dentist is back at 15:00", moves.undo(first.undo!!).message)
            assertEquals(
                local("2026-12-21T18:00").toString(),
                store.state.value
                    .event(EventKey("mira", null))
                    ?.dtstart,
            )
            assertNotNull(second.undo)

            // Moved again since its message: that message's Undo does nothing and says why.
            fun dentistNow() = store.state.value.event(EventKey("dentist", null))!!
            val third = moves.move(dentistNow(), local("2026-12-21T10:00"), local("2026-12-21T10:45"))
            val fourth = moves.move(dentistNow(), local("2026-12-21T11:00"), local("2026-12-21T11:45"))
            val stale = moves.undo(third.undo!!)
            assertTrue(stale.failed)
            assertEquals("Dentist was moved again since. Open it to change its time.", stale.message)
            assertEquals(local("2026-12-21T11:00").toString(), dentistNow().dtstart)
            assertNotNull(fourth.undo)
        }

    @Test
    fun aDropWithMailChosenThatMailedNobodySaysSo() =
        runTest {
            val server = Server()
            val store = store(server = server)
            val moves = moves(store, server)
            val dentist = store.state.value.event(EventKey("dentist", null))!!
            val outcome = moves.move(dentist, local("2026-12-21T16:45"), local("2026-12-21T17:30"), mail = true)
            assertEquals("Dentist moved to 16:45. The guests were not mailed.", outcome.message)
            assertNotNull(outcome.undo)
        }

    // Titles in Week's narrow columns

    @Test
    fun aWeekTitleIsSetFromWholeWordsAndEndsAtAWordLongerThanALine() {
        val cases =
            listOf(
                Triple("Team lunch", 6, listOf("Team", "lunch")),
                Triple("1:1 with Mira", 6, listOf("1:1", "with", "Mira")),
                Triple("Go to the gym", 6, listOf("Go to", "the", "gym")),
                Triple("Haircut", 6, listOf("Haircu")),
                Triple("Parents' visit", 6, listOf("Parent")),
                Triple("Go bouldering", 6, listOf("Go", "boulde")),
                Triple("Design review: navigation", 6, listOf("Design", "review")),
                Triple("Haircut", 7, listOf("Haircut")),
                Triple("Tea", 3, listOf("Tea")),
                // Too narrow for three letters: the first letter tells two boxes side by side apart.
                Triple("Quarterly planning", 2, listOf("Q")),
                Triple("Dentist", 1, listOf("D")),
            )
        // In a block whose lines take the whole title but no more of a long word than one line.
        for ((title, letters, lines) in cases) {
            val room = maxOf(lines.size, 1)
            assertEquals("\"$title\" at $letters letters", lines, CalendarBlockTitle.lines(title, letters, room))
        }
        assertEquals(6, CalendarBlockTitle.lettersPerLine(38f, 6.2f))
        assertEquals(0, CalendarBlockTitle.lettersPerLine(0f, 6.2f))
    }

    @Test
    fun aWordLongerThanALineRunsOnInEvenPartsWhereTheBlockHasTheLines() {
        data class Case(
            val title: String,
            val letters: Int,
            val room: Int,
            val lines: List<String>,
        )
        val cases =
            listOf(
                Case("Go bouldering", 6, 3, listOf("Go", "bould", "ering")),
                Case("Bouldering", 6, 2, listOf("Bould", "ering")),
                Case("Haircut", 6, 2, listOf("Hair", "cut")),
                Case("Haircut", 6, 5, listOf("Hair", "cut")),
                Case("Parents' visit", 6, 3, listOf("Pare", "nts'", "visit")),
                Case("Parents' visit", 6, 2, listOf("Pare", "nts'")),
                Case("Design review: navigation", 6, 6, listOf("Design", "revi", "ew:", "navig", "ation")),
                Case("Design review: navigation", 6, 4, listOf("Design", "revi", "ew:", "naviga")),
                Case("Long day at the conference", 4, 10, listOf("Long", "day", "at", "the", "conf", "ere", "nce")),
                Case("Standup at 9", 4, 4, listOf("Stan", "dup", "at 9")),
                // A word's last part is a line of its own: the next word starts the next line.
                Case("Haircut Jo", 6, 3, listOf("Hair", "cut", "Jo")),
                // Not lines enough for the whole word: cut at its first line, as before.
                Case("Go bouldering", 6, 2, listOf("Go", "boulde")),
                Case("Haircut", 6, 1, listOf("Haircu")),
                Case("Supercalifragilistic", 6, 3, listOf("Superc")),
                // The block's room caps whole words too.
                Case("1:1 with Mira", 6, 2, listOf("1:1", "with")),
                Case("Tea", 3, 0, emptyList()),
            )
        for (case in cases) {
            assertEquals(
                "\"${case.title}\" at ${case.letters} letters in ${case.room} lines",
                case.lines,
                CalendarBlockTitle.lines(case.title, case.letters, case.room),
            )
        }
    }

    @Test
    fun onlyWholeTitleLinesAreDrawnInABlock() {
        assertEquals(2, CalendarBlockTitle.linesThatFit(35f, 13.13f))
        assertEquals(1, CalendarBlockTitle.linesThatFit(23f, 13.13f))
        assertEquals(2, CalendarBlockTitle.linesThatFit(47f, 17.9f))
        assertEquals("the room above the first line is no line's", 1, CalendarBlockTitle.linesThatFit(27f, 13.13f))
        assertEquals("a line exactly as tall as the room fits", 1, CalendarBlockTitle.linesThatFit(15f, 13f))
        assertEquals(
            "a block too short for a line and its room centres it",
            1,
            CalendarBlockTitle.linesThatFit(15f, 14.3f),
        )
        assertEquals(0.35f, CalendarBlockTitle.topPadding(15f, 14.3f), 0.001f)
        assertEquals(0, CalendarBlockTitle.linesThatFit(15f, 17.9f))
        assertEquals(CalendarBlockTitle.TOP_ROOM, CalendarBlockTitle.topPadding(35f, 13.13f), 0.001f)
    }

    // Month

    /**
     * The month named is the one the reader looks at: on opening the selected day's, never the next month's because a
     * week near the top ends in it; once the reader scrolls, the month holding most of the row a third down.
     */
    @Test
    fun monthNamesTheDayOpenedThenTheMonthMostOfTheDecidingWeekBelongsTo() {
        val index = CalendarMonthIndex.around(day("2026-12-23"), DayOfWeek.SUNDAY)
        val december = YearMonth.of(2026, 12)
        val january = YearMonth.of(2027, 1)
        val todaysWeek = index.week(day("2026-12-23"))
        // Sunday 27 December to Saturday 2 January: four days of December.
        assertEquals(december, CalendarMonthBuilder.monthOfWeek(todaysWeek + 1, index))
        assertEquals(january, CalendarMonthBuilder.monthOfWeek(todaysWeek + 2, index))
        // Large text: three rows, today's week on top, the deciding row the one that ends in January.
        assertEquals(december, CalendarMonthBuilder.monthInView(todaysWeek, 3, null, index))
        // Opened on 1 January, whose week is mostly December: January until the reader scrolls.
        assertEquals(january, CalendarMonthBuilder.monthInView(todaysWeek, 5, january, index))
        assertEquals(december, CalendarMonthBuilder.monthInView(todaysWeek, 5, null, index))
    }

    @Test
    fun aWeekRowHoldsFourTitlesADayThenSaysHowManyMore() =
        runTest {
            val busy =
                (0 until 6).map { n ->
                    timed("busy$n", "Busy $n", "2026-12-23T0${n + 1}:00", "2026-12-23T0${n + 1}:30")
                }
            val store = store(busy + allDay("christmas", "Christmas", "2026-12-24", days = 3))
            val index = CalendarMonthIndex.around(today, DayOfWeek.MONDAY)
            val row = index.week(today)
            assertEquals(today, index.weekStart(row))
            assertEquals(row, index.week(day("2026-12-27")))

            val week = CalendarMonthBuilder.week(row, index, YearMonth.of(2026, 12), input(store))
            assertEquals(2, week.days[2].more)
            assertEquals(6, week.days[2].count)
            assertEquals(4, week.items.count { it.startColumn == 2 })
            val christmas = week.items.single { it.title == "Christmas" }
            assertEquals(listOf(3, 5), listOf(christmas.startColumn, christmas.endColumn))
            assertTrue(christmas.filled)
            assertFalse(week.items.single { it.title == "Busy 0" }.filled)
            assertEquals(listOf(today), week.days.filter { it.isToday }.map { it.day })

            val march =
                CalendarMonthBuilder.week(index.week(day("2027-03-01")), index, YearMonth.of(2027, 3), input(store))
            assertTrue(march.days.all { it.isNotKnown })
            val months = CalendarMonthBuilder.months(row..row + 1, index)
            assertEquals(setOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1)), months)
            // Monday 28 December to Sunday 3 January: four days of December.
            assertEquals(YearMonth.of(2026, 12), CalendarMonthBuilder.monthOfWeek(row + 1, index))
        }

    @Test
    fun inMonthAnOvernightEventShorterThanADayIsAChipOnItsFirstDay() =
        runTest {
            val store =
                store(
                    listOf(
                        timed("late", "Late dentist", "2026-12-22T23:40", "2026-12-23T00:25"),
                        timed("train", "Night train", "2026-12-22T22:30", "2026-12-24T06:00"),
                    ),
                )
            val index = CalendarMonthIndex.around(today, DayOfWeek.MONDAY)
            val week = CalendarMonthBuilder.week(index.week(today), index, YearMonth.of(2026, 12), input(store))
            val dentist = week.items.single { it.title == "Late dentist" }
            assertEquals(listOf(1, 1), listOf(dentist.startColumn, dentist.endColumn))
            assertFalse(dentist.filled)
            assertTrue(week.items.single { it.title == "Night train" }.filled)
            assertEquals(1, week.days[2].count)
        }

    /**
     * A birthday stands as a cake beside its day's number above 3 Days and Week, and above Day while the week strip
     * heads it, and leaves the all-day area; Day on a short window keeps it as the area's last row.
     */
    @Test
    fun aBirthdayIsACakeAboveTheGridWhereItsDayHasAHeaderAndARowWhereNot() =
        runTest {
            val store =
                store(
                    listOf(
                        allDay("offsite", "Team offsite", "2026-12-22", days = 2),
                        allDay("payday", "Payday", "2026-12-22"),
                    ),
                )
            store.setBirthdays(
                listOf(
                    ContractJson.decodeFromString(
                        ContactResponse.serializer(),
                        """{"id":"clara","addressbook_id":"ab","addressbook_name":"Personal","read_only":false,""" +
                            """"summary":"Clara Neumann","birthday":"1992-12-22"}""",
                    ),
                ),
            )
            val birthday = EventKey("birthday:clara", "2026")
            val tuesday = day("2026-12-22")
            val titles = { page: CalendarGridPage ->
                page.columns.associate { column -> column.day to column.birthdays.map { it.title } }
            }

            for (columns in listOf(3, 7)) {
                val page = page(store, today, columns)
                assertEquals(listOf("Clara Neumann’s birthday"), titles(page)[tuesday])
                assertTrue(page.columns.filter { it.day != tuesday }.all { it.birthdays.isEmpty() })
                assertTrue("not a row of the area", page.allDay.none { it.key == birthday })
            }

            val headed = CalendarGridBuilder.page(tuesday, 1, input(store), birthdaysInHeaders = true)
            assertEquals(
                listOf(birthday),
                headed.columns
                    .single()
                    .birthdays
                    .map { it.key },
            )
            assertTrue(headed.allDay.none { it.key == birthday })

            val short = page(store, tuesday, 1)
            assertTrue(
                short.columns
                    .single()
                    .birthdays
                    .isEmpty(),
            )
            assertEquals(
                listOf("Team offsite", "Payday", "Clara Neumann’s birthday"),
                short.allDay.sortedBy { it.lane }.map { it.title },
            )
        }

    /** Solid in Month says "over several days"; an all-day event of one day is tinted, as the grids draw it. */
    @Test
    fun inMonthAnAllDayEventOfOneDayIsATintedChipAndOneOverSeveralDaysABar() =
        runTest {
            val store =
                store(
                    listOf(
                        allDay("payday", "Payday", "2026-12-24", days = 1),
                        allDay("lisbon", "Conference in Lisbon", "2026-12-25", days = 2),
                    ),
                )
            val index = CalendarMonthIndex.around(today, DayOfWeek.MONDAY)
            val week = CalendarMonthBuilder.week(index.week(today), index, YearMonth.of(2026, 12), input(store))
            assertFalse(week.items.single { it.title == "Payday" }.filled)
            assertTrue(week.items.single { it.title == "Conference in Lisbon" }.filled)
        }
}
