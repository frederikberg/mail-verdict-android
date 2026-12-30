package com.frederikberg.mailverdict.calendar

import android.text.format.DateFormat
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contacts.contactStore
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarWriteBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarGridInput
import com.frederikberg.mailverdict.kit.calendar.CalendarLift
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarPhoneChoices
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.CalendarWriteBackend
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.FileCalendarCopy
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarWrites
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.calendar.NoCalendarCopy
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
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
                invitationsBackend(connection),
                now = calendarClock,
                answerAddress = { calendarStore(connection).state.value.answerAddress(it) },
                alsoListed = ContactFixtures.eventsOnlyWithLena.map { EventKey(it, null) },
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
            followPhoneChoices(it, connection, scope)
            followBirthdays(it, connection, scope)
        }
    }

/**
 * The app came to the front: the calendar's copy is read now, so its first frame draws the saved rows and the
 * invitations line, and a delete held when the app last ended goes out. Only where the calendar shows.
 */
fun AppGraph.calendarToFront() {
    if (!shell.state.value.reachable) return
    val connection = (session.state.value as? SessionState.SignedIn)?.connection ?: return
    calendarStore(connection).start()
}

/** The app left the front: every delete held for its Undo goes now, since nobody is there to press Undo. */
fun AppGraph.calendarLeftFront() {
    val connection = (session.state.value as? SessionState.SignedIn)?.connection ?: return
    connectionStores.find<CalendarStore>(connection, CalendarStore::class)?.sendHeldDeletes()
}

/**
 * What this phone shows of the calendar (declined events, the Birthdays, week numbers), kept beside its copy and written when it
 * changes; a fixture run keeps nothing.
 */
private fun AppGraph.followPhoneChoices(
    store: CalendarStore,
    connection: Connection,
    scope: CoroutineScope,
) {
    if (fixtureMode) return
    val root = File(calendarRoot, serverDirectory(connection.serverUrl))
    // Hidden until the choice is read, so Birthdays put away on this phone never show for a moment at a cold start.
    store.showBirthdays(false)
    scope.launch {
        val saved = CalendarPhoneChoices.read(root)
        store.showDeclined(saved.showsDeclined)
        store.showBirthdays(saved.showsBirthdays)
        store.showWeekNumbers(saved.showsWeekNumbers)
        store.state
            .map { CalendarPhoneChoices(it.showDeclined, it.showsBirthdays, it.showsWeekNumbers) }
            .distinctUntilChanged()
            .drop(1)
            .collect { CalendarPhoneChoices.write(root, it) }
    }
}

/** The phone's own Birthdays, drawn from the contacts on the phone for the years the List can reach. */
private fun AppGraph.followBirthdays(
    store: CalendarStore,
    connection: Connection,
    scope: CoroutineScope,
) {
    val contacts = contactStore(connection)
    scope.launch {
        contacts.start()
        combine(
            contacts.state
                .map {
                    it.book.contacts
                }.distinctUntilChanged(),
            store.state.map { it.window }.distinctUntilChanged(),
        ) {
            book,
            _,
            ->
            book
        }.collect { store.setBirthdays(it) }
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
    /** An event opened from a grid or the month view; null: the List alone, without the view menu. */
    onOpenEventKey: ((EventKey) -> Unit)? = null,
    /** A new event at a day and, from a grid, a minute: the quick sheet there. */
    onCreateAt: ((LocalDate, Int?) -> Unit)? = null,
    /** What the "..." menu opens; the invitations line opens the same list as its Invitations entry. */
    menu: CalendarMenuActions = CalendarMenuActions(),
) {
    val store = remember(connection) { graph.calendarStore(connection) }
    val scope = rememberCoroutineScope()
    // The day chosen, with the day it was chosen on: brought back after the process ended, on that same day only.
    // The saved state also comes back when the area's back stack is restored in a running app, where the store has
    // the day chosen since (Show in calendar from a person's page): only a store without a choice takes it.
    var keptDay by rememberSaveable { mutableStateOf<String?>(null) }
    // The day is settled before the first frame, so the strip and the List never draw today first and then move.
    val settledDay =
        remember(store) {
            val kept =
                keptDay?.split('|')?.takeIf { it.size == 2 }?.let { (chosen, on) ->
                    runCatching { LocalDate.parse(chosen) to LocalDate.parse(on) }.getOrNull()
                }
            store.arrive()
            val selected = store.state.value
            when {
                day != null -> store.select(day)
                kept != null &&
                    !store.hasChosenDay &&
                    kept.second == selected.openedOn &&
                    kept.first != selected.selectedDay ->
                    store.select(kept.first)
            }
            store.state.value.selectedDay
        }
    LaunchedEffect(store, settledDay) { store.open() }
    val state by store.state.collectAsState()
    LaunchedEffect(state.selectedDay, state.openedOn) { keptDay = "${state.selectedDay}|${state.openedOn}" }
    val reachability by connection.reachability.collectAsState()
    val zone = remember { ZoneId.systemDefault() }
    val now = rememberNow(graph.calendarClock)
    val today = now.atZone(zone).toLocalDate()
    LaunchedEffect(today) { store.dayTurned() }
    val model = remember(state, now, today) { CalendarListModel.of(state, now, zone, today, state.showDeclined) }
    var jumps by remember { mutableIntStateOf(0) }
    LaunchedEffect(toToday) { toToday?.collect { jumps++ } }
    val snackbar = remember { SnackbarHostState() }
    val views =
        onOpenEventKey?.let { open ->
            rememberCalendarViews(graph, connection, store, state, now, reachability, open, onCreateAt)
        }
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
            onOpenBirthday = onOpenEventKey,
            // A calendar left open overnight opens on the new day, whether the clock turned while it showed or
            // while the phone was locked; the screen holds it back while the reader's finger moves the List.
            onNewDay = store::arrive,
            onCreate = onCreate?.let { create -> { create(state.selectedDay) } },
            onRevealed = store::revealed,
            onOpenInvitations = menu.onInvitations,
            menu = menu,
        ),
        toToday = jumps,
        snackbar = snackbar,
        views = views,
    )
    if (onOpenEventKey != null) MoveQuestion(remember(connection) { graph.calendarMoves(connection) })
}

