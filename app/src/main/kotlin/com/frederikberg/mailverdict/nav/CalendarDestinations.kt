package com.frederikberg.mailverdict.nav

import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.CalendarMenuActions
import com.frederikberg.mailverdict.calendar.CalendarPageRoute
import com.frederikberg.mailverdict.calendar.CalendarRoute
import com.frederikberg.mailverdict.calendar.CalendarSettingsRoute
import com.frederikberg.mailverdict.calendar.CalendarsNotShownRoute
import com.frederikberg.mailverdict.calendar.CalendarsRoute
import com.frederikberg.mailverdict.calendar.EventFormRoute
import com.frederikberg.mailverdict.calendar.EventPageNavigation
import com.frederikberg.mailverdict.calendar.EventPageRoute
import com.frederikberg.mailverdict.calendar.EventSearchRoute
import com.frederikberg.mailverdict.calendar.InvitationsRoute
import com.frederikberg.mailverdict.calendar.NewCalendarRoute
import com.frederikberg.mailverdict.calendar.calendarEditing
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.calendar.invitationsStore
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.calendar.BirthdayCalendar
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventFormStore
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.InvitationsStore
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.reader.PlaceResolution
import com.frederikberg.mailverdict.kit.search.place
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.maillist.mailArea
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** The calendar; [day] (`yyyy-MM-dd`) opens it on that day, none on today. */
@Serializable
data class CalendarDestination(
    val day: String? = null,
) : Route

/** One event, or one occurrence of a series ([recurrenceId]). */
@Serializable
data class EventDestination(
    val objectId: String,
    val recurrenceId: String? = null,
) : Route

/**
 * The full event form: the edit of [objectId], or a new event filled with [prefill] (an [EventForm] as JSON) or
 * empty on [day] (`yyyy-MM-dd`). [source] is the mail a new event is made from, [replacesQueued] a refused event
 * made on this phone it replaces, [fromQuick] says it carries on the quick sheet's line.
 */
@Serializable
data class EventEditorDestination(
    val objectId: String? = null,
    val recurrenceId: String? = null,
    val day: String? = null,
    val prefill: String? = null,
    val source: String? = null,
    val replacesQueued: String? = null,
    val fromQuick: Boolean = false,
) : Route {
    /** What the form opens on. */
    fun mode(today: LocalDate): EventFormStore.Mode {
        val id = objectId
        if (id != null) return EventFormStore.Mode.Edit(EventKey(id.lowercase(), recurrenceId))
        val form =
            prefill?.let { runCatching { ContractJson.decodeFromString(EventForm.serializer(), it) }.getOrNull() }
                ?: EventForm(startDay = day?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today)
        return EventFormStore.Mode.New(form, source, replacesQueued)
    }

    companion object {
        fun new(
            form: EventForm,
            source: String? = null,
            replacesQueued: String? = null,
            fromQuick: Boolean = false,
        ) = EventEditorDestination(
            prefill = ContractJson.encodeToString(EventForm.serializer(), form),
            source = source,
            replacesQueued = replacesQueued,
            fromQuick = fromQuick,
        )
    }
}

/** The invitations that wait for an answer. */
@Serializable
data object InvitationsDestination : Route

/** Search over events. */
@Serializable
data object EventSearchDestination : Route

/** The calendar's settings and the calendar servers' state. */
@Serializable
data object CalendarSettingsDestination : Route

/** The calendars: shown or hidden, each one's page, New calendar, those not shown. */
@Serializable
data object CalendarsDestination : Route

/** One calendar's page. */
@Serializable
data class CalendarPageDestination(
    val calendarId: String,
) : Route

/** The calendars taken out of the list, each with the switch that brings it back. */
@Serializable
data object CalendarsNotShownDestination : Route

/** A new calendar on one of the person's calendar servers. */
@Serializable
data object NewCalendarDestination : Route

