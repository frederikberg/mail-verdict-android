package com.frederikberg.mailverdict.calendar

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.calendar.NoCalendarCopy
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The calendar fixtures read through the real client and the real store, at the one fixed moment every
 * calendar picture is taken at: Wednesday 23 December 2026, 14:02 in Berlin, the design's minute and the
 * iPhone pictures' day: two events over, the 1:1 with Mira running, the dentist next.
 */
object CalendarTestData {
    val today: LocalDate = LocalDate.of(2026, 12, 23)
    val zone: ZoneId = ZoneId.of("Europe/Berlin")
    val now: Instant = Instant.parse("2026-12-23T13:02:00Z")

    /** The copy on the phone was read a quarter of an hour ago. */
    val savedAt: Instant = now.minusSeconds(15 * 60)

    /**
     * [pageEvents] adds the events the event page's pictures are drawn from; [allDayStack] the three days full of
     * all-day events the grids' pictures are drawn from, in a week starting on that day.
     */
    fun routes(
        pageEvents: Boolean = false,
        allDayStack: DayOfWeek? = null,
    ): Map<String, String> =
        if (allDayStack == null) {
            Fixtures.calendarAndContactRoutes(now, zone, pageEvents)
        } else {
            Fixtures.calendarAndContactRoutes(now, zone, pageEvents) +
                EventFixtures.routes(now, zone, pageEvents, allDayStack)
        }

    fun api(routes: Map<String, String> = routes()) =
        ApiClient(
            RequestFactory("http://fixture.invalid", "Test phone") { AuthMode.None },
            OkHttpClient.Builder().addInterceptor(FixtureInterceptor(routes)).build(),
        )

    fun store(
        backend: CalendarBackend = ApiCalendarBackend(api()),
        clock: Instant = savedAt,
    ): CalendarStore =
        CalendarStore(
            backend,
            NoCalendarCopy,
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
            { zone },
            { today },
            { clock.toEpochMilli() },
            { "6f1c0c1e-9d0b-4f3a-8a53-2b7e5a1d9c40" },
        )

    /** [store] opened, and every month of [months] read too. */
    fun opened(
        store: CalendarStore = store(),
        months: List<YearMonth> = emptyList(),
    ): CalendarStore =
        runBlocking {
            store.open()
            for (month in months) store.need(month)
            withTimeout(10_000) {
                store.state.first { state ->
                    months.all {
                        state.status(it) is MonthStatus.Loaded ||
                            state.status(it) is MonthStatus.Failed
                    }
                }
            }
            store
        }

    fun screenState(
        state: CalendarState,
        reachability: Reachability = Reachability.Online,
        now: Instant = this.now,
    ): CalendarScreenState =
        calendarScreenState(
            state.copy(online = reachability == Reachability.Online),
            CalendarListModel.of(state.copy(online = reachability == Reachability.Online), now, zone, today),
            now,
            zone,
            today,
            reachability,
        )
}

/**
 * The calendar bar's title is one line: at the bar's capped text size one line of it is shorter than the 48 dp
 * touch height the title keeps, so a title any taller has wrapped. A displayed-assertion does not see a wrap.
 */
internal fun ComposeContentTestRule.assertBarTitleIsOneLine() {
    val height = onNodeWithTag(CalendarTags.TITLE).fetchSemanticsNode().size.height
    val oneLine = with(density) { 48.dp.roundToPx() }
    org.junit.Assert.assertTrue("the bar's title is $height px high, one line is $oneLine px", height <= oneLine)
}
