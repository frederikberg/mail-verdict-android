package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import java.time.ZoneId

/**
 * Every state the List draws, from the fixtures read through the real store, recorded for a person to
 * look at beside the design's screens and the iPhone app's pictures of the same screen ids; and what
 * each state says in words. Pictures are in the app's own palette unless their name says otherwise:
 * `-dynamic` is the palette Android 12 and later derive from the wallpaper (here the system default),
 * `-large` the largest text size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = CalendarTestData.today
    private val events = mutableListOf<String>()

    private val callbacks =
        CalendarCallbacks(
            onSelectDay = { events += "select:$it" },
            onScrolledToDay = { events += "scrolled:$it" },
            onNeedMonth = { events += "need:$it" },
            onRetryMonth = { events += "retry:$it" },
            onReloadMonth = { events += "reload:$it" },
            onRetry = { events += "retry" },
            onRefresh = { events += "refresh" },
            onViewport = {},
            onBack = { events += "back" },
        )

    private fun show(
        state: CalendarScreenState,
        dark: Boolean = false,
        dynamic: Boolean = false,
        fontScale: Float? = null,
    ) {
        compose.setContent {
            MailVerdictTheme(darkTheme = dark, dynamicColor = dynamic) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                ) { CalendarScreen(state, callbacks) }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    /** The fixture server, with [failures] standing in for what a real one can do wrong. */
    private class Backend(
        private val real: CalendarBackend = ApiCalendarBackend(CalendarTestData.api()),
        var readFailure: ApiError? = null,
        val createFailures: ArrayDeque<ApiError> = ArrayDeque(),
    ) : CalendarBackend by real {
        override suspend fun months(
            months: List<YearMonth>,
            zone: ZoneId,
        ) = readFailure?.let { throw it } ?: real.months(months, zone)

        override suspend fun create(request: EventCreateRequest): EventInstanceOut =
            throw createFailures.removeFirstOrNull() ?: ApiError.Transport("offline")
    }

    /** What the iPhone's fixture server answers when it fails. */
    private val serverFailure = ApiError.Detail("The calendar service failed to answer.", 500)

    @Test
    fun theListShowsTodayWithItsNowLineAndPills() {
        val store = CalendarTestData.opened()
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithText("Today · Tuesday 22 December").assertIsDisplayed()
        compose.onNodeWithText("1:1 with Mira").assertIsDisplayed()
        compose.onNodeWithText("Praxis Dr. Weber, Theaterstr. 12").assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.row("now")).assertIsDisplayed()
        compose.onNodeWithText("Mira Klein invited you").assertIsDisplayed()
        capture("c1-2")
    }

    @Test
    fun theListInTheWallpapersPalette() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value), dynamic = true)
        capture("c1-2-dynamic")
    }

    @Test
    fun theListInTheDark() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value), dark = true)
        capture("c1-3-dark")
    }

    @Test
    fun theListInTheDarkWallpapersPalette() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value), dark = true, dynamic = true)
        capture("c1-3-dark-dynamic")
    }

    @Test
    fun atTheLargestTextTimesSitAboveTitlesWholeAndTheHeaderStaysReadable() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value), fontScale = 2f)
        compose.onNodeWithText("13:30 – 14:30").assertIsDisplayed()
        capture("c1-2-large")
    }

    @Test
    fun atALargeTextSize() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value), fontScale = 1.5f)
        capture("c1-2-larger")
    }

    @Test
    @Config(qualifiers = "de-rDE-w390dp-h844dp-xxhdpi")
    fun theNamesOfDaysAndMonthsStayEnglishOnAGermanPhone() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value))
        compose.onNodeWithText("Today · Tuesday 22 December").assertIsDisplayed()
        compose.onNodeWithText("December").assertIsDisplayed()
    }

    @Test
    fun scrolledAwayFromTodayTheTodayPillShows() {
        val store = CalendarTestData.opened()
        store.select(today.plusDays(23))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.TODAY).assertIsDisplayed()
        capture("c1-4")
    }

    @Test
    fun whileTheFirstRangeLoadsTodaysMonthCountsAsTodayInView() {
        show(CalendarTestData.screenState(CalendarTestData.store().state.value))

        compose.onNodeWithText("Loading December…").assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.TODAY).assertDoesNotExist()
        capture("c1-loading")
    }

    @Test
    fun aRefreshThatFailsOverTheCopySaysSoWithItsAgeAndRetry() {
        val backend = Backend()
        val store = CalendarTestData.opened(CalendarTestData.store(backend))
        backend.readFailure = serverFailure
        store.refresh()
        awaitRefreshFailed(store)
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithText("Could not refresh · copy from 13:47").assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.RETRY_REFRESH).performClick()
        assertEquals("refresh", events.last())
        capture("c1-failed")
    }

    private fun awaitRefreshFailed(store: CalendarStore) =
        runBlocking {
            withTimeout(10_000) {
                store.state.first { (it.status(YearMonth.from(today)) as? MonthStatus.Loaded)?.refreshFailed == true }
            }
        }

    @Test
    fun theMonthStripOpensFromTheTitleAndATapSelectsADay() {
        val store = CalendarTestData.opened()
        store.select(today.plusDays(2))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.TITLE).performClick()
        compose.onNodeWithTag(CalendarTags.MONTH_STRIP).assertIsDisplayed()
        capture("c2-1")
        compose.onNodeWithTag(CalendarTags.day(LocalDate.of(2026, 12, 23))).performClick()
        assertEquals("select:2026-12-23", events.last())
    }

    @Test
    fun swipingTheOpenMonthSelectsTheSameDayThere() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value))

        compose.onNodeWithTag(CalendarTags.TITLE).performClick()
        compose.onNodeWithTag(CalendarTags.MONTH_STRIP).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals("select:2027-01-22", events.last())
    }

    @Test
    fun theFirstSyncSaysEventsArriveAsItGoes() {
        // The Work calendar's first read is still under way: the others' events are there, none of its own.
        val routes = CalendarTestData.routes().toMutableMap()
        val calendars = routes.getValue("GET /api/calendars")
        val work = calendars.indexOf("\"id\":\"${EventFixtures.WORK}\"")
        routes["GET /api/calendars"] =
            calendars.substring(0, work) +
            calendars.substring(work).replaceFirst("\"initial_sync_done\":true", "\"initial_sync_done\":false")
        val real = ApiCalendarBackend(CalendarTestData.api(routes))
        val syncing =
            object : CalendarBackend by real {
                override suspend fun months(
                    months: List<YearMonth>,
                    zone: ZoneId,
                ) = real.months(months, zone).mapValues { (_, answer) ->
                    answer.copy(events = answer.events.filter { it.calendarId != EventFixtures.WORK })
                }
            }
        val store = CalendarTestData.opened(CalendarTestData.store(syncing))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.FIRST_SYNC).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.row("syncing")).assertExists()
        capture("c9-2")
    }

    private fun offlineWithAWaitingAndARefusedEvent(): CalendarScreenState {
        val backend = Backend()
        val store = CalendarTestData.opened(CalendarTestData.store(backend))
        backend.createFailures += ApiError.Detail("This calendar is read-only", 400)
        backend.createFailures += ApiError.Transport("offline")
        runBlocking {
            store.enqueue(
                request("Collect the parcel", "2026-12-22T21:30:00", "2026-12-22T21:45:00", "u-parcel")
                    .copy(calendarId = EventFixtures.SHARED),
            )
            store.drain()
            store.enqueue(request("Call the landlord", "2026-12-22T20:30:00", "2026-12-22T21:00:00", "u-landlord"))
            store.drain()
        }
        return CalendarTestData.screenState(store.state.value, Reachability.Offline)
    }

    @Test
    fun offlineTheCopyShowsWithAWaitingAndARefusedEvent() {
        show(offlineWithAWaitingAndARefusedEvent())

        compose.onNodeWithText("Offline · saved 13:47 · 1 waiting").assertIsDisplayed()
        compose.onNodeWithText("Not sent yet · on this phone only").assertExists()
        compose.onNodeWithText("Not saved: This calendar is read-only").assertExists()
        capture("c9-3")
    }

    @Test
    fun offlineAtTheLargestText() {
        show(offlineWithAWaitingAndARefusedEvent(), fontScale = 2f)
        capture("c9-3-large")
    }

    @Test
    fun withNothingSavedAFailedFirstReadIsTheWholeScreen() {
        val store = CalendarTestData.opened(CalendarTestData.store(Backend(readFailure = serverFailure)))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.ERROR).assertIsDisplayed()
        compose
            .onNodeWithText("The calendar service failed to answer. Nothing of yours is lost", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.ERROR_RETRY).performClick()
        assertEquals("retry", events.last())
        capture("c9-4")
    }

    @Test
    fun anEmptyDayOpenedFromTheStripIsFree() {
        // The first Sunday at least six days ahead, as the iPhone's picture of this screen opens.
        val sunday = LocalDate.of(2027, 1, 3)
        val store = CalendarTestData.opened()
        store.select(sunday)
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.row("free:$sunday")).assertIsDisplayed()
        capture("c9-5")
    }

    @Test
    fun aMonthTheServerCouldNotFinishSaysSo() {
        val routes = CalendarTestData.routes().toMutableMap()
        // The range around December, from November, is one request: the server marks the whole span.
        val key = "GET /api/calendar/events?start=2026-11-01"
        routes[key] = routes.getValue(key).replace("\"truncated\":false", "\"truncated\":true")
        val store = CalendarTestData.opened(CalendarTestData.store(ApiCalendarBackend(CalendarTestData.api(routes))))
        store.select(LocalDate.of(2026, 12, 29))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.TRUNCATED).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.LOAD_AGAIN).performClick()
        assertEquals("reload:2026-12", events.last())
        capture("c9-5-truncated")
    }

    @Test
    fun aDayWhoseMonthIsNotKnownIsLoadingOnline() {
        val store = CalendarTestData.opened()
        store.select(LocalDate.of(2027, 3, 10))
        show(CalendarTestData.screenState(store.state.value))
        compose.onNodeWithText("Loading March 2027…").assertIsDisplayed()
        assertTrue(events.contains("need:2027-03"))
        capture("c9-7")
    }

    @Test
    fun offlineTheMonthsNeverSavedSayOnceThatTheyMayHoldEvents() {
        val store = CalendarTestData.opened()
        store.select(LocalDate.of(2027, 3, 10))
        show(CalendarTestData.screenState(store.state.value, Reachability.Offline))
        compose.onNodeWithText("March 2027 to December 2028 are not saved on this phone.").assertIsDisplayed()
        capture("c9-8")
    }

    private fun atTheEnd(): CalendarScreenState {
        val last = YearMonth.from(today).plusMonths(24)
        val store = CalendarTestData.opened(months = listOf(last.minusMonths(1), last))
        // The last Wednesday of the List's last month, as the iPhone's picture of this screen opens.
        store.select(LocalDate.of(2028, 12, 27))
        return CalendarTestData.screenState(store.state.value)
    }

    @Test
    fun theListEndsTwentyFourMonthsOut() {
        show(atTheEnd())

        compose.onNodeWithTag(CalendarTags.row(CalendarRow.Edge(atStart = false).key)).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.TODAY).assertIsDisplayed()
        capture("c9-9")
        compose.onNodeWithTag(CalendarTags.TODAY).performClick()
        assertEquals("select:$today", events.last())
    }

    @Test
    fun theEndAtTheLargestText() {
        show(atTheEnd(), fontScale = 2f)
        capture("c9-9-large")
    }

    @Test
    fun theFixturesHoldEveryKindOfRowTheListDraws() {
        val rows =
            CalendarTestData
                .screenState(
                    CalendarTestData.opened().state.value,
                ).model.rows
                .filterIsInstance<CalendarRow.Event>()
        val byId = rows.groupBy { it.event.objectId }

        assertTrue(
            "cancelled by its organizer stays",
            byId
                .getValue(EventFixtures.WRAP_UP)
                .single()
                .look.cancelled,
        )
        assertTrue("declined is hidden", EventFixtures.SPRINT_REVIEW !in byId)
        assertEquals("crossing midnight", 2, byId.getValue(EventFixtures.NIGHT_TRAIN).size)
        assertTrue(
            byId
                .getValue(EventFixtures.RENEW_PASSPORT)
                .single()
                .look.free,
        )
    }

    private fun request(
        summary: String,
        start: String,
        end: String,
        uid: String,
        calendar: String = EventFixtures.PERSONAL,
    ) = EventCreateRequest(calendar, summary, start, end, uid = uid, tz = CalendarTestData.zone.id)
}
