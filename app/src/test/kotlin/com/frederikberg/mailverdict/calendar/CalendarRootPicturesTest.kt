package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarGridInput
import com.frederikberg.mailverdict.kit.calendar.CalendarLift
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.CalendarViewState
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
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
import java.time.LocalDate
import java.time.YearMonth

/**
 * The calendar's root as a person finds their way around it, at the moment every calendar picture is taken at: the
 * bar with Search and the "..." menu (`calendar-root-*`), and the phone's own Birthdays where a person looks for
 * them (`calendar-birthdays-*`): in the List, its row and the strip's cake; as the cake beside the day's number over
 * Day (in its week strip, also on the day full of all-day items), 3 Days and Week, out of the all-day area; as a row
 * of Day's area on a phone on its side, which has no strip; and in Month.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarRootPicturesTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = CalendarTestData.today
    private val clock = CalendarClock(CalendarTestData.zone, clock24 = true)

    /** Christmas Day: the conference's first day, its one all-day item. */
    private val conferenceDay = today.plusDays(2)
    private val stackDay = today.plusDays(EventFixtures.allDayStackDay(today, DayOfWeek.MONDAY) + 2)

    private val opened = mutableListOf<String>()
    private val openedBirthdays = mutableListOf<String>()
    private val chosenDays = mutableListOf<LocalDate>()

    private val callbacks =
        CalendarCallbacks(
            onSelectDay = { chosenDays += it },
            onScrolledToDay = {},
            onNeedMonth = {},
            onRetryMonth = {},
            onReloadMonth = {},
            onRetry = {},
            onRefresh = {},
            onViewport = {},
            menu =
                CalendarMenuActions(
                    onCalendars = { opened += "calendars" },
                    onInvitations = { opened += "invitations" },
                    onSearch = { opened += "search" },
                    onSettings = { opened += "settings" },
                ),
            onOpenBirthday = { openedBirthdays += it.objectId },
        )

    private fun person(
        id: String,
        name: String,
        birthday: LocalDate,
    ) = ContractJson.decodeFromString(
        ContactResponse.serializer(),
        """{"id":"$id","addressbook_id":"ab","addressbook_name":"Personal","read_only":false,""" +
            """"summary":"$name","birthday":"$birthday"}""",
    )

    private fun store(): CalendarStore {
        val routes = CalendarTestData.routes(allDayStack = DayOfWeek.MONDAY)
        val store = CalendarTestData.store(ApiCalendarBackend(CalendarTestData.api(routes)))
        store.setBirthdays(
            listOf(
                person("clara", "Clara Neumann", conferenceDay.withYear(1992)),
                person("jonas", "Jonas Albrecht", stackDay.withYear(1988)),
            ),
        )
        return CalendarTestData.opened(store, listOf(YearMonth.from(today), YearMonth.from(stackDay)).distinct())
    }

    private fun show(
        view: CalendarView,
        selected: LocalDate,
        drillFrom: CalendarView? = null,
        fontScale: Float? = null,
        dark: Boolean = false,
    ) {
        val store = store()
        store.select(selected)
        val state = CalendarTestData.screenState(store.state.value)
        val views =
            CalendarViewsUi(
                state = CalendarViewState(view, CalendarView.List, drillFrom),
                input = CalendarGridInput.of(store.state.value, CalendarTestData.now, clock, emptyMap(), null),
                newEventMinutes = 30,
                onChoose = {},
                onBack = {},
                grid =
                    CalendarGridCallbacks(
                        onOpenEvent = { openedBirthdays += it.objectId },
                        onOpenDay = { chosenDays += it },
                        onTurnPage = {},
                        onNeedMonths = {},
                        onLift = { _, _ -> CalendarLift.Lift },
                        onDrop = { _, _, _ -> true },
                        onCreateAt = { _, _ -> },
                        onRefused = {},
                        onTodayShown = {},
                    ),
                month =
                    CalendarMonthCallbacks(
                        onOpenDay = {},
                        onCreateDay = {},
                        onNeedMonths = {},
                        onMonthInView = {},
                        onTodayShown = {},
                    ),
            )
        compose.setContent {
            MailVerdictTheme(darkTheme = dark) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                ) { CalendarScreen(state, callbacks, views = views.takeIf { view != CalendarView.List }) }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    private val width get() =
        compose
            .onRoot()
            .fetchSemanticsNode()
            .size.width

    /** The node of [tag] on the page in view: the pager composes its neighbours too. */
    private fun onScreen(tag: String) =
        compose
            .onAllNodesWithTag(tag)
            .fetchSemanticsNodes()
            .indexOfFirst { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
            .also { assertTrue("$tag on screen", it >= 0) }
            .let { compose.onAllNodesWithTag(tag)[it] }

    private fun birthday(
        id: String,
        day: LocalDate,
    ) = CalendarGridTags.pill(EventKey("birthday:$id", "${day.year}"))

    /** Search is the magnifier beside the view menu; the menu holds the rest, Invitations with what waits there. */
    @Test
    fun theBarHoldsSearchAndTheMenuCountsTheInvitations() {
        show(CalendarView.Week, today)
        capture("root-week")
        compose.onNodeWithTag(CalendarTags.MORE).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Invitations · 4").assertIsDisplayed()
        captureScreenRoboImage("build/outputs/roborazzi/calendar-root-menu.png")
        compose.onNodeWithText("Invitations · 4").performClick()
        compose.onNodeWithTag(CalendarTags.SEARCH).performClick()
        assertEquals(listOf("invitations", "search"), opened)
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowPhonesBarHoldsSearchToo() {
        show(CalendarView.ThreeDays, today)
        compose.onNodeWithTag(CalendarTags.SEARCH).assertIsDisplayed()
        capture("root-360")
    }

    /**
     * A 360 dp phone at text 1.3 in a long month of another year: the bar holds the title on one line beside Search,
     * the view menu and "...", the month giving way first.
     */
    private fun aNarrowBarHoldsALongMonth(view: CalendarView) {
        show(view, LocalDate.of(2027, 9, 14), fontScale = 1.3f)
        compose.onNodeWithTag(CalendarTags.SEARCH).assertIsDisplayed()
        compose.onNodeWithText("2027").assertIsDisplayed()
        compose.assertBarTitleIsOneLine()
        capture("root-360-130-${view.name.lowercase()}")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowBarHoldsALongMonthInTheList() = aNarrowBarHoldsALongMonth(CalendarView.List)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowBarHoldsALongMonthInDay() = aNarrowBarHoldsALongMonth(CalendarView.Day)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowBarHoldsALongMonthInThreeDays() = aNarrowBarHoldsALongMonth(CalendarView.ThreeDays)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowBarHoldsALongMonthInWeek() = aNarrowBarHoldsALongMonth(CalendarView.Week)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowBarHoldsALongMonthInMonth() = aNarrowBarHoldsALongMonth(CalendarView.Month)

    /** A day opened from Week has its way back in the bar: Search waits in the menu there, first. */
    @Test
    fun aDayOpenedFromWeekKeepsSearchInTheMenu() {
        show(CalendarView.Day, today, drillFrom = CalendarView.Week)
        compose.onAllNodesWithTag(CalendarTags.SEARCH).assertCountEquals(0)
        compose.onNodeWithTag(CalendarTags.MORE).performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/calendar-root-menu-drilled.png")
        compose.onNodeWithTag(CalendarTags.menu(R.string.calendar_menu_search)).performClick()
        assertEquals(listOf("search"), opened)
    }

    @Test
    fun theListNamesTheBirthdayOnItsDay() {
        show(CalendarView.List, conferenceDay)
        compose.onNodeWithText("Clara Neumann’s birthday").assertIsDisplayed()
        capture("birthdays-list")
    }

    /** [day]'s cake beside its number names the birthday and opens the person; no row of the area is the birthday. */
    private fun theCakeStandsForTheBirthday(
        day: LocalDate,
        id: String,
        name: String,
    ) {
        val cake = onScreen(CalendarTags.birthdays(day))
        cake.assertIsDisplayed()
        assertTrue(
            "the cake names the birthday",
            cake
                .fetchSemanticsNode()
                .config
                .getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                .any { it.contains(name) },
        )
        compose.onAllNodesWithTag(birthday(id, day)).assertCountEquals(0)
        cake.performClick()
        assertEquals(listOf("birthday:$id"), openedBirthdays)
    }

    /** Day under its week strip: the cake beside the day's number in the strip, the area holds the conference alone. */
    @Test
    fun aDayShowsItsBirthdayAsTheStripsCake() {
        show(CalendarView.Day, conferenceDay)
        theCakeStandsForTheBirthday(conferenceDay, "clara", "Clara Neumann")
        capture("birthdays-day")
    }

    /** The day full of all-day items: its birthday is never one of the rows the area cuts off. */
    @Test
    fun aFullDaysBirthdayIsTheStripsCake() {
        show(CalendarView.Day, stackDay)
        theCakeStandsForTheBirthday(stackDay, "jonas", "Jonas Albrecht")
        capture("birthdays-day-full")
    }

    /** A phone on its side has no strip over Day: the birthday stays a row of the area, after the day's events. */
    @Test
    @Config(qualifiers = "en-rGB-w844dp-h390dp-land-xxhdpi")
    fun aShortWindowsDayKeepsTheBirthdayAsARow() {
        show(CalendarView.Day, conferenceDay)
        onScreen(birthday("clara", conferenceDay)).assertExists()
        compose.onAllNodesWithTag(CalendarTags.birthdays(conferenceDay)).assertCountEquals(0)
        capture("birthdays-day-landscape")
    }

    @Test
    fun threeDaysShowTheBirthdayAsTheHeadersCake() {
        show(CalendarView.ThreeDays, conferenceDay)
        theCakeStandsForTheBirthday(conferenceDay, "clara", "Clara Neumann")
        capture("birthdays-3days")
    }

    @Test
    fun threeDaysShowTheCakeInTheDark() {
        show(CalendarView.ThreeDays, conferenceDay, dark = true)
        onScreen(CalendarTags.birthdays(conferenceDay)).assertIsDisplayed()
        capture("birthdays-3days-dark")
    }

    @Test
    fun weekShowsTheBirthdayOfTheFullDayAsItsCake() {
        show(CalendarView.Week, stackDay)
        theCakeStandsForTheBirthday(stackDay, "jonas", "Jonas Albrecht")
        capture("birthdays-week")
    }

    @Test
    fun weekShowsTheCakeInTheDark() {
        show(CalendarView.Week, stackDay, dark = true)
        onScreen(CalendarTags.birthdays(stackDay)).assertIsDisplayed()
        capture("birthdays-week-dark")
    }

    @Test
    fun weekShowsTheCakeAtLargeText() {
        show(CalendarView.Week, stackDay, fontScale = 2f)
        onScreen(CalendarTags.birthdays(stackDay)).assertIsDisplayed()
        capture("birthdays-week-large")
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-xxhdpi")
    fun aNarrowWeekShowsTheCakeAtText130() {
        show(CalendarView.Week, stackDay, fontScale = 1.3f)
        onScreen(CalendarTags.birthdays(stackDay)).assertIsDisplayed()
        capture("birthdays-week-360-130")
    }

    /**
     * A tap anywhere on a day's number, its centre and its lower half included, is the day's, never the cake's:
     * the cake's target lies beside the number, not over it.
     */
    private fun theNumberIsTheDaysAndTheCakeIsBesideIt(
        dayTag: String,
        cakeTag: String,
        number: (androidx.compose.ui.geometry.Rect, Float) -> List<androidx.compose.ui.geometry.Offset>,
        day: LocalDate,
    ) {
        val node = onScreen(dayTag)
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val dp = compose.density.density
        for (point in number(bounds, dp)) {
            node.performTouchInput { click(point - bounds.topLeft) }
            compose.waitForIdle()
        }
        assertEquals("every tap on the number chose the day", number(bounds, dp).map { day }, chosenDays)
        assertEquals("no tap on the number opened the birthday", emptyList<String>(), openedBirthdays)
        onScreen(cakeTag).performClick()
        assertEquals(1, openedBirthdays.size)
    }

    @Test
    fun weeksDayNumberIsTheDaysNotTheCakes() {
        show(CalendarView.Week, stackDay)
        theNumberIsTheDaysAndTheCakeIsBesideIt(
            CalendarGridTags.header(stackDay),
            CalendarTags.birthdays(stackDay),
            { b, dp ->
                // The number's circle is the header's lower part, 4 dp above its bottom, 34 dp across.
                val centre =
                    androidx.compose.ui.geometry
                        .Offset(b.center.x, b.bottom - 21 * dp)
                listOf(
                    centre,
                    centre +
                        androidx.compose.ui.geometry
                            .Offset(6 * dp, 9 * dp),
                )
            },
            stackDay,
        )
    }

    @Test
    fun theStripsDayNumberIsTheDaysNotTheCakes() {
        show(CalendarView.List, conferenceDay)
        chosenDays.clear()
        theNumberIsTheDaysAndTheCakeIsBesideIt(
            CalendarTags.day(conferenceDay),
            CalendarTags.birthdays(conferenceDay),
            { b, dp ->
                // The number's circle stands 4.5 dp above the cell's centre, 34 dp across.
                val centre =
                    androidx.compose.ui.geometry
                        .Offset(b.center.x, b.center.y - 4.5f * dp)
                listOf(
                    centre,
                    centre +
                        androidx.compose.ui.geometry
                            .Offset(6 * dp, 9 * dp),
                )
            },
            conferenceDay,
        )
    }

    /** The List's strip draws the cake instead of a Birthdays dot; the List keeps its row. */
    @Test
    fun theListsStripShowsTheCake() {
        show(CalendarView.List, conferenceDay)
        onScreen(CalendarTags.birthdays(conferenceDay)).assertIsDisplayed()
        capture("birthdays-list-strip")
    }

    @Test
    fun theMonthShowsTheBirthdayOnItsDay() {
        show(CalendarView.Month, conferenceDay)
        capture("birthdays-month")
    }

    /** Month: a single all-day day is a tinted chip like the grids' rows; only an event over several days is solid. */
    @Test
    fun theMonthTintsSingleAllDayDays() {
        show(CalendarView.Month, stackDay)
        capture("month-all-day")
    }

    @Test
    fun theMonthTintsSingleAllDayDaysInTheDark() {
        show(CalendarView.Month, stackDay, dark = true)
        capture("month-all-day-dark")
    }
}
