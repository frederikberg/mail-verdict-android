package com.frederikberg.mailverdict.nav

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.kit.push.PushDestination
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.push.CalendarNotificationsRoute
import kotlinx.serialization.Serializable

/** This phone's two calendar switches on a screen of their own. */
@Serializable
data object CalendarNotificationsDestination : Route

fun NavGraphBuilder.calendarNotificationDestinations(navController: NavHostController, graph: AppGraph) {
    composable<CalendarNotificationsDestination> {
        CalendarNotificationsRoute(
            graph = graph,
            onBack = { navController.popBackStack() },
            onOpenPushSettings = { navController.navigate(Route.PushSettings) },
        )
    }
}

/**
 * A calendar notification's tap: the calendar on the event's day, with the event's page over it (Back shows
 * that day), and for Accept or Decline the answer for the page to open its confirmation with.
 */
fun NavHostController.openFromNotification(
    graph: AppGraph,
    connection: Connection,
    destination: PushDestination,
) {
    val store = graph.calendarStore(connection)
    when (destination) {
        is PushDestination.CalendarEvent -> {
            destination.day?.let(store::select)
            destination.answer?.let { graph.calendarNotifications?.answerFromNotification(destination.key, it) }
            navigate(EventDestination(destination.key.objectId, destination.key.recurrenceId))
        }
        is PushDestination.CalendarDay -> destination.day?.let(store::select)
        else -> Unit
    }
}
