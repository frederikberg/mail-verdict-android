package com.frederikberg.mailverdict.calendar

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarWriteBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.CalendarWriteBackend
import com.frederikberg.mailverdict.kit.calendar.FileCalendarCopy
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarWrites
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.calendar.NoCalendarCopy
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** What the calendar of [connection] reads and writes through; a fixture run keeps its writes in memory over the canned answers. */
fun AppGraph.calendarBackend(connection: Connection): CalendarBackend =
    connectionStores.get(connection, CalendarBackend::class) {
        if (fixtureMode) {
            FixtureCalendarWrites(
                ApiCalendarBackend(connection.api),
            )
        } else {
            ApiCalendarBackend(connection.api)
        }
    }

/** Where the person's own side of an event is written: the server, or a fixture run's memory. */
fun AppGraph.calendarWrites(connection: Connection): CalendarWriteBackend =
    calendarBackend(connection) as? CalendarWriteBackend ?: ApiCalendarWriteBackend(connection.api)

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
        CalendarStore(
            calendarBackend(connection),
            copy,
            scope,
            today = { calendarClock().atZone(ZoneId.systemDefault()).toLocalDate() },
            clockMs = { calendarClock().toEpochMilli() },
        ).also {
            it.follow(connection.liveEventHub.events, connection.reachability)
        }
    }

/**
 * The calendar's List, wired to the store of the signed-in server; [day] opens it on that day. [onBack] is
 * null where the List is the area's root; each emission of [toToday] jumps to today.
 */
@Composable
fun CalendarRoute(
    graph: AppGraph,
    connection: Connection,
    day: LocalDate?,
    onBack: (() -> Unit)?,
    onOpenEvent: (CalendarRow.Event) -> Unit,
    toToday: Flow<Unit>? = null,
    /** The create button: a new event on the day given. Null leaves the button out. */
    onCreate: ((LocalDate) -> Unit)? = null,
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
    val now = rememberNow(graph.calendarClock)
    val today = now.atZone(zone).toLocalDate()
    val model = remember(state, now, today) { CalendarListModel.of(state, now, zone, today, state.showDeclined) }
    var jumps by remember { mutableIntStateOf(0) }
    LaunchedEffect(toToday) { toToday?.collect { jumps++ } }
    val snackbar = remember { SnackbarHostState() }
    CalendarMessages(
        remember(connection) {
            graph.calendarEditing(connection)
        },
        snackbar,
        stringResource(R.string.calendar_undo),
    )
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
            onOpenEvent = onOpenEvent,
            // A calendar left open overnight opens on the new day, whether the clock turned while it showed or
            // while the phone was locked; the screen holds it back while the reader's finger moves the List.
            onNewDay = store::arrive,
            onCreate = onCreate?.let { create -> { create(state.selectedDay) } },
            onRevealed = store::revealed,
        ),
        toToday = jumps,
        snackbar = snackbar,
    )
}

/**
 * The current minute: it moves with the clock once a minute, and is read again whenever the screen
 * comes back to the foreground, so a phone unlocked the next morning shows the next morning at once.
 */
@Composable
fun rememberNow(clock: () -> Instant = Instant::now): Instant {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(clock(), lifecycle) {
        launch {
            lifecycle.currentStateFlow.collect { if (it.isAtLeast(Lifecycle.State.RESUMED)) value = clock() }
        }
        while (true) {
            delay(60_000 - clock().toEpochMilli() % 60_000)
            value = clock()
        }
    }
    return now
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
    val loaded = state.status(month) as? MonthStatus.Loaded
    val online = reachability == Reachability.Online
    val refreshFailed = online && state.months.values.any { it is MonthStatus.Loaded && it.refreshFailed }
    val error =
        when {
            state.loadedMonths.isNotEmpty() || failed == null -> null
            failed.status == null || !online -> CalendarError.Offline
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
        savedAtMs = loaded?.savedAtMs?.takeIf { !online },
        // Offline, the capsule already says the copy is what shows. Whether the line shows does not depend on
        // the month in view, only its words do.
        refreshFailed = refreshFailed,
        notRefreshedSince = loaded?.takeIf { refreshFailed && it.refreshFailed }?.savedAtMs,
        error = error,
        viewport = state.viewport,
        invitations = state.invitations,
        reveal = state.reveal,
    )
}
