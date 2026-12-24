package com.frederikberg.mailverdict.calendar

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.material3.SnackbarHostState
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
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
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
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarWrites
import com.frederikberg.mailverdict.kit.calendar.FixtureEventSearch
import com.frederikberg.mailverdict.kit.calendar.MemoryEventSearchRecents
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import com.frederikberg.mailverdict.push.rememberCalendarNotifications
import com.frederikberg.mailverdict.shell.calendarServersStore
import com.frederikberg.mailverdict.shell.rememberCalendarServers
import kotlinx.coroutines.launch
import java.io.File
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
                FixtureCalendarManage(
                    api,
                    keep = { (calendarBackend(connection) as? FixtureCalendarWrites)?.keepCalendar(it) },
                ) { calendarStore(connection).state.value.calendar(it) }
            } else {
                api
            }
        CalendarManageStore(calendarStore(connection), backend)
    }

/**
 * Event search over [connection]'s calendars, its last searches kept beside the calendar's copy of this server, so
 * they go with it at sign-out (in memory in a fixture run).
 */
fun AppGraph.eventSearchStore(
    connection: Connection,
    context: Context,
): EventSearchStore =
    connectionStores.get(connection, EventSearchStore::class) { scope ->
        // Nothing is kept in the app-wide preferences file "calendar-search": what one is still there goes.
        context.applicationContext.deleteSharedPreferences("calendar-search")
        val recents =
            if (fixtureMode) {
                MemoryEventSearchRecents()
            } else {
                FileEventSearchRecents(
                    File(File(calendarRoot, serverDirectory(connection.serverUrl)), "search-recents"),
                )
            }
        val calendar = calendarStore(connection)
        EventSearchStore(
            if (fixtureMode) {
                FixtureEventSearch(
                    calendar,
                    calendarBackend(connection),
                    calendarClock,
                    ContactFixtures.eventsOnlyWithLena.map { EventKey(it, null) },
                )
            } else {
                ApiEventSearchBackend(connection.api)
            },
            calendar,
            recents,
            scope,
            now = calendarClock,
        )
    }

/** The last searches, one a line, in a file of the calendar's directory. */
private class FileEventSearchRecents(
    private val file: File,
) : EventSearchRecents {
    override fun load(): List<String> =
        runCatching { file.readLines() }
            .getOrDefault(emptyList())
            .filter { it.isNotEmpty() }

    override fun save(queries: List<String>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(queries.joinToString("\n"))
        }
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
    CalendarMessages(editing, snackbar, stringResource(R.string.calendar_undo))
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
            showsWeekNumbers = calendarState.showsWeekNumbers,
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
            onShowWeekNumbers = calendar::showWeekNumbers,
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
    CalendarMessages(editing, snackbar, stringResource(R.string.calendar_undo))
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
    CalendarMessages(editing, snackbar, stringResource(R.string.calendar_undo))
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
    CalendarMessages(editing, snackbar, stringResource(R.string.calendar_undo))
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
