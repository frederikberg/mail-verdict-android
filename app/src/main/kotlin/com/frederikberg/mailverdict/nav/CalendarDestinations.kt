package com.frederikberg.mailverdict.nav

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.serialization.Serializable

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

/** The calendar screens. */
fun NavGraphBuilder.calendarDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
}
