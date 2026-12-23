package com.frederikberg.mailverdict.calendar

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contacts.showRefusal
import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarManageBackend
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarSettingsBackend
import com.frederikberg.mailverdict.kit.calendar.ApiEventSearchBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarManageBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarManageStore
import com.frederikberg.mailverdict.kit.calendar.CalendarPageModel
import com.frederikberg.mailverdict.kit.calendar.CalendarSettingsBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarSettingsStore
import com.frederikberg.mailverdict.kit.calendar.CalendarsSheet
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventSearchList
import com.frederikberg.mailverdict.kit.calendar.EventSearchRecents
import com.frederikberg.mailverdict.kit.calendar.EventSearchStore
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarManage
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarSettings
import com.frederikberg.mailverdict.kit.calendar.FixtureEventSearch
import com.frederikberg.mailverdict.kit.calendar.MemoryEventSearchRecents
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.push.rememberCalendarNotifications
import com.frederikberg.mailverdict.shell.calendarServersStore
import com.frederikberg.mailverdict.shell.rememberCalendarServers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** The person's new-event settings as the settings screen reads and writes them; a fixture run keeps its changes in memory. */
fun AppGraph.calendarSettingsStore(connection: Connection): CalendarSettingsStore =
    connectionStores.get(connection, CalendarSettingsStore::class) {
        val api = ApiCalendarSettingsBackend(connection.api)
        val backend: CalendarSettingsBackend = if (fixtureMode) FixtureCalendarSettings(api) else api
        CalendarSettingsStore(calendarStore(connection), backend)
    }

/** The calendars list's writes; a fixture run keeps them in memory over the canned calendars. */
fun AppGraph.calendarManageStore(connection: Connection): CalendarManageStore =
    connectionStores.get(connection, CalendarManageStore::class) {
        val api = ApiCalendarManageBackend(connection.api)
        val backend: CalendarManageBackend =
            if (fixtureMode) {
                FixtureCalendarManage(api) {
                    calendarStore(connection).state.value.calendar(it)
                }
            } else {
                api
            }
        CalendarManageStore(calendarStore(connection), backend)
    }

/** Event search over [connection]'s calendars, its last searches kept on this phone (in memory in a fixture run). */
fun AppGraph.eventSearchStore(
    connection: Connection,
    context: Context,
): EventSearchStore =
    connectionStores.get(connection, EventSearchStore::class) { scope ->
        val recents = if (fixtureMode) MemoryEventSearchRecents() else PreferencesEventSearchRecents(context)
        val calendar = calendarStore(connection)
        EventSearchStore(
            if (fixtureMode) FixtureEventSearch(calendar, calendarClock) else ApiEventSearchBackend(connection.api),
            calendar,
            recents,
            scope,
            now = calendarClock,
        )
    }

/** The last searches in a preferences file of their own. */
private class PreferencesEventSearchRecents(
    context: Context,
) : EventSearchRecents {
    private val preferences = context.applicationContext.getSharedPreferences("calendar-search", Context.MODE_PRIVATE)

    override fun load(): List<String> =
        preferences
            .getString(KEY, null)
            ?.split('\n')
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    override fun save(queries: List<String>) {
        preferences.edit { putString(KEY, queries.joinToString("\n")) }
    }

    private companion object {
        const val KEY = "recent"
    }
}

/**
 * The calendar's settings: the person's defaults for new events, this phone's notification switches and its own
 * choices, the calendars and the calendar servers, one screen.
 */