/** The calendar screens. The List is the Calendar area's root: no back arrow, and its tab pressed again jumps to today. */
fun NavGraphBuilder.calendarDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    composable<CalendarDestination> { entry ->
        val route = entry.toRoute<CalendarDestination>()
        CalendarRoute(
            graph = graph,
            connection = connection,
            day = route.day?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            onBack = null,
            onOpenEvent = { row ->
                // A birthday is no event of the server's: it opens the person whose birthday it is.
                val contact = BirthdayCalendar.contactId(EventKey.of(row.event))
                if (contact != null) {
                    navController.openPage(ConnectionPage.Person(contactId = contact))
                } else {
                    navController.navigate(EventDestination(row.event.objectId, row.event.recurrenceId))
                }
            },
            onCreate = { day -> graph.calendarEditing(connection).openQuick(QuickEventStore.Context(day = day)) },
            onOpenEventKey = { key ->
                val contact = BirthdayCalendar.contactId(key)
                if (contact != null) {
                    navController.openPage(ConnectionPage.Person(contactId = contact))
                } else {
                    navController.navigate(EventDestination(key.objectId, key.recurrenceId))
                }
            },
            onCreateAt = { day, minute ->
                graph.calendarEditing(connection).openQuick(QuickEventStore.Context(day = day, minute = minute))
            },
            toToday =
                remember(graph) {
                    graph.shell.backToTop
                        .filter { it == RootArea.Calendar }
                        .map {}
                },
            menu =
                CalendarMenuActions(
                    onCalendars = { navController.navigate(CalendarsDestination) },
                    onInvitations = { navController.openInvitations(graph, connection) },
                    onSearch = { navController.navigate(EventSearchDestination) },
                    onSettings = { navController.navigate(CalendarSettingsDestination) },
                ),
        )
    }
    composable<EventSearchDestination> {
        EventSearchRoute(
            graph = graph,
            connection = connection,
            onBack = { navController.popBackStack() },
            onOpenEvent = { key ->
                // A birthday hit opens the person whose birthday it is, as the calendar's own row does.
                val contact = BirthdayCalendar.contactId(key)
                if (contact != null) {
                    navController.openPage(ConnectionPage.Person(contactId = contact))
                } else {
                    navController.navigate(EventDestination(key.objectId, key.recurrenceId))
                }
            },
        )
    }
    composable<CalendarSettingsDestination> {
        CalendarSettingsRoute(
            graph = graph,
            connection = connection,
            onBack = { navController.popBackStack() },
            onOpenCalendars = { navController.navigate(CalendarsDestination) },
            onConnectServer = { navController.navigate(AreasSetupDestination) },
            // Notifications settings opened this screen: going there again goes back, so Back always leads out.
            onOpenPushSettings = {
                if (!navController.popBackStack<Route.PushSettings>(inclusive = false)) {
                    navController.navigate(Route.PushSettings)
                }
            },
        )
    }
    composable<CalendarsDestination> {
        CalendarsRoute(
            graph = graph,
            connection = connection,
            onBack = { navController.popBackStack() },
            onOpenPage = { navController.navigate(CalendarPageDestination(it)) },
            onNew = { navController.navigate(NewCalendarDestination) },
            onNotShown = { navController.navigate(CalendarsNotShownDestination) },
        )
    }
    composable<CalendarPageDestination> { entry ->
        CalendarPageRoute(
            graph = graph,
            connection = connection,
            calendarId = entry.toRoute<CalendarPageDestination>().calendarId,
            onBack = { navController.popBackStack() },
        )
    }
    composable<CalendarsNotShownDestination> {
        CalendarsNotShownRoute(graph, connection, onBack = { navController.popBackStack() })
    }
    composable<NewCalendarDestination> { entry ->
        NewCalendarRoute(
            graph,
            connection,
            onClose = { navController.popBackStack(entry.destination.id, inclusive = true) },
        )
    }
    composable<InvitationsDestination> {
        InvitationsRoute(
            graph = graph,
            connection = connection,
            onBack = { navController.popBackStack() },
            onOpenEvent = { key -> navController.navigate(EventDestination(key.objectId, key.recurrenceId)) },
            onOpenMessage = { navController.openMessageAlone(graph, connection, it) },
        )
    }
    composable<EventDestination> { entry ->
        val route = entry.toRoute<EventDestination>()
        // What the page holds is kept through a rotation and let go once its screen has left the back stack: the
        // entry's own ViewModel store is cleared then, and only then.
        remember(entry) { ViewModelProvider(entry)[PageRelease::class.java] }.onCleared = {
            graph.calendarEditing(connection).releasePage(entry.id)
        }
        EventPageRoute(
            graph = graph,
            connection = connection,
            id = entry.id,
            key = EventKey(route.objectId.lowercase(), route.recurrenceId),
            navigation =
                EventPageNavigation(
                    onBack = { navController.popBackStack() },
                    onShowInCalendar = { day, shown ->
                        val store = graph.calendarStore(connection)
                        // Arrived first, so the List opening on the new day of a calendar left yesterday keeps this one.
                        store.arrive()
                        store.select(day)
                        // The List keeps the place it was left at; the event itself is brought into view there.
                        store.reveal(shown, day)
                        if (!navController.popBackStack<CalendarDestination>(inclusive = false)) {
                            // Opened from another area (a person's page): the page leaves that area where it was,
                            // and the Calendar area opens on the day, its List on top.
                            navController.popBackStack()
                            navController.openArea(RootArea.Calendar)
                            navController.backToAreaRoot(RootArea.Calendar)
                        }
                    },
                    onOpenPerson = {
                        email,
                        name,
                        ->
                        navController.openPage(ConnectionPage.Person(email = email, name = name))
                    },
                    onMail = { to, subject ->
                        navController.navigate(
                            ComposeIntent(
                                ComposeIntent.Kind.Mailto(MailtoLink(to = to, subject = subject).toUrl()),
                            ).toRoute(),
                        )
                    },
                    onOpenMessage = { navController.openMessageAlone(graph, connection, it) },
                    onEdit = { key -> navController.navigate(EventEditorDestination(key.objectId, key.recurrenceId)) },
                    onNewEvent = {
                        form,
                        replaces,
                        ->
                        navController.navigate(EventEditorDestination.new(form, replacesQueued = replaces))
                    },
                    onOpenInvitations = { objectId ->
                        navController.openInvitations(graph, connection, InvitationsStore.Target.Event(objectId))
                    },
                    onOpenPushSettings = { navController.navigate(Route.PushSettings) },
                ),
        )
    }
    composable<EventEditorDestination> { entry ->
        val route = entry.toRoute<EventEditorDestination>()
        val today = graph.calendarClock().atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        EventFormRoute(
            graph = graph,
            connection = connection,
            id = entry.id,
            mode = remember(entry.id) { route.mode(today) },
            fromQuick = route.fromQuick,
            onClose = { navController.popBackStack(entry.destination.id, inclusive = true) },
        )
    }
}

