package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.FileCalendarCopy
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.calendar.NoCalendarCopy
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** The calendar kept for [connection], one directory per server; a fixture run keeps nothing. */
fun AppGraph.calendarStore(connection: Connection): CalendarStore =
    connectionStores.get(connection, CalendarStore::class) { scope ->
        val copy =
            if (fixtureMode) {
                NoCalendarCopy
            } else {
                FileCalendarCopy(
                    File(calendarRoot, serverDirectory(connection.serverUrl)),
                )
            }
        CalendarStore(ApiCalendarBackend(connection.api), copy, scope).also {
            it.follow(connection.liveEventHub.events, connection.reachability)
        }
    }

/** The calendar's List, wired to the store of the signed-in server; [day] opens it on that day. */
@Composable
fun CalendarRoute(
    graph: AppGraph,
    connection: Connection,
    day: LocalDate?,
    onBack: () -> Unit,
) {
    val store = remember(connection) { graph.calendarStore(connection) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) {
        store.arrive()
        day?.let(store::select)
        store.open()
    }
    val state by store.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    val zone = remember { ZoneId.systemDefault() }
    // The now line and the pills move with the clock, once a minute.
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            value = Instant.now()
        }
    }
    val today = now.atZone(zone).toLocalDate()
    val model = remember(state, now, today) { CalendarListModel.of(state, now, zone, today) }
    CalendarScreen(
        calendarScreenState(state, model, now, zone, today, reachability),
        CalendarCallbacks(
            onSelectDay = store::select,
            onScrolledToDay = store::select,
            onNeedMonth = store::need,
            onRetryMonth = store::retry,
            onReloadMonth = store::reload,
            onRetry = { scope.launch { store.open() } },
            onRefresh = store::refresh,
            onViewport = store::saveViewport,
            onBack = onBack,
        ),
    )
}

/** The screen's state from the store's: the error page only when nothing at all is known. */
fun calendarScreenState(
    state: CalendarState,
    model: CalendarListModel,
    now: Instant,
    zone: ZoneId,
    today: LocalDate,
    reachability: Reachability,
): CalendarScreenState {
    val month = YearMonth.from(state.selectedDay)
    val failed = state.status(month) as? MonthStatus.Failed
    val error =
        when {
            state.loadedMonths.isNotEmpty() || failed == null -> null
            failed.status == null || reachability != Reachability.Online -> CalendarError.Offline
            else -> CalendarError.Server(failed.message)
        }
    return CalendarScreenState(
        model = model,
        window = state.window,
        today = today,
        selectedDay = state.selectedDay,
        now = now,
        zone = zone,
        reachability = reachability,
        savedAtMs =
            (state.status(month) as? MonthStatus.Loaded)?.savedAtMs?.takeIf {
                reachability !=
                    Reachability.Online
            },
        error = error,
        viewport = state.viewport,
    )
}