@Composable
fun CalendarSettingsRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpenCalendars: (() -> Unit)?,
    onConnectServer: () -> Unit,
    onOpenPushSettings: () -> Unit,
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val store = remember(connection) { graph.calendarSettingsStore(connection) }
    val scope = rememberCoroutineScope()
    val editing = remember(connection) { graph.calendarEditing(connection) }
    LaunchedEffect(store) {
        if (calendar.state.value.calendars == null) calendar.open()
        store.load()
    }
    val defaults by store.state.collectAsState()
    val calendarState by calendar.state.collectAsState()
    val notifications = rememberCalendarNotifications(graph, onOpenPushSettings)
    val snackbar = remember { SnackbarHostState() }
    CalendarScreenMessages(editing, snackbar)
    val serversStore = remember(connection) { graph.calendarServersStore(connection) }
    val (servers, serverCallbacks) = rememberCalendarServers(serversStore)
    // One answer to where new events go: the quick sheet's, the form's and the calendars list's; a pick being
    // written shows at once.
    val setting = store.chosenCalendar(defaults.defaults)
    val goesTo =
        if (CalendarSettingsStore.Field.Calendar in defaults.saving) {
            setting
        } else {
            calendarState.newEventDefaults.calendar
        }
    CalendarSettingsScreen(
        CalendarSettingsScreenState(
            defaults = defaults,
            calendar = goesTo,
            settingCalendar = setting?.takeIf { it.id != goesTo?.id },
            calendars = calendarState.writableCalendars,
            notifications = notifications?.first,
            showsDeclined = calendarState.showDeclined,
            servers = servers,
            serverRows = servers.rows(System.currentTimeMillis()),
        ),
        CalendarSettingsCallbacks(
            onBack = onBack,
            // On the connection's scope: a setting being written lands whatever happens to this screen.
            onCalendar = { id -> editing.launchWrite { store.setCalendar(id) } },
            onLength = { minutes -> editing.launchWrite { store.setLength(minutes) } },
            onReminder = { minutes -> editing.launchWrite { store.setReminder(minutes) } },
            onShowDeclined = calendar::showDeclined,
            onConnectServer = onConnectServer,
            onOpenCalendars = onOpenCalendars,
            notifications = notifications?.second,
            servers = serverCallbacks,
        ),
        snackbar,
    )
}

/** Search over events; a hit opens its page, and Back returns to the results where they were. */
@Composable
fun EventSearchRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpenEvent: (EventKey) -> Unit,
) {
    val context = LocalContext.current
    val store = remember(connection) { graph.eventSearchStore(connection, context) }
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    editing.clock24 = DateFormat.is24HourFormat(context)
    LaunchedEffect(calendar) { if (calendar.state.value.calendars == null) calendar.open() }
    val state by store.state.collectAsState()
    val calendarState by calendar.state.collectAsState()
    val scope = rememberCoroutineScope()
    val now = rememberNow(graph.calendarClock)
    val clock = remember(editing.clock24) { editing.clock() }
    val zone = remember { ZoneId.systemDefault() }
    val format = rememberCalendarFormat(zone, now.atZone(zone).toLocalDate())
    val sections =
        remember(state.hits, state.searchedQuery, calendarState.calendars, now, clock) {
            EventSearchList.sections(
                state.hits,
                state.searchedQuery.orEmpty(),
                calendarState.calendars.orEmpty(),
                now,
                clock,
            )
        }
    val source = state.source
    val again = stringResource(R.string.event_search_again)
    val notice =
        when {
            state.showsRecent -> null
            source is EventSearchStore.Source.Phone ->
                EventSearchScreenState.Notice(
                    stringResource(
                        R.string.event_search_offline,
                        source.savedAtMs?.let(format::savedAt) ?: stringResource(R.string.event_search_offline_never),
                    ),
                    null,
                )
            state.unsupported -> EventSearchScreenState.Notice(stringResource(R.string.event_search_unsupported), null)
            state.failure != null ->
                EventSearchScreenState.Notice(
                    stringResource(R.string.event_search_failed, state.failure.orEmpty()),
                    again,
                )
            state.truncated -> EventSearchScreenState.Notice(stringResource(R.string.event_search_truncated), again)
            else -> null
        }
    EventSearchScreen(
        EventSearchScreenState(
            showsRecent = state.showsRecent,
            recent = state.recent,
            sections = sections,
            complete = state.isComplete,
            searching = state.searching,
            searchedQuery = state.searchedQuery,
            notice = notice,
            loadingMore = state.loadingMore,
            moreFailure = state.moreFailure,
            hasMore = state.nextCursor != null,
            offline = source is EventSearchStore.Source.Phone,
        ),
        EventSearchCallbacks(
            onBack = onBack,
            onQuery = store::queryChanged,
            onSubmit = { text -> scope.launch { store.submit(text) } },
            onOpen = { row ->
                store.opened()
                onOpenEvent(row.key)
            },
            onNoticeAction = { scope.launch { store.submit() } },
            onLoadMore = { scope.launch { store.loadMore() } },
            onClearRecent = store::clearRecent,
        ),
        initialQuery = state.query,
        listState = rememberSearchListState(state.searchedQuery),
    )
}