/** The one question a drop asks, as long as it waits for an answer; it outlives a rotation with the connection. */
@Composable
private fun MoveQuestion(moves: CalendarMoves) {
    val asking by moves.asking.collectAsState()
    val shown = asking ?: return
    EventQuestionDialog(
        question = shown.question,
        busy = shown.busy,
        failure = shown.failure,
        onAnswer = moves::answer,
        onCancel = moves::cancel,
    )
}

/**
 * The views beside the List for [store]'s calendar: the view chosen and the way back, the grids' and the month
 * view's model from the store and the moves under way, and what they ask for.
 */
@Composable
private fun rememberCalendarViews(
    graph: AppGraph,
    connection: Connection,
    store: CalendarStore,
    state: CalendarState,
    now: Instant,
    reachability: Reachability,
    onOpenEvent: (EventKey) -> Unit,
    onCreateAt: ((LocalDate, Int?) -> Unit)?,
): CalendarViewsUi {
    val context = LocalContext.current
    val choice = remember(connection) { graph.calendarViews(connection, context) }
    val moves = remember(connection) { graph.calendarMoves(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    val viewState by choice.state.collectAsState()
    val placed by moves.store.placed.collectAsState()
    val clock24 = DateFormat.is24HourFormat(context)
    editing.clock24 = clock24
    val clock = remember(clock24) { CalendarClock(ZoneId.systemDefault(), clock24) }
    val input =
        remember(state, now, placed, clock, viewState.current) {
            if (viewState.current == CalendarView.List) null else CalendarGridInput.of(state, now, clock, placed)
        }
    val latest by rememberUpdatedState(input)
    val online = reachability.acceptsChanges
    val openDay = { day: LocalDate, view: CalendarView? ->
        store.select(day)
        choice.open(view)
    }
    return CalendarViewsUi(
        state = viewState,
        input = input,
        newEventMinutes = state.newEventDefaults.lengthMinutes,
        onChoose = { choice.select(it) },
        onBack = { choice.back() },
        grid =
            CalendarGridCallbacks(
                onOpenEvent = onOpenEvent,
                onOpenDay = { openDay(it, CalendarView.Day) },
                onTurnPage = store::select,
                onNeedMonths = store::show,
                onLift = { key, day ->
                    val current = latest
                    val entry = current?.days?.get(day)?.firstOrNull { it.occurrence.key == key }
                    val event = current?.events?.get(key)
                    if (entry == null) {
                        CalendarLift.Refuse(CalendarLift.GONE)
                    } else {
                        CalendarLift.decide(
                            entry,
                            event,
                            isQueued = key in current.queued,
                            isSaving = moves.store.isSaving(key),
                            organizedBySelf = event?.let(store::organizedBySelf) ?: true,
                            online = online,
                        )
                    }
                },
                // An event a live change took away while it was held goes back without a move, and says so.
                onDrop = { key, start, end ->
                    val dropped = latest?.events?.get(key)
                    if (dropped != null) {
                        moves.drop(dropped, start, end)
                    } else {
                        moves.refuse(CalendarLift.GONE)
                        false
                    }
                },
                onCreateAt = onCreateAt?.let { create -> { day, minute -> create(day, minute) } },
                onRefused = moves::refuse,
                onTodayShown = {},
            ),
        month =
            CalendarMonthCallbacks(
                onOpenDay = { openDay(it, null) },
                onCreateDay = onCreateAt?.let { create -> { day -> create(day, null) } },
                onNeedMonths = store::show,
                onMonthInView = {},
                onTodayShown = {},
            ),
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
    val online = reachability.acceptsChanges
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
        showsWeekNumbers = state.showsWeekNumbers,
    )
}
