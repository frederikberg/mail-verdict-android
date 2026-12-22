package com.frederikberg.mailverdict.calendar

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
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
 * look at beside the design's screens; and what each state says in words.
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
    ) {
        compose.setContent {
            MailVerdictTheme(darkTheme = dark, dynamicColor = false) { CalendarScreen(state, callbacks) }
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

    @Test
    fun theListShowsTodayWithItsNowLineAndPills() {
        val store = CalendarTestData.opened()
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithText("Today · Monday 21 December").assertIsDisplayed()
        compose.onNodeWithText("Now · 32 min left").assertIsDisplayed()
        compose.onNodeWithText("in 2 h 32 min").assertIsDisplayed()
        compose.onNodeWithText("Video call").assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.row("now")).assertIsDisplayed()
        compose.onNodeWithText("1 invitation waits for you").assertIsDisplayed()
        capture("c1-2")
    }

    @Test
    fun theListInTheDark() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value), dark = true)
        capture("c1-3-dark")
    }

    @Test
    fun theMonthStripOpensFromTheTitleAndATapSelectsADay() {
        show(CalendarTestData.screenState(CalendarTestData.opened().state.value))

        compose.onNodeWithTag(CalendarTags.TITLE).performClick()
        compose.onNodeWithTag(CalendarTags.MONTH_STRIP).assertIsDisplayed()
        capture("c2-1")
        compose.onNodeWithTag(CalendarTags.day(LocalDate.of(2026, 12, 23))).performClick()
        assertEquals("select:2026-12-23", events.last())
    }

    @Test
    fun theFirstSyncSaysEventsArriveAsItGoes() {
        val routes = CalendarTestData.routes().toMutableMap()
        routes["GET /api/calendars"] =
            routes
                .getValue(
                    "GET /api/calendars",
                ).replaceFirst("\"initial_sync_done\":true", "\"initial_sync_done\":false")
        val store = CalendarTestData.opened(CalendarTestData.store(ApiCalendarBackend(CalendarTestData.api(routes))))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.FIRST_SYNC).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.row("syncing")).assertExists()
        capture("c9-2")
    }

    @Test
    fun offlineTheCopyShowsWithAWaitingAndARefusedEvent() {
        val backend = Backend()
        val store = CalendarTestData.opened(CalendarTestData.store(backend))
        backend.createFailures += ApiError.Detail("Travel is read-only.", 400)
        backend.createFailures += ApiError.Transport("offline")
        runBlocking {
            store.enqueue(request("Collect the parcel", "2026-12-21T21:30:00", "2026-12-21T21:45:00", "u-parcel"))
            store.drain()
            store.enqueue(request("Call the landlord", "2026-12-21T20:30:00", "2026-12-21T21:00:00", "u-landlord"))
            store.drain()
        }
        show(CalendarTestData.screenState(store.state.value, Reachability.Offline))

        compose.onNodeWithText("Offline · saved 13:48 · 1 waiting").assertIsDisplayed()
        compose.onNodeWithText("On this phone only, waiting for a connection").assertExists()
        compose.onNodeWithText("Could not be saved: Travel is read-only.").assertExists()
        capture("c9-3")
    }

    @Test
    fun withNothingSavedAFailedFirstReadIsTheWholeScreen() {
        val store =
            CalendarTestData.opened(
                CalendarTestData.store(Backend(readFailure = ApiError.Http(502, "Bad Gateway"))),
            )
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.ERROR).assertIsDisplayed()
        compose.onNodeWithText("The server answered: HTTP 502: Bad Gateway.", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.ERROR_RETRY).performClick()
        assertEquals("retry", events.last())
        capture("c9-4")
    }

    @Test
    fun aMonthTheServerCouldNotFinishSaysSoAndAFreeDayIsFree() {
        val routes = CalendarTestData.routes().toMutableMap()
        val key = "GET /api/calendar/events?month=2026-12"
        routes[key] = routes.getValue(key).replace("\"truncated\":false", "\"truncated\":true")
        val store = CalendarTestData.opened(CalendarTestData.store(ApiCalendarBackend(CalendarTestData.api(routes))))
        store.select(LocalDate.of(2026, 12, 29))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.TRUNCATED).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.row("free:2026-12-29")).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.LOAD_AGAIN).performClick()
        assertEquals("reload:2026-12", events.last())
        capture("c9-5")
    }

    @Test
    fun aDayWhoseMonthIsNotKnownIsLoadingOnlineAndNotSavedOffline() {
        val store = CalendarTestData.opened()
        store.select(LocalDate.of(2027, 3, 10))
        show(CalendarTestData.screenState(store.state.value))
        compose.onNodeWithText("Loading March…").assertIsDisplayed()
        assertTrue(events.contains("need:2027-03"))
        capture("c9-7")
    }

    @Test
    fun offlineAMonthNeverSavedSaysItMayHoldEvents() {
        val store = CalendarTestData.opened()
        store.select(LocalDate.of(2027, 3, 10))
        show(CalendarTestData.screenState(store.state.value, Reachability.Offline))
        compose.onNodeWithText("March 2027 is not saved on this phone.").assertIsDisplayed()
        capture("c9-8")
    }

    @Test
    fun theListEndsTwentyFourMonthsOut() {
        val last = YearMonth.from(today).plusMonths(24)
        val store = CalendarTestData.opened(months = listOf(last.minusMonths(1), last))
        store.select(LocalDate.of(2028, 12, 20))
        show(CalendarTestData.screenState(store.state.value))

        compose.onNodeWithTag(CalendarTags.row(CalendarRow.Edge(atStart = false).key)).assertIsDisplayed()
        compose.onNodeWithTag(CalendarTags.TODAY).assertIsDisplayed()
        capture("c9-9")
        compose.onNodeWithTag(CalendarTags.TODAY).performClick()
        assertEquals("select:$today", events.last())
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
                .getValue(EventFixtures.CANCELLED_WORKSHOP)
                .single()
                .look.cancelled,
        )
        assertTrue("declined is hidden", EventFixtures.GAMES_NIGHT !in byId)
        assertEquals("crossing midnight", 2, byId.getValue(EventFixtures.NIGHT_TRAIN).size)
        assertTrue(
            byId
                .getValue(EventFixtures.FOCUS)
                .single()
                .look.free,
        )
    }

    private fun request(
        summary: String,
        start: String,
        end: String,
        uid: String,
    ) = EventCreateRequest(EventFixtures.PERSONAL, summary, start, end, uid = uid, tz = CalendarTestData.zone.id)
}