/** The invitations list, opened with [target] in view when there is one; one already on the back stack is gone back to. */
fun NavHostController.openInvitations(
    graph: AppGraph,
    connection: Connection,
    target: InvitationsStore.Target? = null,
) {
    target?.let(graph.invitationsStore(connection)::reveal)
    if (!popBackStack<InvitationsDestination>(inclusive = false)) navigate(InvitationsDestination)
}

/**
 * The reader alone, paging through the list the message lives in, so Back returns to the screen it was opened
 * from; answers why it cannot be opened, or null once it is.
 */
suspend fun NavHostController.openMessageAlone(
    graph: AppGraph,
    connection: Connection,
    messageId: String,
): String? {
    val resolver = graph.mailArea(connection).resolver
    return when (val found = resolver.resolve(messageId)) {
        is PlaceResolution.NotFound -> found.message
        is PlaceResolution.Found -> {
            resolver.place(connection.api, messageId)?.let { place ->
                navigate(place.listRoute().readerRoute(place.messageId, place.folderIds))
            }
            null
        }
    }
}

/** Kept in an event page's back-stack entry: told when the entry has left the back stack for good. */
class PageRelease : ViewModel() {
    var onCleared: (() -> Unit)? = null

    override fun onCleared() {
        onCleared?.invoke()
    }
}

/**
 * The New event shortcut: the Calendar area with the quick sheet over its List. A cold start does not know yet
 * whether the server offers the areas and the person has a calendar server, so it waits a moment for the answers;
 * offered to a person without one it opens the set-up page instead. With the areas off or not offered, nothing:
 * the app opens where it was.
 */
suspend fun NavHostController.openNewEvent(
    graph: AppGraph,
    connection: Connection,
) {
    val shell = graph.shell
    if (!shell.mounted) return
    val known =
        withTimeoutOrNull(SERVERS_WAIT_MS) { shell.state.first { it.offered && it.hasCalendarServer != null } }
            ?: shell.state.value
    if (!known.offered) return
    if (known.reachable) {
        if (currentBackStackEntry?.destination?.area() != RootArea.Calendar) openArea(RootArea.Calendar)
        val store = graph.calendarStore(connection)
        graph.calendarEditing(connection).openQuick(QuickEventStore.Context(day = store.state.value.selectedDay))
    } else {
        navigate(AreasSetupDestination)
    }
}

private const val SERVERS_WAIT_MS = 5_000L
