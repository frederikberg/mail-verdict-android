package com.frederikberg.mailverdict.nav

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.CalendarRoute
import com.frederikberg.mailverdict.calendar.EventPageNavigation
import com.frederikberg.mailverdict.calendar.EventPageRoute
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.kit.reader.PlaceResolution
import com.frederikberg.mailverdict.kit.search.place
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import com.frederikberg.mailverdict.maillist.mailArea
import kotlinx.coroutines.launch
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

/** The full event form: a new event on [day] (`yyyy-MM-dd`), or the edit of [objectId]. */
@Serializable
data class EventEditorDestination(
    val objectId: String? = null,
    val recurrenceId: String? = null,
    val day: String? = null,
) : Route

/** The invitations that wait for an answer. */
@Serializable
data object InvitationsDestination : Route

/** Search over events. */
@Serializable
data object EventSearchDestination : Route

/** The calendar's settings and the calendar servers' state. */
@Serializable
data object CalendarSettingsDestination : Route

/**
 * The way into the calendar while the area has no place in the app's navigation: a row on Mailboxes, in
 * a fixture run only. Null otherwise, so a person using the app never meets it.
 */
fun calendarMailboxesEntry(
    graph: AppGraph,
    label: String,
    onOpen: () -> Unit,
): MailboxesEntry? =
    if (graph.fixtureMode && graph.calendarContactsSwitchOn) {
        MailboxesEntry("calendar", label, Icons.Default.DateRange, onClick = onOpen)
    } else {
        null
    }

/** The calendar screens. */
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
            onBack = { navController.popBackStack() },
            onOpenEvent = { row ->
                navController.navigate(EventDestination(row.event.objectId, row.event.recurrenceId))
            },
        )
    }
    composable<EventDestination> { entry ->
        val route = entry.toRoute<EventDestination>()
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        EventPageRoute(
            graph = graph,
            connection = connection,
            key = EventKey(route.objectId.lowercase(), route.recurrenceId),
            navigation =
                EventPageNavigation(
                    onBack = { navController.popBackStack() },
                    onShowInCalendar = { day ->
                        graph.calendarStore(connection).select(day)
                        if (!navController.popBackStack<CalendarDestination>(inclusive = false)) {
                            navController.navigate(CalendarDestination(day.toString())) {
                                popUpTo<EventDestination> { inclusive = true }
                            }
                        }
                    },
                    onOpenPerson = {
                        email,
                        name,
                        ->
                        navController.navigate(ContactDestination(email = email, name = name))
                    },
                    onMail = { to, subject ->
                        navController.navigate(
                            ComposeIntent(
                                ComposeIntent.Kind.Mailto(MailtoLink(to = to, subject = subject).toUrl()),
                            ).toRoute(),
                        )
                    },
                    // The reader alone, paging through the list the message lives in, so Back returns to the event.
                    onOpenMessage = { messageId ->
                        scope.launch {
                            val resolver = graph.mailArea(connection).resolver
                            when (val found = resolver.resolve(messageId)) {
                                is PlaceResolution.NotFound ->
                                    Toast
                                        .makeText(
                                            context,
                                            found.message,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                is PlaceResolution.Found ->
                                    resolver.place(connection.api, messageId)?.let { place ->
                                        navController.navigate(
                                            place.listRoute().readerRoute(place.messageId, place.folderIds),
                                        )
                                    }
                            }
                        }
                    },
                ),
        )
    }
}
