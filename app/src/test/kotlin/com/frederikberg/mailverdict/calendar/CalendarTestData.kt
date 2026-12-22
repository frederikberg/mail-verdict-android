package com.frederikberg.mailverdict.calendar

import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.calendar.NoCalendarCopy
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
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The calendar fixtures read through the real client and the real store, at a fixed day and minute:
 * Monday 21 December 2026, 12:58 in Berlin, lunch running and the dentist next.
 */
object CalendarTestData {
    val today: LocalDate = LocalDate.of(2026, 12, 21)
    val zone: ZoneId = ZoneId.of("Europe/Berlin")
    val now: Instant = Instant.parse("2026-12-21T11:58:00Z")
    val savedAt: Instant = Instant.parse("2026-12-21T12:48:00Z")

    fun routes(): Map<String, String> = Fixtures.calendarAndContactRoutes(today, zone)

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
