package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
 * them (`calendar-birthdays-*`): in the List, in Day and 3 Days on a day whose all-day items are one event and the
 * birthday, on the day full of all-day items with its area scrolled to the birthday, and in Month.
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

    private val callbacks =
        CalendarCallbacks(
            onSelectDay = {},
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
                        onOpenEvent = {},
                        onOpenDay = {},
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
            MailVerdictTheme {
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

    /** One event and one birthday: the area has room for both, the birthday under the event. */
    @Test
    fun aDayWithOneEventShowsTheBirthdayUnderIt() {
        show(CalendarView.Day, conferenceDay)
        onScreen(birthday("clara", conferenceDay)).assertIsDisplayed()
        capture("birthdays-day")
    }

    @Test
    fun threeDaysShowTheBirthdayUnderTheConference() {
        show(CalendarView.ThreeDays, conferenceDay)
        capture("birthdays-3days")
    }

    /** The day full of all-day items: the birthday is the last of them, reached by scrolling the area. */
    @Test
    fun aFullDaysBirthdayIsReachedByScrollingItsArea() {
        show(CalendarView.Day, stackDay)
        onScreen(CalendarGridTags.ALL_DAY).performTouchInput { swipeUp() }
        compose.waitForIdle()
        val area = onScreen(CalendarGridTags.ALL_DAY).fetchSemanticsNode()
        val pill = onScreen(birthday("jonas", stackDay)).fetchSemanticsNode()
        val bottom = area.positionInRoot.y + area.size.height
        assertTrue(
            "the birthday ends at ${pill.positionInRoot.y + pill.size.height}, the area at $bottom",
            pill.positionInRoot.y + pill.size.height <= bottom + 1f,
        )
        capture("birthdays-day-scrolled")
    }

    @Test
    fun theMonthShowsTheBirthdayOnItsDay() {
        show(CalendarView.Month, conferenceDay)
        capture("birthdays-month")
    }
}