/** A new search is a new list, which starts at the top; the same one, coming back from a hit, keeps its place. */
@Composable
private fun rememberSearchListState(query: String?) =
    rememberSaveable(query, saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
        androidx.compose.foundation.lazy
            .LazyListState()
    }

/** The calendars list with its own way to a calendar's page, New calendar and the calendars not shown. */
@Composable
fun CalendarsRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    onNew: () -> Unit,
    onNotShown: () -> Unit,
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val manage = remember(connection) { graph.calendarManageStore(connection) }
    val serversStore = remember(connection) { graph.calendarServersStore(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    LaunchedEffect(calendar) {
        if (calendar.state.value.calendars == null) calendar.open()
        serversStore.start()
    }
    val state by calendar.state.collectAsState()
    val servers by serversStore.state.collectAsState()
    val saving by manage.saving.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    CalendarScreenMessages(editing, snackbar)
    val sheet =
        remember(state, servers) {
            CalendarsSheet.of(
                state.calendars.orEmpty(),
                state.calendars
                    .orEmpty()
                    .mapNotNull { c -> state.answerAddress(c.id)?.let { c.id to it } }
                    .toMap(),
                state.newEventDefaults.calendar?.id,
                servers.servers.orEmpty(),
                state.showsBirthdays,
            )
        }
    CalendarsScreen(
        sheet,
        saving,
        CalendarsCallbacks(
            onBack = onBack,
            onToggle = { id -> editing.launchWrite { editing.sayRefusal(manage.toggleShown(id)) } },
            onOpenPage = onOpenPage,
            onNew = onNew,
            onNotShown = onNotShown,
            onBirthdays = { calendar.showBirthdays(!state.showsBirthdays) },
        ),
        snackbar,
    )
}

/** A calendar's page, reached from the calendars list. */
@Composable
fun CalendarPageRoute(
    graph: AppGraph,
    connection: Connection,
    calendarId: String,
    onBack: () -> Unit,
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val manage = remember(connection) { graph.calendarManageStore(connection) }
    val settings = remember(connection) { graph.calendarSettingsStore(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    LaunchedEffect(calendar) {
        if (calendar.state.value.calendars == null) calendar.open()
        settings.load()
    }
    // Null until read, and after a failed read: the page then says nothing about where invitations land.
    val links by produceState<List<CalendarLinkRowOut>?>(null, connection) {
        value =
            try {
                graph.calendarBackend(connection).links()
            } catch (e: ApiError) {
                null
            }
    }
    val state by calendar.state.collectAsState()
    val defaults by settings.state.collectAsState()
    val saving by manage.saving.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    CalendarScreenMessages(editing, snackbar)
    val report: (String?) -> Unit = editing::sayRefusal
    val page =
        state.calendar(calendarId)?.let {
            CalendarPageModel.of(
                it,
                state.answerAddress(it.id),
                links,
                defaults.defaults?.reminderMinutes,
                state.calendars.orEmpty(),
            )
        }
    CalendarPageScreen(
        page,
        calendarId in saving,
        CalendarPageCallbacks(
            onBack = onBack,
            onRename = { name -> editing.launchWrite { report(manage.rename(calendarId, name)) } },
            onColor = { color -> editing.launchWrite { report(manage.setColor(calendarId, color)) } },
            onDefaultReminder = { value ->
                editing.launchWrite { report(manage.setDefaultReminder(calendarId, value)) }
            },
            onNotifies = { on -> editing.launchWrite { report(manage.setNotifies(calendarId, on)) } },
            onEnabled = { on -> editing.launchWrite { report(manage.setEnabled(calendarId, on)) } },
        ),
        snackbar,
    )
}

/** The calendars taken out of the list, each with the switch that brings it back. */
@Composable
fun CalendarsNotShownRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val manage = remember(connection) { graph.calendarManageStore(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    val state by calendar.state.collectAsState()
    val saving by manage.saving.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    CalendarScreenMessages(editing, snackbar)
    val rows =
        remember(state.calendars) {
            CalendarsSheet.of(state.calendars.orEmpty(), emptyMap(), null, emptyList(), false).notShown
        }
    CalendarsNotShownScreen(
        rows,
        saving,
        onEnabled = { id, on -> editing.launchWrite { editing.sayRefusal(manage.setEnabled(id, on)) } },
        onBack = onBack,
        snackbar = snackbar,
    )
}

/** New calendar; it closes once the server made it, and a refusal stays over Add with everything typed. */
@Composable
fun NewCalendarRoute(
    graph: AppGraph,
    connection: Connection,
    onClose: () -> Unit,
) {
    val manage = remember(connection) { graph.calendarManageStore(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    val calendar = remember(connection) { graph.calendarStore(connection) }
    LaunchedEffect(calendar) { if (calendar.state.value.calendars == null) calendar.open() }
    // From the calendars as they arrive: a form brought back before they are read gets its servers once they are.
    val calendarState by calendar.state.collectAsState()
    val calendars = calendarState.calendars
    val creation by manage.creation.collectAsState()
    LaunchedEffect(creation.made) {
        if (creation.made) {
            manage.creationSeen()
            onClose()
        }
    }
    NewCalendarScreen(
        servers = remember(calendars) { manage.serversForNew() },
        saving = creation.saving,
        failure = creation.failure,
        // On the connection's scope: the calendar is made whatever happens to this screen.
        onAdd = { name, server, color -> editing.launchWrite { manage.create(name, server, color) } },
        onClose = {
            if (!creation.saving) manage.creationSeen()
            onClose()
        },
    )
}

/** A refusal from a calendar write, kept for the calendar screen that shows next, which says it until it is closed. */
fun CalendarEditing.sayRefusal(refusal: String?) {
    refusal?.let { say(CalendarEditing.Message(it, refusal = true)) }
}

/**
 * Says the editing's waiting sentence on [host] while this screen is the one in front: Undo while it can be taken
 * back, a refusal until it is closed. Taken only once shown, so it is never taken down by its own taking.
 */
@Composable
fun CalendarScreenMessages(
    editing: CalendarEditing,
    host: SnackbarHostState,
) {
    val message by editing.message.collectAsState()
    val undoLabel = stringResource(R.string.calendar_undo)
    val scope = rememberCoroutineScope()
    SayOnce(message, editing::took) { shown ->
        if (shown.refusal) {
            host.showRefusal(shown.text)
            return@SayOnce
        }
        val undo = shown.undo
        val result =
            host.showSnackbar(
                shown.text,
                actionLabel = undo?.let { undoLabel },
                withDismissAction = undo == null,
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed && undo != null) scope.launch { undo() }
    }
}

/**
 * Says [message] once with [say], while the screen is the one in front (its lifecycle resumed: a screen leaving or
 * still arriving says nothing, so the sentence is for the one that shows). It is taken with [take] only after [say]
 * returned or the screen left, never before: taking it first changes what this effect is keyed on, and the change
 * would cancel the sentence a frame after it appeared.
 */
@Composable
fun <T : Any> SayOnce(
    message: T?,
    take: (T) -> Unit,
    say: suspend (T) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val stage by lifecycle.currentStateAsState()
    val inFront = stage.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(message, inFront) {
        val shown = message ?: return@LaunchedEffect
        if (!inFront) return@LaunchedEffect
        try {
            say(shown)
        } finally {
            withContext(NonCancellable) { take(shown) }
        }
    }
}
