package com.frederikberg.mailverdict.nav

import androidx.navigation.NavHostController
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.kit.calendar.InvitationsStore
import com.frederikberg.mailverdict.kit.push.PushDestination
import com.frederikberg.mailverdict.kit.session.Connection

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
        is PushDestination.CalendarInvitations ->
            openInvitations(graph, connection, InvitationsStore.Target.Message(destination.messageId))
        else -> Unit
    }
}
