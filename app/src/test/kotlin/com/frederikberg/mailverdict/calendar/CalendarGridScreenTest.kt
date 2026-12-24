package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarDragPreview
import com.frederikberg.mailverdict.kit.calendar.CalendarGridGeometry
import com.frederikberg.mailverdict.kit.calendar.CalendarGridInput
import com.frederikberg.mailverdict.kit.calendar.CalendarGutterLabel
import com.frederikberg.mailverdict.kit.calendar.CalendarLift
import com.frederikberg.mailverdict.kit.calendar.CalendarMoveStore
import com.frederikberg.mailverdict.kit.calendar.CalendarOccurrence
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.CalendarViewState
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarWrites
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * Day, 3 Days, Week and the month view, from the fixtures read through the real store at the one moment every
 * calendar picture is taken at, recorded for a person to look at beside the design's screens and the iPhone's
 * pictures of the same screen ids; what each draws in words; and what a tap, a long press and a drag ask for.
 * `-large` is the largest text size (2), `-larger` 1.5, `-360` a 360 dp phone, `-130` text at 1.3.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarGridScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = CalendarTestData.today
    private val zone = CalendarTestData.zone
    private val clock = CalendarClock(zone, clock24 = true)
    private val events = mutableListOf<String>()

    /** What a drop answers: the move made, or its question cancelled. */
    private var dropMade = true

    /** The first of the three days full of all-day events, in a week starting on Monday as on an English phone. */
    private val stackDay = today.plusDays(EventFixtures.allDayStackDay(today, DayOfWeek.MONDAY))

    private val callbacks =
        CalendarCallbacks(
            onSelectDay = { events += "select:$it" },
            onScrolledToDay = {},
            onNeedMonth = {},
            onRetryMonth = {},
            onReloadMonth = {},
            onRetry = {},
            onRefresh = {},
            onViewport = {},
        )

    private fun store(allDayStack: Boolean = false): CalendarStore {
        val routes = CalendarTestData.routes(allDayStack = DayOfWeek.MONDAY.takeIf { allDayStack })
        val store = CalendarTestData.store(ApiCalendarBackend(CalendarTestData.api(routes)))
        if (allDayStack) {
            // The iPhone's sixth all-day item of the day: a birthday from the contacts, last of the day.
            val birthday = stackDay.plusDays(2).withYear(1992)
            store.setBirthdays(
                listOf(
                    ContractJson.decodeFromString(
                        ContactResponse.serializer(),
                        """{"id":"stack-birthday","addressbook_id":"ab","addressbook_name":"Personal",""" +
                            """"read_only":false,"summary":"Clara Neumann","birthday":"$birthday"}""",
                    ),
                ),
            )
        }
        return CalendarTestData.opened(store, listOf(YearMonth.from(stackDay)))
    }

    private fun views(
        store: CalendarStore,
        view: CalendarView,
        drillFrom: CalendarView? = null,
        drag: CalendarDragPreview? = null,
        lift: CalendarLift = CalendarLift.Lift,
        placed: Map<EventKey, CalendarOccurrence> = emptyMap(),
    ) = CalendarViewsUi(
        state = CalendarViewState(view, CalendarView.List, drillFrom),
        input = CalendarGridInput.of(store.state.value, CalendarTestData.now, clock, placed, drag),
        newEventMinutes = 30,
        onChoose = { events += "view:${it.name}" },
        onBack = { events += "back" },
        grid =
            CalendarGridCallbacks(
                onOpenEvent = { events += "open:${it.objectId}" },
                onOpenDay = { events += "day:$it" },
                onTurnPage = { events += "turn:$it" },
                onNeedMonths = {},
                onLift = { key, day ->
                    events += "lift:${key.objectId}:$day"
                    lift
                },
                onDrop = { key, start, end ->
                    events += "drop:${key.objectId}:$start:$end"
                    dropMade
                },
                onCreateAt = { day, minute -> events += "create:$day:$minute" },
                onRefused = { events += "refused:$it" },
                onTodayShown = {},
            ),
        month =
            CalendarMonthCallbacks(
                onOpenDay = { events += "month-day:$it" },
                onCreateDay = { events += "month-create:$it" },
                onNeedMonths = {},
                onMonthInView = {},
                onTodayShown = {},
            ),
    )

    private fun show(
        store: CalendarStore,
        view: CalendarView,
        selected: LocalDate = today,
        dark: Boolean = false,
        fontScale: Float? = null,
        drillFrom: CalendarView? = null,
        drag: CalendarDragPreview? = null,
        lift: CalendarLift = CalendarLift.Lift,
    ) {
        store.select(selected)
        val state = CalendarTestData.screenState(store.state.value)
        val views = views(store, view, drillFrom, drag, lift)
        compose.setContent {
            MailVerdictTheme(darkTheme = dark) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                ) { CalendarScreen(state, callbacks, views = views) }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    private fun dentist() = EventKey(EventFixtures.DENTIST.lowercase(), null)

    // Day

    @Test
    fun dayShowsTheHoursWithNowAndTheDentistBesideTheInvitation() {
        show(store(), CalendarView.Day)
        compose.onNodeWithTag(CalendarGridTags.block(today, dentist())).assertIsDisplayed()
        compose
            .onNodeWithTag(CalendarGridTags.gutter(CalendarGutterLabel.Kind.Now))
            .assertIsDisplayed()
        compose.onNodeWithText("Day").assertIsDisplayed()
        capture("c3-1")
    }

    @Test
    fun dayInTheDark() {
        show(store(), CalendarView.Day, dark = true)
        capture("c3-1-dark")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun dayOnANarrowPhone() {
        show(store(), CalendarView.Day)
        capture("c3-1-360")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun dayOnANarrowPhoneAtALargerText() {
        show(store(), CalendarView.Day, fontScale = 1.3f)
        capture("c3-1-360-130")
    }

    @Test
    fun dayAtALargeText() {
        show(store(), CalendarView.Day, fontScale = 1.5f)
        capture("c3-1-larger")
    }

    /** At the largest text the hours and times stay whole and true: the grid caps its own text. */
    @Test
    fun dayAtTheLargestText() {
        show(store(), CalendarView.Day, fontScale = 2f)
        compose.onNodeWithText("15:00").assertIsDisplayed()
        capture("c3-1-large")
    }

    @Test
    fun aLiftedEventIsDrawnWhereItWouldLandWithItsTimesInTheHourColumn() {
        val dentistStart = CalendarTestData.now.plusSeconds(58 * 60)
        val lifted = dentistStart.plusSeconds(105 * 60).let { roundToQuarter(it) }
        show(
            store(),
            CalendarView.Day,
            drag = CalendarDragPreview(dentist(), lifted, lifted.plusSeconds(45 * 60)),
        )
        compose.onNodeWithTag(CalendarGridTags.LIFTED).assertIsDisplayed()
        assertEquals(
            2,
            compose
                .onAllNodesWithTag(
                    CalendarGridTags.gutter(CalendarGutterLabel.Kind.Moving),
                ).fetchSemanticsNodes()
                .size,
        )
        capture("c3-2")
    }

    private fun roundToQuarter(at: Instant): Instant {
        val minutes = at.epochSecond / 60
        return Instant.ofEpochSecond((minutes - minutes % 15) * 60)
    }

    @Test
    fun aDayOpenedFromWeekHasTheWayBackNamedByTheView() {
        show(store(), CalendarView.Day, selected = today.plusDays(1), drillFrom = CalendarView.Week)
        compose.onNodeWithTag(CalendarViewTags.BACK).assertIsDisplayed()
        compose.onNodeWithText("Week").assertIsDisplayed()
        compose.onNodeWithTag(CalendarViewTags.BACK).performClick()
        assertTrue(events.contains("back"))
        capture("c3-drilled")
    }

    // 3 Days and Week

    @Test
    fun threeDaysShowsDayHeadersThatOpenTheDay() {
        show(store(), CalendarView.ThreeDays)
        compose.onNodeWithTag(CalendarGridTags.header(today.plusDays(1))).performClick()
        assertTrue(events.toString(), events.contains("day:${today.plusDays(1)}"))
        capture("c3-4")
    }

    /**
     * An event brought into view in Day (an add from the form, Show in calendar) opens its day with the event an hour
     * below the top, whole: never at the bottom edge where the day's first event would have put the hours.
     */
    @Test
    @Config(qualifiers = "en-rGB-w390dp-h600dp-xxhdpi")
    fun anEventBroughtIntoViewInDayIsWholeWithRoomAboveIt() {
        val store = store()
        // The day opens at its train at 08:12, and the haircut at 17:30 lies below what the hours show.
        val day = today.plusDays(2)
        val haircut = EventKey(EventFixtures.HAIRCUT.lowercase(), null)
        store.select(day)
        store.reveal(haircut, day)
        show(store, CalendarView.Day, selected = day)
        compose.waitForIdle()
        val grid = compose.onNodeWithTag(CalendarGridTags.GRID).getBoundsInRoot()
        val block = compose.onNodeWithTag(CalendarGridTags.block(day, haircut)).getBoundsInRoot()
        assertTrue("the haircut at $block lies inside $grid", block.top >= grid.top && block.bottom <= grid.bottom)
        assertTrue("the haircut at $block has room above it in $grid", block.top - grid.top >= 40.dp)
        capture("c3-revealed-late")
    }

    /** A 15-minute event (the Standup) shows its title in Day at the standard text size, the iPhone's rule. */
    @Test
    fun aQuarterHourEventShowsItsTitleAtTheStandardTextSize() {
        val day = today.plusDays(1)
        show(store(), CalendarView.Day, selected = day, fontScale = 1f)
        val standup = hasText("Standup") and hasAnyAncestor(hasTestTagStarting("calendar-block:$day"))
        compose.onNode(standup, useUnmergedTree = true).assertIsDisplayed()
        capture("c3-quarter-hour")
    }

    /** Above the standard size the block keeps to whole lines: too short for one, it shows its colour alone. */
    @Test
    fun aQuarterHourEventAtALargerTextKeepsToWholeLines() {
        val day = today.plusDays(1)
        show(store(), CalendarView.Day, selected = day, fontScale = 1.3f)
        val standup = hasText("Standup") and hasAnyAncestor(hasTestTagStarting("calendar-block:$day"))
        compose.onAllNodes(standup, useUnmergedTree = true).assertCountEquals(0)
    }

    private fun hasTestTagStarting(prefix: String) =
        SemanticsMatcher("test tag starting with $prefix") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
        }

    /** Day to 3 Days on the same day and the same events: the pages are three days wide from the first frame. */
    @Test
    fun switchingFromDayToThreeDaysDrawsThreeDays() {
        val store = store()
        store.select(today)
        val state = CalendarTestData.screenState(store.state.value)
        val day = views(store, CalendarView.Day)
        val three = views(store, CalendarView.ThreeDays)
        var shown by mutableStateOf(day)
        compose.setContent { MailVerdictTheme { CalendarScreen(state, callbacks, views = shown) } }
        compose.waitForIdle()
        compose.onAllNodesWithTag(CalendarGridTags.header(today.plusDays(2))).assertCountEquals(0)
        shown = three
        compose.waitForIdle()
        for (offset in 0L..2L) {
            compose.onNodeWithTag(CalendarGridTags.header(today.plusDays(offset))).assertIsDisplayed()
        }
    }

    @Test
    fun threeDaysInTheDark() {
        show(store(), CalendarView.ThreeDays, dark = true)
        capture("c3-4-dark")
    }

    @Test
    fun week() {
        show(store(), CalendarView.Week)
        compose.onNodeWithText("W52").assertIsDisplayed()
        capture("c3-5")
    }

    @Test
    fun weekInTheDark() {
        show(store(), CalendarView.Week, dark = true)
        capture("c3-5-dark")
    }

    @Test
    fun weekAtTheLargestText() {
        show(store(), CalendarView.Week, fontScale = 2f)
        capture("c3-5-large")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun weekOnANarrowPhone() {
        show(store(), CalendarView.Week)
        capture("c3-5-360")
    }

    @Test
    fun theDentistLiftedInWeekShowsItsTimesInTheHourColumn() {
        val start = roundToQuarter(CalendarTestData.now.plusSeconds(26 * 3600))
        show(store(), CalendarView.Week, drag = CalendarDragPreview(dentist(), start, start.plusSeconds(45 * 60)))
        capture("c3-drag-week")
    }

    // The all-day area

    /** Six all-day items, a birthday last, take three rows and a half, the rest scroll. */
    @Test
    fun aDayFullOfAllDayEventsShowsThreeRowsAndAHalfAndScrollsTheRest() {
        show(store(allDayStack = true), CalendarView.Day, selected = stackDay.plusDays(2))
        // The pager composes the pages either side too: the pill of the page on screen is the one inside it.
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        val pills =
            listOf(EventFixtures.VACATION, EventFixtures.STAND_IN).map { id ->
                compose
                    .onAllNodesWithTag(CalendarGridTags.pill(EventKey(id.lowercase(), null)))
                    .fetchSemanticsNodes()
                    .single { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
            }
        val pitch = pills[1].positionInRoot.y - pills[0].positionInRoot.y
        val area =
            compose
                .onAllNodesWithTag(CalendarGridTags.ALL_DAY)
                .fetchSemanticsNodes()
                .single { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
                .size.height
        assertTrue("area $area for rows of $pitch", area > 3.2f * pitch && area < 3.8f * pitch)
        // The birthday is the sixth row, under every calendar's items.
        val birthday =
            compose
                .onAllNodesWithTag(
                    CalendarGridTags.pill(EventKey("birthday:stack-birthday", "${stackDay.plusDays(2).year}")),
                ).fetchSemanticsNodes()
                .single { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
        val row = (birthday.positionInRoot.y - pills[0].positionInRoot.y) / pitch
        assertTrue("the birthday sits on row $row", row > 4.5f && row < 5.5f)
        capture("c3-allday-day")
    }

    @Test
    fun threeDaysFullOfAllDayEventsKeepTheVacationInOneLaneAcrossThem() {
        show(store(allDayStack = true), CalendarView.ThreeDays, selected = stackDay)
        val vacation = EventKey(EventFixtures.VACATION.lowercase(), null)
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        val shown =
            compose.onAllNodesWithTag(CalendarGridTags.pill(vacation)).fetchSemanticsNodes().filter {
                it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width
            }
        assertEquals("one pill across the three days", 1, shown.size)
        capture("c3-allday-3days")
    }

    @Test
    fun threeDaysFullOfAllDayEventsInTheDark() {
        show(store(allDayStack = true), CalendarView.ThreeDays, selected = stackDay, dark = true)
        capture("c3-allday-3days-dark")
    }

    @Test
    fun threeDaysFullOfAllDayEventsAtTheLargestText() {
        show(store(allDayStack = true), CalendarView.ThreeDays, selected = stackDay, fontScale = 2f)
        capture("c3-allday-3days-large")
    }

    @Test
    fun weekFullOfAllDayEventsKeepsEveryPillInsideItsDays() {
        show(store(allDayStack = true), CalendarView.Week, selected = stackDay)
        val columns =
            compose
                .onAllNodesWithTag(CalendarGridTags.header(stackDay))
                .fetchSemanticsNodes()
                .single()
                .size.width
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        val pill =
            compose
                .onAllNodesWithTag(CalendarGridTags.pill(EventKey(EventFixtures.NO_MEETINGS.lowercase(), null)))
                .fetchSemanticsNodes()
                .single { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
        assertTrue("one day's pill ${pill.size.width} in a column of $columns", pill.size.width <= columns)
        capture("c3-allday-week")
    }

    @Test
    fun weekFullOfAllDayEventsAtTheLargestText() {
        show(store(allDayStack = true), CalendarView.Week, selected = stackDay, fontScale = 2f)
        capture("c3-allday-week-large")
    }

    // A short screen: a phone on its side, or a small one

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h640dp-xxhdpi")
    fun dayOnAShortScreen() {
        show(store(), CalendarView.Day)
        compose.onNodeWithTag(CalendarGridTags.gutter(CalendarGutterLabel.Kind.Now)).assertIsDisplayed()
        capture("c3-1-360x640")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h640dp-xxhdpi")
    fun threeDaysFullOfAllDayEventsOnAShortScreen() {
        show(store(allDayStack = true), CalendarView.ThreeDays, selected = stackDay)
        capture("c3-allday-3days-360x640")
    }

    @Test
    @Config(qualifiers = "en-rGB-w640dp-h360dp-xxhdpi")
    fun weekOnAPhoneOnItsSide() {
        show(store(allDayStack = true), CalendarView.Week, selected = stackDay)
        capture("c3-allday-week-landscape")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h640dp-xxhdpi")
    fun theMonthOnAShortScreen() {
        show(store(), CalendarView.Month)
        capture("c2-2-360x640")
    }

    /**
     * The hours open with now a third down in the first frame drawn, and stay there when the day's month arrives
     * late: nothing moves under a finger about to tap.
     */
    @Test
    fun theHoursStayWhereTheyOpenedWhenTheMonthArrivesLate() {
        val empty = CalendarTestData.store()
        val loaded = store()

        // Both moments built outside composition; the screen is drawn with the first, then given the second.
        fun moment(store: CalendarStore) =
            CalendarTestData.screenState(store.state.value) to views(store, CalendarView.Day)
        val shown = androidx.compose.runtime.mutableStateOf(moment(empty))
        compose.setContent {
            MailVerdictTheme {
                val (state, views) = shown.value
                CalendarScreen(state, callbacks, views = views)
            }
        }
        compose.waitForIdle()

        // Measured from the top of the hour column: the lines above the grid (the invitations count arrives with the
        // months here) are the List's, which change only at rest; the hours inside the grid must not move.
        fun nowInHours(): Float {
            val gutter =
                compose
                    .onNodeWithTag(CalendarGridTags.GUTTER)
                    .fetchSemanticsNode()
                    .positionInRoot.y
            val now = compose.onNodeWithTag(CalendarGridTags.gutter(CalendarGutterLabel.Kind.Now)).fetchSemanticsNode()
            return now.positionInRoot.y - gutter
        }
        val before = nowInHours()
        assertTrue(compose.onAllNodesWithText("Loading December…").fetchSemanticsNodes().isNotEmpty())
        shown.value = moment(loaded)
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarGridTags.block(today, dentist())).assertIsDisplayed()
        assertEquals(before, nowInHours(), 0.5f)
    }

    // Gestures

    @Test
    fun aTapOnABlockOpensTheEvent() {
        show(store(), CalendarView.Day)
        compose.onNodeWithTag(CalendarGridTags.block(today, dentist())).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(events.toString(), events.contains("open:${dentist().objectId}"))
    }

    /** A long press lifts the event; dragged an hour down and let go, the drop asks for its new time, snapped. */
    @Test
    fun aLongPressLiftsTheEventAndADragDropsItAnHourLater() {
        show(store(), CalendarView.Day)
        val block = compose.onNodeWithTag(CalendarGridTags.block(today, dentist()))
        val hour = with(compose.density) { CalendarGridGeometry.HOUR_HEIGHT * density }
        block.performTouchInput { down(Offset(width / 2f, 6f)) }
        compose.mainClock.advanceTimeBy(1_000)
        val node = block.fetchSemanticsNode()
        compose.onRoot().performTouchInput {
            val start = node.positionInRoot + Offset(node.size.width / 2f, 6f)
            moveTo(start + Offset(0f, hour / 2))
            moveTo(start + Offset(0f, hour))
            up()
        }
        compose.waitForIdle()
        assertTrue(events.toString(), events.any { it.startsWith("lift:${dentist().objectId}") })
        val dropped = events.single { it.startsWith("drop:") }.split(":", limit = 3)[2]
        // The Dentist starts at 15:00 in the fixtures; an hour later is 16:00 Berlin, 15:00 UTC.
        assertTrue(dropped, dropped.startsWith("2026-12-23T15:00:00Z"))
    }

    /** The Dentist dragged [hours] down in Day and let go; how far, in px, the hours moved after the drop. */
    private fun dragTheDentistDown(hours: Int): Float {
        show(store(), CalendarView.Day)
        val noon = {
            compose
                .onNodeWithText("12:00")
                .fetchSemanticsNode()
                .positionInRoot.y
        }
        val before = noon()
        val block = compose.onNodeWithTag(CalendarGridTags.block(today, dentist()))
        val hour = with(compose.density) { CalendarGridGeometry.HOUR_HEIGHT * density }
        block.performTouchInput { down(Offset(width / 2f, 6f)) }
        compose.mainClock.advanceTimeBy(1_000)
        val node = block.fetchSemanticsNode()
        compose.onRoot().performTouchInput {
            val start = node.positionInRoot + Offset(node.size.width / 2f, 6f)
            for (step in 1..hours * 2) moveTo(start + Offset(0f, hour * step / 2))
            up()
        }
        compose.waitForIdle()
        assertTrue(events.toString(), events.any { it.startsWith("drop:") })
        return before - noon()
    }

    /**
     * A drop low in the hours whose question was cancelled leaves the hours where the finger left them: the event went
     * back, and nothing needs to be kept clear of a sentence that never comes.
     */
    @Test
    fun aCancelledDropMovesNoHours() {
        dropMade = false
        assertEquals(events.toString(), 0f, dragTheDentistDown(hours = 6), 0.5f)
    }

    /** A made move low in the hours brings the event up, clear of the create button and the sentence with its Undo. */
    @Test
    fun aMadeMoveLowInTheHoursBringsTheEventClear() {
        val moved = dragTheDentistDown(hours = 6)
        assertTrue("the hours moved $moved px after ${events.last()}", moved > 0f)
    }

    /**
     * Today pressed two weeks ahead in Week lands on today's page with now in sight, not on the morning: the hours
     * are worked out for today, whatever page was on show when it was pressed.
     */
    @Test
    fun todayFromAnotherWeekBringsNow() {
        val store = store()
        store.select(today.plusDays(14))
        var screen by mutableStateOf(CalendarTestData.screenState(store.state.value))
        var shownViews by mutableStateOf(views(store, CalendarView.Week))
        val selecting =
            CalendarCallbacks(
                onSelectDay = { day ->
                    store.select(day)
                    screen = CalendarTestData.screenState(store.state.value)
                    shownViews = views(store, CalendarView.Week)
                },
                onScrolledToDay = {},
                onNeedMonth = {},
                onRetryMonth = {},
                onReloadMonth = {},
                onRetry = {},
                onRefresh = {},
                onViewport = {},
            )
        compose.setContent { MailVerdictTheme { CalendarScreen(screen, selecting, views = shownViews) } }
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarTags.todayArrow(TodayArrow.Earlier), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.TODAY).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarGridTags.gutter(CalendarGutterLabel.Kind.Now)).assertIsDisplayed()
    }

    /** A day that is not today opens with the hour before its first timed event at the top, its label whole. */
    @Test
    fun anotherDayOpensAnHourAboveItsFirstEvent() {
        show(store(allDayStack = true), CalendarView.ThreeDays, selected = stackDay)
        compose.onNodeWithText("08:00").assertIsDisplayed()
        compose.onNodeWithText("07:00").assertIsNotDisplayed()
    }

    /** A long press on an all-day pill moves nothing and says where an all-day event is moved. */
    @Test
    fun aLongPressOnAnAllDayPillSaysWhereItIsMoved() {
        show(store(allDayStack = true), CalendarView.Day, selected = stackDay)
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        val pill =
            compose
                .onAllNodesWithTag(CalendarGridTags.pill(EventKey(EventFixtures.VACATION.lowercase(), null)))
                .fetchSemanticsNodes()
                .single { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
        compose.onRoot().performTouchInput { longClick(pill.boundsInRoot.center) }
        compose.waitForIdle()
        assertTrue(events.toString(), events.contains("refused:${CalendarLift.ALL_DAY}"))
        assertTrue(events.none { it.startsWith("open:") || it.startsWith("lift:") })
    }

    /** A day opened from Week on a narrow phone at a larger text, in a long month of another year: the bar fits. */
    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aDayOpenedFromWeekOnANarrowPhoneInALongMonthOfAnotherYear() {
        show(
            store(),
            CalendarView.Day,
            selected = LocalDate.of(2027, 9, 14),
            fontScale = 1.3f,
            drillFrom = CalendarView.Week,
        )
        compose.onNodeWithTag(CalendarViewTags.BACK).assertIsDisplayed()
        compose.assertBarTitleIsOneLine()
        compose.onNodeWithText("2027").assertIsDisplayed()
        capture("c3-drilled-360-130")
    }

    @Test
    fun aRefusedLiftSaysWhyAndDropsNothing() {
        show(store(), CalendarView.Day, lift = CalendarLift.Refuse("Only the organizer can move this"))
        val block = compose.onNodeWithTag(CalendarGridTags.block(today, dentist()))
        block.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000)
        block.performTouchInput { up() }
        compose.waitForIdle()
        assertTrue(events.toString(), events.contains("refused:Only the organizer can move this"))
        assertTrue(events.none { it.startsWith("drop:") || it.startsWith("open:") })
    }

    /** Week numbers are this phone's choice: hidden, Week's "W52" is neither drawn nor read out, and the days stay put. */
    @Test
    fun weekNumbersHiddenOnThisPhoneLeaveWeekWithoutThem() {
        val store = store()
        store.showWeekNumbers(false)
        show(store, CalendarView.Week)
        compose.onAllNodesWithText("W52").assertCountEquals(0)
        capture("c3-5-no-week-numbers")
    }

    // Month and the view menu

    @Test
    fun theMonthNamesTheSelectedDaysMonthAndATapOpensTheDay() {
        show(store(), CalendarView.Month)
        compose.onNodeWithText("December").assertIsDisplayed()
        compose.onNodeWithTag(CalendarMonthTags.day(today.plusDays(1))).performClick()
        assertTrue(events.toString(), events.contains("month-day:${today.plusDays(1)}"))
        capture("c2-2")
    }

    @Test
    fun theMonthInTheDark() {
        show(store(), CalendarView.Month, dark = true)
        capture("c2-2-dark")
    }

    @Test
    fun theMonthAtTheLargestText() {
        show(store(), CalendarView.Month, fontScale = 2f)
        compose.onNodeWithText("December").assertIsDisplayed()
        capture("c2-2-large")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun theMonthOnANarrowPhone() {
        show(store(), CalendarView.Month)
        capture("c2-2-360")
    }

    /** Opened on the last day of the month, whose week ends in the next: the month opened is the one named. */
    @Test
    fun theMonthOpenedOnTheLastDayNamesItsOwnMonth() {
        show(store(), CalendarView.Month, selected = LocalDate.of(2026, 12, 31))
        compose.onNodeWithText("December").assertIsDisplayed()
        capture("c2-month-end")
    }

    @Test
    fun theViewMenuNamesEveryViewAndTicksTheOneShown() {
        show(store(), CalendarView.Week)
        compose.onNodeWithTag(CalendarViewTags.MENU).performClick()
        compose.waitForIdle()
        for (view in CalendarView.entries) compose.onNodeWithTag(CalendarViewTags.entry(view)).assertIsDisplayed()
        captureScreenRoboImage("build/outputs/roborazzi/calendar-c2-4.png")
        compose.onNodeWithTag(CalendarViewTags.entry(CalendarView.Month)).performClick()
        assertTrue(events.toString(), events.contains("view:Month"))
    }

    /** The question after a drop of a series with guests, over Day, as the route shows it. */
    @Test
    fun theQuestionAfterADropOfASeriesWithGuests() {
        val store = store()
        val writes = FixtureCalendarWrites(ApiCalendarBackend(CalendarTestData.api()))
        val moves = CalendarMoveStore(store, writes, { clock }, { CalendarTestData.now })
        val review =
            store.state.value.events.values
                .flatten()
                .first { it.objectId.equals(EventFixtures.DESIGN_REVIEW, true) }
        val start = MailFormat.parseInstant(review.dtstart)!!.plusSeconds(3600)
        val end = MailFormat.parseInstant(review.dtend)!!.plusSeconds(3600)
        val question = moves.question(review, start, end)!!
        store.select(today)
        val state = CalendarTestData.screenState(store.state.value)
        val views = views(store, CalendarView.Day, placed = moves.placed.value)
        compose.setContent {
            MailVerdictTheme {
                CalendarScreen(state, callbacks, views = views)
                EventQuestionDialog(question, busy = false, failure = null, onAnswer = { _, _ -> }, onCancel = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(question.title).assertIsDisplayed()
        captureScreenRoboImage("build/outputs/roborazzi/calendar-c3-question.png")
    }
}
