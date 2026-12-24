package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarWindow
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * The List's scroll properties, measured on the real screen, each assertion naming its numbers: every
 * row lays out at the height it was given before anyone saw it, a range of months landing above the
 * reader leaves the row they read where it was, and the selected day follows only the reader's own
 * scrolling while a jump is one write.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarScrollTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = CalendarTestData.today
    private val nov = YearMonth.of(2026, 11)
    private val dec = YearMonth.of(2026, 12)
    private val jan = YearMonth.of(2027, 1)

    /** Three events a day, one with a title and a place far longer than a row can show. */
    private fun monthEvents(month: YearMonth): List<EventInstanceOut> =
        (1..month.lengthOfMonth()).flatMap { day ->
            val date = month.atDay(day)
            listOf(9, 12, 15).map { hour ->
                val start = date.atTime(hour, 0).toInstant(ZoneOffset.UTC)
                EventInstanceOut(
                    objectId = "e-$date-$hour",
                    calendarId = "c1",
                    uid = "e-$date-$hour",
                    summary =
                        if (hour ==
                            12
                        ) {
                            "A meeting whose title goes on and on ".repeat(6)
                        } else {
                            "Event $date $hour"
                        },
                    dtstart = start.toString(),
                    dtend = start.plusSeconds(3600).toString(),
                    allDay = false,
                    location = if (hour == 12) "Room ".repeat(40) else null,
                    status = "confirmed",
                    sequence = 0,
                    isRecurring = hour == 15,
                    isException = false,
                    pending = false,
                    readOnly = false,
                    transparency = "opaque",
                )
            }
        }

    private fun state(
        loaded: List<YearMonth>,
        selected: LocalDate = today,
    ) = CalendarState(
        CalendarWindow(today),
        selectedDay = selected,
        openedOn = today,
        months = loaded.associateWith { MonthStatus.Loaded(0, false, false) },
        events = loaded.associateWith { monthEvents(it) },
        calendars = emptyList(),
    )

    private class Harness {
        var screen by mutableStateOf<CalendarScreenState?>(null)
        lateinit var listState: LazyListState
        lateinit var scope: CoroutineScope
        lateinit var heightPx: (CalendarRow) -> Int
        val scrolledTo = mutableListOf<LocalDate>()
        val selected = mutableListOf<LocalDate>()
        var newDays = 0
        var onRevealed: (CalendarState.Reveal) -> Unit = {}

        /** The List's top row in every layout drawn, in order. */
        val tops = mutableListOf<String>()
    }

    private fun show(state: CalendarState): Harness {
        val harness = Harness()
        harness.screen = CalendarTestData.screenState(state, Reachability.Online)
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                harness.scope = rememberCoroutineScope()
                val screen = harness.screen!!
                val metrics = rememberCalendarRowMetrics(rememberCalendarFormat(screen.zone, screen.today))
                val density = LocalDensity.current
                harness.heightPx = { with(density) { metrics.heightOf(it).roundToPx() } }
                val listState =
                    rememberCalendarListState(screen.window, screen.model.rows, screen.viewport, screen.selectedDay)
                harness.listState = listState
                CalendarScreen(
                    screen,
                    CalendarCallbacks(
                        onSelectDay = { harness.selected += it },
                        onScrolledToDay = { harness.scrolledTo += it },
                        onNeedMonth = {},
                        onRetryMonth = {},
                        onReloadMonth = {},
                        onRetry = {},
                        onRefresh = {},
                        onViewport = {},
                        onNewDay = { harness.newDays++ },
                        onRevealed = { harness.onRevealed(it) },
                    ),
                    listState,
                )
                LaunchedEffect(listState) {
                    snapshotFlow {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull()
                            ?.key as String?
                    }.collect { top -> top?.let { harness.tops += it } }
                }
            }
        }
        compose.waitForIdle()
        return harness
    }

    private fun Harness.update(state: CalendarState) {
        screen = CalendarTestData.screenState(state, Reachability.Online)
        compose.waitForIdle()
    }

    private fun Harness.rows() = screen!!.model.rows

    /** The List's top row and where it is drawn on the screen, in pixels from the top of the screen. */
    private fun Harness.topOnScreen(): Pair<String, Float> {
        val key = listState.layoutInfo.visibleItemsInfo[1].key as String
        return key to
            compose
                .onNodeWithTag(CalendarTags.row(key))
                .fetchSemanticsNode()
                .positionInRoot.y
    }

    /** A finger put on the List and moved past the touch slop, still down. */
    private fun fingerMovesTheList() {
        compose.onNodeWithTag(CalendarTags.LIST).performTouchInput {
            down(center)
            moveBy(Offset(0f, -(viewConfiguration.touchSlop + 60f)))
        }
        compose.waitForIdle()
    }

    private fun fingerLifts() {
        compose.onNodeWithTag(CalendarTags.LIST).performTouchInput { up() }
        compose.waitForIdle()
    }

    /** Each visible row's key and its top, in pixels from the top of the List. */
    private fun Harness.visible(): List<Pair<String, Int>> =
        listState.layoutInfo.visibleItemsInfo.map { (it.key as String) to it.offset }

    private fun Harness.scrollTo(
        index: Int,
        offset: Int = 0,
    ) {
        compose.runOnIdle { scope.launch { listState.scrollToItem(index, offset) } }
        compose.waitForIdle()
    }

    @Test
    fun everyRowLaysOutAtTheHeightItWasGivenBeforeAnyoneSawIt() {
        val harness = show(state(listOf(nov, dec, jan)))
        val rows = harness.rows()
        val start = rows.indexOfFirst { it is CalendarRow.MonthTitle && it.month == nov }
        val sample = rows.subList(start, start + 200)
        val predicted = sample.sumOf { harness.heightPx(it) }

        val measured = mutableMapOf<String, Int>()
        var index = start
        while (index < start + 200) {
            harness.scrollTo(index)
            harness.listState.layoutInfo.visibleItemsInfo
                .forEach { measured[it.key as String] = it.size }
            index += maxOf(1, harness.listState.layoutInfo.visibleItemsInfo.size - 1)
        }
        val wrong =
            sample
                .filter {
                    measured[it.key] != harness.heightPx(it)
                }.map { "${it.key}: ${measured[it.key]} != ${harness.heightPx(it)}" }

        assertEquals("rows measured of the sample", 200, sample.count { it.key in measured })
        assertEquals("rows whose measured height differs from the one given before layout: $wrong", 0, wrong.size)
        assertEquals(
            "summed heights of the same 200 rows, given vs. measured",
            predicted,
            sample.sumOf {
                measured.getValue(it.key)
            },
        )
    }

    /**
     * A day selected from anywhere but the List's own scrolling (Show in calendar, a process brought back on its
     * chosen day, another view) moves the List to it, so the strip, the title and the List name the same day.
     */
    @Test
    fun aDaySelectedElsewhereMovesTheListToIt() {
        val harness = show(state(listOf(nov, dec, jan), selected = LocalDate.of(2026, 12, 10)))
        assertEquals("day:2026-12-10", harness.visible().first().first)
        harness.update(state(listOf(nov, dec, jan), selected = LocalDate.of(2027, 1, 20)))
        assertEquals("day:2027-01-20", harness.visible().first().first)
        compose.onNodeWithTag(CalendarTags.TITLE).assertTextContains("January", substring = true)
    }

    /**
     * A day at the List's end, in its last month with one event and the months before it not read: it cannot come to the
     * top, the top row is a month long before, and the title still names the selected day's month, as the strip does.
     */
    @Test
    fun atTheListsEndTheTitleNamesTheSelectedDaysMonth() {
        val oct = YearMonth.of(2028, 12)
        val selected = LocalDate.of(2028, 12, 30)
        val one = monthEvents(oct).first { it.dtstart.startsWith("2028-12-30T09") }
        val state =
            state(listOf(dec), selected = selected).let {
                it.copy(
                    months = it.months + (oct to MonthStatus.Loaded(0, false, false)),
                    events = it.events + (oct to listOf(one)),
                )
            }
        val harness = show(state)
        assertTrue("the List is at its end", !harness.listState.canScrollForward)
        val top = harness.visible().first().first
        assertTrue("the top row $top is not the selected day's month", !top.contains("2028-12"))
        compose.onNodeWithTag(CalendarTags.TITLE).assertTextContains("December", substring = true)
    }

    /**
     * A cold start: the first month arrives while the List waits on its Loading row, and the List is drawn at the
     * selected day in the frame those rows are first drawn, never at another day's rows in between.
     */
    @Test
    fun theFirstMonthToArriveIsDrawnAtTheSelectedDayStraightAway() {
        val selected = LocalDate.of(2026, 12, 23)
        val harness = show(state(emptyList(), selected = selected))
        assertEquals("unknown:2026-12", harness.visible().first().first)
        harness.tops.clear()
        harness.update(state(listOf(dec), selected = selected))
        assertEquals("day:2026-12-23", harness.visible().first().first)
        val days = harness.tops.filter { it.startsWith("day:") || it.startsWith("event:") }
        assertTrue("tops drawn on the way: ${harness.tops}", days.all { it == "day:2026-12-23" })
    }

    /**
     * A calendar emptied (a server that stopped letting MailVerdict in lists nothing) shows the whole List at once, from
     * its first row. Filled again, the List opens on the selected day, not on its first row twenty-four months back.
     */
    @Test
    fun aListThatShowedAllItsRowsOpensOnTheSelectedDayWhenItFillsAgain() {
        val selected = LocalDate.of(2026, 12, 26)
        val window = CalendarWindow(today)
        val every = generateSequence(window.first) { it.plusMonths(1) }.takeWhile { it <= window.last }.toList()
        val empty =
            state(emptyList(), selected = selected).copy(
                months = every.associateWith { MonthStatus.Loaded(0, false, false) },
            )
        val harness = show(empty)
        assertTrue(
            "the empty List shows every row at once",
            !harness.listState.canScrollForward && !harness.listState.canScrollBackward,
        )

        harness.update(empty.copy(events = listOf(nov, dec, jan).associateWith { monthEvents(it) }))
        assertEquals("day:2026-12-26", harness.visible().first().first)
    }

    /**
     * While the selected day's month loads, Today shows by where the List is going (two days after today, so today is
     * above): it shows from the first frame and stays as the rows arrive, never hiding in between because the loading
     * row of the month holds today as well.
     */
    @Test
    fun todayStaysWhileTheSelectedDaysMonthLoads() {
        val selected = LocalDate.of(2026, 12, 25)
        val harness = show(state(emptyList(), selected = selected))
        assertEquals("unknown:2026-12", harness.visible().first().first)
        compose.onNodeWithTag(CalendarTags.TODAY).assertIsDisplayed()
        harness.update(state(listOf(nov, dec, jan), selected = selected))
        assertEquals("day:2026-12-25", harness.visible().first().first)
        compose.onNodeWithTag(CalendarTags.TODAY).assertIsDisplayed()
    }

    @Test
    fun aRangeLandingAboveLeavesTheReadRowWhereItWas() {
        val harness = show(state(listOf(dec, jan), selected = LocalDate.of(2026, 12, 3)))
        val titleIndex = harness.rows().indexOfFirst { it.key == "day:2026-12-03" }
        harness.scrollTo(titleIndex, 37)
        val before = harness.visible().first()
        assertEquals("day:2026-12-03", before.first)

        harness.update(state(listOf(nov, dec, jan), selected = LocalDate.of(2026, 12, 3)))

        val after = harness.visible().first()
        val added = harness.rows().count { it is CalendarRow.Event && it.day.month == nov.month }
        assertTrue("rows that landed above: $added", added > 80)
        assertEquals("the row at the top, before ($before) and after ($after)", before, after)
    }

    @Test
    fun aReaderRestingOnTheLoadingRowKeepsTheRowBelowItAtItsPixel() {
        val harness = show(state(listOf(dec, jan), selected = LocalDate.of(2026, 12, 1)))
        val unknown = harness.rows().indexOfFirst { it.key == "unknown:2026-11" }
        harness.scrollTo(unknown, harness.heightPx(harness.rows()[unknown]) / 2)
        val (topKey, _) = harness.visible().first()
        val (anchorKey, anchorTop) = harness.visible()[1]
        assertEquals("unknown:2026-11", topKey)

        harness.update(state(listOf(nov, dec, jan), selected = LocalDate.of(2026, 12, 1)))

        val after = harness.visible().toMap()
        assertEquals("$anchorKey's top, before $anchorTop and after ${after[anchorKey]}", anchorTop, after[anchorKey])
        assertTrue("the Loading row is gone", "unknown:2026-11" !in after)
    }

    @Test
    fun theSelectedDayFollowsTheFingerButNotAJump() {
        val harness = show(state(listOf(nov, dec, jan)))

        compose.onNodeWithTag(CalendarTags.day(LocalDate.of(2026, 12, 24))).performClick()
        harness.update(state(listOf(nov, dec, jan), selected = LocalDate.of(2026, 12, 24)))
        assertEquals(listOf(LocalDate.of(2026, 12, 24)), harness.selected)
        assertEquals("the jump lands its day at the top", "day:2026-12-24" to 0, harness.visible().first())
        assertEquals("days reported as scrolled to by the jump", emptyList<LocalDate>(), harness.scrolledTo)

        compose.onNodeWithTag(CalendarTags.LIST).performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue(
            "days reported while the finger moved the List: ${harness.scrolledTo}",
            harness.scrolledTo.isNotEmpty(),
        )
        assertTrue(harness.scrolledTo.last() > LocalDate.of(2026, 12, 24))
    }

    @Test
    fun aJumpToADayNotKnownYetWaitsOnItsMonthAndLandsOnTheDayOnceItArrives() {
        val harness = show(state(listOf(dec)))
        val target = LocalDate.of(2027, 1, 2)

        compose.onNodeWithTag(CalendarTags.TITLE).performClick()
        compose.onNodeWithTag(CalendarTags.day(target)).performClick()
        harness.update(state(listOf(dec), selected = target))
        assertEquals("unknown:2027-01" to 0, harness.visible().first())

        harness.update(state(listOf(dec, jan), selected = target))
        assertEquals("day:2027-01-02" to 0, harness.visible().first())
    }

    @Test
    fun aLineArrivingAboveTheListWhileTheFingerMovesItWaitsUntilTheListRests() {
        // A count known before (none waited); a first count is the next test's.
        val harness = show(state(listOf(nov, dec, jan)).copy(invitations = 0))
        fingerMovesTheList()
        val under = harness.topOnScreen()

        harness.update(state(listOf(nov, dec, jan)).copy(invitations = 3))
        assertEquals("the row under the finger, before and after the count arrived", under, harness.topOnScreen())
        compose.onNodeWithTag(CalendarTags.INVITATIONS).assertDoesNotExist()

        fingerLifts()
        compose.onNodeWithTag(CalendarTags.INVITATIONS).assertIsDisplayed()
    }

    /**
     * A first start without a saved copy whose invitations count answered after the rows were drawn: its line would
     * push the rows being read down, so it waits for the List's next jump, which moves the List anyway.
     */
    @Test
    fun aFirstCountArrivingAfterTheRowsMovesNoRow() {
        val harness = show(state(listOf(nov, dec, jan)))
        val before = harness.topOnScreen()

        harness.update(state(listOf(nov, dec, jan)).copy(invitations = 2))
        compose.onNodeWithTag(CalendarTags.INVITATIONS).assertDoesNotExist()
        assertEquals("the List's top row, before and after the count arrived", before, harness.topOnScreen())

        harness.update(state(listOf(nov, dec, jan), selected = today.plusDays(3)).copy(invitations = 2))
        compose.onNodeWithTag(CalendarTags.INVITATIONS).assertIsDisplayed()
    }

    @Test
    fun aDayTurningUnderTheFingerLeavesTheReaderWhereTheyAre() {
        val harness = show(state(listOf(nov, dec, jan)))
        val opened = harness.newDays
        fingerMovesTheList()

        harness.screen = harness.screen!!.copy(today = today.plusDays(1))
        compose.waitForIdle()
        assertEquals("new days taken while the finger moved the List", opened, harness.newDays)

        fingerLifts()
        harness.screen = harness.screen!!.copy(today = today.plusDays(2))
        compose.waitForIdle()
        assertEquals("new days taken with the List at rest", opened + 1, harness.newDays)
    }

    /**
     * The first open of the List on a phone whose months come late and one at a time, today's last: from the
     * moment today's month is there the List shows today's title at its top, and later months landing above or
     * below do not move it.
     */
    @Test
    fun theFirstOpenWhileMonthsArriveLateShowsTodayAndStaysThere() {
        val harness = show(state(emptyList()))
        harness.update(state(listOf(jan)))
        harness.update(state(listOf(nov, jan)))
        harness.update(state(listOf(nov, dec, jan)))
        assertEquals("the top row once today's month arrived", "day:2026-12-23" to 0, harness.visible().first())
        harness.update(state(listOf(YearMonth.of(2026, 10), nov, dec, jan)))
        assertEquals("the top row after a month landed above", "day:2026-12-23" to 0, harness.visible().first())
    }

    /** Today's month and the one above it arriving in the same frame: the jump still lands on today's title. */
    @Test
    fun theFirstOpenWhoseMonthsLandInOneFrameStillShowsToday() {
        val harness = show(state(emptyList()))
        compose.mainClock.autoAdvance = false
        harness.screen = CalendarTestData.screenState(state(listOf(dec)), Reachability.Online)
        compose.mainClock.advanceTimeByFrame()
        harness.screen = CalendarTestData.screenState(state(listOf(nov, dec)), Reachability.Online)
        compose.mainClock.advanceTimeByFrame()
        harness.screen = CalendarTestData.screenState(state(listOf(nov, dec, jan)), Reachability.Online)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("the top row once the months settled", "day:2026-12-23" to 0, harness.visible().first())
    }

    /**
     * An event brought into view ("Show in calendar", an add) while a month lands: the month arriving in the frame the
     * List was asked to go to the event does not take the List back to where the reader had left it.
     */
    @Test
    fun aRevealIsNotUndoneByAMonthLandingBeforeTheListMoved() {
        val harness = show(state(listOf(dec, jan), selected = LocalDate.of(2027, 1, 20)))
        harness.scrollTo(harness.rows().indexOfFirst { it.key == "day:2027-01-20" })
        val event = EventKey("e-2026-12-10-9", null)
        // A reveal selects its event's day, as the store's does.
        val day = LocalDate.of(2026, 12, 10)
        harness.onRevealed =
            {
                harness.screen =
                    CalendarTestData.screenState(state(listOf(nov, dec, jan), selected = day), Reachability.Online)
            }

        harness.update(
            state(listOf(dec, jan), selected = day).copy(reveal = CalendarState.Reveal(event, day, 1)),
        )

        assertEquals("the top row after the reveal and the month", "day:2026-12-10" to 0, harness.visible().first())
    }
}
