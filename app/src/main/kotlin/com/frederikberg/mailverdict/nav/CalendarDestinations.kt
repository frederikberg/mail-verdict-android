package com.frederikberg.mailverdict.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.CalendarRoute
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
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
        )
    }
}
